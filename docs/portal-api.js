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

  // Verified full-length Nollywood releases on official YouTube channels (fallback when the Worker is offline)
  var NOLLYWOOD_VIDEOS = [
    { videoId: "xmgZBiyGriQ", title: "DUBAI LORD — Kanayo O. Kanayo, Sylvester Madu", channel: "ZPL Nolly TV", duration: "1:40:34", tag: "latest" },
    { videoId: "VKbpLvM7fIE", title: "BETTER THAN YOU — ChaCha Eke, Deza The Great", channel: "RuthKadiri247", duration: "2:14:27", tag: "latest" },
    { videoId: "2srDeu-HQxo", title: "A CHILD CALLED STAY — Bimbo Ademoye, John Ekanem", channel: "Bimbo Ademoye TV", duration: "2:32:55", tag: "latest" },
    { videoId: "RVneraVhqKE", title: "BEFORE I MARRY YOU — Ruth Kadiri, Stephen Odimgbe", channel: "S.O Nolly TV", duration: "2:32:15", tag: "romance" },
    { videoId: "DQTthAKnbiQ", title: "SWEET DIJA — Maurice Sam, Ruth Kadiri", channel: "Maurice Sam TV", duration: "2:17:09", tag: "romance" },
    { videoId: "Ick5fRsN260", title: "The Two Royal Princess At War — African Epic", channel: "KODI TV", duration: "1:50:46", tag: "royal" },
    { videoId: "HLSpRC2MY_w", title: "THE CROWN OF POWERS — Ugezu J. Ugezu", channel: "EPICGROUND TV", duration: "5:09:52", tag: "royal" },
    { videoId: "2ooOxMYFugI", title: "PACKAGED TROUBLE — Sonia Uche | Nollywood Comedy", channel: "TOPNOLLY TV", duration: "1:40:17", tag: "comedy" },
    { videoId: "ZuKbGxlehYQ", title: "EDO NO BE LAGOS — Uzor Arukwe, Stephen Odimgbe", channel: "MOVIES STAGE", duration: "1:47:40", tag: "comedy" },
    { videoId: "bYhfrmdTJ20", title: "The Primaries — Nkem Owoh, Kamo State", channel: "ONLY GOOD FILMS TV", duration: "2:17:48", tag: "comedy" },
    { videoId: "iqkTIkKM8wI", title: "EXPLOSION RELOADED — Kenneth Okonkwo | Action Thriller", channel: "TECO BENSON TV", duration: "4:02:54", tag: "thriller" },
    { videoId: "W6x_Kxxbd6E", title: "DRUG CARTEL — Kanayo O. Kanayo, Sylvester Madu", channel: "NOLLYWOOD PREMIUM MOVIES TV", duration: "3:03:33", tag: "thriller" }
  ];

  var NOLLYWOOD_TAGS = {
    "latest": "latest, new, 2025, 2026",
    "romance": "romance, ruth kadiri, love, marry, wedding",
    "royal": "royal, epic, king, crown, throne, princess, african",
    "comedy": "comedy, funny, laugh",
    "thriller": "thriller, action, cartel, crime"
  };

  function nollywoodItem(v) {
    return {
      id: "yt_" + v.videoId,
      videoId: v.videoId,
      title: v.title,
      channel: v.channel,
      duration: v.duration,
      year: "2026",
      genre: v.tag,
      poster: "https://i.ytimg.com/vi/" + v.videoId + "/hqdefault.jpg",
      type: "nollywood",
      source: "YouTube"
    };
  }

  var CURATED_NOLLYWOOD = NOLLYWOOD_VIDEOS.map(nollywoodItem);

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

  function normalizeMovieBoxItem(raw) {
    if (!raw || typeof raw !== "object") return null;
    var id = String(raw.subjectId || raw.id || "").trim();
    var title = String(raw.title || raw.name || "").trim();
    if (!id || !title) return null;
    var cover = (raw.cover && raw.cover.url) || raw.cover || raw.poster_url || raw.poster || raw.image || "";
    var isSeries = raw.subjectType === 2 || raw.isTvShow === true || /series|tv/i.test(String(raw.type || ""));
    return {
      id: id,
      subjectId: id,
      title: title,
      year: String(raw.release_year || raw.releaseDate || raw.year || "").slice(0, 4) || "2025",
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

  // ---- Tier 3: Bundled DMXplay catalog + CORS-friendly public APIs ----
  var catalogPromise = null;

  function loadCatalog() {
    if (!catalogPromise) {
      catalogPromise = fetchJsonWithTimeout("./data/catalog.json", {}, 8000)
        .then(function (data) { return data && typeof data === "object" ? data : { movies: [], series: [] }; })
        .catch(function () { return { movies: [], series: [] }; });
    }
    return catalogPromise;
  }

  // The catalog ships canonical genre names; the pages send TMDB genre IDs.
  var GENRE_IDS = {
    "28": ["Action"], "12": ["Adventure"], "16": ["Animation"], "35": ["Comedy"], "80": ["Crime"],
    "99": ["Documentary"], "18": ["Drama"], "10751": ["Family"], "14": ["Fantasy"], "36": ["History"],
    "27": ["Horror"], "9648": ["Mystery"], "10749": ["Romance"], "878": ["Sci-Fi"], "53": ["Thriller"],
    "10752": ["War"], "10759": ["Action", "Adventure"], "10762": ["Kids"], "10764": ["Reality"],
    "10765": ["Sci-Fi", "Fantasy"]
  };

  var MOOD_GENRES = {
    "feel good": ["Comedy", "Family", "Romance"],
    "mind bending": ["Sci-Fi", "Mystery", "Thriller"],
    "epic": ["Adventure", "Fantasy", "Action"],
    "heartwarming": ["Drama", "Family", "Romance"],
    "adrenaline": ["Action", "Thriller"]
  };

  function catalogItem(raw) {
    return Object.assign({}, raw, {
      genre: (raw.genres || []).join(", "),
      year: raw.year ? String(raw.year) : "",
      source: raw.source || "DMXplay Catalog"
    });
  }

  function filterCatalog(items, genreId, opts) {
    var options = opts || {};
    var wantedGenres = genreId ? (GENRE_IDS[String(genreId)] || []) : [];
    var decade = options.decade ? parseInt(options.decade, 10) : null;
    var region = String(options.region || "").toUpperCase();
    var mood = String(options.mood || "").toLowerCase();
    var moodGenres = [];
    Object.keys(MOOD_GENRES).forEach(function (k) {
      if (mood.indexOf(k) !== -1) moodGenres = moodGenres.concat(MOOD_GENRES[k]);
    });
    var moodWords = mood.split(/\s+/).filter(function (w) { return w.length > 3; });
    var hasMoodRule = moodGenres.length > 0 || moodWords.length > 0;

    return items.filter(function (it) {
      var genres = it.genres || [];
      if (wantedGenres.length && !genres.some(function (g) { return wantedGenres.indexOf(g) !== -1; })) return false;
      if (decade !== null && !Number.isNaN(decade)) {
        var y = parseInt(it.year, 10);
        if (!y || y < decade || y > decade + 9) return false;
      }
      if (region && it.region !== region) return false;
      if (mood && hasMoodRule) {
        if (moodGenres.length && genres.some(function (g) { return moodGenres.indexOf(g) !== -1; })) return true;
        var hay = [it.title, it.genre || "", it.description || "", it.cast || ""].join(" ").toLowerCase();
        return moodWords.some(function (w) { return hay.indexOf(w) !== -1; });
      }
      return true;
    });
  }

  async function getCatalogFallback(kind, genreId, opts) {
    var data = await loadCatalog();
    var list = kind === "series" ? (data.series || []) : (data.movies || []);
    return filterCatalog(list, genreId, opts).map(catalogItem);
  }

  function stripHtml(html) {
    return String(html || "").replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").trim();
  }

  async function tvMazeSearch(query) {
    var data = await fetchJsonWithTimeout("https://api.tvmaze.com/search/shows?q=" + encodeURIComponent(query), {}, 6000);
    return (data || []).slice(0, 12).map(function (row) {
      var s = row && row.show;
      if (!s || !s.name) return null;
      var img = (s.image && (s.image.original || s.image.medium)) || "";
      return {
        id: "tvmaze_" + s.id,
        title: s.name,
        year: (s.premiered || "").slice(0, 4),
        rating: s.rating && s.rating.average ? Number(s.rating.average).toFixed(1) : "",
        genre: (s.genres || []).join(", "),
        genres: s.genres || [],
        description: stripHtml(s.summary) || "Series available on DMXplay.",
        poster: img,
        backdrop: img,
        type: "series",
        source: "TVMaze"
      };
    }).filter(Boolean);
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
    // 3. Bundled DMXplay catalog (filtered client-side, always available offline)
    var fallbackItems = await getCatalogFallback(kind, genreId, options);
    return { items: fallbackItems, source: "DMXplay Catalog" };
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
      var mb = await workerGet("/api/search?q=" + encodeURIComponent(q) + "&page=1&limit=24&region=" + encodeURIComponent(region), 5000);
      pushAll(extractMovieBoxList(mb));
    } catch (_) {}
    if (getTmdbKey()) {
      try {
        var tmdb = await tmdbGet("search/multi", { query: q, include_adult: "false", page: 1 });
        pushAll((tmdb.results || []).filter(function (r) { return r.media_type === "movie" || r.media_type === "tv"; }).map(function (r) { return normalizeTmdbItem(r); }));
      } catch (_) {}
    }
    if (merged.length < 10) {
      var catalog = await loadCatalog();
      var ql = q.toLowerCase();
      var local = [].concat(catalog.movies || [], catalog.series || []).filter(function (it) {
        var hay = [it.title, (it.genres || []).join(" "), it.genre || "", it.cast || "", it.description || ""].join(" ").toLowerCase();
        return hay.indexOf(ql) !== -1;
      }).slice(0, 12).map(catalogItem);
      pushAll(local);
    }
    if (merged.length < 10) {
      try { pushAll(await tvMazeSearch(q)); } catch (_) {}
    }
    return merged;
  }

  async function resolveStream(item) {
    if (!item) return { kind: "none" };
    if (item.streamUrl && /\.m3u8|mp4/i.test(item.streamUrl)) {
      return { kind: /\.m3u8/i.test(item.streamUrl) ? "hls" : "mp4", url: item.streamUrl };
    }
    if (item.previewUrl && /^https:\/\//i.test(item.previewUrl)) {
      return { kind: "audio", url: item.previewUrl };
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
    var q = String(query || "").toLowerCase();
    var matched = NOLLYWOOD_VIDEOS.filter(function (v) {
      if (!q) return true;
      var keys = (NOLLYWOOD_TAGS[v.tag] || "").split(", ");
      return keys.some(function (k) { return k && q.indexOf(k) !== -1; });
    });
    if (!matched.length) matched = NOLLYWOOD_VIDEOS;
    return { items: matched.map(nollywoodItem), source: "Curated Nollywood" };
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

    // Live iTunes search gives real tracks + 30s previews for any artist or genre query
    if (q) {
      try {
        var country = (getRegion() || "US").toUpperCase();
        var itunes = await fetchJsonWithTimeout(
          "https://itunes.apple.com/search?term=" + encodeURIComponent(q) + "&media=music&entity=song&limit=24&country=" + encodeURIComponent(country),
          {}, 6500
        );
        var tracks = (itunes && itunes.results) || [];
        if (tracks.length > 0) {
          return {
            items: tracks.map(function (t) {
              var ms = Number(t.trackTimeMillis) || 0;
              var mm = Math.floor(ms / 60000);
              var ss = Math.floor((ms % 60000) / 1000);
              return {
                id: "itunes_" + t.trackId,
                title: t.trackName,
                artist: t.artistName,
                album: t.collectionName || "",
                duration: ms ? mm + ":" + (ss < 10 ? "0" : "") + ss : "Track",
                genre: t.primaryGenreName || "Music",
                poster: String(t.artworkUrl100 || "").replace("100x100bb", "600x600bb"),
                previewUrl: t.previewUrl || "",
                type: "music",
                source: "iTunes"
              };
            }),
            source: "iTunes Music"
          };
        }
      } catch (_) {}
    }

    var tokens = q.toLowerCase().split(/\s+/).filter(Boolean);
    var filtered = tokens.length ? CURATED_MUSIC_SEEDS.filter(function (m) {
      var hay = (m.title + " " + m.artist + " " + m.genre).toLowerCase();
      return tokens.some(function (t) { return hay.indexOf(t) !== -1; });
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
      worker: { label: "Media API Worker", url: getWorkerUrl(), ok: false, detail: "Checking...", status: "CHECKING" },
      tmdb: { label: "TMDB API v3 (Optional)", ok: false, detail: getTmdbKey() ? "Checking..." : "Not configured", status: "OPTIONAL" },
      catalog: { label: "DMXplay Catalog (Bundled)", ok: false, detail: "Checking...", status: "CHECKING" },
      tvmaze: { label: "TVMaze Series API", ok: false, detail: "Checking...", status: "CHECKING" },
      itunes: { label: "iTunes Music API", ok: false, detail: "Checking...", status: "CHECKING" },
      iptv: { label: "IPTV-Org Live Feeds", ok: false, detail: "Checking...", status: "CHECKING" },
      lrclib: { label: "LRCLIB Synced Lyrics", ok: false, detail: "Checking...", status: "CHECKING" }
    };

    var tasks = [
      workerGet("/health", 4500).then(function (d) {
        out.worker.ok = Boolean(d && d.ok);
        out.worker.detail = d && d.region ? "Online (" + d.region + ")" : "Online";
        out.worker.status = out.worker.ok ? "ONLINE" : "OFFLINE";
      }).catch(function () {
        out.worker.ok = false;
        out.worker.detail = "Offline — Movies, Series, Music & Live TV use live public fallbacks";
        out.worker.status = "OFFLINE";
      }),
      getTmdbKey()
        ? tmdbGet("configuration").then(function () { out.tmdb.ok = true; out.tmdb.detail = "Connected"; out.tmdb.status = "ONLINE"; }).catch(function () { out.tmdb.ok = false; out.tmdb.detail = "Invalid key or blocked"; out.tmdb.status = "OFFLINE"; })
        : Promise.resolve(),
      loadCatalog().then(function (data) {
        var count = (data.movies || []).length + (data.series || []).length;
        out.catalog.ok = count > 0;
        out.catalog.detail = count > 0 ? count + " titles ready instantly (" + (data.movies || []).length + " movies, " + (data.series || []).length + " series)" : "Catalog file not found";
        out.catalog.status = out.catalog.ok ? "BUNDLED" : "OFFLINE";
      }),
      fetchJsonWithTimeout("https://api.tvmaze.com/shows/1", {}, 5000)
        .then(function (d) { out.tvmaze.ok = Boolean(d && d.name); out.tvmaze.detail = out.tvmaze.ok ? "Online (sample: " + d.name + ")" : "No response"; out.tvmaze.status = out.tvmaze.ok ? "ONLINE" : "OFFLINE"; })
        .catch(function () { out.tvmaze.ok = false; out.tvmaze.detail = "Unreachable"; out.tvmaze.status = "FALLBACK"; }),
      fetchJsonWithTimeout("https://itunes.apple.com/search?term=afrobeats&media=music&entity=song&limit=1", {}, 5000)
        .then(function (d) { out.itunes.ok = Boolean(d && d.resultCount > 0); out.itunes.detail = out.itunes.ok ? "Online (sample: " + d.results[0].trackName + ")" : "No response"; out.itunes.status = out.itunes.ok ? "ONLINE" : "OFFLINE"; })
        .catch(function () { out.itunes.ok = false; out.itunes.detail = "Unreachable"; out.itunes.status = "FALLBACK"; }),
      fetch("https://iptv-org.github.io/iptv/categories/news.m3u", { method: "HEAD" })
        .then(function (r) { out.iptv.ok = r.ok; out.iptv.detail = r.ok ? "Online" : "HTTP " + r.status; out.iptv.status = r.ok ? "ONLINE" : "OFFLINE"; })
        .catch(function () { out.iptv.ok = false; out.iptv.detail = "Unreachable"; out.iptv.status = "FALLBACK"; }),
      fetchJsonWithTimeout("https://lrclib.net/api/search?q=bohemian+rhapsody", { headers: { "Lrclib-Client": "DMXplay Web/5.0 (https://dmxplay.site)" } }, 4500)
        .then(function (r) { out.lrclib.ok = Array.isArray(r) && r.length > 0; out.lrclib.detail = out.lrclib.ok ? "Online" : "Empty"; out.lrclib.status = out.lrclib.ok ? "ONLINE" : "OFFLINE"; })
        .catch(function () { out.lrclib.ok = false; out.lrclib.detail = "Unreachable"; out.lrclib.status = "FALLBACK"; })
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
