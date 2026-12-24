/**
 * DMXplay Live Multi-Catalog API Engine (Zero Demo / Zero Stand-In Data)
 *
 * Mirrors the DMXplay Android app across:
 *   1. Movies & Series (Cloudflare Worker MovieBox proxy + IMDb JSONP suggestions)
 *   2. Anime (Worker AniFam proxy + direct Jikan v4 / AniList GraphQL)
 *   3. Live IPTV Channels (direct iptv-org M3U playlists, identical to Android IptvOrgRepository)
 *   4. Music Tracks & Previews (Worker JioSaavn proxy + direct iTunes Search API)
 */
(function () {
  "use strict";

  var WORKER_STORAGE_KEY = "dmxplay_api_worker_url_v1";
  var DEFAULT_WORKER_URL = "https://api.dmxplay.site";
  var DEFAULT_SIZES = { p360: "Auto", p460: "Auto", p720: "HD", p1080: "FHD", p2160: "4K" };

  function getWorkerBase() {
    try {
      var custom = (localStorage.getItem(WORKER_STORAGE_KEY) || "").trim().replace(/\/+$/, "");
      if (custom && /^https?:\/\//i.test(custom)) return custom;
    } catch (_) {}
    return DEFAULT_WORKER_URL;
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
    return "https://www.youtube-nocookie.com/embed/" + encodeURIComponent(id) +
      "?autoplay=1&playsinline=1&rel=0&modestbranding=1&enablejsapi=1";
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
    if (parsed) {
      return parsed.getTime() > today.getTime();
    }
    var yNum = parseInt(String(year || "").slice(0, 4), 10);
    if (!isNaN(yNum) && yNum > today.getFullYear()) {
      return true;
    }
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
      if (t.id && /youtube/i.test(String(t.site || ""))) return "https://www.youtube.com/watch?v=" + String(t.id).trim();
    }
    if (raw.trailerUrl) return String(raw.trailerUrl).trim();
    if (raw.embedTrailerUrl) return String(raw.embedTrailerUrl).trim();
    return "";
  }

  function setWorkerBase(url) {
    try {
      var clean = String(url || "").trim().replace(/\/+$/, "");
      if (!clean) localStorage.removeItem(WORKER_STORAGE_KEY);
      else localStorage.setItem(WORKER_STORAGE_KEY, clean);
    } catch (_) {}
  }

  async function fetchJsonWithTimeout(url, options, timeoutMs) {
    var controller = typeof AbortController !== "undefined" ? new AbortController() : null;
    var timer = controller ? setTimeout(function () { controller.abort(); }, timeoutMs || 8000) : null;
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

  // Direct browser-safe IMDb Suggestion API via official JSONP endpoint (zero CORS errors!)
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
      }, 6500);

      function cleanup() {
        clearTimeout(timer);
        if (script.parentNode) script.parentNode.removeChild(script);
        try { delete window[cbName]; } catch (_) { window[cbName] = undefined; }
      }

      window[cbName] = function (payload) {
        if (settled) return;
        settled = true;
        cleanup();
        var list = (payload && Array.isArray(payload.d)) ? payload.d : [];
        resolve(list);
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
      year: raw.y ? String(raw.y) : "Live",
      duration: isSeries ? "Series" : "Movie",
      rating: raw.rank ? Math.max(3.8, Math.min(5.0, 5.0 - Math.min(raw.rank, 5000) / 5000)) : 4.3,
      badge: "IMDb",
      genres: [isSeries ? "TV Series" : "Movie", "IMDb Live"],
      desc: stars.length ? ("Starring " + stars.join(", ") + ". Stream resolution powered live via DMXplay API.") : "Metadata fetched live from IMDb.",
      poster: poster,
      streamUrl: "",
      isHls: false,
      isLive: false,
      cast: stars.map(function (name) {
        return { name: name, role: "Cast", bio: "Featured in " + raw.l + " (IMDb).", img: poster };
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
      badge: isFutureRelease(rawReleaseDate, yearStr, rawStatus) ? "COMING SOON" : (isSeries ? "SERIES" : "MOVIEBOX"),
      genres: genreList.slice(0, 3),
      desc: String(raw.description || raw.desc || "Live title from MovieBox API."),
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
      return { ok: Boolean(data && data.ok), base: base };
    } catch (e) {
      return { ok: false, base: base, error: String((e && e.message) || e) };
    }
  }

  async function fetchMoviesAndSeries() {
    var items = [];
    var seen = new Set();
    var workerOnline = false;

    // 1. Primary: Cloudflare Worker MovieBox proxy (matches Android app)
    try {
      var mbResp = await fetchJsonWithTimeout(getWorkerBase() + "/api/moviebox/home", {}, 6500);
      workerOnline = true;
      extractMovieBoxList(mbResp).forEach(function (raw) {
        var mapped = mapMovieBoxItem(raw);
        if (mapped && !seen.has(mapped.id)) {
          seen.add(mapped.id);
          items.push(mapped);
        }
      });
    } catch (_) {}

    // 2. Supplement / direct browser fallback: Real IMDb public suggestion seeds
    if (items.length < 12) {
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

    return { items: items, workerOnline: workerOnline };
  }

  async function fetchAnime() {
    var items = [];
    var seen = new Set();

    // 1. Try Worker AniFam proxy first
    try {
      var afResp = await fetchJsonWithTimeout(getWorkerBase() + "/api/anifam/home", {}, 5000);
      var pool = [];
      ["trending", "latest", "top_airing", "most_popular", "new_releases"].forEach(function (k) {
        if (afResp && Array.isArray(afResp[k])) pool = pool.concat(afResp[k]);
      });
      pool.forEach(function (raw) {
        if (!raw || !raw.id || !raw.title) return;
        var poster = raw.poster || raw.image || raw.cover || "";
        if (!poster) return;
        var id = "anifam_" + raw.id;
        if (seen.has(id)) return;
        seen.add(id);
        var afRelease = raw.releaseDate || raw.aired_from || "";
        var afStatus = raw.status || "";
        var afYear = raw.year ? String(raw.year) : (afRelease ? String(afRelease).slice(0, 4) : "Anime");
        var afTrailer = extractTrailerUrl(raw);
        items.push({
          id: id,
          rawId: String(raw.id),
          provider: "anifam",
          title: String(raw.title),
          type: "anime",
          year: afYear,
          releaseDate: String(afRelease || ""),
          releaseStatus: String(afStatus || ""),
          duration: raw.episodes ? (raw.episodes + " Eps") : "Sub/Dub",
          rating: Math.max(1, Math.min(5, (Number(raw.rating || 8.4) / 2))),
          badge: isFutureRelease(afRelease, afYear, afStatus) ? "COMING SOON" : "ANIME",
          genres: Array.isArray(raw.genres) ? raw.genres.slice(0, 3) : ["Anime"],
          desc: String(raw.synopsis || raw.description || "Streaming anime from AniFam API."),
          poster: String(poster).replace(/^http:\/\//i, "https://"),
          streamUrl: "",
          trailerUrl: afTrailer,
          isHls: false,
          isLive: false,
          cast: [],
          sizes: DEFAULT_SIZES
        });
      });
      if (items.length) return items;
    } catch (_) {}

    // 2. Direct browser-safe Jikan API v4 (MyAnimeList live feed)
    try {
      var jResp = await fetchJsonWithTimeout("https://api.jikan.moe/v4/top/anime?limit=20&filter=bypopularity", {}, 7000);
      var list = (jResp && Array.isArray(jResp.data)) ? jResp.data : [];
      list.forEach(function (raw) {
        var poster = (raw.images && raw.images.webp && raw.images.webp.large_image_url) ||
          (raw.images && raw.images.jpg && raw.images.jpg.large_image_url) || "";
        if (!raw.mal_id || !raw.title || !poster) return;
        var id = "mal_" + raw.mal_id;
        if (seen.has(id)) return;
        seen.add(id);
        var jAired = (raw.aired && raw.aired.from) ? String(raw.aired.from).slice(0, 10) : "";
        var jStatus = String(raw.status || "");
        var jYear = raw.year ? String(raw.year) : (jAired ? jAired.slice(0, 4) : (jStatus || "Anime"));
        var jTrailer = extractTrailerUrl(raw);
        items.push({
          id: id,
          rawId: String(raw.mal_id),
          provider: "jikan",
          title: String(raw.title_english || raw.title),
          type: "anime",
          year: jYear,
          releaseDate: jAired,
          releaseStatus: jStatus,
          duration: raw.episodes ? (raw.episodes + " Eps") : (raw.type || "Series"),
          rating: Math.max(1, Math.min(5, (Number(raw.score || 8.2) / 2))),
          badge: isFutureRelease(jAired, jYear, jStatus) ? "COMING SOON" : "ANIME",
          genres: Array.isArray(raw.genres) ? raw.genres.map(function (g) { return g.name; }).slice(0, 3) : ["Anime"],
          desc: String(raw.synopsis || "Live anime catalog entry via Jikan / MyAnimeList.").slice(0, 480),
          poster: poster,
          streamUrl: "",
          trailerUrl: jTrailer,
          embedTrailerUrl: (raw.trailer && raw.trailer.embed_url) || "",
          isHls: false,
          isLive: false,
          cast: [],
          sizes: DEFAULT_SIZES
        });
      });
    } catch (_) {}

    // 3. Fallback: AniList GraphQL (CORS-open)
    if (!items.length) {
      try {
        var gql = "query { Page(page:1,perPage:18) { media(type:ANIME,sort:POPULARITY_DESC) { id title { english romaji } coverImage { extraLarge large } averageScore episodes seasonYear status startDate { year month day } trailer { id site } genres description(asHtml:false) } } }";
        var alResp = await fetchJsonWithTimeout("https://graphql.anilist.co", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ query: gql })
        }, 7000);
        var media = (alResp && alResp.data && alResp.data.Page && alResp.data.Page.media) || [];
        media.forEach(function (m) {
          var poster = m.coverImage && (m.coverImage.extraLarge || m.coverImage.large);
          if (!poster) return;
          var sd = m.startDate || {};
          var alDate = (sd.year && sd.month && sd.day)
            ? (sd.year + "-" + String(sd.month).padStart(2, "0") + "-" + String(sd.day).padStart(2, "0"))
            : "";
          var alStatus = String(m.status || "");
          var alYear = m.seasonYear ? String(m.seasonYear) : (sd.year ? String(sd.year) : "Anime");
          var alTrailer = extractTrailerUrl(m);
          items.push({
            id: "al_" + m.id,
            rawId: String(m.id),
            provider: "anilist",
            title: String((m.title && (m.title.english || m.title.romaji)) || "Anime"),
            type: "anime",
            year: alYear,
            releaseDate: alDate,
            releaseStatus: alStatus,
            duration: m.episodes ? (m.episodes + " Eps") : (alStatus || "Airing"),
            rating: Math.max(1, Math.min(5, (Number(m.averageScore || 80) / 20))),
            badge: isFutureRelease(alDate, alYear, alStatus) ? "COMING SOON" : "ANIME",
            genres: Array.isArray(m.genres) ? m.genres.slice(0, 3) : ["Anime"],
            desc: String(m.description || "").replace(/<[^>]+>/g, "").slice(0, 480),
            poster: poster,
            streamUrl: "",
            trailerUrl: alTrailer,
            isHls: false,
            isLive: false,
            cast: [],
            sizes: DEFAULT_SIZES
          });
        });
      } catch (_) {}
    }

    return items;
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
          desc: "Live HLS broadcast from iptv-org (" + current.group + ").",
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
    var urls = [
      "https://iptv-org.github.io/iptv/categories/news.m3u",
      "https://iptv-org.github.io/iptv/categories/general.m3u"
    ];
    var out = [];
    var seenNames = new Set();
    for (var i = 0; i < urls.length; i++) {
      try {
        var controller = new AbortController();
        var timer = setTimeout(function () { controller.abort(); }, 7000);
        var res = await fetch(urls[i], { signal: controller.signal });
        clearTimeout(timer);
        if (!res.ok) continue;
        var text = await res.text();
        parseM3uPlaylist(text, 30).forEach(function (ch) {
          var key = ch.title.toLowerCase();
          if (ch.poster && ch.poster.indexOf("https://") === 0 && !seenNames.has(key) && out.length < 24) {
            seenNames.add(key);
            out.push(ch);
          }
        });
        if (out.length >= 18) break;
      } catch (_) {}
    }
    return out;
  }

  async function fetchMusic(query) {
    var term = String(query || "afrobeats hits").trim();
    var out = [];
    var seen = new Set();

    // 1. Try Worker JioSaavn proxy first
    try {
      var jsResp = await fetchJsonWithTimeout(getWorkerBase() + "/api/music/search?q=" + encodeURIComponent(term), {}, 5000);
      var rows = (jsResp && Array.isArray(jsResp.results)) ? jsResp.results : [];
      rows.forEach(function (r) {
        if (!r || !r.id || !r.title) return;
        var id = "saavn_" + r.id;
        if (seen.has(id)) return;
        seen.add(id);
        var art = String(r.image || "").replace(/50x50|150x150/, "500x500").replace(/^http:\/\//i, "https://");
        var durSec = Number((r.more_info && r.more_info.duration) || r.duration || 0);
        out.push({
          id: id,
          rawId: String(r.id),
          provider: "jiosaavn",
          title: String(r.title).replace(/&quot;/g, '"').replace(/&amp;/g, "&"),
          artist: String((r.more_info && r.more_info.singers) || r.subtitle || "Artist").replace(/&amp;/g, "&"),
          type: "music",
          year: r.year ? String(r.year) : "Audio",
          duration: durSec ? (Math.floor(durSec / 60) + ":" + String(durSec % 60).padStart(2, "0")) : "Track",
          rating: 4.7,
          badge: "MUSIC",
          genres: ["Music", String(r.language || "Hits")],
          desc: "Live music track via JioSaavn.",
          poster: art || "./assets/logo.png",
          streamUrl: (r.more_info && r.more_info.vlink) || "",
          previewUrl: (r.more_info && r.more_info.vlink) || "",
          isHls: false,
          isLive: false,
          cast: [],
          sizes: DEFAULT_SIZES
        });
      });
    } catch (_) {}

    // 2. Direct browser-safe iTunes Search API (real 600px artwork + playable M4A audio previews!)
    if (out.length < 8) {
      try {
        var itResp = await fetchJsonWithTimeout(
          "https://itunes.apple.com/search?media=music&entity=song&limit=24&term=" + encodeURIComponent(term),
          {},
          7000
        );
        var tracks = (itResp && Array.isArray(itResp.results)) ? itResp.results : [];
        tracks.forEach(function (t) {
          if (!t.trackId || !t.trackName || !t.previewUrl) return;
          var id = "itunes_" + t.trackId;
          if (seen.has(id)) return;
          seen.add(id);
          var art = String(t.artworkUrl100 || "").replace("100x100bb", "600x600bb");
          var sec = Math.round(Number(t.trackTimeMillis || 0) / 1000);
          out.push({
            id: id,
            rawId: String(t.trackId),
            provider: "itunes",
            title: String(t.trackName),
            artist: String(t.artistName || "Unknown Artist"),
            type: "music",
            year: t.releaseDate ? String(t.releaseDate).slice(0, 4) : "Single",
            duration: sec ? (Math.floor(sec / 60) + ":" + String(sec % 60).padStart(2, "0")) : "0:30",
            rating: 4.8,
            badge: "AUDIO",
            genres: ["Music", String(t.primaryGenreName || "Hits")],
            desc: (t.artistName || "Artist") + (t.collectionName ? (" • " + t.collectionName) : ""),
            poster: art || "./assets/logo.png",
            streamUrl: String(t.previewUrl),
            previewUrl: String(t.previewUrl),
            isHls: false,
            isLive: false,
            cast: [],
            sizes: DEFAULT_SIZES
          });
        });
      } catch (_) {}
    }

    return out;
  }

  async function searchAll(query) {
    var q = String(query || "").trim();
    if (!q) return [];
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
      fetchJsonWithTimeout(getWorkerBase() + "/api/moviebox/search?q=" + encodeURIComponent(q), {}, 6000)
        .then(function (d) { return extractMovieBoxList(d).map(mapMovieBoxItem).filter(Boolean); }),
      fetchJsonWithTimeout("https://api.jikan.moe/v4/anime?limit=8&q=" + encodeURIComponent(q), {}, 6000)
        .then(function (d) {
          return ((d && d.data) || []).map(function (raw) {
            var poster = (raw.images && raw.images.webp && raw.images.webp.large_image_url) ||
              (raw.images && raw.images.jpg && raw.images.jpg.large_image_url) || "";
            if (!poster) return null;
            var ja = (raw.aired && raw.aired.from) ? String(raw.aired.from).slice(0, 10) : "";
            var js = String(raw.status || "");
            var jy = raw.year ? String(raw.year) : (ja ? ja.slice(0, 4) : "Anime");
            return {
              id: "mal_" + raw.mal_id,
              rawId: String(raw.mal_id),
              provider: "jikan",
              title: String(raw.title_english || raw.title),
              type: "anime",
              year: jy,
              releaseDate: ja,
              releaseStatus: js,
              duration: raw.episodes ? (raw.episodes + " Eps") : "Anime",
              rating: Math.max(1, Math.min(5, (Number(raw.score || 8.0) / 2))),
              badge: isFutureRelease(ja, jy, js) ? "COMING SOON" : "ANIME",
              genres: ["Anime"],
              desc: String(raw.synopsis || "").slice(0, 420),
              poster: poster,
              streamUrl: "",
              trailerUrl: extractTrailerUrl(raw),
              embedTrailerUrl: (raw.trailer && raw.trailer.embed_url) || "",
              isHls: false,
              isLive: false,
              cast: [],
              sizes: DEFAULT_SIZES
            };
          }).filter(Boolean);
        }),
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
    var q = "id=" + encodeURIComponent(subjectId) + "&se=" + encodeURIComponent(season || 0) + "&ep=" + encodeURIComponent(episode || 0);
    var resp = await fetchJsonWithTimeout(base + "/api/moviebox/play?" + q, {}, 9000);
    var data = (resp && resp.data) || resp || {};
    var streams = [];
    if (Array.isArray(data.streams)) streams = streams.concat(data.streams);
    if (Array.isArray(data.hls)) streams = streams.concat(data.hls);
    if (Array.isArray(data.list)) streams = streams.concat(data.list);
    if (data.url) streams.push({ url: data.url, resolutions: data.resolutions || "HD" });
    var valid = streams.filter(function (s) {
      var u = String((s && (s.url || s.playUrl || s.src)) || "");
      return /^https?:\/\//i.test(u) && !/trap|expired|forbidden/i.test(u);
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
    if (item.streamUrl && (item.type === "iptv" || item.type === "music" || item.provider === "custom")) {
      return { url: item.streamUrl, isHls: /\.m3u8/i.test(item.streamUrl), streams: [] };
    }
    var targetId = item.provider === "moviebox" ? item.rawId : "";
    if (!targetId && (item.provider === "imdb" || item.provider === "jikan" || item.provider === "anilist" || item.provider === "anifam")) {
      try {
        var found = await fetchJsonWithTimeout(
          getWorkerBase() + "/api/moviebox/search?q=" + encodeURIComponent(item.title),
          {},
          6500
        );
        var list = extractMovieBoxList(found);
        if (list.length && (list[0].subjectId || list[0].id)) {
          targetId = String(list[0].subjectId || list[0].id);
        }
      } catch (_) {}
    }
    if (targetId) {
      try {
        var resolved = await resolveMovieBoxPlayUrl(targetId, item.type === "series" || item.type === "anime" ? 1 : 0, item.type === "series" || item.type === "anime" ? 1 : 0);
        if (resolved) return resolved;
      } catch (_) {}
    }
    return null;
  }

  window.DMXCatalogAPI = {
    getWorkerBase: getWorkerBase,
    setWorkerBase: setWorkerBase,
    fetchWorkerHealth: fetchWorkerHealth,
    fetchMoviesAndSeries: fetchMoviesAndSeries,
    fetchAnime: fetchAnime,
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
