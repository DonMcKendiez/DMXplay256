/**
 * DMXplay Live Multi-Catalog API Engine
 *
 * Sole active providers:
 *   1. Movies & Series: MovieBox + Castle (via Cloudflare Worker) + IMDb JSONP metadata
 *   2. Live IPTV Channels: direct iptv-org M3U playlists
 *   3. Music: YouTube Music (exact videoId via Worker InnerTube endpoint)
 *
 * Hybrid Location: Manual override > GPS country > Worker CF-IPCountry > Browser locale
 */
(function () {
  "use strict";

  var WORKER_STORAGE_KEY = "dmxplay_api_worker_url_v1";
  var REGION_STORAGE_KEY = "dmxplay_manual_region_v1";
  var IP_REGION_CACHE_KEY = "dmxplay_ip_region_v1";
  var DEFAULT_WORKER_URL = "https://api.dmxplay.site";
  var DEFAULT_SIZES = { p360: "Auto", p460: "Auto", p720: "HD", p1080: "FHD", p2160: "4K" };

  function getWorkerBase() {
    try {
      var custom = (localStorage.getItem(WORKER_STORAGE_KEY) || "").trim().replace(/\/+$/, "");
      if (custom && /^https?:\/\//i.test(custom)) return custom;
    } catch (_) {}
    return DEFAULT_WORKER_URL;
  }

  function setWorkerBase(url) {
    try {
      var clean = String(url || "").trim().replace(/\/+$/, "");
      if (!clean) localStorage.removeItem(WORKER_STORAGE_KEY);
      else localStorage.setItem(WORKER_STORAGE_KEY, clean);
    } catch (_) {}
  }

  function getManualRegion() {
    try {
      var r = (localStorage.getItem(REGION_STORAGE_KEY) || "").trim().toUpperCase();
      return /^[A-Z]{2}$/.test(r) ? r : "";
    } catch (_) {
      return "";
    }
  }

  function setManualRegion(code) {
    try {
      var clean = String(code || "").trim().toUpperCase();
      if (/^[A-Z]{2}$/.test(clean)) localStorage.setItem(REGION_STORAGE_KEY, clean);
      else localStorage.removeItem(REGION_STORAGE_KEY);
    } catch (_) {}
  }

  function getBrowserLocaleRegion() {
    try {
      var lang = navigator.language || "en-US";
      var parts = lang.split("-");
      if (parts.length >= 2 && /^[a-zA-Z]{2}$/.test(parts[1])) {
        return parts[1].toUpperCase();
      }
    } catch (_) {}
    return "US";
  }

  function getEffectiveRegion() {
    var manual = getManualRegion();
    if (manual) return manual;
    try {
      var cached = (localStorage.getItem(IP_REGION_CACHE_KEY) || "").trim().toUpperCase();
      if (/^[A-Z]{2}$/.test(cached)) return cached;
    } catch (_) {}
    return getBrowserLocaleRegion();
  }

  async function fetchRegionHint() {
    try {
      var data = await fetchJsonWithTimeout(getWorkerBase() + "/api/region", {}, 3500);
      if (data && data.region && /^[A-Z]{2}$/i.test(data.region)) {
        var iso = String(data.region).toUpperCase();
        try { localStorage.setItem(IP_REGION_CACHE_KEY, iso); } catch (_) {}
        return iso;
      }
    } catch (_) {}
    return getEffectiveRegion();
  }

  function extractYouTubeId(url) {
    var s = String(url || "").trim();
    if (!s) return "";
    if (/^[a-zA-Z0-9_-]{11}$/.test(s)) return s;
    var m = s.match(/(?:youtube\.com\/(?:watch\?v=|embed\/|shorts\/|live\/)|youtu\.be\/)([a-zA-Z0-9_-]{11})/i);
    return m ? m[1] : "";
  }

  function buildYouTubeEmbedUrl(videoId) {
    var id = String(videoId || "").trim();
    if (!id) return "";
    var origin = (typeof window !== "undefined" && /^https?:/i.test(window.location.origin))
      ? window.location.origin
      : "https://dmxplay.site";
    return "https://www.youtube-nocookie.com/embed/" + encodeURIComponent(id) +
      "?autoplay=1&playsinline=1&rel=0&modestbranding=1&enablejsapi=1&origin=" + encodeURIComponent(origin);
  }

  function parseIsoDate(dateStr) {
    var m = String(dateStr || "").trim().match(/^(\d{4})-(\d{2})-(\d{2})/);
    if (!m) return null;
    var dt = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
    return isNaN(dt.getTime()) ? null : dt;
  }

  function isFutureRelease(releaseDate, year, releaseStatus) {
    var st = String(releaseStatus || "").toLowerCase();
    if (/not[_\s-]*yet[_\s-]*(aired|released)|upcoming|coming\s*soon|scheduled|unreleased|announced|in\s*production|post\s*production/.test(st)) {
      return true;
    }
    var today = new Date();
    today.setHours(0, 0, 0, 0);
    var parsed = parseIsoDate(releaseDate);
    if (parsed) return parsed.getTime() > today.getTime();
    var yNum = parseInt(String(year || "").slice(0, 4), 10);
    if (!isNaN(yNum) && yNum > today.getFullYear()) return true;
    return false;
  }

  function isUpcomingItem(item) {
    if (!item) return false;
    if (item.type === "music" || item.type === "iptv") return false;
    if (isFutureRelease(item.releaseDate, item.year, item.releaseStatus)) return true;
    if (!item.streamUrl && Boolean(item.trailerUrl || item.embedTrailerUrl)) return true;
    return false;
  }

  function formatReleaseLabel(releaseDate, year) {
    var clean = String(releaseDate || "").trim();
    var m = clean.match(/^(\d{4}-\d{2}-\d{2})/);
    if (m) return "Releases " + m[1];
    var y = String(year || "").trim();
    if (/^\d{4}$/.test(y)) return "Coming " + y;
    return "Coming Soon";
  }

  function extractTrailerUrl(raw) {
    if (!raw) return "";
    if (typeof raw === "string") return raw.trim();
    if (raw.trailer) {
      var t = raw.trailer;
      if (typeof t === "string") return t.trim();
      if (t.videoAddress && t.videoAddress.url) return String(t.videoAddress.url).trim();
      if (t.embed_url) return String(t.embed_url).trim();
      if (t.url) return String(t.url).trim();
      if (t.youtube_id) return "https://www.youtube.com/watch?v=" + String(t.youtube_id).trim();
      if (t.videoId) return "https://www.youtube.com/watch?v=" + String(t.videoId).trim();
      if (t.key && (!t.site || /youtube/i.test(t.site))) return "https://www.youtube.com/watch?v=" + String(t.key).trim();
    }
    if (raw.trailerUrl) return String(raw.trailerUrl).trim();
    if (raw.embedTrailerUrl) return String(raw.embedTrailerUrl).trim();
    return "";
  }

  async function fetchJsonWithTimeout(url, options, timeoutMs) {
    var controller = typeof AbortController !== "undefined" ? new AbortController() : null;
    var timer = controller ? setTimeout(function () { controller.abort(); }, timeoutMs || 7000) : null;
    try {
      var opts = Object.assign({}, options || {});
      if (controller) opts.signal = controller.signal;
      var res = await fetch(url, opts);
      if (!res.ok) throw new Error("HTTP " + res.status);
      return await res.json();
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  // Direct browser-safe IMDb Suggestion API via official JSONP endpoint
  function fetchImdbJsonp(query) {
    return new Promise(function (resolve) {
      var q = String(query || "").trim().toLowerCase();
      if (!q) { resolve([]); return; }
      var firstChar = (q.match(/[a-z0-9]/) || ["a"])[0];
      var safeQ = encodeURIComponent(q.replace(/\s+/g, "_"));
      var cbName = "imdb$" + q.replace(/[^a-z0-9]/g, "_").replace(/_+/g, "_").slice(0, 48);

      var settled = false;
      var script = document.createElement("script");
      var timer = setTimeout(function () {
        if (settled) return;
        settled = true;
        cleanup();
        resolve([]);
      }, 6000);

      function cleanup() {
        clearTimeout(timer);
        if (script.parentNode) script.parentNode.removeChild(script);
        try { delete window[cbName]; } catch (_) { window[cbName] = undefined; }
      }

      window[cbName] = function (payload) {
        if (settled) return;
        settled = true;
        cleanup();
        resolve((payload && Array.isArray(payload.d)) ? payload.d : []);
      };

      script.onerror = function () {
        if (settled) return;
        settled = true;
        cleanup();
        resolve([]);
      };
      script.src = "https://v2.sg.media-imdb.com/suggestion/" + firstChar + "/" + safeQ + ".json";
      document.head.appendChild(script);
    });
  }

  function upgradeImdbPoster(url) {
    if (!url) return "";
    return String(url).replace(/\._V1_.*?\.(jpg|jpeg|png)$/i, "._V1_UX640_.$1").replace(/^http:\/\//i, "https://");
  }

  function mapImdbItem(raw) {
    if (!raw || !raw.id || !/^tt\d+/.test(String(raw.id))) return null;
    var qid = String(raw.qid || raw.q || "").toLowerCase();
    if (qid.indexOf("game") !== -1 || qid.indexOf("podcast") !== -1 || qid.indexOf("video game") !== -1) return null;
    var isSeries = qid.indexOf("tv") !== -1 || qid.indexOf("series") !== -1 || qid.indexOf("mini") !== -1;
    var poster = raw.i && raw.i.imageUrl ? upgradeImdbPoster(raw.i.imageUrl) : "";
    if (!poster) return null;
    var stars = raw.s ? String(raw.s).split(",").map(function (s) { return s.trim(); }).filter(Boolean) : [];
    return {
      id: "imdb_" + raw.id,
      rawId: raw.id,
      provider: "imdb",
      title: String(raw.l || "Untitled"),
      type: isSeries ? "series" : "movie",
      year: raw.y ? String(raw.y) : "HD",
      duration: isSeries ? "Series" : "Movie",
      rating: raw.rank ? Math.max(3.8, Math.min(5.0, 5.0 - Math.min(raw.rank, 5000) / 5000)) : 4.3,
      badge: "IMDb",
      genres: [isSeries ? "TV Series" : "Movie"],
      desc: stars.length ? ("Starring " + stars.join(", ") + ".") : "Metadata from IMDb.",
      poster: poster,
      streamUrl: "",
      isHls: false,
      isLive: false,
      cast: stars.map(function (name) {
        return { name: name, role: "Cast", bio: "Featured in " + raw.l + ".", img: poster };
      }),
      sizes: DEFAULT_SIZES
    };
  }

  function mapMovieBoxItem(raw) {
    if (!raw) return null;
    var id = raw.subjectId || raw.id;
    var title = raw.title || raw.name;
    var cover = (raw.cover && (raw.cover.url || raw.cover)) || raw.poster || raw.image || "";
    if (!id || !title || !cover) return null;
    var st = Number(raw.subjectType || 1);
    var isSeries = st === 2 || Boolean(raw.isTvShow) || Number(raw.totalEpisode || 0) > 1;
    var genreList = [];
    if (Array.isArray(raw.genre)) genreList = raw.genre;
    else if (typeof raw.genre === "string") genreList = raw.genre.split(",").map(function (g) { return g.trim(); }).filter(Boolean);
    if (!genreList.length) genreList = [isSeries ? "Series" : "Movie"];
    var ratingRaw = Number(raw.imdbRatingValue || raw.rating || 0);
    var normRating = ratingRaw > 5 ? (ratingRaw / 2) : (ratingRaw > 0 ? ratingRaw : 4.4);
    var rawReleaseDate = raw.releaseDate ? String(raw.releaseDate).trim() : "";
    var rawStatus = String(raw.releaseStatus || raw.status || "").trim();
    var rawTrailer = extractTrailerUrl(raw);
    var yearStr = rawReleaseDate ? rawReleaseDate.slice(0, 4) : (raw.year ? String(raw.year) : "HD");
    return {
      id: "mb_" + id,
      rawId: String(id),
      provider: "moviebox",
      title: String(title),
      type: isSeries ? "series" : "movie",
      year: yearStr,
      releaseDate: rawReleaseDate,
      releaseStatus: rawStatus,
      duration: isSeries ? ((raw.totalEpisode ? raw.totalEpisode + " Eps" : "Series")) : (raw.duration ? Math.max(1, Math.round(Number(raw.duration) / 60)) + "m" : "Feature"),
      rating: Math.max(1, Math.min(5, normRating)),
      badge: isFutureRelease(rawReleaseDate, yearStr, rawStatus) ? "COMING SOON" : (isSeries ? "SERIES" : "HD"),
      genres: genreList.slice(0, 3),
      desc: String(raw.description || raw.desc || ""),
      poster: String(cover).replace(/^http:\/\//i, "https://"),
      streamUrl: raw.streamUrl || "",
      trailerUrl: rawTrailer,
      isHls: /\.m3u8/i.test(raw.streamUrl || ""),
      isLive: false,
      cast: Array.isArray(raw.staffList) ? raw.staffList.slice(0, 8).map(function (s) {
        return {
          name: s.name || "Actor",
          role: s.character || s.staffType || "Cast",
          bio: s.name + " featured in " + title + ".",
          img: (s.avatarUrl || cover).replace(/^http:\/\//i, "https://")
        };
      }) : [],
      sizes: DEFAULT_SIZES
    };
  }

  function extractMovieBoxList(payload) {
    var d = (payload && payload.data) || payload || {};
    var out = [];
    ["items", "subjectList", "subjects", "results", "list", "trending"].forEach(function (k) {
      if (Array.isArray(d[k])) out = out.concat(d[k]);
    });
    if (Array.isArray(d.operatingList)) {
      d.operatingList.forEach(function (op) {
        if (op && Array.isArray(op.subjects)) out = out.concat(op.subjects);
        if (op && op.banner && Array.isArray(op.banner.items)) out = out.concat(op.banner.items);
      });
    }
    return out;
  }

  async function fetchWorkerHealth() {
    var base = getWorkerBase();
    try {
      var data = await fetchJsonWithTimeout(base + "/health", {}, 4000);
      if (data && data.region && /^[A-Z]{2}$/i.test(data.region)) {
        try { localStorage.setItem(IP_REGION_CACHE_KEY, String(data.region).toUpperCase()); } catch (_) {}
      }
      return { ok: Boolean(data && data.ok), base: base, region: (data && data.region) || getEffectiveRegion() };
    } catch (e) {
      return { ok: false, base: base, region: getEffectiveRegion(), error: String((e && e.message) || e) };
    }
  }

  async function fetchMoviesAndSeries() {
    var items = [];
    var seen = new Set();
    var workerOnline = false;
    var region = getEffectiveRegion();

    // 1. Primary: Cloudflare Worker MovieBox proxy (region-aware)
    try {
      var mbResp = await fetchJsonWithTimeout(
        getWorkerBase() + "/api/moviebox/home?region=" + encodeURIComponent(region),
        {},
        6500
      );
      workerOnline = true;
      if (mbResp && mbResp.region && /^[A-Z]{2}$/i.test(mbResp.region)) {
        try { localStorage.setItem(IP_REGION_CACHE_KEY, String(mbResp.region).toUpperCase()); } catch (_) {}
      }
      extractMovieBoxList(mbResp).forEach(function (raw) {
        var mapped = mapMovieBoxItem(raw);
        if (mapped && !seen.has(mapped.id)) {
          seen.add(mapped.id);
          items.push(mapped);
        }
      });
    } catch (_) {}

    // 2. Supplement metadata with live IMDb suggestions
    if (items.length < 14) {
      var seeds = ["dune", "stranger", "avengers", "oppenheimer", "interstellar", "last of us"];
      var batches = await Promise.all(seeds.map(function (s) { return fetchImdbJsonp(s); }));
      batches.forEach(function (list) {
        list.slice(0, 4).forEach(function (raw) {
          var mapped = mapImdbItem(raw);
          if (mapped && !seen.has(mapped.id)) {
            seen.add(mapped.id);
            items.push(mapped);
          }
        });
      });
    }

    return { items: items, workerOnline: workerOnline, region: getEffectiveRegion() };
  }

  function parseM3uPlaylist(text, limit) {
    var lines = String(text || "").split(/\r?\n/);
    var out = [];
    var current = null;
    for (var i = 0; i < lines.length && out.length < (limit || 28); i++) {
      var line = lines[i].trim();
      if (!line) continue;
      if (line.indexOf("#EXTINF:") === 0) {
        var logoMatch = line.match(/tvg-logo="([^"]+)"/i);
        var groupMatch = line.match(/group-title="([^"]+)"/i);
        var commaIdx = line.lastIndexOf(",");
        var name = commaIdx !== -1 ? line.slice(commaIdx + 1).trim() : "Live Channel";
        current = {
          name: name.replace(/\s*\(\d+p\).*/i, "").trim(),
          logo: logoMatch ? logoMatch[1].replace(/^http:\/\//i, "https://") : "",
          group: groupMatch ? groupMatch[1].split(";")[0].trim() : "Live TV"
        };
      } else if (current && /^https:\/\//i.test(line) && /\.m3u8/i.test(line)) {
        out.push({
          id: "iptv_" + out.length + "_" + current.name.toLowerCase().replace(/[^a-z0-9]/g, "").slice(0, 20),
          rawId: line,
          provider: "iptv-org",
          title: current.name,
          type: "iptv",
          year: "LIVE",
          duration: "TV",
          rating: 4.6,
          badge: "LIVE",
          genres: ["Live TV", current.group],
          desc: "Live HLS broadcast (" + current.group + ").",
          poster: current.logo || "./assets/logo.png",
          streamUrl: line,
          isHls: true,
          isLive: true,
          cast: [],
          sizes: DEFAULT_SIZES
        });
        current = null;
      }
    }
    return out;
  }

  async function fetchIptv() {
    var region = getEffectiveRegion().toLowerCase();
    var urls = [
      "https://iptv-org.github.io/iptv/countries/" + region + ".m3u",
      "https://iptv-org.github.io/iptv/categories/news.m3u",
      "https://iptv-org.github.io/iptv/categories/general.m3u"
    ];
    var out = [];
    var seenNames = new Set();
    for (var i = 0; i < urls.length; i++) {
      try {
        var controller = new AbortController();
        var timer = setTimeout(function () { controller.abort(); }, 6500);
        var res = await fetch(urls[i], { signal: controller.signal });
        clearTimeout(timer);
        if (!res.ok) continue;
        var text = await res.text();
        parseM3uPlaylist(text, 30).forEach(function (ch) {
          var key = ch.title.toLowerCase();
          if (ch.poster && ch.poster.indexOf("https://") === 0 && !seenNames.has(key) && out.length < 28) {
            seenNames.add(key);
            ch.regionBoost = i === 0;
            out.push(ch);
          }
        });
        if (out.length >= 22) break;
      } catch (_) {}
    }
    return out;
  }

  // Sole music provider: YouTube Music exact videoId search via Worker
  async function fetchMusic(query) {
    var region = getEffectiveRegion();
    var term = String(query || "").trim();
    var endpoint = term
      ? getWorkerBase() + "/api/ytmusic/search?q=" + encodeURIComponent(term) + "&region=" + encodeURIComponent(region)
      : getWorkerBase() + "/api/ytmusic/home?region=" + encodeURIComponent(region);
    var out = [];
    var seen = new Set();

    try {
      var resp = await fetchJsonWithTimeout(endpoint, {}, 6500);
      var tracks = (resp && Array.isArray(resp.tracks)) ? resp.tracks : [];
      tracks.forEach(function (t) {
        if (!t || !t.videoId || !t.title || seen.has(t.videoId)) return;
        seen.add(t.videoId);
        var vid = String(t.videoId);
        out.push({
          id: "ytm_" + vid,
          rawId: vid,
          videoId: vid,
          provider: "ytmusic",
          title: String(t.title),
          artist: String(t.artist || "YouTube Music"),
          type: "music",
          year: "Audio",
          duration: String(t.duration || "Track"),
          rating: 4.8,
          badge: "YT MUSIC",
          genres: ["Music", region],
          desc: (t.artist || "Artist") + " • YouTube Music",
          poster: String(t.artwork || ("https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg")).replace(/^http:\/\//i, "https://"),
          streamUrl: "https://music.youtube.com/watch?v=" + vid,
          videoUrl: "https://www.youtube.com/watch?v=" + vid,
          isHls: false,
          isLive: false,
          regionBoost: true,
          cast: [],
          sizes: DEFAULT_SIZES
        });
      });
    } catch (_) {}

    return out;
  }

  async function searchAll(query) {
    var q = String(query || "").trim();
    if (!q) return [];
    var region = getEffectiveRegion();
    var out = [];
    var seen = new Set();

    function push(it) {
      if (it && !seen.has(it.id)) {
        seen.add(it.id);
        out.push(it);
      }
    }

    var results = await Promise.allSettled([
      fetchImdbJsonp(q).then(function (list) { return list.map(mapImdbItem).filter(Boolean); }),
      fetchJsonWithTimeout(
        getWorkerBase() + "/api/moviebox/search?q=" + encodeURIComponent(q) + "&region=" + encodeURIComponent(region),
        {},
        6000
      ).then(function (d) { return extractMovieBoxList(d).map(mapMovieBoxItem).filter(Boolean); }),
      fetchMusic(q)
    ]);

    results.forEach(function (r) {
      if (r.status === "fulfilled" && Array.isArray(r.value)) {
        r.value.forEach(push);
      }
    });

    return out;
  }

  async function resolveMovieBoxPlayUrl(subjectId, season, episode) {
    var base = getWorkerBase();
    var region = getEffectiveRegion();
    var q = "id=" + encodeURIComponent(subjectId) +
      "&se=" + encodeURIComponent(season || 0) +
      "&ep=" + encodeURIComponent(episode || 0) +
      "&region=" + encodeURIComponent(region);
    var resp = await fetchJsonWithTimeout(base + "/api/moviebox/play?" + q, {}, 8500);
    var data = (resp && resp.data) || resp || {};
    var streams = [];
    if (Array.isArray(data.streams)) streams = streams.concat(data.streams);
    if (Array.isArray(data.hls)) streams = streams.concat(data.hls);
    if (Array.isArray(data.list)) streams = streams.concat(data.list);
    if (data.url) streams.push({ url: data.url, resolutions: data.resolutions || "HD" });
    var valid = streams.filter(function (s) {
      var u = String((s && (s.url || s.playUrl || s.src)) || "");
      return /^https?:\/\//i.test(u) && !/trap|notice\.mp4|macdn\.aoneroom|expired|forbidden/i.test(u);
    });
    if (!valid.length) return null;
    var first = valid[0];
    return {
      url: first.url || first.playUrl || first.src,
      streams: valid.map(function (s) {
        return {
          url: s.url || s.playUrl || s.src,
          quality: String(s.resolutions || s.quality || s.resolution || "HD")
        };
      }),
      isHls: /\.m3u8(\?|$)/i.test(first.url || first.playUrl || first.src || "")
    };
  }

  async function resolvePlayableItem(item) {
    if (!item) return null;
    if (item.streamUrl && (item.type === "iptv" || item.provider === "custom")) {
      return { url: item.streamUrl, isHls: /\.m3u8/i.test(item.streamUrl), streams: [] };
    }
    var targetId = item.provider === "moviebox" ? item.rawId : "";
    if (!targetId && item.provider === "imdb") {
      try {
        var found = await fetchJsonWithTimeout(
          getWorkerBase() + "/api/moviebox/search?q=" + encodeURIComponent(item.title) +
            "&region=" + encodeURIComponent(getEffectiveRegion()),
          {},
          6000
        );
        var list = extractMovieBoxList(found);
        if (list.length && (list[0].subjectId || list[0].id)) {
          targetId = String(list[0].subjectId || list[0].id);
        }
      } catch (_) {}
    }
    if (targetId) {
      try {
        var resolved = await resolveMovieBoxPlayUrl(targetId, item.type === "series" ? 1 : 0, item.type === "series" ? 1 : 0);
        if (resolved) return resolved;
      } catch (_) {}
    }
    return null;
  }

  window.DMXCatalogAPI = {
    getWorkerBase: getWorkerBase,
    setWorkerBase: setWorkerBase,
    getManualRegion: getManualRegion,
    setManualRegion: setManualRegion,
    getEffectiveRegion: getEffectiveRegion,
    fetchRegionHint: fetchRegionHint,
    fetchWorkerHealth: fetchWorkerHealth,
    fetchMoviesAndSeries: fetchMoviesAndSeries,
    fetchIptv: fetchIptv,
    fetchMusic: fetchMusic,
    searchAll: searchAll,
    resolvePlayableItem: resolvePlayableItem,
    extractYouTubeId: extractYouTubeId,
    buildYouTubeEmbedUrl: buildYouTubeEmbedUrl,
    isFutureRelease: isFutureRelease,
    isUpcomingItem: isUpcomingItem,
    formatReleaseLabel: formatReleaseLabel
  };
})();
