/* DMXplay Unified Multi-Page Media API Client
 * 3-Tier Resilience:
 *   1. Cloudflare Media API Worker (api.dmxplay.site or user override)
 *   2. Optional User TMDB v3 API Key (stored strictly in browser localStorage)
 *   3. Direct browser-safe public APIs (IMDb JSONP, IPTV-Org M3U/JSON, LRCLIB, Official YouTube)
 */
(function () {
  "use strict";

  var DEFAULT_WORKER = "https://api.dmxplay.site";
  var KEYS = {
    worker: "dmx_worker_url",
    tmdb: "dmx_tmdb_key",
    region: "dmx_region_override",
    autoplay: "dmx_pref_autoplay",
    theater: "dmx_pref_theater",
    favorites: "dmx_favorites_v2",
    history: "dmx_history_v2",
    recentSearch: "dmx_recent_search_v2"
  };

  var CURATED_NOLLYWOOD = [
    { id: "yt_m0y8y5lN3V8", videoId: "m0y8y5lN3V8", title: "Latest Nollywood Blockbuster Drama", channel: "Nollywood Official", duration: "1:52:10", views: "1.4M views", year: "2025", genre: "Drama", rating: "4.7", poster: "https://i.ytimg.com/vi/m0y8y5lN3V8/hqdefault.jpg", type: "nollywood", source: "YouTube" },
    { id: "yt_0lC0v4P7Z6c", videoId: "0lC0v4P7Z6c", title: "Love in Lagos — Full Movie", channel: "RuthKadiri247", duration: "1:44:22", views: "2.1M views", year: "2025", genre: "Romance", rating: "4.8", poster: "https://i.ytimg.com/vi/0lC0v4P7Z6c/hqdefault.jpg", type: "nollywood", source: "YouTube" },
    { id: "yt_8J9kL2mN4pQ", videoId: "8J9kL2mN4pQ", title: "Royal Heir — African Epic", channel: "Maurice Sam TV", duration: "2:08:15", views: "980K views", year: "2025", genre: "Royal Drama", rating: "4.6", poster: "https://i.ytimg.com/vi/8J9kL2mN4pQ/hqdefault.jpg", type: "nollywood", source: "YouTube" }
  ];

  // Fallback IMDb seed queries when neither Worker nor TMDB key is reachable
  var IMDB_MOVIE_SEEDS = ["dune", "oppenheimer", "interstellar", "avengers", "batman", "spider man", "gladiator", "inception"];
  var IMDB_SERIES_SEEDS = ["stranger things", "last of us", "breaking bad", "game of thrones", "squid game", "the boys"];

  var CURATED_MUSIC_SEEDS = [
    { id: "music_kJQP7kiw5Fk", videoId: "kJQP7kiw5Fk", title: "Despacito", artist: "Luis Fonsi ft. Daddy Yankee", duration: "4:41", poster: "https://i.ytimg.com/vi/kJQP7kiw5Fk/hqdefault.jpg", genre: "Pop", source: "YouTube Music" },
    { id: "music_JGwWNGJdvx8", videoId: "JGwWNGJdvx8", title: "Shape of You", artist: "Ed Sheeran", duration: "4:24", poster: "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg", genre: "Pop", source: "YouTube Music" },
    { id: "music_fJ9rUzIMcZQ", videoId: "fJ9rUzIMcZQ", title: "Bohemian Rhapsody", artist: "Queen", duration: "5:55", poster: "https://i.ytimg.com/vi/fJ9rUzIMcZQ/hqdefault.jpg", genre: "Rock", source: "YouTube Music" },
    { id: "music_OPf0YbXqDm0", videoId: "OPf0YbXqDm0", title: "Uptown Funk", artist: "Mark Ronson ft. Bruno Mars", duration: "4:30", poster: "https://i.ytimg.com/vi/OPf0YbXqDm0/hqdefault.jpg", genre: "Funk", source: "YouTube Music" },
    { id: "music_7wtfhZwyrcc", videoId: "7wtfhZwyrcc", title: "Believer", artist: "Imagine Dragons", duration: "3:36", poster: "https://i.ytimg.com/vi/7wtfhZwyrcc/hqdefault.jpg", genre: "Alt Rock", source: "YouTube Music" },
    { id: "music_YQHsXMglC9A", videoId: "YQHsXMglC9A", title: "Hello", artist: "Adele", duration: "6:07", poster: "https://i.ytimg.com/vi/YQHsXMglC9A/hqdefault.jpg", genre: "Soul", source: "YouTube Music" },
    { id: "music_r7qovpFAGrQ", videoId: "r7qovpFAGrQ", title: "Old Town Road", artist: "Lil Nas X", duration: "2:38", poster: "https://i.ytimg.com/vi/r7qovpFAGrQ/hqdefault.jpg", genre: "Hip-Hop", source: "YouTube Music" },
    { id: "music_hT_nvWreIhg", videoId: "hT_nvWreIhg", title: "Counting Stars", artist: "OneRepublic", duration: "4:43", poster: "https://i.ytimg.com/vi/hT_nvWreIhg/hqdefault.jpg", genre: "Pop", source: "YouTube Music" }
  ];

  function readLS(key, fallback) {
    try {
      var v = localStorage.getItem(key);
      return v === null ? fallback : v;
    } catch (_) {
      return fallback;
    }
  }

  function writeLS(key, val) {
    try { localStorage.setItem(key, String(val)); } catch (_) {}
  }

  function readJsonLS(key, fallback) {
    try {
      var raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (_) {
      return fallback;
    }
  }

  function getWorkerUrl() {
    var saved = (readLS(KEYS.worker, "") || "").trim().replace(/\/+$/, "");
    if (!saved) return DEFAULT_WORKER;
    return /^https?:\/\//i.test(saved) ? saved : DEFAULT_WORKER;
  }

  function getTmdbKey() {
    return (readLS(KEYS.tmdb, "") || "").trim();
  }

  function getRegion() {
    var ov = (readLS(KEYS.region, "") || "").trim().toUpperCase();
    if (/^[A-Z]{2}$/.test(ov)) return ov;
    try {
      var lang = navigator.language || "en-US";
      var m = lang.match(/-([A-Z]{2})$/i);
      if (m) return m[1].toUpperCase();
    } catch (_) {}
    return "UG";
  }

  function setConfig(patch) {
    if (patch.workerUrl !== undefined) {
      var w = String(patch.workerUrl || "").trim().replace(/\/+$/, "");
      if (!w) { try { localStorage.removeItem(KEYS.worker); } catch (_) {} }
      else writeLS(KEYS.worker, w);
    }
    if (patch.tmdbKey !== undefined) {
      var t = String(patch.tmdbKey || "").trim();
      if (!t) { try { localStorage.removeItem(KEYS.tmdb); } catch (_) {} }
      else writeLS(KEYS.tmdb, t);
    }
    if (patch.region !== undefined) writeLS(KEYS.region, String(patch.region || "").toUpperCase());
    if (patch.autoplay !== undefined) writeLS(KEYS.autoplay, patch.autoplay ? "1" : "0");
    if (patch.theater !== undefined) writeLS(KEYS.theater, patch.theater ? "1" : "0");
  }

  function getConfig() {
    return {
      workerUrl: getWorkerUrl(),
      customWorkerUrl: readLS(KEYS.worker, ""),
      tmdbKey: getTmdbKey(),
      region: getRegion(),
      regionOverride: readLS(KEYS.region, ""),
      autoplay: readLS(KEYS.autoplay, "1") !== "0",
      theater: readLS(KEYS.theater, "0") === "1"
    };
  }

  async function fetchJsonWithTimeout(url, opts, timeoutMs) {
    var controller = typeof AbortController !== "undefined" ? new AbortController() : null;
    var timer = controller ? setTimeout(function () { controller.abort(); }, timeoutMs || 6500) : null;
    try {
      var merged = Object.assign({}, opts || {});
      if (controller) merged.signal = controller.signal;
      var res = await fetch(url, merged);
      if (!res.ok) throw new Error("HTTP " + res.status);
      return await res.json();
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  async function workerGet(pathAndQuery, timeoutMs) {
    var base = getWorkerUrl();
    return fetchJsonWithTimeout(base + pathAndQuery, { headers: { Accept: "application/json" } }, timeoutMs || 6000);
  }

  function upgradeImdbPoster(url) {
    if (!url) return "";
    return String(url)
      .replace(/^http:\/\//i, "https://")
      .replace(/\._V1_.*?\.(jpg|jpeg|png)$/i, "._V1_UX720_.$1");
  }

  function normalizeMovieBoxItem(raw) {
    if (!raw || typeof raw !== "object") return null;
    var id = String(raw.subjectId || raw.id || "").trim();
    var title = String(raw.title || raw.name || "").trim();
    if (!id || !title) return null;
    var cover = (raw.cover && raw.cover.url) || raw.cover || raw.poster || raw.image || "";
    var isSeries = raw.subjectType === 2 || raw.isTvShow === true || /series|tv/i.test(String(raw.type || ""));
    return {
      id: id,
      subjectId: id,
      title: title,
      year: String(raw.releaseDate || raw.year || "").slice(0, 4) || "2025",
      rating: raw.imdbRatingValue || raw.rating || "4.8",
      genre: Array.isArray(raw.genre) ? raw.genre.join(", ") : String(raw.genre || (isSeries ? "Series" : "Movie")),
      description: String(raw.description || raw.synopsis || "Stream in HD on DMXplay.").trim(),
      poster: String(cover).replace(/^http:\/\//i, "https://"),
      backdrop: String((raw.stills && raw.stills.url) || cover).replace(/^http:\/\//i, "https://"),
      type: isSeries ? "series" : "movie",
      source: "MovieBox"
    };
  }

  function extractMovieBoxList(payload) {
    var d = (payload && payload.data) || payload || {};
    var arr = [];
    if (Array.isArray(d)) arr = d;
    else if (Array.isArray(d.items)) arr = d.items;
    else if (Array.isArray(d.subjectList)) arr = d.subjectList;
    else if (Array.isArray(d.list)) arr = d.list;
    else if (Array.isArray(d.operatingList)) {
      d.operatingList.forEach(function (sec) {
        if (sec && Array.isArray(sec.subjects)) arr = arr.concat(sec.subjects);
        if (sec && Array.isArray(sec.items)) arr = arr.concat(sec.items);
      });
    }
    var seen = new Set();
    return arr.map(normalizeMovieBoxItem).filter(function (item) {
      if (!item || seen.has(item.id)) return false;
      seen.add(item.id);
      return true;
    });
  }

  // ---- Tier 2: Optional User TMDB API v3 ----
  function normalizeTmdbItem(raw, forcedType) {
    if (!raw || !raw.id) return null;
    var isSeries = forcedType === "series" || raw.media_type === "tv" || (!raw.title && Boolean(raw.name));
    var title = String(raw.title || raw.name || "").trim();
    if (!title) return null;
    var posterPath = raw.poster_path ? "https://image.tmdb.org/t/p/w780" + raw.poster_path : "";
    var backdropPath = raw.backdrop_path ? "https://image.tmdb.org/t/p/w1280" + raw.backdrop_path : posterPath;
    var date = raw.release_date || raw.first_air_date || "";
    return {
      id: (isSeries ? "tmdb_tv_" : "tmdb_mv_") + raw.id,
      tmdbId: String(raw.id),
      title: title,
      year: String(date).slice(0, 4) || "2025",
      rating: raw.vote_average ? Number(raw.vote_average).toFixed(1) : "7.5",
      genre: isSeries ? "TV Series" : "Feature Film",
      description: String(raw.overview || "Stream & explore details on DMXplay.").trim(),
      poster: posterPath,
      backdrop: backdropPath,
      type: isSeries ? "series" : "movie",
      source: "TMDB"
    };
  }

  async function tmdbGet(endpoint, params) {
    var key = getTmdbKey();
    if (!key) throw new Error("TMDB key not configured");
    var q = new URLSearchParams(Object.assign({ api_key: key, language: "en-US" }, params || {}));
    return fetchJsonWithTimeout("https://api.themoviedb.org/3/" + endpoint + "?" + q.toString(), {}, 6500);
  }

  async function fetchTmdbTrending(kind) {
    var endpoint = kind === "series" ? "trending/tv/week" : kind === "movie" ? "trending/movie/week" : "trending/all/week";
    var data = await tmdbGet(endpoint, { page: 1 });
    return (data.results || []).map(function (r) {
      return normalizeTmdbItem(r, kind === "series" ? "series" : kind === "movie" ? "movie" : undefined);
    }).filter(Boolean);
  }

  async function fetchTmdbDiscover(kind, genreId) {
    var ep = kind === "series" ? "discover/tv" : "discover/movie";
    var params = { sort_by: "popularity.desc", page: 1, include_adult: "false" };
    if (genreId) params.with_genres = String(genreId);
    var data = await tmdbGet(ep, params);
    return (data.results || []).map(function (r) { return normalizeTmdbItem(r, kind); }).filter(Boolean);
  }

  async function fetchTmdbTrailerKey(tmdbId, isSeries) {
    if (!getTmdbKey() || !tmdbId) return "";
    try {
      var ep = (isSeries ? "tv/" : "movie/") + encodeURIComponent(tmdbId) + "/videos";
      var data = await tmdbGet(ep);
      var vids = (data && data.results) || [];
      var pick = vids.find(function (v) { return v.site === "YouTube" && v.type === "Trailer"; }) ||
                 vids.find(function (v) { return v.site === "YouTube"; });
      return pick ? pick.key : "";
    } catch (_) {
      return "";
    }
  }

  // ---- Tier 3: Direct IMDb JSONP (always works from GitHub Pages) ----
  function imdbJsonp(query) {
    return new Promise(function (resolve) {
      var clean = String(query || "").trim().toLowerCase();
      if (!clean) return resolve([]);
      var chMatch = clean.match(/[a-z0-9]/);
      if (!chMatch) return resolve([]);
      var safeQ = clean.replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "");
      if (!safeQ) return resolve([]);
      var cbName = "imdb$" + safeQ;
      var prev = window[cbName];
      var script = document.createElement("script");
      var done = false;
      var timer = setTimeout(function () { finish([]); }, 4800);

      function finish(list) {
        if (done) return;
        done = true;
        clearTimeout(timer);
        try { delete script.onerror; script.remove(); } catch (_) {}
        if (prev !== undefined) window[cbName] = prev;
        else { try { delete window[cbName]; } catch (_) {} }
        resolve(list);
      }

      window[cbName] = function (data) {
        var out = ((data && data.d) || []).filter(function (row) {
          return row && row.id && row.l && row.i && row.i.imageUrl;
        }).map(function (row) {
          var isSeries = /tv|series|mini/i.test(String(row.qid || row.q || ""));
          return {
            id: "imdb_" + row.id,
            imdbId: row.id,
            title: row.l,
            year: String(row.y || "2025"),
            rating: row.rank ? (Math.max(6.8, Math.min(9.2, 9.2 - Math.log10(row.rank + 1) * 0.45))).toFixed(1) : "7.8",
            genre: String(row.q || (isSeries ? "TV Series" : "Movie")),
            description: row.s ? "Starring " + row.s + "." : "Explore details and trailers on DMXplay.",
            poster: upgradeImdbPoster(row.i.imageUrl),
            backdrop: upgradeImdbPoster(row.i.imageUrl),
            type: isSeries ? "series" : "movie",
            source: "IMDb"
          };
        });
        finish(out);
      };
      script.async = true;
      script.onerror = function () { finish([]); };
      script.src = "https://v2.sg.media-imdb.com/suggestion/" + chMatch[0] + "/" + encodeURIComponent(safeQ) + ".json";
      document.head.appendChild(script);
    });
  }

  async function fetchImdbCatalog(seeds, wantType) {
    var results = await Promise.all(seeds.map(imdbJsonp));
    var out = [];
    var seen = new Set();
    results.forEach(function (arr) {
      arr.forEach(function (item) {
        if (seen.has(item.id)) return;
        if (wantType && item.type !== wantType) return;
        seen.add(item.id);
        out.push(item);
      });
    });
    return out;
  }

  // ---- Unified Movies & Series ----
  var CURATED_ACTORS = [
    { name: "Denzel Washington", subtitle: "Hollywood", accent: "#38bdf8", avatar: "" },
    { name: "Zendaya", subtitle: "Drama • Sci-Fi", accent: "#818cf8", avatar: "" },
    { name: "Funke Akindele", subtitle: "Nollywood", accent: "#34d399", avatar: "" },
    { name: "Idris Elba", subtitle: "Action • UK", accent: "#60a5fa", avatar: "" },
    { name: "Lupita Nyong'o", subtitle: "Global • Sci-Fi", accent: "#a78bfa", avatar: "" },
    { name: "Ramsey Nouah", subtitle: "Nollywood", accent: "#2dd4bf", avatar: "" },
    { name: "Michael B. Jordan", subtitle: "Action • Drama", accent: "#f59e0b", avatar: "" },
    { name: "Viola Davis", subtitle: "Award Winner", accent: "#f472b6", avatar: "" },
    { name: "Genevieve Nnaji", subtitle: "Nollywood", accent: "#38bdf8", avatar: "" },
    { name: "Pedro Pascal", subtitle: "Series • Action", accent: "#fb923c", avatar: "" },
    { name: "Tom Cruise", subtitle: "Blockbuster", accent: "#60a5fa", avatar: "" },
    { name: "Keanu Reeves", subtitle: "Action • Sci-Fi", accent: "#22d3ee", avatar: "" }
  ];

  var CURATED_ARTISTS = [
    { name: "Burna Boy", subtitle: "Afro-Fusion", accent: "#34d399", avatar: "" },
    { name: "Wizkid", subtitle: "Afrobeats", accent: "#38bdf8", avatar: "" },
    { name: "Tems", subtitle: "Alt-R&B", accent: "#a78bfa", avatar: "" },
    { name: "Rema", subtitle: "Afrorave", accent: "#f472b6", avatar: "" },
    { name: "Ayra Starr", subtitle: "Afropop", accent: "#60a5fa", avatar: "" },
    { name: "Davido", subtitle: "Afrobeats", accent: "#f59e0b", avatar: "" },
    { name: "Asake", subtitle: "Amapiano", accent: "#2dd4bf", avatar: "" },
    { name: "The Weeknd", subtitle: "Synth-Pop", accent: "#818cf8", avatar: "" },
    { name: "SZA", subtitle: "R&B • Soul", accent: "#fb7185", avatar: "" },
    { name: "Kendrick Lamar", subtitle: "Hip-Hop", accent: "#22d3ee", avatar: "" },
    { name: "Drake", subtitle: "Hip-Hop • R&B", accent: "#60a5fa", avatar: "" },
    { name: "Central Cee", subtitle: "UK Drill", accent: "#38bdf8", avatar: "" }
  ];

  async function getTrendingActors() {
    if (getTmdbKey()) {
      try {
        var data = await tmdbGet("person/popular", { page: 1 });
        var list = (data.results || []).slice(0, 14).map(function (p) {
          return {
            name: p.name,
            subtitle: p.known_for_department || "Actor",
            accent: "#38bdf8",
            avatar: p.profile_path ? "https://image.tmdb.org/t/p/w300" + p.profile_path : ""
          };
        }).filter(function (x) { return Boolean(x.name); });
        if (list.length >= 6) return { items: list, source: "TMDB People" };
      } catch (_) {}
    }
    return { items: CURATED_ACTORS, source: "Global & Nollywood Stars" };
  }

  async function getTrendingArtists() {
    return { items: CURATED_ARTISTS, source: "Trending Artists" };
  }

  async function getCatalog(kind, genreId, opts) {
    var options = opts || {};
    var region = getRegion();
    var hasExtraFilter = Boolean(genreId || options.decade || options.region || options.mood);

    // 1. Try Cloudflare Worker (MovieBox live home) for default trending
    if (!hasExtraFilter) {
      try {
        var res = await workerGet("/api/moviebox/home?region=" + encodeURIComponent(region), 5000);
        var items = extractMovieBoxList(res);
        if (kind === "movie") items = items.filter(function (i) { return i.type === "movie"; });
        if (kind === "series") items = items.filter(function (i) { return i.type === "series"; });
        if (items.length >= 6) return { items: items, source: "MovieBox Worker" };
      } catch (_) {}
    }
    // 2. Try optional user TMDB key
    if (getTmdbKey()) {
      try {
        if (!hasExtraFilter) {
          var tmdbItems = await fetchTmdbTrending(kind);
          if (tmdbItems.length > 0) return { items: tmdbItems, source: "TMDB API" };
        } else {
          var ep = kind === "series" ? "discover/tv" : "discover/movie";
          var params = { sort_by: "popularity.desc", page: 1, include_adult: "false" };
          if (genreId) params.with_genres = String(genreId);
          if (options.region) params.with_origin_country = String(options.region).toUpperCase();
          if (options.decade) {
            var startY = parseInt(options.decade, 10);
            if (!isNaN(startY)) {
              var dateKey = kind === "series" ? "first_air_date" : "primary_release_date";
              params[dateKey + ".gte"] = startY + "-01-01";
              params[dateKey + ".lte"] = (startY + 9) + "-12-31";
            }
          }
          var d = await tmdbGet(ep, params);
          var disc = (d.results || []).map(function (r) { return normalizeTmdbItem(r, kind); }).filter(Boolean);
          if (disc.length > 0) return { items: disc, source: "TMDB Discover" };
        }
      } catch (_) {}
    }
    // 3. Direct IMDb fallback (always works)
    if (options.mood || options.region || options.decade) {
      var qParts = [];
      if (options.mood) qParts.push(options.mood);
      if (options.region === "NG") qParts.push("nollywood");
      else if (options.region === "KR") qParts.push("korean");
      else if (options.region === "IN") qParts.push("bollywood");
      else if (options.region === "JP") qParts.push("anime");
      else if (options.region === "GB") qParts.push("british");
      if (options.decade) qParts.push(String(options.decade).slice(0, 3) + "0");
      var custom = await imdbJsonp(qParts.join(" ").trim() || "popular");
      if (custom.length > 0) return { items: custom, source: "IMDb Public Catalog" };
    }
    var seeds = kind === "series" ? IMDB_SERIES_SEEDS : kind === "movie" ? IMDB_MOVIE_SEEDS : IMDB_MOVIE_SEEDS.slice(0, 4).concat(IMDB_SERIES_SEEDS.slice(0, 4));
    var imdbItems = await fetchImdbCatalog(seeds, kind === "all" ? null : kind);
    return { items: imdbItems, source: "IMDb Public Catalog" };
  }

  async function searchMoviesAndSeries(query) {
    var q = String(query || "").trim();
    if (!q) return [];
    var region = getRegion();
    var merged = [];
    var seen = new Set();
    function pushAll(arr) {
      (arr || []).forEach(function (item) {
        if (!item || seen.has(item.id)) return;
        seen.add(item.id);
        merged.push(item);
      });
    }
    try {
      var mb = await workerGet("/api/moviebox/search?q=" + encodeURIComponent(q) + "&region=" + encodeURIComponent(region), 5000);
      pushAll(extractMovieBoxList(mb));
    } catch (_) {}
    if (getTmdbKey()) {
      try {
        var tmdb = await tmdbGet("search/multi", { query: q, include_adult: "false", page: 1 });
        pushAll((tmdb.results || []).filter(function (r) { return r.media_type === "movie" || r.media_type === "tv"; }).map(function (r) { return normalizeTmdbItem(r); }));
      } catch (_) {}
    }
    if (merged.length < 10) {
      pushAll(await imdbJsonp(q));
    }
    return merged;
  }

  async function resolveStream(item) {
    if (!item) return { kind: "none" };
    if (item.streamUrl && /\.m3u8|mp4/i.test(item.streamUrl)) {
      return { kind: /\.m3u8/i.test(item.streamUrl) ? "hls" : "mp4", url: item.streamUrl };
    }
    if (item.videoId && /^[a-zA-Z0-9_-]{11}$/.test(item.videoId)) {
      return { kind: "youtube", videoId: item.videoId };
    }
    if (item.tmdbId && getTmdbKey()) {
      var tk = await fetchTmdbTrailerKey(item.tmdbId, item.type === "series");
      if (tk) return { kind: "youtube", videoId: tk, isTrailer: true };
    }
    if (item.subjectId && !/^(imdb_|tmdb_)/.test(item.subjectId)) {
      try {
        var play = await workerGet("/api/moviebox/play?id=" + encodeURIComponent(item.subjectId) + "&se=" + (item.se || 1) + "&ep=" + (item.ep || 1) + "&region=" + encodeURIComponent(getRegion()), 6000);
        var d = (play && play.data) || play || {};
        var streams = [].concat(d.streams || [], d.hls || [], d.list || []);
        var pick = streams.find(function (s) { return s && (s.url || s.playUrl || s.src); });
        var rawUrl = (pick && (pick.url || pick.playUrl || pick.src)) || d.url || "";
        if (rawUrl && /^https?:\/\//i.test(rawUrl)) {
          var proxied = getWorkerUrl() + "/api/proxy?url=" + encodeURIComponent(rawUrl);
          return { kind: /\.m3u8/i.test(rawUrl) ? "hls" : "mp4", url: proxied, rawUrl: rawUrl };
        }
      } catch (_) {}
    }
    return { kind: "none" };
  }

  // ---- Nollywood Hub ----
  async function getNollywood(query) {
    var q = String(query || "latest full Nollywood movie 2025 2026").trim();
    try {
      var res = await workerGet("/api/nollywood?q=" + encodeURIComponent(q) + "&region=" + encodeURIComponent(getRegion()), 6500);
      if (res && Array.isArray(res.items) && res.items.length > 0) {
        return {
          items: res.items.map(function (it) {
            return Object.assign({}, it, { type: "nollywood", year: "2025", genre: "Nollywood", rating: "4.8", source: "Nollywood YouTube" });
          }),
          source: "YouTube InnerTube Worker"
        };
      }
    } catch (_) {}
    return { items: CURATED_NOLLYWOOD, source: "Curated Nollywood" };
  }

  // ---- Music & Synced Lyrics ----
  async function getMusic(query) {
    var q = String(query || "").trim();
    var path = q ? "/api/ytmusic/search?q=" + encodeURIComponent(q) + "&region=" + encodeURIComponent(getRegion())
                 : "/api/ytmusic/home?region=" + encodeURIComponent(getRegion());
    try {
      var res = await workerGet(path, 6500);
      if (res && Array.isArray(res.tracks) && res.tracks.length > 0) {
        return {
          items: res.tracks.map(function (t) {
            return {
              id: "music_" + t.videoId,
              videoId: t.videoId,
              title: t.title,
              artist: t.artist || "YouTube Music",
              duration: t.duration || "Track",
              poster: String(t.artwork || ("https://i.ytimg.com/vi/" + t.videoId + "/hqdefault.jpg")).replace(/^http:\/\//i, "https://"),
              genre: "Music",
              type: "music",
              source: "YouTube Music"
            };
          }),
          source: "YouTube Music Worker"
        };
      }
    } catch (_) {}
    var filtered = q ? CURATED_MUSIC_SEEDS.filter(function (m) {
      return (m.title + " " + m.artist + " " + m.genre).toLowerCase().includes(q.toLowerCase());
    }) : CURATED_MUSIC_SEEDS;
    return { items: filtered.length ? filtered : CURATED_MUSIC_SEEDS, source: "Featured Tracks" };
  }

  async function fetchLyrics(title, artist) {
    var q = [title, artist].filter(Boolean).join(" ").trim();
    if (!q) return null;
    try {
      var data = await fetchJsonWithTimeout("https://lrclib.net/api/search?q=" + encodeURIComponent(q), {
        headers: { "Lrclib-Client": "DMXplay Web/5.0 (https://dmxplay.site)" }
      }, 6000);
      if (Array.isArray(data) && data.length > 0) {
        var best = data.find(function (r) { return r.syncedLyrics; }) || data.find(function (r) { return r.plainLyrics; });
        if (best) return { syncedLyrics: best.syncedLyrics || "", plainLyrics: best.plainLyrics || "", source: "LRCLIB" };
      }
    } catch (_) {}
    try {
      var wData = await workerGet("/api/lyrics?q=" + encodeURIComponent(q), 5500);
      if (Array.isArray(wData) && wData.length > 0) {
        var wb = wData.find(function (r) { return r.syncedLyrics; }) || wData.find(function (r) { return r.plainLyrics; });
        if (wb) return { syncedLyrics: wb.syncedLyrics || "", plainLyrics: wb.plainLyrics || "", source: "LRCLIB Worker" };
      }
    } catch (_) {}
    return null;
  }

  // ---- Live TV (IPTV-Org Verified Feeds) ----
  function parseM3u(text, cc) {
    var out = [];
    var seen = new Set();
    var cur = null;
    String(text || "").split(/\r?\n/).forEach(function (raw) {
      var line = raw.trim();
      if (line.startsWith("#EXTINF")) {
        var name = line.slice(line.lastIndexOf(",") + 1).trim();
        var logoM = line.match(/tvg-logo="([^"]*)"/);
        var groupM = line.match(/group-title="([^"]*)"/);
        cur = {
          title: name,
          poster: logoM ? logoM[1].replace(/^http:\/\//i, "https://") : "",
          group: groupM ? groupM[1].split(";")[0].trim() : "General",
          country: (cc || "INT").toUpperCase()
        };
      } else if (cur && line.startsWith("https://")) {
        var key = cur.title.toLowerCase();
        if (cur.title && !seen.has(key)) {
          seen.add(key);
          out.push({
            id: "iptv_" + seen.size + "_" + (cc || "int"),
            title: cur.title,
            poster: cur.poster,
            group: cur.group || "Live TV",
            country: cur.country,
            streamUrl: line,
            type: "iptv",
            source: "IPTV-Org"
          });
        }
        cur = null;
      }
    });
    return out;
  }

  async function getLiveTv(countryOverride) {
    var cc = String(countryOverride || getRegion() || "ug").toLowerCase().replace(/[^a-z]/g, "").slice(0, 2) || "ug";
    try {
      var w = await workerGet("/api/iptv/channels?region=" + encodeURIComponent(cc), 6000);
      if (w && Array.isArray(w.channels) && w.channels.length > 0) {
        return {
          items: w.channels.map(function (c) { return Object.assign({}, c, { type: "iptv", source: "IPTV-Org Worker" }); }),
          source: "IPTV-Org Worker"
        };
      }
    } catch (_) {}

    var feeds = [
      "https://iptv-org.github.io/iptv/countries/" + cc + ".m3u",
      "https://iptv-org.github.io/iptv/categories/news.m3u",
      "https://iptv-org.github.io/iptv/categories/general.m3u",
      "https://iptv-org.github.io/iptv/languages/eng.m3u"
    ];
    var collected = [];
    var seen = new Set();
    for (var i = 0; i < feeds.length && collected.length < 48; i++) {
      try {
        var res = await fetch(feeds[i]);
        if (!res.ok) continue;
        var parsed = parseM3u(await res.text(), cc);
        parsed.forEach(function (ch) {
          var k = ch.title.toLowerCase();
          if (!seen.has(k) && collected.length < 48) {
            seen.add(k);
            collected.push(ch);
          }
        });
      } catch (_) {}
    }
    return { items: collected, source: "IPTV-Org Direct" };
  }

  // ---- Local Library (Favorites / History) ----
  function getFavorites() { return readJsonLS(KEYS.favorites, []); }
  function isFavorite(id) { return getFavorites().some(function (f) { return f.id === id; }); }
  function toggleFavorite(item) {
    var list = getFavorites();
    var idx = list.findIndex(function (f) { return f.id === item.id; });
    var added = false;
    if (idx >= 0) list.splice(idx, 1);
    else { list.unshift(item); added = true; }
    writeLS(KEYS.favorites, JSON.stringify(list.slice(0, 100)));
    if (window.DMXFirebase && window.DMXFirebase.currentUser && window.DMXFirebase.currentUser()) {
      window.DMXFirebase.setFavorite(item, added);
    }
    return added;
  }

  function getHistory() { return readJsonLS(KEYS.history, []); }
  function recordHistory(item) {
    if (!item || !item.id) return;
    var list = getHistory().filter(function (h) { return h.id !== item.id; });
    list.unshift(Object.assign({}, item, { watchedAt: Date.now() }));
    writeLS(KEYS.history, JSON.stringify(list.slice(0, 30)));
    if (window.DMXFirebase && window.DMXFirebase.currentUser && window.DMXFirebase.currentUser()) {
      window.DMXFirebase.saveHistory(item, 0, 0);
    }
  }

  // ---- Diagnostics for Settings Page ----
  async function probeAllApis() {
    var out = {
      worker: { label: "Media API Worker", url: getWorkerUrl(), ok: false, detail: "Checking..." },
      tmdb: { label: "TMDB API v3 (Optional)", ok: false, detail: getTmdbKey() ? "Checking..." : "Not configured" },
      imdb: { label: "IMDb Suggestion API", ok: false, detail: "Checking..." },
      iptv: { label: "IPTV-Org Live Feeds", ok: false, detail: "Checking..." },
      lrclib: { label: "LRCLIB Synced Lyrics", ok: false, detail: "Checking..." }
    };

    var tasks = [
      workerGet("/health", 4500).then(function (d) {
        out.worker.ok = Boolean(d && d.ok);
        out.worker.detail = d && d.region ? "Online (" + d.region + ")" : "Online";
      }).catch(function () { out.worker.ok = false; out.worker.detail = "Offline / unreachable — using fallbacks"; }),
      getTmdbKey()
        ? tmdbGet("configuration").then(function () { out.tmdb.ok = true; out.tmdb.detail = "Connected"; }).catch(function () { out.tmdb.ok = false; out.tmdb.detail = "Invalid key or blocked"; })
        : Promise.resolve(),
      imdbJsonp("dune").then(function (r) {
        out.imdb.ok = r.length > 0;
        out.imdb.detail = r.length > 0 ? "Online (" + r.length + " sample titles)" : "No response";
      }),
      fetch("https://iptv-org.github.io/iptv/categories/news.m3u", { method: "HEAD" })
        .then(function (r) { out.iptv.ok = r.ok; out.iptv.detail = r.ok ? "Online" : "HTTP " + r.status; })
        .catch(function () { out.iptv.ok = false; out.iptv.detail = "Unreachable"; }),
      fetchJsonWithTimeout("https://lrclib.net/api/search?q=bohemian+rhapsody", { headers: { "Lrclib-Client": "DMXplay Web/5.0 (https://dmxplay.site)" } }, 4500)
        .then(function (r) { out.lrclib.ok = Array.isArray(r) && r.length > 0; out.lrclib.detail = out.lrclib.ok ? "Online" : "Empty"; })
        .catch(function () { out.lrclib.ok = false; out.lrclib.detail = "Unreachable"; })
    ];

    await Promise.all(tasks);
    return out;
  }

  window.DMXPortalApi = {
    DEFAULT_WORKER: DEFAULT_WORKER,
    getConfig: getConfig,
    setConfig: setConfig,
    getRegion: getRegion,
    getCatalog: getCatalog,
    getTrendingActors: getTrendingActors,
    getTrendingArtists: getTrendingArtists,
    searchMoviesAndSeries: searchMoviesAndSeries,
    resolveStream: resolveStream,
    getNollywood: getNollywood,
    getMusic: getMusic,
    fetchLyrics: fetchLyrics,
    getLiveTv: getLiveTv,
    getFavorites: getFavorites,
    isFavorite: isFavorite,
    toggleFavorite: toggleFavorite,
    getHistory: getHistory,
    recordHistory: recordHistory,
    probeAllApis: probeAllApis
  };
})();
