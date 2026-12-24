/**
 * DMXplay Live Media API Worker (Cloudflare Workers)
 * Route: api.dmxplay.site/*
 *
 * Mirrors the DMXplay Android app's hedged MovieBox mirror pool, IMDb suggestions,
 * AniFam anime proxy, JioSaavn music search, and CORS-safe stream proxy.
 *
 * Configure `ALLOWED_ORIGINS` below if you deploy on additional domains.
 */

const ALLOWED_ORIGINS = [
  "https://www.dmxplay.site",
  "https://dmxplay.site",
  "http://localhost:8080",
  "http://127.0.0.1:8080",
  "http://localhost:5173"
];

const MOVIEBOX_HOSTS = [
  "https://apig.inmoviebox.com",
  "https://api6.aoneroom.com",
  "https://api5.aoneroom.com",
  "https://api4.aoneroom.com",
  "https://api4sg.aoneroom.com",
  "https://api3.aoneroom.com",
  "https://api.inmoviebox.com"
];

const CLIENT_VERSION_NAME = "4.0.05.1217.02";
const CLIENT_VERSION_CODE = 50020145;
const PACKAGE_NAME = "com.community.oneroom";

function corsHeaders(request) {
  const origin = request.headers.get("Origin") || "";
  const allowed = ALLOWED_ORIGINS.includes(origin) || origin.endsWith(".dmxplay.site") || !origin;
  return {
    "Access-Control-Allow-Origin": allowed && origin ? origin : "https://www.dmxplay.site",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Range, Authorization",
    "Access-Control-Expose-Headers": "Content-Length, Content-Range, Accept-Ranges",
    "Vary": "Origin"
  };
}

function jsonResp(request, data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": status === 200 ? "public, max-age=120" : "no-store",
      ...corsHeaders(request)
    }
  });
}

// Compact pure-JS MD5 for MovieBox X-Client-Token header compatibility
function md5Hex(input) {
  const bytes = new TextEncoder().encode(input);
  const words = [];
  for (let i = 0; i < bytes.length; i++) {
    words[i >> 2] = (words[i >> 2] || 0) | (bytes[i] << ((i % 4) * 8));
  }
  const bitLen = bytes.length * 8;
  words[bitLen >> 5] = (words[bitLen >> 5] || 0) | (0x80 << (bitLen % 32));
  words[(((bitLen + 64) >>> 9) << 4) + 14] = bitLen;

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

  for (let i = 0; i < words.length; i += 16) {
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
      b = add(b, rot(add(add(a, f), add(k[j], words[i + g] | 0)), s[j]));
      a = temp;
    }
    a = add(a, aa); b = add(b, bb); c = add(c, cc); d = add(d, dd);
  }
  return [a, b, c, d].map((w) => {
    let hex = "";
    for (let j = 0; j < 4; j++) hex += ((w >>> (j * 8)) & 0xff).toString(16).padStart(2, "0");
    return hex;
  }).join("");
}

function buildMovieBoxHeaders(region = "IN") {
  const now = String(Date.now());
  const clientToken = `${now},${md5Hex(now.split("").reverse().join(""))}`;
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
    timezone: "Asia/Kolkata",
    "X-Play-Mode": "2"
  });
  return {
    "Accept": "application/json",
    "Content-Type": "application/json;charset=UTF-8",
    "User-Agent": "okhttp/4.12.0",
    "X-Client-Token": clientToken,
    "X-Client-Info": clientInfo,
    "X-Client-Status": "1"
  };
}

// Hedge-race top 3 MovieBox mirrors in parallel for fast, resilient responses
async function movieBoxRace(path, options = {}) {
  const method = options.method || "GET";
  const body = options.body ? JSON.stringify(options.body) : undefined;
  const query = options.query ? "?" + new URLSearchParams(options.query).toString() : "";
  const headers = buildMovieBoxHeaders(options.region || "IN");

  const attempts = MOVIEBOX_HOSTS.slice(0, 4).map(async (host) => {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 7500);
    try {
      const res = await fetch(`${host}${path}${query}`, {
        method,
        headers,
        body,
        signal: controller.signal
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const text = await res.text();
      if (!text || text.length < 10) throw new Error("Empty payload");
      const json = JSON.parse(text);
      if (json && json.code !== undefined && Number(json.code) !== 0 && !json.data) {
        throw new Error(`API code ${json.code}`);
      }
      return { host, json };
    } finally {
      clearTimeout(timer);
    }
  });

  return Promise.any(attempts);
}

export default {
  async fetch(request) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(request) });
    }

    const url = new URL(request.url);
    const p = url.pathname.replace(/\/+$/, "") || "/";

    try {
      // Health check
      if (p === "/" || p === "/health") {
        return jsonResp(request, {
          ok: true,
          service: "DMXplay Live Media API Worker",
          endpoints: [
            "/api/moviebox/home",
            "/api/moviebox/search?q=",
            "/api/moviebox/detail?id=",
            "/api/moviebox/seasons?id=",
            "/api/moviebox/play?id=&se=1&ep=1",
            "/api/imdb/suggest?q=",
            "/api/anifam/home",
            "/api/music/search?q=",
            "/api/proxy?url="
          ]
        });
      }

      // MovieBox home / trending
      if (p === "/api/moviebox/home") {
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/trending/v2", {
          method: "POST",
          body: {}
        });
        return jsonResp(request, { ok: true, mirror: result.host, data: result.json.data || result.json });
      }

      // MovieBox search
      if (p === "/api/moviebox/search") {
        const q = (url.searchParams.get("q") || "").trim();
        const page = Number(url.searchParams.get("page") || 1);
        if (!q) return jsonResp(request, { ok: false, error: "Missing q" }, 400);
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/search", {
          method: "POST",
          body: { keyword: q, page, perPage: 24, subjectType: 0 }
        });
        return jsonResp(request, { ok: true, mirror: result.host, data: result.json.data || result.json });
      }

      // MovieBox detail
      if (p === "/api/moviebox/detail") {
        const id = (url.searchParams.get("id") || "").trim();
        if (!id) return jsonResp(request, { ok: false, error: "Missing id" }, 400);
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/get", {
          method: "GET",
          query: { subjectId: id }
        });
        return jsonResp(request, { ok: true, mirror: result.host, data: result.json.data || result.json });
      }

      // MovieBox seasons/episodes
      if (p === "/api/moviebox/seasons") {
        const id = (url.searchParams.get("id") || "").trim();
        if (!id) return jsonResp(request, { ok: false, error: "Missing id" }, 400);
        const result = await movieBoxRace("/wefeed-mobile-bff/subject-api/season-info/v2", {
          method: "GET",
          query: { subjectId: id }
        });
        return jsonResp(request, { ok: true, mirror: result.host, data: result.json.data || result.json });
      }

      // MovieBox play info (parallel v2 + legacy fallback)
      if (p === "/api/moviebox/play") {
        const id = (url.searchParams.get("id") || "").trim();
        const se = url.searchParams.get("se") || "0";
        const ep = url.searchParams.get("ep") || "0";
        if (!id) return jsonResp(request, { ok: false, error: "Missing id" }, 400);
        const result = await Promise.any([
          movieBoxRace("/wefeed-mobile-bff/subject-api/play-info/v2", { query: { subjectId: id, se, ep } }),
          movieBoxRace("/wefeed-mobile-bff/subject-api/play-info", { query: { subjectId: id, se, ep } }),
          movieBoxRace("/wefeed-h5-bff/web/subject/play", { query: { subjectId: id, se, ep } })
        ]);
        return jsonResp(request, { ok: true, mirror: result.host, data: result.json.data || result.json });
      }

      // IMDb suggestion proxy
      if (p === "/api/imdb/suggest") {
        const q = (url.searchParams.get("q") || "").trim().toLowerCase();
        if (!q) return jsonResp(request, { d: [] });
        const ch = (q.match(/[a-z0-9]/) || ["a"])[0];
        const target = `https://v3.sg.media-imdb.com/suggestion/${ch}/${encodeURIComponent(q)}.json`;
        const res = await fetch(target, { headers: { "User-Agent": "Mozilla/5.0" } });
        const text = await res.text();
        return new Response(text, {
          status: res.status,
          headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "public, max-age=600", ...corsHeaders(request) }
        });
      }

      // AniFam anime proxy
      if (p === "/api/anifam/home") {
        const res = await fetch("https://anifam.net/api/home", { headers: { "User-Agent": "Mozilla/5.0" } });
        const text = await res.text();
        return new Response(text, {
          status: res.status,
          headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "public, max-age=300", ...corsHeaders(request) }
        });
      }

      // JioSaavn music search proxy
      if (p === "/api/music/search") {
        const q = (url.searchParams.get("q") || "trending hits").trim();
        const target = `https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=20&p=1&q=${encodeURIComponent(q)}`;
        const res = await fetch(target, { headers: { "User-Agent": "Mozilla/5.0" } });
        const text = await res.text();
        return new Response(text, {
          status: res.status,
          headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "public, max-age=300", ...corsHeaders(request) }
        });
      }

      // Safe CORS stream/playlist pass-through for public HTTPS media URLs
      if (p === "/api/proxy") {
        const rawTarget = url.searchParams.get("url") || "";
        if (!/^https:\/\//i.test(rawTarget)) {
          return jsonResp(request, { ok: false, error: "Only https:// URLs are allowed" }, 400);
        }
        const headers = {};
        const range = request.headers.get("Range");
        if (range) headers["Range"] = range;
        const upstream = await fetch(rawTarget, { headers });
        const respHeaders = new Headers(corsHeaders(request));
        ["content-type", "content-length", "content-range", "accept-ranges"].forEach((h) => {
          const v = upstream.headers.get(h);
          if (v) respHeaders.set(h, v);
        });
        return new Response(upstream.body, { status: upstream.status, headers: respHeaders });
      }

      return jsonResp(request, { ok: false, error: "Not found" }, 404);
    } catch (err) {
      return jsonResp(request, { ok: false, error: String((err && err.message) || err) }, 502);
    }
  }
};
