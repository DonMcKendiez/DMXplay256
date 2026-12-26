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

const ALLOWED_ORIGINS = [
  "https://www.dmxplay.site",
  "https://dmxplay.site",
  "http://localhost:8080",
  "http://127.0.0.1:8080",
  "http://localhost:5173",
  "http://127.0.0.1:5173",
  "http://localhost:3000"
];

function isAllowedOrigin(origin) {
  if (!origin) return true;
  if (ALLOWED_ORIGINS.includes(origin)) return true;
  try {
    const host = new URL(origin).hostname.toLowerCase();
    return host.endsWith(".dmxplay.site") || host.endsWith(".github.io") || host.endsWith(".run.app") || host === "localhost" || host === "127.0.0.1";
  } catch (_) {
    return false;
  }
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
    "Access-Control-Allow-Origin": allowed && origin ? origin : "https://www.dmxplay.site",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Range, Authorization, Lrclib-Client",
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
    const res = await fetch(target, {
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
      const res = await fetch(`${host}${loginPath}?host=${encodeURIComponent(hostNetloc)}`, {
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
      const res = await fetch(target, {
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
      const res = await fetch(`${host}${path}${query}`, {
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
  const res = await fetch("https://music.youtube.com/youtubei/v1/search?prettyPrint=false", {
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
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(request) });
    }

    const url = new URL(request.url);
    const p = url.pathname.replace(/\/+$/, "") || "/";
    const region = detectRegion(request, url);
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
        return jsonResp(request, {
          ok: true,
          provider: "moviebox",
          region,
          mirror: result.host,
          data: result.json.data || result.json
        }, 200, region, 180);
      }

      // MovieBox search (region-aware)
      if (p === "/api/moviebox/search") {
        const q = (url.searchParams.get("q") || "").trim();
        const page = Number(url.searchParams.get("page") || 1);
        if (!q) return jsonResp(request, { ok: false, error: "Missing q" }, 400, region);
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/search", {
          method: "POST",
          body: { keyword: q, page, perPage: 24, subjectType: 0 },
          region,
          timezone
        });
        return jsonResp(request, {
          ok: true,
          provider: "moviebox",
          region,
          mirror: result.host,
          data: result.json.data || result.json
        }, 200, region, 120);
      }

      // MovieBox detail
      if (p === "/api/moviebox/detail") {
        const id = (url.searchParams.get("id") || "").trim();
        if (!id) return jsonResp(request, { ok: false, error: "Missing id" }, 400, region);
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/get", {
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
        const res = await fetch(target, { headers: { "User-Agent": "Mozilla/5.0" } });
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
        const res = await fetch("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", {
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
            const r = await fetch(feedUrl, { headers: { "User-Agent": "DMXplay-Worker/2.0" } });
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
        const r = await fetch(`https://lrclib.net/api/search?q=${encodeURIComponent(q)}`, {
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

        const upstream = await fetch(rawTarget, { headers, redirect: "follow" });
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
    } catch (err) {
      return jsonResp(request, { ok: false, error: String((err && err.message) || err), region }, 502, region);
    }
  }
};
