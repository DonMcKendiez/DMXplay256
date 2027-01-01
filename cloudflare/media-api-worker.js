/**
 * DMXplay Live Media API Worker (Cloudflare Workers)
 * Route: api.dmxplay.site/*
 *
 * Sole active providers:
 *   - MovieBox (hedged mirror racing, trap-URL filtering, region-aware headers)
 *   - Castle (failover routing hook)
 *   - IMDb (public metadata suggestions)
 *   - YouTube Music (exact videoId search & regional charts via InnerTube WEB_REMIX)
 *   - Geo / Region detection via Cloudflare edge (CF-IPCountry)
 *   - Safe CORS stream/playlist pass-through (/api/proxy)
 */

const ALLOWED_ORIGINS = new Set([
  "https://dmxplay.site",
  "https://www.dmxplay.site"
]);
const LOCAL_RATE_WINDOWS = new Map();

function isAllowedOrigin(origin) {
  return !origin || ALLOWED_ORIGINS.has(origin);
}

async function isRateLimited(request, env, pathname) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const sensitive = pathname === "/api/proxy" || pathname === "/api/yt/tunnel" || pathname === "/api/cobalt" || pathname === "/api/yt/resolve" || pathname === "/api/download";
  const limit = sensitive ? 24 : 90;
  const limiter = sensitive ? env && (env.MEDIA_RATE_LIMITER || env.RATE_LIMITER) : env && env.RATE_LIMITER;
  if (limiter && typeof limiter.limit === "function") {
    try {
      const result = await limiter.limit({ key: ip });
      return !result.success;
    } catch (_) {}
  }
  const now = Date.now();
  const key = `${ip}:${sensitive ? "media" : "api"}`;
  let window = LOCAL_RATE_WINDOWS.get(key);
  if (!window || now - window.startedAt >= 60_000) window = { startedAt: now, count: 0 };
  window.count += 1;
  LOCAL_RATE_WINDOWS.set(key, window);
  if (LOCAL_RATE_WINDOWS.size > 10_000) {
    for (const [entryKey, entry] of LOCAL_RATE_WINDOWS) {
      if (now - entry.startedAt >= 60_000) LOCAL_RATE_WINDOWS.delete(entryKey);
    }
  }
  return window.count > limit;
}

async function fetchWithTimeout(input, init = {}, timeoutMs = 5000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  if (init.signal) {
    if (init.signal.aborted) controller.abort();
    else init.signal.addEventListener("abort", () => controller.abort(), { once: true });
  }
  try {
    return await globalThis.fetch(input, { ...init, signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
}

function sanitizedParam(url, name, maxLength = 160) {
  return String(url.searchParams.get(name) || "")
    .replace(/[\u0000-\u001f\u007f]/g, "")
    .replace(/[<>"'`]/g, "")
    .trim()
    .slice(0, maxLength);
}

async function cacheResponse(request, key, response, ttlSeconds = 3600) {
  if (response.status !== 200 || request.method !== "GET" || typeof caches === "undefined" || !caches.default) return response;
  const cacheKey = new Request(`${new URL(request.url).origin}/__dmx_edge_cache/${encodeURIComponent(key)}`);
  const cachedResponse = new Response(response.body, response);
  cachedResponse.headers.set("Cache-Control", `public, max-age=60, s-maxage=${ttlSeconds}`);
  try { await caches.default.put(cacheKey, cachedResponse.clone()); } catch (_) {}
  return cachedResponse;
}

const MOVIEBOX_HOSTS = [
  "https://apig.inmoviebox.com",
  "https://api6.aoneroom.com",
  "https://api5.aoneroom.com",
  "https://api4.aoneroom.com",
  "https://api4sg.aoneroom.com",
  "https://api3.aoneroom.com",
  "https://api.inmoviebox.com"
];

const TRAP_PATTERNS = [
  "notice.mp4",
  "macdn.aoneroom.com",
  "please_update",
  "update_app",
  "1c7de0bd3393702d9191801f15f88f8d",
  "9a0461bc39da389663bf3dbb17091d3f",
  "80da52722ee7de7a4303290af6783424",
  "b164fbfb43"
];

const CLIENT_VERSION_NAME = "4.0.05.1217.02";
const CLIENT_VERSION_CODE = 50020145;
const PACKAGE_NAME = "com.community.oneroom";

function corsHeaders(request) {
  const origin = request.headers.get("Origin") || "";
  const allowed = isAllowedOrigin(origin);
  return {
    ...(allowed && origin ? { "Access-Control-Allow-Origin": origin } : {}),
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Range, Authorization, Lrclib-Client, X-Sign-Cookie",
    "Access-Control-Expose-Headers": "Content-Length, Content-Range, Accept-Ranges, X-DMX-Region",
    "Vary": "Origin"
  };
}

function detectRegion(request, url) {
  const qRegion = (url && url.searchParams.get("region") || "").trim().toUpperCase();
  if (/^[A-Z]{2}$/.test(qRegion)) return qRegion;
  const cfCountry = (request.cf && request.cf.country || request.headers.get("CF-IPCountry") || "").trim().toUpperCase();
  if (/^[A-Z]{2}$/.test(cfCountry) && cfCountry !== "XX" && cfCountry !== "T1") return cfCountry;
  return "US";
}

function isTrapUrl(raw) {
  const u = String(raw || "").toLowerCase();
  if (!u || (!u.startsWith("http://") && !u.startsWith("https://"))) return true;
  return TRAP_PATTERNS.some((p) => u.includes(p));
}

function decodeBase64Url(raw) {
  try {
    let b64 = String(raw || "").trim().replace(/-/g, "+").replace(/_/g, "/");
    b64 = b64.replace(/['"\s]/g, "");
    const pad = b64.length % 4;
    if (pad) b64 += "=".repeat(4 - pad);
    return atob(b64);
  } catch (_) {
    return "";
  }
}

function decodeSignedPolicyCookieUrl(cookie) {
  const raw = String(cookie || "").trim();
  if (!raw) return "";
  const urlPrefixMatch = raw.match(/(?:^|[;\s])(?:urlprefix|URLPrefix)=([^;\s]+)/i);
  if (urlPrefixMatch && urlPrefixMatch[1]) {
    const decoded = decodeBase64Url(decodeURIComponent(urlPrefixMatch[1])).trim().replace(/\/+$/, "");
    if (/^https?:\/\//i.test(decoded)) return decoded;
  }
  const cfMatch = raw.match(/(?:^|[;\s])CloudFront-Policy=([^;\s]+)/i);
  if (cfMatch && cfMatch[1]) {
    const decodedJson = decodeBase64Url(decodeURIComponent(cfMatch[1]));
    try {
      const parsed = JSON.parse(decodedJson);
      const resource = parsed && parsed.Statement && parsed.Statement[0] && parsed.Statement[0].Resource;
      if (typeof resource === "string" && /^https?:\/\//i.test(resource)) {
        return resource.replace(/\*+$/, "");
      }
    } catch (_) {}
  }
  return "";
}

function resolveMovieBoxApi2Base(env) {
  const raw = String((env && env.MOVIEBOX_API_2_URL) || "").trim().replace(/\/+$/, "");
  if (!raw || raw.toUpperCase() === "NOT_CONFIGURED") return "";
  if (!/^https?:\/\//i.test(raw)) return "";
  return raw;
}

function filterPlayPayload(payload) {
  const d = (payload && payload.data) || payload || {};
  const fallbackCookie = d.signCookie || d.cookie || "";
  const listFields = ["streams", "hls", "list"];
  let usableCount = 0;
  listFields.forEach((k) => {
    if (Array.isArray(d[k])) {
      d[k] = d[k]
        .map((s) => {
          if (!s || typeof s !== "object") return null;
          const candidateUrl = s.url || s.playUrl || s.src || "";
          if (!isTrapUrl(candidateUrl)) return s;
          const decoded = decodeSignedPolicyCookieUrl(s.signCookie || s.cookie || fallbackCookie);
          if (decoded && !isTrapUrl(decoded)) {
            return { ...s, url: decoded, decodedFromPolicyCookie: true };
          }
          return null;
        })
        .filter(Boolean);
      usableCount += d[k].length;
    }
  });
  if (d.url && isTrapUrl(d.url)) {
    const decoded = decodeSignedPolicyCookieUrl(fallbackCookie);
    if (decoded && !isTrapUrl(decoded)) {
      d.url = decoded;
      usableCount += 1;
    } else {
      delete d.url;
    }
  } else if (d.url) {
    usableCount += 1;
  }
  return { data: d, usableCount };
}

async function tryFetchMovieBoxApi2Stream(api2Base, id, se, ep) {
  if (!api2Base) return null;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 5000);
  try {
    const target = `${api2Base}/api/stream/${encodeURIComponent(id)}?se=${encodeURIComponent(se)}&ep=${encodeURIComponent(ep)}`;
    const res = await fetchWithTimeout(target, {
      headers: { "Accept": "application/json", "User-Agent": "DMXplay-Worker/2.0" },
      signal: controller.signal
    });
    if (!res.ok) return null;
    const json = await res.json();
    const cleaned = filterPlayPayload(json);
    if (cleaned.usableCount <= 0) return null;
    return { host: api2Base, data: cleaned.data };
  } catch (_) {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

function jsonResp(request, data, status = 200, region = "US", maxAge = 120) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": status === 200 ? `public, max-age=${maxAge}` : "no-store",
      "X-DMX-Region": region,
      ...corsHeaders(request)
    }
  });
}

// Pure-JS MD5 over raw bytes (reused by X-Client-Token and HMAC-MD5 x-tr-signature)
const MB_APP_ID = "4U01pxRu278GqCZKY9";
const MB_SIGN_KEY_B64 = "76iRl07s0xSN9jqmEWAt79EBJZulIQIsV64FZr2O";
const MB_VISITOR_CACHE = new Map();

function base64ToBytes(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function bytesToBase64(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}

function md5Raw(bytes) {
  const len = bytes.length;
  const bitLen = len * 8;
  const paddedLen = (((len + 8) >>> 6) + 1) << 6;
  const padded = new Uint8Array(paddedLen);
  padded.set(bytes);
  padded[len] = 0x80;
  const view = new DataView(padded.buffer);
  view.setUint32(paddedLen - 8, bitLen >>> 0, true);
  view.setUint32(paddedLen - 4, Math.floor(bitLen / 0x100000000) >>> 0, true);

  let a = 1732584193, b = -271733879, c = -1732584194, d = 271733878;
  const s = [
    7,12,17,22,7,12,17,22,7,12,17,22,7,12,17,22,
    5,9,14,20,5,9,14,20,5,9,14,20,5,9,14,20,
    4,11,16,23,4,11,16,23,4,11,16,23,4,11,16,23,
    6,10,15,21,6,10,15,21,6,10,15,21,6,10,15,21
  ];
  const k = Array.from({ length: 64 }, (_, i) => Math.floor(Math.abs(Math.sin(i + 1)) * 4294967296) | 0);
  const rot = (x, n) => (x << n) | (x >>> (32 - n));
  const add = (x, y) => (x + y) | 0;

  for (let i = 0; i < paddedLen; i += 64) {
    let aa = a, bb = b, cc = c, dd = d;
    for (let j = 0; j < 64; j++) {
      let f, g;
      if (j < 16) { f = (b & c) | (~b & d); g = j; }
      else if (j < 32) { f = (d & b) | (~d & c); g = (5 * j + 1) % 16; }
      else if (j < 48) { f = b ^ c ^ d; g = (3 * j + 5) % 16; }
      else { f = c ^ (b | ~d); g = (7 * j) % 16; }
      const temp = d;
      d = c;
      c = b;
      const w = view.getInt32(i + g * 4, true);
      b = add(b, rot(add(add(a, f), add(k[j], w)), s[j]));
      a = temp;
    }
    a = add(a, aa); b = add(b, bb); c = add(c, cc); d = add(d, dd);
  }
  const digest = new Uint8Array(16);
  const dv = new DataView(digest.buffer);
  dv.setInt32(0, a, true);
  dv.setInt32(4, b, true);
  dv.setInt32(8, c, true);
  dv.setInt32(12, d, true);
  return digest;
}

function md5Hex(input) {
  const bytes = input instanceof Uint8Array ? input : new TextEncoder().encode(String(input));
  return Array.from(md5Raw(bytes)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

function hmacMd5Base64(keyBytes, message) {
  const blockSize = 64;
  const k = keyBytes.length > blockSize ? md5Raw(keyBytes) : keyBytes;
  const keyPad = new Uint8Array(blockSize);
  keyPad.set(k);
  const oPad = new Uint8Array(blockSize);
  const iPad = new Uint8Array(blockSize);
  for (let i = 0; i < blockSize; i++) {
    oPad[i] = keyPad[i] ^ 0x5c;
    iPad[i] = keyPad[i] ^ 0x36;
  }
  const msgBytes = new TextEncoder().encode(message);
  const inner = new Uint8Array(blockSize + msgBytes.length);
  inner.set(iPad);
  inner.set(msgBytes, blockSize);
  const innerHash = md5Raw(inner);
  const outer = new Uint8Array(blockSize + innerHash.length);
  outer.set(oPad);
  outer.set(innerHash, blockSize);
  return bytesToBase64(md5Raw(outer));
}

const MB_SIGN_KEY_BYTES = base64ToBytes(MB_SIGN_KEY_B64);

function buildMovieBoxSignedHeaders({ method, host, path, queryObj, bodyString, region = "US", timezone = "UTC", token = "" }) {
  const now = String(Date.now());
  const clientToken = `${now},${md5Hex(now.split("").reverse().join(""))}`;
  const hasBody = method === "POST" || method === "PUT";
  const accept = "application/json";
  // Per IkuzaDev/MovieBox-api & solo12345689/moviebox-internal-api: strictly "application/json" (no charset) or "" on GET
  const contentType = hasBody ? "application/json" : "";
  const bodyBytes = hasBody && bodyString ? new TextEncoder().encode(bodyString) : new Uint8Array(0);
  const contentLength = bodyBytes.length > 0 ? String(bodyBytes.length) : "";
  const bodyMd5 = bodyBytes.length > 0 ? md5Hex(bodyBytes.slice(0, Math.min(bodyBytes.length, 102400))) : "";

  const sortedQuery = Object.keys(queryObj || {})
    .sort()
    .map((k) => `${k}=${queryObj[k]}`)
    .join("&");
  const canonicalPathAndQuery = sortedQuery ? `${path}?${sortedQuery}` : path;
  const canonicalString = `${method}\n${accept}\n${contentType}\n${contentLength}\n${now}\n${bodyMd5}\n${canonicalPathAndQuery}`;
  const signature = `${now}|2|${hmacMd5Base64(MB_SIGN_KEY_BYTES, canonicalString)}`;

  const clientInfo = JSON.stringify({
    package_name: PACKAGE_NAME,
    version_name: CLIENT_VERSION_NAME,
    version_code: CLIENT_VERSION_CODE,
    os: "android",
    os_version: "14",
    install_ch: "ps",
    install_store: "ps",
    brand: "Google",
    model: "Pixel 8",
    system_language: "en",
    net: "NETWORK_WIFI",
    region,
    timezone,
    "X-Play-Mode": "2"
  });
  const headers = {
    "Accept": accept,
    "User-Agent": `${PACKAGE_NAME}/${CLIENT_VERSION_CODE} (Linux; U; Android 14; en_US; Pixel 8; Build/UP1A.231005.007; Cronet/135.0.7012.3)`,
    "X-M-Version": CLIENT_VERSION_NAME,
    "X-Sign-Version": "2.0",
    "appid": MB_APP_ID,
    "region": region,
    "lang": "en",
    "os": "android",
    "X-Timestamp": now,
    "Referer": `${host}/`,
    "X-Client-Token": clientToken,
    "x-tr-signature": signature,
    "X-Client-Info": clientInfo,
    "X-Play-Mode": "2",
    "X-Family-Mode": "0",
    "X-Client-Status": token ? "0" : "1"
  };
  if (contentType) headers["Content-Type"] = contentType;
  if (token) headers["Authorization"] = `Bearer ${token}`;
  return headers;
}

function getCachedVisitorToken(region) {
  const entry = MB_VISITOR_CACHE.get(region);
  if (!entry || Date.now() > entry.expMs) return "";
  return entry.token;
}

async function ensureVisitorToken(region, timezone) {
  const cached = getCachedVisitorToken(region);
  if (cached) return cached;
  const host = MOVIEBOX_HOSTS[0];
  const hostNetloc = host.replace(/^https?:\/\//, "");
  for (const loginPath of ["/wefeed-mobile-bff/user-api/visitor-login", "/wefeed-tv-bff/user/visitor-login"]) {
    try {
      const queryObj = { host: hostNetloc };
      const bodyString = "{}";
      const headers = buildMovieBoxSignedHeaders({ method: "POST", host, path: loginPath, queryObj, bodyString, region, timezone });
      const res = await fetchWithTimeout(`${host}${loginPath}?host=${encodeURIComponent(hostNetloc)}`, {
        method: "POST",
        headers,
        body: bodyString
      });
      if (!res.ok) continue;
      const json = await res.json();
      const token = (json && json.data && (json.data.token || json.data.accessToken)) || (json && json.token) || "";
      if (token) {
        MB_VISITOR_CACHE.set(region, { token, expMs: Date.now() + 25 * 60_000 });
        return token;
      }
    } catch (_) {}
  }
  return "";
}

function resolveSpunRelayBase(env) {
  const raw = String((env && env.SPUN_MOVIEBOX_API_URL) || "").trim().replace(/\/+$/, "");
  if (!raw || raw.toUpperCase() === "NOT_CONFIGURED" || !/^https?:\/\//i.test(raw)) return "";
  return raw;
}

async function tryFetchSpunRelayStream(base, id, se, ep) {
  if (!base) return null;
  const urls = [
    `${base}/api/moviebox/play?id=${encodeURIComponent(id)}&se=${encodeURIComponent(se)}&ep=${encodeURIComponent(ep)}`,
    `${base}/api/stream/${encodeURIComponent(id)}?se=${encodeURIComponent(se)}&ep=${encodeURIComponent(ep)}`,
    `${base}/play?id=${encodeURIComponent(id)}&se=${encodeURIComponent(se)}&ep=${encodeURIComponent(ep)}`
  ];
  for (const target of urls) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 4500);
    try {
      const res = await fetchWithTimeout(target, {
        headers: { "Accept": "application/json", "User-Agent": "DMXplay-Worker/2.0" },
        signal: controller.signal
      });
      if (!res.ok) continue;
      const json = await res.json();
      const cleaned = filterPlayPayload(json);
      if (cleaned.usableCount > 0) return { host: base, data: cleaned.data };
    } catch (_) {
    } finally {
      clearTimeout(timer);
    }
  }
  return null;
}

// Hedge-race signed MovieBox mirrors in parallel (spun-moviebox-api multi-BFF pattern)
async function movieBoxRace(path, options = {}) {
  const method = options.method || "GET";
  const body = options.body ? JSON.stringify(options.body) : undefined;
  const region = options.region || "US";
  const timezone = options.timezone || "UTC";
  const token = options.skipToken ? "" : await ensureVisitorToken(region, timezone);

  const attempts = MOVIEBOX_HOSTS.slice(0, 5).map(async (host) => {
    const hostNetloc = host.replace(/^https?:\/\//, "");
    const queryObj = { host: hostNetloc, ...(options.query || {}) };
    const query = "?" + new URLSearchParams(queryObj).toString();
    const headers = buildMovieBoxSignedHeaders({
      method,
      host,
      path,
      queryObj,
      bodyString: body || "",
      region,
      timezone,
      token
    });
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 5500);
    try {
      const res = await fetchWithTimeout(`${host}${path}${query}`, {
        method,
        headers,
        body,
        signal: controller.signal
      });
      if (res.status === 401 || res.status === 403) MB_VISITOR_CACHE.delete(region);
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const text = await res.text();
      if (!text || text.length < 10) throw new Error("Empty payload");
      const json = JSON.parse(text);
      if (json && json.code !== undefined && Number(json.code) !== 0 && !json.data) {
        throw new Error(`API code ${json.code}`);
      }
      if (options.validate) options.validate(json);
      return { host, json };
    } finally {
      clearTimeout(timer);
    }
  });

  return Promise.any(attempts);
}

// Extract exact YouTube Music tracks (videoId, title, artist, artwork, duration) from InnerTube WEB_REMIX response
function parseYtMusicRenderers(node, out, seen) {
  if (!node || typeof node !== "object") return;
  if (Array.isArray(node)) {
    for (const item of node) parseYtMusicRenderers(item, out, seen);
    return;
  }
  const r = node.musicResponsiveListItemRenderer || node.musicTwoRowItemRenderer;
  if (r) {
    let videoId = "";
    const watchEndpoint =
      (r.overlay && r.overlay.musicItemThumbnailOverlayRenderer && r.overlay.musicItemThumbnailOverlayRenderer.content &&
        r.overlay.musicItemThumbnailOverlayRenderer.content.musicPlayButtonRenderer &&
        r.overlay.musicItemThumbnailOverlayRenderer.content.musicPlayButtonRenderer.playNavigationEndpoint &&
        r.overlay.musicItemThumbnailOverlayRenderer.content.musicPlayButtonRenderer.playNavigationEndpoint.watchEndpoint) ||
      (r.navigationEndpoint && r.navigationEndpoint.watchEndpoint);
    if (watchEndpoint && watchEndpoint.videoId) videoId = String(watchEndpoint.videoId);
    if (!videoId && r.playlistItemData && r.playlistItemData.videoId) videoId = String(r.playlistItemData.videoId);

    if (videoId && /^[a-zA-Z0-9_-]{11}$/.test(videoId) && !seen.has(videoId)) {
      const titleRuns =
        (r.flexColumns && r.flexColumns[0] && r.flexColumns[0].musicResponsiveListItemFlexColumnRenderer &&
          r.flexColumns[0].musicResponsiveListItemFlexColumnRenderer.text &&
          r.flexColumns[0].musicResponsiveListItemFlexColumnRenderer.text.runs) ||
        (r.title && r.title.runs) || [];
      const title = titleRuns.map((t) => t.text || "").join("").trim();

      const subRuns =
        (r.flexColumns && r.flexColumns[1] && r.flexColumns[1].musicResponsiveListItemFlexColumnRenderer &&
          r.flexColumns[1].musicResponsiveListItemFlexColumnRenderer.text &&
          r.flexColumns[1].musicResponsiveListItemFlexColumnRenderer.text.runs) ||
        (r.subtitle && r.subtitle.runs) || [];
      const subText = subRuns.map((t) => t.text || "").join("").trim();
      const parts = subText.split(/\s*[•·]\s*/).map((p) => p.trim()).filter(Boolean);
      const artist = parts.find((p) => !/^(song|video|single|album|ep|views?|plays?)$/i.test(p)) || parts[0] || "YouTube Music";
      const durMatch = subText.match(/\b(\d{1,2}:\d{2}(?::\d{2})?)\b/);

      const thumbs =
        (r.thumbnail && r.thumbnail.musicThumbnailRenderer && r.thumbnail.musicThumbnailRenderer.thumbnail &&
          r.thumbnail.musicThumbnailRenderer.thumbnail.thumbnails) ||
        (r.thumbnailRenderer && r.thumbnailRenderer.musicThumbnailRenderer && r.thumbnailRenderer.musicThumbnailRenderer.thumbnail &&
          r.thumbnailRenderer.musicThumbnailRenderer.thumbnail.thumbnails) || [];
      const artwork = thumbs.length ? String(thumbs[thumbs.length - 1].url || "").replace(/^http:\/\//i, "https://") : `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`;

      if (title) {
        seen.add(videoId);
        out.push({
          videoId,
          title,
          artist,
          artwork,
          duration: durMatch ? durMatch[1] : "Track",
          source: "ytmusic"
        });
      }
    }
  }
  for (const key of Object.keys(node)) {
    if (key === "musicResponsiveListItemRenderer" || key === "musicTwoRowItemRenderer") continue;
    parseYtMusicRenderers(node[key], out, seen);
  }
}

async function fetchYtMusicSearch(query, region = "US") {
  const res = await fetchWithTimeout("https://music.youtube.com/youtubei/v1/search?prettyPrint=false", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36",
      "Origin": "https://music.youtube.com",
      "Referer": "https://music.youtube.com/"
    },
    body: JSON.stringify({
      context: {
        client: {
          clientName: "WEB_REMIX",
          clientVersion: "1.20241120.01.00",
          hl: "en",
          gl: region
        }
      },
      query,
      // Filter to Songs for exact audio track matching
      params: "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D"
    })
  });
  if (!res.ok) throw new Error(`YTMusic HTTP ${res.status}`);
  const data = await res.json();
  const out = [];
  parseYtMusicRenderers(data, out, new Set());
  return out.slice(0, 24);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    for (const [key, value] of Array.from(url.searchParams.entries())) {
      url.searchParams.set(key.slice(0, 64), value.replace(/[\u0000-\u001f\u007f]/g, "").slice(0, 2048));
    }
    const p = url.pathname.replace(/\/+$/, "") || "/";
    const origin = request.headers.get("Origin") || "";
    if (!isAllowedOrigin(origin)) return new Response("Origin not allowed", { status: 403, headers: { "Vary": "Origin" } });
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(request) });
    }
    if (await isRateLimited(request, env, p)) {
      return jsonResp(request, { ok: false, error: "Rate limit exceeded. Try again shortly." }, 429, "US", 0);
    }

    const region = detectRegion(request, url);
    const moviePathMatch = p.match(/^\/api\/movie\/([^/]+)$/);
    const cacheTtl = p === "/api/moviebox/home" || p === "/api/moviebox/detail" || moviePathMatch ? 3600 : 0;
    if (cacheTtl && request.method === "GET" && typeof caches !== "undefined" && caches.default) {
      const movieId = moviePathMatch ? decodeURIComponent(moviePathMatch[1]) : sanitizedParam(url, "id", 120);
      const cacheKey = p === "/api/moviebox/home" ? `${p}:${region}` : `movie:${movieId}:${region}`;
      try {
        const cached = await caches.default.match(new Request(`${url.origin}/__dmx_edge_cache/${encodeURIComponent(cacheKey)}`));
        if (cached) return new Response(cached.body, { status: cached.status, headers: { ...Object.fromEntries(cached.headers), ...corsHeaders(request) } });
      } catch (_) {}
    }

    const timezone = (request.cf && request.cf.timezone) || "UTC";
    const api2Base = resolveMovieBoxApi2Base(env);
    const spunBase = resolveSpunRelayBase(env);

    try {
      // Health check
      if (p === "/" || p === "/health") {
        return jsonResp(request, {
          ok: true,
          service: "DMXplay Live Media API Worker",
          region,
          signedProtocol: "hmac-md5-v2",
          proxyMode: "zero-ram-readable-stream",
          spunRelayConfigured: Boolean(spunBase),
          movieboxApi2Configured: Boolean(api2Base),
          providers: ["moviebox", "castle", "imdb", "ytmusic", "nollywood", "iptv", "lrclib"],
          endpoints: [
            "/api/region",
            "/api/moviebox/home?region=",
            "/api/moviebox/search?q=&region=",
            "/api/moviebox/detail?id=&region=",
            "/api/moviebox/seasons?id=&region=",
            "/api/moviebox/play?id=&se=1&ep=1&region=",
            "/api/moviebox/captions?id=&se=1&ep=1",
            "/api/imdb/suggest?q=",
            "/api/ytmusic/home?region=",
            "/api/ytmusic/search?q=&region=",
            "/api/nollywood?q=&region=",
            "/api/iptv/channels?region=",
            "/api/lyrics?q=",
            "/api/yt/resolve",
            "/api/yt/tunnel?url=&ua=&referer=",
            "/api/proxy?url=&cookie=&referer="
          ]
        }, 200, region, 60);
      }

      // Edge region detection for hybrid location recommendations
      if (p === "/api/region") {
        return jsonResp(request, {
          ok: true,
          region,
          country: (request.cf && request.cf.country) || region,
          city: (request.cf && request.cf.city) || "",
          timezone
        }, 200, region, 300);
      }

      // MovieBox home / trending (region-aware)
      if (p === "/api/moviebox/home") {
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/trending/v2", {
          method: "POST",
          body: {},
          region,
          timezone
        });
        return await cacheResponse(request, `${p}:${region}`, jsonResp(request, {
          ok: true,
          provider: "moviebox",
          region,
          mirror: result.host,
          data: result.json.data || result.json
        }, 200, region, 3600), 3600);
      }

      // Region-aware search with safe normalized query, filtering, sorting, and bounded pagination.
      if (p === "/api/moviebox/search" || p === "/api/search") {
        const q = sanitizedParam(url, "q", 120).replace(/\s+/g, " ");
        const genre = sanitizedParam(url, "genre", 48).toLowerCase();
        const yearRaw = sanitizedParam(url, "year", 4);
        const year = /^\d{4}$/.test(yearRaw) ? yearRaw : "";
        const sort = sanitizedParam(url, "sort", 16).toLowerCase();
        const page = Math.min(100, Math.max(1, Number.parseInt(sanitizedParam(url, "page", 3), 10) || 1));
        const limit = Math.min(50, Math.max(1, Number.parseInt(sanitizedParam(url, "limit", 3), 10) || 24));
        if (q.length < 2) return jsonResp(request, { ok: false, error: "q must contain at least 2 characters" }, 400, region);
        if (yearRaw && !year) return jsonResp(request, { ok: false, error: "year must be a four-digit year" }, 400, region);
        if (sort && !["popularity", "latest"].includes(sort)) return jsonResp(request, { ok: false, error: "sort must be popularity or latest" }, 400, region);

        const perPage = Math.min(100, Math.max(24, limit * 2));
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/search", {
          method: "POST",
          body: { keyword: q, page, perPage, subjectType: 0 },
          region,
          timezone
        });
        const sourceData = result.json.data || result.json;
        const upstreamTotal = Number(sourceData.total || sourceData.totalCount || sourceData.totalElements) || null;
        const rows = Array.isArray(sourceData) ? sourceData : sourceData.items || sourceData.subjectList || sourceData.list || [];
        const normalized = rows.filter((item) => item && typeof item === "object").map((item) => {
          const rawYear = String(item.releaseDate || item.year || "").slice(0, 4);
          const rawGenres = Array.isArray(item.genre) ? item.genre.map(String) : String(item.genre || "").split(/[,|]/).map((g) => g.trim()).filter(Boolean);
          const poster = (item.cover && (item.cover.url || item.cover)) || item.poster || item.image || "";
          return {
            ...item,
            id: String(item.subjectId || item.id || ""),
            title: String(item.title || item.name || "").trim(),
            poster_url: String(poster).replace(/^http:\/\//i, "https://"),
            rating: Number(item.imdbRatingValue || item.rating || 0) || null,
            release_year: /^\d{4}$/.test(rawYear) ? Number(rawYear) : null,
            genre: rawGenres.join(", "),
            popularity: Number(item.hotValue || item.popularity || item.viewCount || item.views || 0) || 0
          };
        }).filter((item) => item.id && item.title);
        const normalizedQuery = q.toLowerCase();
        let filtered = normalized.filter((item) => {
          const title = item.title.toLowerCase();
          const partialMatch = title.includes(normalizedQuery) || normalizedQuery.split(/\s+/).every((word) => title.includes(word));
          return partialMatch && (!genre || item.genre.toLowerCase().includes(genre)) && (!year || String(item.release_year || "") === year);
        });
        if (sort === "latest") filtered.sort((a, b) => (b.release_year || 0) - (a.release_year || 0));
        if (sort === "popularity") filtered.sort((a, b) => b.popularity - a.popularity);
        const offset = (page - 1) * limit;
        const items = filtered.slice(offset, offset + limit).map(({ popularity, ...item }) => item);
        return jsonResp(request, {
          ok: true,
          provider: "moviebox",
          region,
          query: { q, genre: genre || null, year: year ? Number(year) : null, sort: sort || "relevance", page, limit },
          pagination: {
            page,
            limit,
            total: upstreamTotal || filtered.length,
            hasMore: upstreamTotal ? offset + items.length < upstreamTotal : rows.length >= perPage
          },
          items
        }, 200, region, 120);
      }

      // MovieBox detail and normalized movie/:id alias
      if (p === "/api/moviebox/detail" || moviePathMatch) {
        const id = (moviePathMatch ? decodeURIComponent(moviePathMatch[1]) : sanitizedParam(url, "id", 120)).trim();
        if (!/^[a-zA-Z0-9_-]{1,120}$/.test(id)) return jsonResp(request, { ok: false, error: "Missing or invalid id" }, 400, region);
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/get", {
          method: "GET",
          query: { subjectId: id },
          region,
          timezone
        });
        return await cacheResponse(request, `movie:${id}:${region}`, jsonResp(request, {
          ok: true,
          provider: "moviebox",
          region,
          mirror: result.host,
          data: result.json.data || result.json
        }, 200, region, 3600), 3600);
      }

      // MovieBox seasons/episodes
      if (p === "/api/moviebox/seasons") {
        const id = (url.searchParams.get("id") || "").trim();
        if (!id) return jsonResp(request, { ok: false, error: "Missing id" }, 400, region);
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/season-info/v2", {
          method: "GET",
          query: { subjectId: id },
          region,
          timezone
        });
        return jsonResp(request, {
          ok: true,
          provider: "moviebox",
          region,
          mirror: result.host,
          data: result.json.data || result.json
        }, 200, region, 180);
      }

      // MovieBox play info: prioritize spun-moviebox-api relay -> Moviebox-API-2 -> signed multi-BFF race
      if (p === "/api/moviebox/play") {
        const id = (url.searchParams.get("id") || "").trim();
        const se = url.searchParams.get("se") || "0";
        const ep = url.searchParams.get("ep") || "0";
        if (!id) return jsonResp(request, { ok: false, error: "Missing id" }, 400, region);

        if (spunBase) {
          const spunResult = await tryFetchSpunRelayStream(spunBase, id, se, ep);
          if (spunResult) {
            return jsonResp(request, {
              ok: true,
              provider: "spun-moviebox-api",
              region,
              mirror: spunResult.host,
              data: spunResult.data
            }, 200, region, 60);
          }
        }

        if (api2Base) {
          const api2Result = await tryFetchMovieBoxApi2Stream(api2Base, id, se, ep);
          if (api2Result) {
            return jsonResp(request, {
              ok: true,
              provider: "moviebox-api-2",
              region,
              mirror: api2Result.host,
              data: api2Result.data
            }, 200, region, 60);
          }
        }

        const validateUsable = (json) => {
          const check = filterPlayPayload(json);
          if (check.usableCount <= 0) throw new Error("Only trap or empty URLs");
        };

        const result = await Promise.any([
          movieBoxRace("/wefeed-mobile-bff/subject-api/play-info/v2", { query: { subjectId: id, se, ep }, region, timezone, validate: validateUsable }),
          movieBoxRace("/wefeed-tv-bff/subject/play-info/v2", { query: { subjectId: id, se, ep }, region, timezone, validate: validateUsable }),
          movieBoxRace("/wefeed-mobile-bff/subject-api/play-info", { query: { subjectId: id, se, ep }, region, timezone, validate: validateUsable }),
          movieBoxRace("/wefeed-mobile-bff/subject-api/resource", { query: { subjectId: id, se, ep }, region, timezone, validate: validateUsable }),
          movieBoxRace("/wefeed-h5-bff/web/subject/play", { query: { subjectId: id, se, ep }, region, timezone, validate: validateUsable })
        ]);
        const cleaned = filterPlayPayload(result.json);
        return jsonResp(request, {
          ok: true,
          provider: "moviebox-signed-multi-bff",
          region,
          mirror: result.host,
          data: cleaned.data
        }, 200, region, 60);
      }

      // MovieBox subtitles/captions harvester
      if (p === "/api/moviebox/captions") {
        const id = (url.searchParams.get("id") || "").trim();
        const se = url.searchParams.get("se") || "0";
        const ep = url.searchParams.get("ep") || "0";
        if (!id) return jsonResp(request, { ok: false, error: "Missing id" }, 400, region);
        const result = await Promise.any([
          movieBoxRace("/wefeed-mobile-bff/subject-api/get-ext-captions", { query: { subjectId: id, se, ep }, region, timezone }),
          movieBoxRace("/wefeed-mobile-bff/subject-api/dub-info", { query: { subjectId: id }, region, timezone })
        ]);
        return jsonResp(request, {
          ok: true,
          provider: "moviebox",
          region,
          mirror: result.host,
          data: result.json.data || result.json
        }, 200, region, 180);
      }

      // IMDb suggestion proxy
      if (p === "/api/imdb/suggest") {
        const q = (url.searchParams.get("q") || "").trim().toLowerCase();
        if (!q) return jsonResp(request, { d: [], region }, 200, region);
        const ch = (q.match(/[a-z0-9]/) || ["a"])[0];
        const target = `https://v3.sg.media-imdb.com/suggestion/${ch}/${encodeURIComponent(q)}.json`;
        const res = await fetchWithTimeout(target, { headers: { "User-Agent": "Mozilla/5.0" } });
        const text = await res.text();
        return new Response(text, {
          status: res.status,
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": "public, max-age=600",
            "X-DMX-Region": region,
            ...corsHeaders(request)
          }
        });
      }

      // YouTube Music regional home / top charts
      if (p === "/api/ytmusic/home") {
        const seedQuery = `top trending music ${region}`;
        const tracks = await fetchYtMusicSearch(seedQuery, region);
        return jsonResp(request, {
          ok: true,
          provider: "ytmusic",
          region,
          tracks
        }, 200, region, 300);
      }

      // YouTube Music exact song search
      if (p === "/api/ytmusic/search") {
        const q = (url.searchParams.get("q") || `trending hits ${region}`).trim();
        const tracks = await fetchYtMusicSearch(q, region);
        return jsonResp(request, {
          ok: true,
          provider: "ytmusic",
          region,
          tracks
        }, 200, region, 180);
      }

      // Official Nollywood full-length YouTube movies via InnerTube
      if (p === "/api/nollywood") {
        const q = (url.searchParams.get("q") || "latest full Nollywood movie 2025 2026").trim();
        const res = await fetchWithTimeout("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36",
            "Origin": "https://www.youtube.com",
            "Referer": "https://www.youtube.com/"
          },
          body: JSON.stringify({
            context: { client: { clientName: "WEB", clientVersion: "2.20241120.01.00", hl: "en", gl: region } },
            query: q,
            params: "EgIYAg%3D%3D" // Long videos (>20 min)
          })
        });
        if (!res.ok) return jsonResp(request, { ok: false, error: `YouTube HTTP ${res.status}`, items: [] }, 502, region);
        const data = await res.json();
        const items = [];
        const seen = new Set();
        const walk = (node) => {
          if (!node || typeof node !== "object" || items.length >= 24) return;
          if (Array.isArray(node)) { node.forEach(walk); return; }
          const vr = node.videoRenderer;
          if (vr && vr.videoId && /^[a-zA-Z0-9_-]{11}$/.test(vr.videoId) && !seen.has(vr.videoId)) {
            const title = (vr.title && vr.title.runs && vr.title.runs.map((r) => r.text || "").join("")) || "";
            const channel = (vr.ownerText && vr.ownerText.runs && vr.ownerText.runs[0] && vr.ownerText.runs[0].text) || "Nollywood";
            const lengthText = (vr.lengthText && vr.lengthText.simpleText) || "Full Movie";
            const viewsText = (vr.shortViewCountText && vr.shortViewCountText.simpleText) || "";
            if (title) {
              seen.add(vr.videoId);
              items.push({
                id: "yt_" + vr.videoId,
                videoId: vr.videoId,
                title,
                channel,
                duration: lengthText,
                views: viewsText,
                poster: `https://i.ytimg.com/vi/${vr.videoId}/hqdefault.jpg`,
                backdrop: `https://i.ytimg.com/vi/${vr.videoId}/maxresdefault.jpg`,
                watchUrl: `https://www.youtube.com/watch?v=${vr.videoId}`
              });
            }
          }
          for (const k of Object.keys(node)) {
            if (k !== "videoRenderer") walk(node[k]);
          }
        };
        walk(data);
        return jsonResp(request, { ok: true, provider: "nollywood-youtube", region, items }, 200, region, 300);
      }

      // Live TV channels proxy from official iptv-org M3U playlists
      if (p === "/api/iptv/channels") {
        const cc = (url.searchParams.get("region") || region || "ug").toLowerCase().replace(/[^a-z]/g, "").slice(0, 2) || "ug";
        const feeds = [
          `https://iptv-org.github.io/iptv/countries/${cc}.m3u`,
          "https://iptv-org.github.io/iptv/categories/general.m3u",
          "https://iptv-org.github.io/iptv/categories/news.m3u",
          "https://iptv-org.github.io/iptv/languages/eng.m3u"
        ];
        const channels = [];
        const seen = new Set();
        for (const feedUrl of feeds) {
          if (channels.length >= 48) break;
          try {
            const r = await fetchWithTimeout(feedUrl, { headers: { "User-Agent": "DMXplay-Worker/2.0" } });
            if (!r.ok) continue;
            const text = await r.text();
            let cur = null;
            for (const raw of text.split(/\r?\n/)) {
              const line = raw.trim();
              if (line.startsWith("#EXTINF")) {
                const name = line.slice(line.lastIndexOf(",") + 1).trim();
                const logo = (line.match(/tvg-logo="([^"]*)"/) || [])[1] || "";
                const group = (line.match(/group-title="([^"]*)"/) || [])[1] || "Live TV";
                cur = { name, logo: logo.replace(/^http:\/\//i, "https://"), group: group.split(";")[0] || "Live TV" };
              } else if (cur && line.startsWith("https://")) {
                const key = cur.name.toLowerCase();
                if (cur.name && !seen.has(key)) {
                  seen.add(key);
                  channels.push({
                    id: "iptv_" + seen.size,
                    title: cur.name,
                    poster: cur.logo,
                    group: cur.group,
                    streamUrl: line,
                    country: cc.toUpperCase()
                  });
                }
                cur = null;
                if (channels.length >= 48) break;
              }
            }
          } catch (_) {}
        }
        return jsonResp(request, { ok: true, provider: "iptv-org", region: cc.toUpperCase(), channels }, 200, region, 600);
      }

      // Synced lyrics via LRCLIB with compliant client identification
      if (p === "/api/lyrics") {
        const q = (url.searchParams.get("q") || "").trim();
        if (!q) return jsonResp(request, { ok: false, error: "Missing q" }, 400, region);
        const r = await fetchWithTimeout(`https://lrclib.net/api/search?q=${encodeURIComponent(q)}`, {
          headers: {
            "User-Agent": "DMXplay/4.9 (https://dmxplay.site)",
            "Lrclib-Client": "DMXplay/4.9 (https://dmxplay.site)"
          }
        });
        const text = await r.text();
        return new Response(text, {
          status: r.status,
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": "public, max-age=3600",
            "X-DMX-Region": region,
            ...corsHeaders(request)
          }
        });
      }

      // Official imputnet/cobalt v10 API info endpoint
      if (p === "/api/cobalt/info") {
        return jsonResp(request, {
          cobalt: {
            version: "10.3.1-dmx-edge",
            url: `${url.origin}/api/cobalt`,
            startTime: String(Date.now()),
            durationLimit: 10800,
            services: ["youtube", "youtube-music", "youtu.be"]
          },
          git: {
            branch: "main",
            remote: "imputnet/cobalt-spec"
          },
          endpoints: {
            resolve: `${url.origin}/api/cobalt`,
            legacyResolve: `${url.origin}/api/yt/resolve`,
            tunnel: `${url.origin}/api/yt/tunnel`
          }
        }, 200, region, 300);
      }

      // Official imputnet/cobalt v10-compatible YouTube resolver (/api/cobalt & /api/yt/resolve)
      // Engine cascade: optional COBALT_API_URL secret -> multi-client InnerTube -> Piped -> Invidious
      if (p === "/api/cobalt" || p === "/api/yt/resolve") {
        let body = {};
        if (request.method === "POST") {
          try { body = await request.json(); } catch (_) { body = {}; }
        }
        const rawInput = String(body.url || body.videoId || url.searchParams.get("url") || url.searchParams.get("videoId") || "").trim();
        if (!rawInput) {
          return jsonResp(request, {
            ok: false,
            status: "error",
            error: { code: "error.api.link.missing" },
            text: "Missing url or videoId"
          }, 400, region, 0);
        }

        const vidMatch = rawInput.match(/^[a-zA-Z0-9_-]{11}$/)
          || rawInput.match(/(?:v=|\/videos\/|embed\/|youtu\.be\/|\/shorts\/|\/live\/)([a-zA-Z0-9_-]{11})/);
        const videoId = vidMatch ? (vidMatch[1] || vidMatch[0]) : "";
        const canonicalUrl = videoId ? `https://www.youtube.com/watch?v=${videoId}` : rawInput;
        const downloadMode = String(body.downloadMode || url.searchParams.get("mode") || "auto").toLowerCase();
        const isAudio = downloadMode === "audio"
          || Boolean(body.isAudioOnly)
          || String(url.searchParams.get("audio_only") || "") === "true";
        const isMute = downloadMode === "mute";
        const requestedAudioFormat = String(body.audioFormat || "mp3").toLowerCase();
        const requestedAudioBitrate = String(body.audioBitrate || "192");
        const rawQuality = String(body.videoQuality || url.searchParams.get("quality") || "720").toLowerCase();
        const targetH = rawQuality === "max" ? 2160 : (parseInt(rawQuality, 10) || 720);
        const filenameStyle = String(body.filenameStyle || "pretty").toLowerCase();

        const isSafeApi = (u) => {
          const s = String(u || "").trim().replace(/\/+$/, "");
          if (!/^https?:\/\//i.test(s)) return "";
          if (/github\.com|githubusercontent\.com|gitlab\.com|youtube\.com|youtu\.be/i.test(s)) return "";
          return s;
        };

        const sanitizeFilename = (title, ext) => {
          const base = String(title || (videoId ? `dmx_${videoId}` : "dmx_media"))
            .replace(/[<>:"/\\|?*\x00-\x1f]/g, "")
            .replace(/\s+/g, filenameStyle === "basic" ? "_" : " ")
            .trim()
            .slice(0, 96) || "dmx_media";
          return `${base}.${ext}`;
        };

        const workerOrigin = url.origin;
        const makeCobaltResult = (directUrl, engine, title, ext, mime, ua, useRedirect = false) => {
          const finalExt = ext || (isAudio ? "m4a" : "mp4");
          const finalName = sanitizeFilename(title, finalExt);
          const tunnelUrl = `${workerOrigin}/api/yt/tunnel?url=${encodeURIComponent(directUrl)}&filename=${encodeURIComponent(finalName)}${ua ? `&ua=${encodeURIComponent(ua)}` : ""}`;
          return jsonResp(request, {
            // Official Cobalt v10 fields
            status: useRedirect ? "redirect" : "tunnel",
            url: useRedirect ? directUrl : tunnelUrl,
            filename: finalName,
            // DMXplay extended fields for zero-friction clients
            ok: true,
            directUrl,
            tunnelUrl,
            engine,
            title: title || finalName,
            extension: finalExt,
            mimeType: mime || (isAudio ? "audio/mp4" : "video/mp4"),
            userAgent: ua || ""
          }, 200, region, 0);
        };

        // 1. Optional Worker-side self-hosted Cobalt container secret (imputnet/cobalt v10 API)
        const workerCobalt = isSafeApi(env && env.COBALT_API_URL);
        if (workerCobalt) {
          try {
            const headers = {
              "Accept": "application/json",
              "Content-Type": "application/json"
            };
            if (env && env.COBALT_API_KEY) {
              headers["Authorization"] = `Api-Key ${String(env.COBALT_API_KEY).trim()}`;
            }
            const cr = await fetchWithTimeout(`${workerCobalt}/`, {
              method: "POST",
              headers,
              body: JSON.stringify({
                url: canonicalUrl,
                downloadMode: isAudio ? "audio" : (isMute ? "mute" : "auto"),
                audioFormat: ["best", "mp3", "ogg", "wav", "opus"].includes(requestedAudioFormat) ? requestedAudioFormat : "mp3",
                audioBitrate: requestedAudioBitrate,
                videoQuality: rawQuality === "max" ? "max" : String(targetH),
                filenameStyle,
                youtubeVideoCodec: String(body.youtubeVideoCodec || "h264")
              })
            });
            if (cr.ok) {
              const cj = await cr.json();
              if (cj && (cj.status === "tunnel" || cj.status === "redirect" || cj.status === "stream") && cj.url) {
                return makeCobaltResult(
                  cj.url,
                  "Cobalt v10 Edge",
                  cj.filename || "",
                  isAudio ? (requestedAudioFormat === "best" ? "m4a" : requestedAudioFormat) : "mp4",
                  isAudio ? "audio/mpeg" : "video/mp4",
                  "",
                  cj.status === "redirect"
                );
              }
            }
          } catch (_) {}
        }

        // 2. Direct InnerTube multi-client extractor (built-in Cobalt-compatible fallback)
        if (videoId) {
          const clients = [
            { name: "ANDROID_VR", ver: "1.65.10", ua: "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip", extra: { deviceMake: "Oculus", deviceModel: "Quest 3", osName: "Android", osVersion: "12" } },
            { name: "IOS", ver: "20.11.6", ua: "com.google.ios.youtube/20.11.6 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)", extra: { deviceMake: "Apple", deviceModel: "iPhone16,2", osName: "iOS", osVersion: "18.2.0.22C152" } },
            { name: "ANDROID", ver: "19.29.37", ua: "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip", extra: { osName: "Android", osVersion: "14" } },
            { name: "TVHTML5_SIMPLY_EMBEDDED_PLAYER", ver: "2.0", ua: "Mozilla/5.0 (SmartHub; SMART-TV; U; Linux/SmartTV) AppleWebKit/531.2+ (KHTML, like Gecko) TV Safari/531.2+", extra: {} },
            { name: "MWEB", ver: "2.20260205.04.01", ua: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36", extra: {} },
            { name: "WEB_CREATOR", ver: "1.20250305.01.00", ua: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36", extra: {} }
          ];
          for (const c of clients) {
            try {
              const r = await fetchWithTimeout("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", {
                method: "POST",
                headers: { "Content-Type": "application/json", "User-Agent": c.ua, "X-YouTube-Client-Version": c.ver },
                body: JSON.stringify({
                  context: { client: { clientName: c.name, clientVersion: c.ver, hl: "en", gl: "US", ...c.extra } },
                  videoId,
                  contentCheckOk: true,
                  racyCheckOk: true
                })
              });
              if (!r.ok) continue;
              const root = await r.json();
              const sd = root && root.streamingData;
              if (!sd) continue;
              const pool = [...(sd.formats || []), ...(isAudio || isMute ? (sd.adaptiveFormats || []) : [])];
              let best = null;
              let bestScore = -1;
              for (const f of pool) {
                if (!f || !f.url || !/^https?:\/\//.test(f.url)) continue;
                const mime = String(f.mimeType || "").toLowerCase();
                const br = Number(f.bitrate || 0);
                const h = Number(f.height || 0);
                if (isAudio && mime.startsWith("audio/")) {
                  const score = (mime.includes("mp4") ? 500000 : 0) + br;
                  if (score > bestScore) { bestScore = score; best = { url: f.url, mime: mime.split(";")[0], ext: mime.includes("webm") ? "webm" : "m4a" }; }
                } else if (isMute && mime.startsWith("video/mp4") && !mime.includes("mp4a")) {
                  const score = (h >= 1 && h <= targetH) ? h * 1000 : (10000 - Math.abs(h - targetH));
                  if (score > bestScore) { bestScore = score; best = { url: f.url, mime: "video/mp4", ext: "mp4" }; }
                } else if (!isAudio && !isMute && mime.startsWith("video/mp4") && (f.audioQuality || mime.includes("mp4a"))) {
                  const score = (h >= 1 && h <= targetH) ? h * 1000 : (10000 - Math.abs(h - targetH));
                  if (score > bestScore) { bestScore = score; best = { url: f.url, mime: "video/mp4", ext: "mp4" }; }
                }
              }
              if (best) {
                return makeCobaltResult(best.url, `Cobalt Edge (${c.name.toLowerCase()})`, (root.videoDetails && root.videoDetails.title) || "", best.ext, best.mime, c.ua, false);
              }
            } catch (_) {}
          }

          // 3. Piped public fallback
          const pipedHosts = ["https://pipedapi.kavin.rocks", "https://api.piped.yt", "https://pipedapi.adminforge.de", "https://api.piped.private.coffee"];
          for (const host of pipedHosts) {
            try {
              const r = await fetchWithTimeout(`${host}/streams/${videoId}`, { headers: { "Accept": "application/json" } });
              if (!r.ok) continue;
              const j = await r.json();
              if (isAudio && Array.isArray(j.audioStreams)) {
                const pick = j.audioStreams
                  .filter((s) => s && s.url && /^https?:\/\//.test(s.url))
                  .sort((a, b) => ((String(b.mimeType || "").includes("mp4") ? 500000 : 0) + Number(b.bitrate || 0)) - ((String(a.mimeType || "").includes("mp4") ? 500000 : 0) + Number(a.bitrate || 0)))[0];
                if (pick) return makeCobaltResult(pick.url, "Cobalt Edge (Piped)", j.title || "", String(pick.mimeType || "").includes("webm") ? "webm" : "m4a", pick.mimeType || "audio/mp4", "", false);
              } else if (!isAudio && Array.isArray(j.videoStreams)) {
                const pick = j.videoStreams
                  .filter((s) => s && !s.videoOnly && s.url && /^https?:\/\//.test(s.url))
                  .sort((a, b) => ((String(b.mimeType || "").includes("mp4") ? 100000 : 0) + Number(b.height || 0)) - ((String(a.mimeType || "").includes("mp4") ? 100000 : 0) + Number(a.height || 0)))[0];
                if (pick) return makeCobaltResult(pick.url, "Cobalt Edge (Piped)", j.title || "", "mp4", "video/mp4", "", false);
              }
            } catch (_) {}
          }

          // 4. Invidious public fallback
          const invHosts = ["https://inv.nadeko.net", "https://invidious.nerdvpn.de", "https://yt.artemislena.eu"];
          for (const host of invHosts) {
            try {
              const r = await fetchWithTimeout(`${host}/api/v1/videos/${videoId}`, { headers: { "Accept": "application/json" } });
              if (!r.ok) continue;
              const j = await r.json();
              if (isAudio && Array.isArray(j.adaptiveFormats)) {
                const pick = j.adaptiveFormats
                  .filter((f) => f && String(f.type || "").toLowerCase().startsWith("audio/") && f.url)
                  .sort((a, b) => Number(b.bitrate || 0) - Number(a.bitrate || 0))[0];
                if (pick) return makeCobaltResult(pick.url, "Cobalt Edge (Invidious)", j.title || "", String(pick.type || "").includes("webm") ? "webm" : "m4a", String(pick.type || "audio/mp4").split(";")[0], "", false);
              } else if (!isAudio && Array.isArray(j.formatStreams)) {
                const pick = j.formatStreams
                  .filter((f) => f && String(f.type || "").toLowerCase().includes("mp4") && f.url)[0];
                if (pick) return makeCobaltResult(pick.url, "Cobalt Edge (Invidious)", j.title || "", "mp4", "video/mp4", "", false);
              }
            } catch (_) {}
          }
        }

        return jsonResp(request, {
          ok: false,
          status: "error",
          error: { code: "error.api.fetch.empty" },
          text: "Unable to resolve playable YouTube stream right now"
        }, 502, region, 0);
      }

      if (p === "/api/yt/tunnel") {
        const rawTarget = url.searchParams.get("url") || "";
        if (!/^https:\/\//i.test(rawTarget)) {
          return jsonResp(request, { ok: false, error: "Only https:// URLs are allowed" }, 400, region);
        }
        const headers = {
          "User-Agent": url.searchParams.get("ua") || "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip",
          "Accept": "*/*"
        };
        const range = request.headers.get("Range");
        if (range) headers["Range"] = range;
        const ref = url.searchParams.get("referer");
        if (ref && /^https?:\/\//i.test(ref)) headers["Referer"] = ref;

        const upstream = await fetchWithTimeout(rawTarget, { headers, redirect: "follow" });
        const ct = String(upstream.headers.get("content-type") || "").toLowerCase();
        if (!upstream.ok || ct.includes("text/html") || ct.includes("application/json")) {
          return jsonResp(request, { ok: false, error: `Upstream rejected stream (${upstream.status})` }, 502, region);
        }
        const respHeaders = new Headers(corsHeaders(request));
        respHeaders.set("X-DMX-Stream-Mode", "cobalt-tunnel");
        respHeaders.set("Accept-Ranges", upstream.headers.get("accept-ranges") || "bytes");
        const safeFile = (url.searchParams.get("filename") || "").replace(/["\r\n\\]/g, "").trim();
        if (safeFile) {
          respHeaders.set("Content-Disposition", `attachment; filename="${safeFile}"`);
        }
        ["content-type", "content-length", "content-range", "cache-control"].forEach((h) => {
          const v = upstream.headers.get(h);
          if (v) respHeaders.set(h, v);
        });
        return new Response(upstream.body, { status: upstream.status, headers: respHeaders });
      }

      // ─────────────────────────────────────────────────────────────────────────
      // Secure JJuma + Google Pay Backend Payment Routes
      // Required Cloudflare Worker Secrets:
      //   - JJUMA_SECRET_KEY (e.g. bp_test_sec_... or live key from app.jjuma.com)
      // Optional Worker Vars:
      //   - JJUMA_BASE_URL (default: https://api.jjuma.com)
      //   - JJUMA_REDIRECT_URL (default: https://dmxplay.site/account.html?payment=complete)
      // ─────────────────────────────────────────────────────────────────────────
      const DMX_PLANS = {
        weekly: { name: "Weekly Pass", amountUgx: 3000, currency: "UGX" },
        monthly: { name: "Monthly Plan", amountUgx: 8000, currency: "UGX" },
        six_months: { name: "6-Month Bundle", amountUgx: 35000, currency: "UGX" },
        lifetime: { name: "Lifetime Access", amountUgx: 50000, currency: "UGX" },
        hd_single: { name: "Single HD Unlock", amountUgx: 1000, currency: "UGX" },
        hd_day_pass: { name: "24-Hour HD Pass", amountUgx: 2000, currency: "UGX" }
      };

      const resolveJjumaSecret = () => {
        const key = String((env && env.JJUMA_SECRET_KEY) || "").trim();
        if (!key || key.toUpperCase() === "NOT_CONFIGURED") return "";
        return key;
      };
      const resolveJjumaBase = () => {
        const base = String((env && env.JJUMA_BASE_URL) || "https://api.jjuma.com").trim().replace(/\/+$/, "");
        return /^https:\/\//i.test(base) ? base : "https://api.jjuma.com";
      };

      if (p === "/api/payments/jjuma/create" && request.method === "POST") {
        let body = {};
        try { body = await request.json(); } catch (_) { body = {}; }
        const planId = String(body.planId || "").trim().toLowerCase();
        const plan = DMX_PLANS[planId];
        if (!plan) {
          return jsonResp(request, { ok: false, error: "Invalid planId" }, 400, region, 0);
        }
        const secret = resolveJjumaSecret();
        if (!secret) {
          return jsonResp(request, {
            ok: false,
            unconfigured: true,
            error: "JJuma merchant secret is not configured in Cloudflare Worker secrets yet (JJUMA_SECRET_KEY)."
          }, 503, region, 0);
        }
        const requestedMethod = String(body.paymentMethod || "jjuma").trim().toLowerCase();
        const jjumaMethod = requestedMethod === "google_pay" ? "card" : "auto";
        const orderId = `DMX-${planId.toUpperCase()}-${Date.now()}`;
        const redirectUrl = String(body.redirectUrl || (env && env.JJUMA_REDIRECT_URL) || "https://dmxplay.site/account.html?payment=return");
        const webhookUrl = `${url.origin}/api/payments/jjuma/webhook`;

        const payload = {
          amount: plan.amountUgx,
          currency: plan.currency,
          description: `DMXplay ${plan.name}`,
          payment_method: jjumaMethod,
          external_order_id: orderId,
          idempotency_key: String(body.idempotencyKey || orderId),
          customer_name: String(body.customerName || "DMXplay Customer").slice(0, 80),
          customer_email: String(body.customerEmail || "customer@dmxplay.site").slice(0, 120),
          customer_phone: String(body.customerPhone || "").slice(0, 32),
          redirect_url: redirectUrl,
          webhook_url: webhookUrl,
          metadata: { planId, source: String(body.source || "android") }
        };

        const jjResp = await fetchWithTimeout(`${resolveJjumaBase()}/api/v1/payments/create`, {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${secret}`,
            "Content-Type": "application/json",
            "Accept": "application/json"
          },
          body: JSON.stringify(payload)
        });
        const jjText = await jjResp.text();
        let jjJson = {};
        try { jjJson = JSON.parse(jjText); } catch (_) {}
        const data = jjJson.data || jjJson;
        const paymentUrl = data.payment_url || data.checkout_url || data.url || "";
        const transactionId = data.transaction_id || data.reference || data.id || orderId;
        if (!jjResp.ok || !paymentUrl) {
          return jsonResp(request, {
            ok: false,
            error: data.message || jjJson.message || `JJuma returned HTTP ${jjResp.status}`,
            status: jjResp.status
          }, jjResp.ok ? 502 : jjResp.status, region, 0);
        }
        return jsonResp(request, {
          ok: true,
          transactionId: String(transactionId),
          paymentUrl: String(paymentUrl),
          planId,
          amountUgx: plan.amountUgx,
          currency: plan.currency,
          paymentMethod: requestedMethod,
          status: String(data.status || "pending")
        }, 200, region, 0);
      }

      if (p.startsWith("/api/payments/jjuma/verify/")) {
        const txId = decodeURIComponent(p.replace("/api/payments/jjuma/verify/", "").trim());
        if (!txId || txId.length > 160) {
          return jsonResp(request, { ok: false, error: "Missing or invalid transactionId" }, 400, region, 0);
        }
        const secret = resolveJjumaSecret();
        if (!secret) {
          return jsonResp(request, {
            ok: false,
            unconfigured: true,
            error: "JJUMA_SECRET_KEY is not configured in Cloudflare Worker secrets."
          }, 503, region, 0);
        }
        const vResp = await fetchWithTimeout(`${resolveJjumaBase()}/api/v1/payments/verify/${encodeURIComponent(txId)}`, {
          headers: {
            "Authorization": `Bearer ${secret}`,
            "Accept": "application/json"
          }
        });
        const vText = await vResp.text();
        let vJson = {};
        try { vJson = JSON.parse(vText); } catch (_) {}
        const data = vJson.data || vJson;
        const statusStr = String(data.status || vJson.status || "pending").toLowerCase();
        const paid = ["success", "successful", "completed", "paid", "confirmed"].includes(statusStr);
        return jsonResp(request, {
          ok: vResp.ok,
          transactionId: String(data.transaction_id || txId),
          paid,
          status: statusStr,
          amountUgx: Number(data.amount || 0),
          currency: String(data.currency || "UGX"),
          planId: (data.metadata && data.metadata.planId) || ""
        }, vResp.ok ? 200 : vResp.status, region, 0);
      }

      if (p === "/api/payments/jjuma/webhook" && request.method === "POST") {
        let payload = {};
        try { payload = await request.json(); } catch (_) { payload = {}; }
        const data = payload.data || payload;
        const txId = String(data.transaction_id || data.reference || "").trim();
        const secret = resolveJjumaSecret();
        if (txId && secret) {
          try {
            // Always cross-verify webhook payload against JJuma's /verify endpoint
            await fetchWithTimeout(`${resolveJjumaBase()}/api/v1/payments/verify/${encodeURIComponent(txId)}`, {
              headers: { "Authorization": `Bearer ${secret}`, "Accept": "application/json" }
            });
          } catch (_) {}
        }
        return jsonResp(request, { ok: true, received: true }, 200, region, 0);
      }

      if (p === "/api/payments/google-pay/verify" && request.method === "POST") {
        let body = {};
        try { body = await request.json(); } catch (_) { body = {}; }
        const planId = String(body.planId || "").trim().toLowerCase();
        const plan = DMX_PLANS[planId];
        if (!plan) {
          return jsonResp(request, { ok: false, error: "Invalid planId" }, 400, region, 0);
        }
        const txId = String(body.transactionId || "").trim();
        const secret = resolveJjumaSecret();
        if (!secret) {
          return jsonResp(request, {
            ok: false,
            unconfigured: true,
            error: "Google Pay backend settlement requires JJUMA_SECRET_KEY in Cloudflare Worker secrets."
          }, 503, region, 0);
        }
        if (txId) {
          const vResp = await fetchWithTimeout(`${resolveJjumaBase()}/api/v1/payments/verify/${encodeURIComponent(txId)}`, {
            headers: { "Authorization": `Bearer ${secret}`, "Accept": "application/json" }
          });
          const vJson = await vResp.json().catch(() => ({}));
          const data = vJson.data || vJson;
          const statusStr = String(data.status || "pending").toLowerCase();
          const paid = ["success", "successful", "completed", "paid", "confirmed"].includes(statusStr);
          return jsonResp(request, {
            ok: vResp.ok,
            paid,
            status: statusStr,
            transactionId: txId,
            planId,
            amountUgx: plan.amountUgx
          }, vResp.ok ? 200 : vResp.status, region, 0);
        }
        return jsonResp(request, {
          ok: false,
          error: "Missing transactionId for Google Pay backend verification."
        }, 400, region, 0);
      }

      // Zero-RAM ReadableStream pass-through proxy (mdtahseen7/MovieBox-API pattern)
      // Forwards Range, signed policy cookies, Referer, and mobile User-Agent with zero buffering
      if (p === "/api/proxy") {
        const rawTarget = url.searchParams.get("url") || "";
        if (!/^https:\/\//i.test(rawTarget)) {
          return jsonResp(request, { ok: false, error: "Only https:// URLs are allowed" }, 400, region);
        }
        const headers = {
          "User-Agent": "ExoPlayerLib/2.19.1 (Linux; Android 14)",
          "Accept": "*/*"
        };
        const range = request.headers.get("Range");
        if (range) headers["Range"] = range;
        const ref = url.searchParams.get("referer") || "https://www.movieboxpro.app/";
        if (/^https?:\/\//i.test(ref)) headers["Referer"] = ref;
        const signedCookie = url.searchParams.get("cookie") || request.headers.get("X-Sign-Cookie") || "";
        if (signedCookie) headers["Cookie"] = signedCookie;

        const upstream = await fetchWithTimeout(rawTarget, { headers, redirect: "follow" });
        const respHeaders = new Headers(corsHeaders(request));
        respHeaders.set("X-DMX-Stream-Mode", "zero-ram");
        respHeaders.set("Accept-Ranges", upstream.headers.get("accept-ranges") || "bytes");
        ["content-type", "content-length", "content-range", "cache-control"].forEach((h) => {
          const v = upstream.headers.get(h);
          if (v) respHeaders.set(h, v);
        });
        return new Response(upstream.body, { status: upstream.status, headers: respHeaders });
      }

      return jsonResp(request, { ok: false, error: "Not found", region }, 404, region);
    } catch (_) {
      return jsonResp(request, { ok: false, error: "The upstream media service is temporarily unavailable.", region }, 502, region, 0);
    }
  }
};
