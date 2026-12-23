(function () {
  "use strict";

  var REPO = "DonMcKendiez/DMXplay256";
  var VERSION_URL = "https://cdn.jsdelivr.net/gh/" + REPO + "@main/version.json?t=" + Date.now();
  var APK_DIRECT_URL = "https://github.com/" + REPO + "/releases/latest/download/DMXplay-latest.apk";
  var PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=com.dmxplay.app";
  // Flip PLAY_STORE_LIVE to true once com.dmxplay.app is live on Google Play Console
  var PLAY_STORE_LIVE = false;
  var PLAY_FALLBACK_PAGE = "./playstore.html";

  var FAVS_KEY = "dmxplay_web_favs_v2";
  var REVIEWS_KEY = "dmxplay_web_reviews_v2";
  var HISTORY_KEY = "dmxplay_web_history_v2";
  var PREFS_KEY = "dmxplay_web_prefs_v2";

  var isAndroidDevice = /android/i.test(navigator.userAgent || "");

  var CATALOG = [
    {
      id: "spring",
      title: "Spring",
      type: "animation",
      year: "2024",
      duration: "8m",
      rating: 4.9,
      badge: "4K",
      genres: ["Animation", "Fantasy", "Adventure"],
      desc: "A young shepherd and her loyal dog confront ancient spirits to guide the turning of the seasons across a breathtaking misty valley.",
      poster: "https://peach.blender.org/wp-content/uploads/title_anouncement.jpg?x11217",
      streamUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerEscapes.mp4",
      cast: [
        { name: "Andy Goralczyk", role: "Director", bio: "Director and visual artist crafting atmospheric animated worlds.", img: "https://peach.blender.org/wp-content/uploads/title_anouncement.jpg?x11217" },
        { name: "Ton Roosendaal", role: "Producer", bio: "Producer of open-cinema animated short films and series.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/480px-Big_buck_bunny_poster_big.jpg" }
      ],
      sizes: { p360: "48 MB", p460: "74 MB", p720: "190 MB", p1080: "420 MB", p2160: "1.15 GB" }
    },
    {
      id: "sintel",
      title: "Sintel",
      type: "movie",
      year: "2024",
      duration: "15m",
      rating: 4.8,
      badge: "HD",
      genres: ["Fantasy", "Action", "Drama"],
      desc: "A lone wanderer crosses harsh peaks and sunken temples searching for the baby dragon she raised and lost.",
      poster: "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/640px-Sintel_poster.jpg",
      streamUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
      cast: [
        { name: "Halina Reijn", role: "Voice of Sintel", bio: "Acclaimed stage and screen performer.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/640px-Sintel_poster.jpg" },
        { name: "Thom Hoffman", role: "Shaman", bio: "Film actor and storyteller known across European cinema.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/480px-Big_buck_bunny_poster_big.jpg" }
      ],
      sizes: { p360: "92 MB", p460: "140 MB", p720: "365 MB", p1080: "790 MB", p2160: "2.10 GB" }
    },
    {
      id: "big-buck-bunny",
      title: "Big Buck Bunny",
      type: "animation",
      year: "2023",
      duration: "10m",
      rating: 4.7,
      badge: "HD",
      genres: ["Animation", "Comedy", "Family"],
      desc: "When three mischievous woodland creatures disturb his peaceful morning, one gentle bunny prepares a clever comeback.",
      poster: "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/640px-Big_buck_bunny_poster_big.jpg",
      streamUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
      cast: [
        { name: "Sacha Goedegebure", role: "Director", bio: "Animation director blending slapstick timing with rich 3D lighting.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/480px-Big_buck_bunny_poster_big.jpg" }
      ],
      sizes: { p360: "64 MB", p460: "98 MB", p720: "240 MB", p1080: "540 MB", p2160: "1.45 GB" }
    },
    {
      id: "tears-of-steel",
      title: "Tears of Steel",
      type: "series",
      year: "2025",
      duration: "Episode 1",
      rating: 4.6,
      badge: "SERIES",
      genres: ["Sci-Fi", "Thriller", "Series"],
      desc: "In a futuristic Amsterdam, a group of scientists and soldiers race to rewrite a crucial memory before robots overrun the city.",
      poster: "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Tears_of_Steel_poster.jpg/640px-Tears_of_Steel_poster.jpg",
      streamUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
      cast: [
        { name: "Derek de Lint", role: "Old Thom", bio: "Veteran actor recognized worldwide for dramatic sci-fi roles.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Tears_of_Steel_poster.jpg/640px-Tears_of_Steel_poster.jpg" },
        { name: "Sergio Hasselbaink", role: "Barley", bio: "Performer starring in high-energy action shorts and series.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/640px-Sintel_poster.jpg" }
      ],
      sizes: { p360: "78 MB", p460: "118 MB", p720: "295 MB", p1080: "640 MB", p2160: "1.82 GB" }
    },
    {
      id: "elephants-dream",
      title: "Elephants Dream",
      type: "movie",
      year: "2023",
      duration: "11m",
      rating: 4.5,
      badge: "HD",
      genres: ["Sci-Fi", "Surreal", "Mystery"],
      desc: "Two companions travel through an endless shifting mechanical labyrinth where imagination bends reality.",
      poster: "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e8/Elephants_Dream_s5_both.jpg/640px-Elephants_Dream_s5_both.jpg",
      streamUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
      cast: [
        { name: "Tygo Gernandt", role: "Proog", bio: "Award-winning screen actor bringing intensity to animated drama.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e8/Elephants_Dream_s5_both.jpg/640px-Elephants_Dream_s5_both.jpg" }
      ],
      sizes: { p360: "72 MB", p460: "110 MB", p720: "270 MB", p1080: "590 MB", p2160: "1.60 GB" }
    },
    {
      id: "horizon-run",
      title: "Horizon Run",
      type: "series",
      year: "2025",
      duration: "Episode 1",
      rating: 4.7,
      badge: "SERIES",
      genres: ["Adventure", "Action", "Series"],
      desc: "Coastal couriers navigate midnight tides and storm fronts to deliver critical cargo across island ports.",
      poster: "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Tears_of_Steel_poster.jpg/640px-Tears_of_Steel_poster.jpg",
      streamUrl: "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
      cast: [
        { name: "Sergio Hasselbaink", role: "Captain", bio: "Action lead starring across DMXplay featured series.", img: "https://upload.wikimedia.org/wikipedia/commons/thumb/7/70/Tears_of_Steel_poster.jpg/640px-Tears_of_Steel_poster.jpg" }
      ],
      sizes: { p360: "115 MB", p460: "180 MB", p720: "460 MB", p1080: "980 MB", p2160: "2.75 GB" }
    }
  ];

  var state = {
    view: "home",
    filter: "all",
    search: "",
    currentItem: CATALOG[0],
    watchItem: null,
    rating: 5,
    authMode: "signin",
    user: null,
    tier: { isPremium: false, planId: "free", planName: "Free Tier", lifetime: false, expiresAtMillis: 0 },
    hls: null,
    hideTimer: null,
    prefs: loadJson(PREFS_KEY, { autoplay: true, theater: false }),
    latestVersion: ""
  };

  function loadJson(key, fallback) {
    try {
      var raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (_) {
      return fallback;
    }
  }

  function saveJson(key, val) {
    try { localStorage.setItem(key, JSON.stringify(val)); } catch (_) {}
  }

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function clearNode(node) {
    while (node && node.firstChild) node.removeChild(node.firstChild);
  }

  function toast(msg) {
    var box = document.getElementById("toast-box");
    if (!box) return;
    var t = el("div", "toast", msg);
    box.appendChild(t);
    setTimeout(function () { t.remove(); }, 3200);
  }

  function wirePlayStoreLinks() {
    var links = document.querySelectorAll(".js-playstore-link");
    links.forEach(function (a) {
      if (PLAY_STORE_LIVE) {
        a.href = PLAY_STORE_URL;
        a.target = "_blank";
        a.rel = "noopener";
      } else {
        a.href = PLAY_FALLBACK_PAGE;
        a.removeAttribute("target");
      }
    });
  }

  function updateReleaseMetadata() {
    fetch(VERSION_URL, { cache: "no-store" })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (data) {
        if (!data || !data.versionName) return;
        var ver = String(data.versionName).trim();
        state.latestVersion = ver;
        var badge = document.getElementById("android-version-badge");
        var dlLabel = document.getElementById("android-download-label");
        var sideLabel = document.getElementById("sidebar-apk-label");
        var bannerLabel = document.getElementById("banner-apk-label");
        var notifText = document.getElementById("notif-version-text");
        if (badge) badge.textContent = "Latest Release v" + ver;
        if (dlLabel) dlLabel.textContent = "Download DMXplay v" + ver + " APK";
        if (sideLabel) sideLabel.textContent = "Get App v" + ver;
        if (bannerLabel) bannerLabel.textContent = "Download v" + ver + " APK";
        if (notifText) notifText.textContent = "DMXplay v" + ver + " • DMXplay-latest.apk";
      })
      .catch(function () {});
  }

  wirePlayStoreLinks();
  updateReleaseMetadata();

  // Strictly gate Android browsers to download-only wall
  if (isAndroidDevice) {
    var gate = document.getElementById("android-gate");
    var ws = document.getElementById("web-workspace");
    if (ws) ws.remove();
    if (gate) gate.hidden = false;
    return;
  }

  var workspace = document.getElementById("web-workspace");
  var androidGate = document.getElementById("android-gate");
  if (androidGate) androidGate.remove();
  if (workspace) workspace.hidden = false;

  // ---------- Favourites & History ----------
  function getFavs() { return loadJson(FAVS_KEY, []); }
  function isFav(id) { return getFavs().indexOf(id) !== -1; }

  function toggleFav(item) {
    if (!item) return;
    var favs = getFavs();
    var idx = favs.indexOf(item.id);
    var adding = idx === -1;
    if (adding) favs.push(item.id); else favs.splice(idx, 1);
    saveJson(FAVS_KEY, favs);
    if (window.DMXFirebase && window.DMXFirebase.currentUser()) {
      window.DMXFirebase.setFavorite(item, adding);
    }
    toast(adding ? "Added \"" + item.title + "\" to Favourites" : "Removed from Favourites");
    renderGrid();
    syncWatchFavButton();
    renderProfile();
  }

  function recordHistory(item, seeTimeMs, totalTimeMs) {
    if (!item) return;
    var hist = loadJson(HISTORY_KEY, []);
    hist = hist.filter(function (h) { return h.id !== item.id; });
    hist.unshift({
      id: item.id,
      title: item.title,
      poster: item.poster,
      sub: item.duration + " • " + item.year
    });
    saveJson(HISTORY_KEY, hist.slice(0, 5));
    renderContinueWatching();
    if (window.DMXFirebase && window.DMXFirebase.currentUser()) {
      window.DMXFirebase.saveHistory(item, seeTimeMs || 0, totalTimeMs || 0);
    }
  }

  // ---------- Auth & Membership Tier UI ----------
  function updateTierUI() {
    var isPrem = Boolean(state.tier && state.tier.isPremium);
    var avatarEl = document.getElementById("topbar-avatar");
    var nameEl = document.getElementById("topbar-user-name");
    var tierEl = document.getElementById("topbar-user-tier");
    var heroPill = document.getElementById("hero-tier-pill");
    var watchPill = document.getElementById("watch-tier-indicator");

    if (state.user) {
      var dName = state.user.displayName || (state.user.email || "Member").split("@")[0];
      if (nameEl) nameEl.textContent = dName;
      if (avatarEl) {
        clearNode(avatarEl);
        if (state.user.photoURL) {
          var im = el("img");
          im.src = state.user.photoURL;
          im.alt = dName;
          avatarEl.appendChild(im);
        } else {
          avatarEl.textContent = dName.charAt(0).toUpperCase();
        }
      }
    } else {
      if (nameEl) nameEl.textContent = "Sign In";
      if (avatarEl) {
        clearNode(avatarEl);
        avatarEl.textContent = "D";
      }
    }

    if (tierEl) {
      tierEl.textContent = isPrem ? "PREMIUM" : "FREE STREAM";
      tierEl.className = isPrem ? "tier-premium" : "";
    }
    if (heroPill) {
      heroPill.textContent = isPrem ? "Premium Unlimited" : "Free Streaming";
    }
    if (watchPill) {
      watchPill.textContent = isPrem ? "Premium Active • Full Access" : "Free Stream • App for Free DL";
      watchPill.className = "watch-mode-pill" + (isPrem ? " is-premium" : "");
    }

    var upgradeBtn = document.getElementById("watch-upgrade-btn");
    if (upgradeBtn) upgradeBtn.hidden = isPrem;

    renderProfile();
  }

  function renderProfile() {
    var isPrem = Boolean(state.tier && state.tier.isPremium);
    var pAvatar = document.getElementById("profile-avatar");
    var pGrade = document.getElementById("profile-grade-badge");
    var pName = document.getElementById("profile-name");
    var pEmail = document.getElementById("profile-email");
    var signInBtn = document.getElementById("profile-signin-btn");
    var signOutBtn = document.getElementById("profile-signout-btn");
    var upgradeBtn = document.getElementById("profile-upgrade-btn");

    if (state.user) {
      var nm = state.user.displayName || (state.user.email || "DMXplay Member").split("@")[0];
      if (pName) pName.textContent = nm;
      if (pEmail) pEmail.textContent = state.user.email || "Synced with Firebase Auth";
      if (pAvatar) {
        clearNode(pAvatar);
        if (state.user.photoURL) {
          var im = el("img");
          im.src = state.user.photoURL;
          im.alt = nm;
          pAvatar.appendChild(im);
        } else {
          pAvatar.textContent = nm.charAt(0).toUpperCase();
        }
      }
      if (signInBtn) signInBtn.hidden = true;
      if (signOutBtn) signOutBtn.hidden = false;
    } else {
      if (pName) pName.textContent = "Guest Viewer";
      if (pEmail) pEmail.textContent = "Sign in with your DMXplay account to sync Premium status, favourites, and watch history.";
      if (pAvatar) { clearNode(pAvatar); pAvatar.textContent = "D"; }
      if (signInBtn) signInBtn.hidden = false;
      if (signOutBtn) signOutBtn.hidden = true;
    }

    if (pGrade) {
      pGrade.textContent = isPrem ? "PREMIUM MEMBER" : "FREE TIER";
      pGrade.className = "grade-badge" + (isPrem ? " is-premium" : "");
    }
    if (upgradeBtn) upgradeBtn.hidden = isPrem;

    var statPlan = document.getElementById("stat-plan");
    var statExpiry = document.getElementById("stat-expiry");
    var statFavs = document.getElementById("stat-favs");
    var statDl = document.getElementById("stat-downloads");
    var statDlSub = document.getElementById("stat-downloads-sub");

    if (statPlan) statPlan.textContent = isPrem ? (state.tier.planName || "Premium") : "Free Tier";
    if (statExpiry) {
      if (isPrem && state.tier.lifetime) {
        statExpiry.textContent = "Lifetime unlocked";
      } else if (isPrem && state.tier.expiresAtMillis > Date.now()) {
        statExpiry.textContent = "Active until " + new Date(state.tier.expiresAtMillis).toLocaleDateString();
      } else {
        statExpiry.textContent = "Free streaming active";
      }
    }
    if (statFavs) statFavs.textContent = String(getFavs().length);
    if (statDl) statDl.textContent = isPrem ? "Unlocked" : "App Required";
    if (statDlSub) statDlSub.textContent = isPrem ? "Direct HD/4K web downloads active" : "Use Android APK or upgrade";
  }

  function bindFirebaseBridge() {
    if (!window.DMXFirebase) return;
    window.DMXFirebase.onAuthChange(async function (user, tier) {
      state.user = user;
      state.tier = tier || state.tier;
      updateTierUI();
      var syncLbl = document.getElementById("reviews-sync-label");
      if (syncLbl) {
        syncLbl.textContent = user ? "Cloud synced with your DMXplay account" : "Sign in to sync reviews & Premium across devices";
      }
      var revName = document.getElementById("reviewer-name");
      if (revName && user && !revName.value) {
        revName.value = user.displayName || (user.email || "").split("@")[0];
      }
      if (user) {
        var cloudFavs = await window.DMXFirebase.loadFavorites();
        if (cloudFavs && cloudFavs.length) {
          var merged = Array.from(new Set(getFavs().concat(cloudFavs)));
          saveJson(FAVS_KEY, merged);
          renderGrid();
          renderProfile();
        }
      }
      if (state.watchItem) {
        loadAndRenderReviews(state.watchItem);
      }
    });
  }

  if (window.DMXFirebase) bindFirebaseBridge();
  else window.addEventListener("dmx-firebase-ready", bindFirebaseBridge);

  // ---------- Views & Navigation ----------
  function setSidebarOpen(open) {
    var sb = document.getElementById("sidebar");
    var scrim = document.getElementById("sidebar-scrim");
    if (sb) sb.classList.toggle("is-open", open);
    if (scrim) scrim.hidden = !open;
  }

  function switchView(viewName) {
    state.view = viewName;
    setSidebarOpen(false);

    var views = {
      discovery: document.getElementById("view-discovery"),
      watch: document.getElementById("view-watch"),
      profile: document.getElementById("view-profile"),
      settings: document.getElementById("view-settings")
    };

    var isDiscovery = viewName === "home" || viewName === "explore" || viewName === "favorites";
    if (views.discovery) views.discovery.hidden = !isDiscovery;
    if (views.watch) views.watch.hidden = viewName !== "watch";
    if (views.profile) views.profile.hidden = viewName !== "profile";
    if (views.settings) views.settings.hidden = viewName !== "settings";

    if (viewName !== "watch") pauseVideo();

    if (viewName === "home") {
      state.filter = "all";
      updateHead("You might like", "Free to stream on web • Get the mobile app for free downloads");
    } else if (viewName === "explore") {
      state.filter = "all";
      updateHead("Explore Catalog", "Browse movies, series, and animation — zero paywalls to watch");
    } else if (viewName === "favorites") {
      state.filter = "favorites";
      updateHead("Your Favourites", "Titles saved across your browser and DMXplay account");
    } else if (viewName === "profile") {
      renderProfile();
    }

    document.querySelectorAll(".side-link[data-view], .pill-btn[data-view]").forEach(function (btn) {
      btn.classList.toggle("active", btn.getAttribute("data-view") === viewName);
    });
    document.querySelectorAll(".filter-chip").forEach(function (ch) {
      ch.classList.toggle("active", ch.getAttribute("data-filter") === state.filter);
    });

    if (isDiscovery) renderGrid();
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  function updateHead(title, sub) {
    var h = document.getElementById("section-headline");
    var s = document.getElementById("section-sub");
    if (h) h.textContent = title;
    if (s) s.textContent = sub;
  }

  // ---------- Render Hero, Continue Watching & Poster Grid ----------
  function renderHero(item) {
    if (!item) return;
    state.currentItem = item;
    document.getElementById("hero-img").src = item.poster;
    document.getElementById("hero-img").alt = item.title;
    document.getElementById("hero-title").textContent = item.title;
    document.getElementById("hero-desc").textContent = item.desc;

    var tags = document.getElementById("hero-tags");
    clearNode(tags);
    item.genres.forEach(function (g) { tags.appendChild(el("span", "frosted-pill", g)); });
    tags.appendChild(el("span", "frosted-pill", "★ " + item.rating.toFixed(1)));

    document.getElementById("hero-watch-btn").onclick = function () { openWatchPage(item); };
    document.getElementById("hero-download-btn").onclick = function () { openDownloadModal(item); };
    document.getElementById("hero-more-btn").onclick = function () { toggleFav(item); };
  }

  function renderContinueWatching() {
    var list = document.getElementById("continue-list");
    if (!list) return;
    clearNode(list);
    var hist = loadJson(HISTORY_KEY, []);
    var items = hist.length ? hist.slice(0, 3) : CATALOG.slice(1, 4).map(function (c) {
      return { id: c.id, title: c.title, poster: c.poster, sub: c.duration + " • Ready" };
    });

    items.forEach(function (entry) {
      var btn = el("button", "continue-item");
      btn.type = "button";
      var img = el("img");
      img.src = entry.poster;
      img.alt = entry.title;
      var meta = el("div", "continue-meta");
      meta.appendChild(el("strong", "", entry.title));
      meta.appendChild(el("span", "", entry.sub));
      var playDot = el("span", "continue-play-dot", "▸");
      btn.appendChild(img);
      btn.appendChild(meta);
      btn.appendChild(playDot);
      btn.addEventListener("click", function () {
        var found = CATALOG.find(function (c) { return c.id === entry.id; });
        if (found) openWatchPage(found);
      });
      list.appendChild(btn);
    });
  }

  function getFilteredItems() {
    var q = state.search.trim().toLowerCase();
    return CATALOG.filter(function (item) {
      if (state.filter === "favorites" && !isFav(item.id)) return false;
      if (state.filter !== "all" && state.filter !== "favorites" && item.type !== state.filter) return false;
      if (!q) return true;
      var hay = (item.title + " " + item.desc + " " + item.genres.join(" ") + " " +
        item.cast.map(function (c) { return c.name; }).join(" ")).toLowerCase();
      return hay.indexOf(q) !== -1;
    });
  }

  function renderGrid() {
    var grid = document.getElementById("media-grid");
    var empty = document.getElementById("empty-msg");
    if (!grid) return;
    clearNode(grid);
    var items = getFilteredItems();
    if (empty) empty.hidden = items.length > 0;

    items.forEach(function (item) {
      var card = el("article", "media-card");
      card.tabIndex = 0;
      var img = el("img");
      img.src = item.poster;
      img.alt = item.title;
      var scrim = el("div", "media-card-scrim");
      var badge = el("span", "card-badge", item.badge || item.type.toUpperCase());
      var favBtn = el("button", "card-fav-btn" + (isFav(item.id) ? " is-fav" : ""), isFav(item.id) ? "♥" : "♡");
      favBtn.type = "button";
      favBtn.setAttribute("aria-label", isFav(item.id) ? "Remove favourite" : "Add favourite");
      favBtn.addEventListener("click", function (ev) {
        ev.stopPropagation();
        toggleFav(item);
      });

      var info = el("div", "media-card-info");
      info.appendChild(el("h3", "", item.title));
      var meta = el("div", "media-card-meta");
      meta.appendChild(el("span", "star", "★ " + item.rating.toFixed(1)));
      meta.appendChild(el("span", "", item.year + " • " + item.duration));
      info.appendChild(meta);

      card.appendChild(img);
      card.appendChild(scrim);
      card.appendChild(badge);
      card.appendChild(favBtn);
      card.appendChild(info);

      card.addEventListener("click", function () { openWatchPage(item); });
      card.addEventListener("keydown", function (ev) {
        if (ev.key === "Enter" || ev.key === " ") {
          ev.preventDefault();
          openWatchPage(item);
        }
      });
      grid.appendChild(card);
    });
  }

  // ---------- YouTube-Style Watch Page & Player ----------
  var videoEl = document.getElementById("web-video-player");
  var playerWrap = document.getElementById("yt-player-wrap");
  var watchLayout = document.getElementById("view-watch");

  function fmtTime(sec) {
    if (!isFinite(sec) || sec < 0) return "0:00";
    var s = Math.floor(sec);
    var m = Math.floor(s / 60);
    var h = Math.floor(m / 60);
    var rS = String(s % 60).padStart(2, "0");
    if (h > 0) return h + ":" + String(m % 60).padStart(2, "0") + ":" + rS;
    return m + ":" + rS;
  }

  function destroyHls() {
    if (state.hls) {
      try { state.hls.destroy(); } catch (_) {}
      state.hls = null;
    }
  }

  function pauseVideo() {
    if (videoEl) {
      try { videoEl.pause(); } catch (_) {}
    }
  }

  function loadStreamIntoPlayer(url, poster) {
    destroyHls();
    if (!videoEl) return;
    if (poster) videoEl.poster = poster;
    var spinner = document.getElementById("yt-spinner");
    if (spinner) spinner.hidden = false;

    if (/\.m3u8(\?|$)/i.test(url) && window.Hls && window.Hls.isSupported()) {
      var hls = new window.Hls();
      hls.loadSource(url);
      hls.attachMedia(videoEl);
      state.hls = hls;
      hls.on(window.Hls.Events.MANIFEST_PARSED, function () {
        if (spinner) spinner.hidden = true;
        videoEl.play().catch(function () {});
      });
    } else {
      videoEl.src = url;
      videoEl.load();
      videoEl.play().catch(function () {});
    }
  }

  function syncWatchFavButton() {
    var btn = document.getElementById("watch-fav-btn");
    var lbl = document.getElementById("watch-fav-label");
    if (!btn || !lbl || !state.watchItem) return;
    var fav = isFav(state.watchItem.id);
    btn.classList.toggle("is-active", fav);
    lbl.textContent = fav ? "Saved" : "Favourite";
  }

  function openWatchPage(item) {
    state.watchItem = item;
    switchView("watch");
    watchLayout.classList.toggle("theater-mode", Boolean(state.prefs.theater));

    document.getElementById("watch-title").textContent = item.title;
    document.getElementById("watch-submeta").textContent =
      "★ " + item.rating.toFixed(1) + "  •  " + item.year + "  •  " + item.duration + "  •  " + item.type.toUpperCase();
    document.getElementById("watch-quality-badge").textContent = item.badge || "HD";

    var descBox = document.getElementById("watch-desc-box");
    descBox.classList.add("collapsed");
    document.getElementById("watch-desc").textContent = item.desc;
    document.getElementById("watch-desc-toggle").textContent = "Show more";

    var gWrap = document.getElementById("watch-genres");
    clearNode(gWrap);
    (item.genres || []).forEach(function (g) { gWrap.appendChild(el("span", "frosted-pill", g)); });

    syncWatchFavButton();
    renderCast(item);
    renderUpNext(item);
    loadAndRenderReviews(item);
    loadStreamIntoPlayer(item.streamUrl, item.poster);
    recordHistory(item, 0, 0);
  }

  function renderCast(item) {
    var row = document.getElementById("watch-cast");
    clearNode(row);
    (item.cast || []).forEach(function (member) {
      var btn = el("button", "cast-card");
      btn.type = "button";
      var img = el("img");
      img.src = member.img;
      img.alt = member.name;
      btn.appendChild(img);
      btn.appendChild(el("strong", "", member.name));
      btn.appendChild(el("span", "", member.role));
      btn.addEventListener("click", function () { openActorModal(member); });
      row.appendChild(btn);
    });
  }

  function renderUpNext(current) {
    var list = document.getElementById("up-next-list");
    clearNode(list);
    var others = CATALOG.filter(function (c) { return c.id !== current.id; });
    [current].concat(others).forEach(function (item) {
      var btn = el("button", "up-next-item" + (item.id === current.id ? " is-current" : ""));
      btn.type = "button";
      var img = el("img");
      img.src = item.poster;
      img.alt = item.title;
      var meta = el("div", "up-next-meta");
      meta.appendChild(el("strong", "", item.title));
      meta.appendChild(el("span", "", (item.id === current.id ? "Now Playing • " : "") + item.year + " • " + item.duration));
      btn.appendChild(img);
      btn.appendChild(meta);
      btn.addEventListener("click", function () { openWatchPage(item); });
      list.appendChild(btn);
    });
  }

  function bindPlayerControls() {
    if (!videoEl || !playerWrap) return;
    var playBtn = document.getElementById("yt-play-btn");
    var bigPlay = document.getElementById("yt-big-play");
    var rewBtn = document.getElementById("yt-rew-btn");
    var fwdBtn = document.getElementById("yt-fwd-btn");
    var muteBtn = document.getElementById("yt-mute-btn");
    var volSlider = document.getElementById("yt-volume-slider");
    var timeDisplay = document.getElementById("yt-time-display");
    var progressWrap = document.getElementById("yt-progress-wrap");
    var progressFill = document.getElementById("yt-progress-fill");
    var progressBuf = document.getElementById("yt-progress-buffer");
    var speedSel = document.getElementById("yt-speed-select");
    var qualSel = document.getElementById("yt-quality-select");
    var pipBtn = document.getElementById("yt-pip-btn");
    var theaterBtn = document.getElementById("yt-theater-btn");
    var fullBtn = document.getElementById("yt-full-btn");
    var spinner = document.getElementById("yt-spinner");

    function togglePlay() {
      if (videoEl.paused) videoEl.play().catch(function () {});
      else videoEl.pause();
    }

    function updatePlayState() {
      var playing = !videoEl.paused && !videoEl.ended;
      playerWrap.classList.toggle("is-playing", playing);
      if (playBtn) {
        playBtn.innerHTML = playing
          ? '<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/></svg>'
          : '<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor"><polygon points="6 4 20 12 6 20 6 4"/></svg>';
      }
    }

    function bumpControls() {
      playerWrap.classList.remove("hide-controls");
      clearTimeout(state.hideTimer);
      if (!videoEl.paused) {
        state.hideTimer = setTimeout(function () {
          playerWrap.classList.add("hide-controls");
        }, 2800);
      }
    }

    videoEl.addEventListener("click", togglePlay);
    bigPlay.addEventListener("click", togglePlay);
    playBtn.addEventListener("click", togglePlay);
    rewBtn.addEventListener("click", function () { videoEl.currentTime = Math.max(0, videoEl.currentTime - 10); });
    fwdBtn.addEventListener("click", function () { videoEl.currentTime = Math.min(videoEl.duration || 0, videoEl.currentTime + 10); });

    muteBtn.addEventListener("click", function () {
      videoEl.muted = !videoEl.muted;
      if (volSlider) volSlider.value = videoEl.muted ? "0" : String(videoEl.volume);
    });
    volSlider.addEventListener("input", function () {
      videoEl.muted = Number(volSlider.value) === 0;
      videoEl.volume = Number(volSlider.value);
    });

    videoEl.addEventListener("play", function () { updatePlayState(); bumpControls(); });
    videoEl.addEventListener("pause", function () { updatePlayState(); playerWrap.classList.remove("hide-controls"); });
    videoEl.addEventListener("waiting", function () { if (spinner) spinner.hidden = false; });
    videoEl.addEventListener("canplay", function () { if (spinner) spinner.hidden = true; });
    videoEl.addEventListener("loadedmetadata", function () {
      if (spinner) spinner.hidden = true;
      timeDisplay.textContent = fmtTime(videoEl.currentTime) + " / " + fmtTime(videoEl.duration);
    });
    videoEl.addEventListener("timeupdate", function () {
      var d = videoEl.duration || 0;
      var c = videoEl.currentTime || 0;
      progressFill.style.width = d > 0 ? (c / d * 100) + "%" : "0%";
      timeDisplay.textContent = fmtTime(c) + " / " + fmtTime(d);
    });
    videoEl.addEventListener("progress", function () {
      if (videoEl.buffered.length && videoEl.duration) {
        var end = videoEl.buffered.end(videoEl.buffered.length - 1);
        progressBuf.style.width = (end / videoEl.duration * 100) + "%";
      }
    });
    videoEl.addEventListener("ended", function () {
      updatePlayState();
      var autoOn = document.getElementById("autoplay-toggle").checked;
      if (autoOn && state.watchItem) {
        var idx = CATALOG.findIndex(function (c) { return c.id === state.watchItem.id; });
        var next = CATALOG[(idx + 1) % CATALOG.length];
        if (next) openWatchPage(next);
      }
    });

    progressWrap.addEventListener("click", function (ev) {
      var rect = progressWrap.getBoundingClientRect();
      var ratio = Math.max(0, Math.min(1, (ev.clientX - rect.left) / rect.width));
      if (videoEl.duration) videoEl.currentTime = ratio * videoEl.duration;
    });

    speedSel.addEventListener("change", function () {
      videoEl.playbackRate = Number(speedSel.value) || 1;
      toast("Speed set to " + speedSel.value + "x");
    });

    qualSel.addEventListener("change", function () {
      var q = qualSel.value;
      if ((q === "720p" || q === "1080p" || q === "2160p") && !state.tier.isPremium) {
        qualSel.value = "460p";
        toast("Upgrade to DMXplay Premium for " + q + " streaming");
        openModal("upgrade-modal");
        return;
      }
      toast("Quality preference: " + q.toUpperCase());
    });

    pipBtn.addEventListener("click", function () {
      if (document.pictureInPictureElement) {
        document.exitPictureInPicture().catch(function () {});
      } else if (videoEl.requestPictureInPicture) {
        videoEl.requestPictureInPicture().catch(function () { toast("PiP unavailable in this browser"); });
      }
    });

    theaterBtn.addEventListener("click", function () {
      watchLayout.classList.toggle("theater-mode");
    });

    fullBtn.addEventListener("click", function () {
      if (!document.fullscreenElement) {
        playerWrap.requestFullscreen().catch(function () {});
      } else {
        document.exitFullscreen().catch(function () {});
      }
    });

    playerWrap.addEventListener("mousemove", bumpControls);

    document.addEventListener("keydown", function (ev) {
      if (state.view !== "watch") return;
      var tag = (ev.target && ev.target.tagName || "").toLowerCase();
      if (tag === "input" || tag === "textarea" || tag === "select") return;
      if (ev.key === " " || ev.key === "k" || ev.key === "K") {
        ev.preventDefault();
        togglePlay();
      } else if (ev.key === "f" || ev.key === "F") {
        fullBtn.click();
      } else if (ev.key === "t" || ev.key === "T") {
        theaterBtn.click();
      } else if (ev.key === "m" || ev.key === "M") {
        muteBtn.click();
      } else if (ev.key === "ArrowLeft") {
        videoEl.currentTime = Math.max(0, videoEl.currentTime - 10);
      } else if (ev.key === "ArrowRight") {
        videoEl.currentTime = Math.min(videoEl.duration || 0, videoEl.currentTime + 10);
      }
    });
  }

  // ---------- Reviews ----------
  function getLocalReviews(id) {
    var all = loadJson(REVIEWS_KEY, {});
    return all[id] || [];
  }

  function saveLocalReview(id, review) {
    var all = loadJson(REVIEWS_KEY, {});
    var list = all[id] || [];
    list.unshift(review);
    all[id] = list;
    saveJson(REVIEWS_KEY, all);
  }

  function renderStarPicker() {
    var picker = document.getElementById("star-picker");
    clearNode(picker);
    for (var i = 1; i <= 5; i++) {
      (function (val) {
        var b = el("button", "star-btn" + (val <= state.rating ? " active" : ""), "★");
        b.type = "button";
        b.setAttribute("aria-label", val + " stars");
        b.addEventListener("click", function () {
          state.rating = val;
          renderStarPicker();
        });
        picker.appendChild(b);
      })(i);
    }
  }

  async function loadAndRenderReviews(item) {
    var listEl = document.getElementById("comments-list");
    clearNode(listEl);
    var combined = getLocalReviews(item.id).slice();
    if (window.DMXFirebase && window.DMXFirebase.currentUser()) {
      var cloud = await window.DMXFirebase.loadReviews(item.id);
      if (cloud && cloud.length) {
        combined = cloud.map(function (c) {
          return {
            name: c.authorName || "Member",
            rating: Number(c.rating) || 5,
            text: c.text || "",
            time: c.createdAt && c.createdAt.seconds ? new Date(c.createdAt.seconds * 1000).toLocaleDateString() : "Synced"
          };
        });
      }
    }

    var counts = [0, 0, 0, 0, 0];
    var total = 0;
    combined.forEach(function (r) {
      var rt = Math.max(1, Math.min(5, Number(r.rating) || 5));
      counts[rt - 1]++;
      total += rt;
    });

    var avg = combined.length ? (total / combined.length) : item.rating;
    document.getElementById("rating-avg").textContent = avg.toFixed(1);
    document.getElementById("rating-count").textContent = combined.length + (combined.length === 1 ? " review" : " reviews");

    var barsEl = document.getElementById("rating-bars");
    clearNode(barsEl);
    for (var s = 5; s >= 1; s--) {
      var row = el("div", "r-bar-row");
      row.appendChild(el("span", "", String(s)));
      var track = el("div", "r-bar-track");
      var fill = el("div", "r-bar-fill");
      var pct = combined.length ? (counts[s - 1] / combined.length * 100) : (s === 5 ? 78 : s === 4 ? 16 : 6);
      fill.style.width = pct + "%";
      track.appendChild(fill);
      row.appendChild(track);
      barsEl.appendChild(row);
    }

    if (!combined.length) {
      listEl.appendChild(el("p", "muted-small", "Be the first to share a comment or rating on this title."));
      return;
    }

    combined.forEach(function (r) {
      var card = el("article", "comment-card");
      var head = el("div", "comment-head");
      var left = el("div");
      left.appendChild(el("strong", "", r.name + " "));
      left.appendChild(el("span", "comment-stars", "★".repeat(Math.max(1, Math.min(5, r.rating)))));
      head.appendChild(left);
      head.appendChild(el("span", "comment-time", r.time || "Just now"));
      card.appendChild(head);
      card.appendChild(el("p", "comment-body", r.text));
      listEl.appendChild(card);
    });
  }

  // ---------- Modals ----------
  function openModal(id) {
    var m = document.getElementById(id);
    if (m) m.hidden = false;
  }

  function closeModal(id) {
    var m = document.getElementById(id);
    if (m) m.hidden = true;
  }

  function openDownloadModal(item) {
    document.getElementById("dl-modal-title").textContent = "Download " + item.title;
    document.getElementById("dl-modal-sub").textContent = item.year + " • " + item.duration;
    var freeGate = document.getElementById("dl-free-gate");
    var premList = document.getElementById("dl-premium-list");
    var qList = document.getElementById("dl-quality-list");

    if (!state.tier.isPremium) {
      freeGate.hidden = false;
      premList.hidden = true;
    } else {
      freeGate.hidden = true;
      premList.hidden = false;
      clearNode(qList);
      var rows = [
        { q: "360p SD", size: item.sizes.p360 },
        { q: "460p Standard", size: item.sizes.p460 },
        { q: "720p HD", size: item.sizes.p720 },
        { q: "1080p Full HD", size: item.sizes.p1080 },
        { q: "4K Ultra HD", size: item.sizes.p2160 }
      ];
      rows.forEach(function (r) {
        var row = el("div", "dl-row");
        var left = el("div");
        left.appendChild(el("strong", "", r.q));
        left.appendChild(el("span", "", "Estimated size: " + r.size));
        var btn = el("button", "btn btn-primary btn-sm", "Download");
        btn.type = "button";
        btn.addEventListener("click", function () {
          var a = document.createElement("a");
          a.href = item.streamUrl;
          a.download = item.title.replace(/\s+/g, "_") + "_" + r.q.replace(/\s+/g, "") + ".mp4";
          a.target = "_blank";
          a.rel = "noopener";
          a.click();
          toast("Starting " + r.q + " download...");
        });
        row.appendChild(left);
        row.appendChild(btn);
        qList.appendChild(row);
      });
    }
    openModal("download-modal");
  }

  function openActorModal(member) {
    document.getElementById("actor-img").src = member.img;
    document.getElementById("actor-name").textContent = member.name;
    document.getElementById("actor-role").textContent = member.role;
    document.getElementById("actor-bio").textContent = member.bio;
    var cred = document.getElementById("actor-credits");
    clearNode(cred);
    CATALOG.filter(function (c) {
      return c.cast.some(function (m) { return m.name === member.name; });
    }).forEach(function (c) {
      var b = el("button", "credit-pill");
      b.type = "button";
      var im = el("img");
      im.src = c.poster;
      im.alt = c.title;
      b.appendChild(im);
      b.appendChild(el("span", "", c.title));
      b.addEventListener("click", function () {
        closeModal("actor-modal");
        openWatchPage(c);
      });
      cred.appendChild(b);
    });
    openModal("actor-modal");
  }

  var LEGAL_DOCS = {
    terms: {
      title: "Terms & Conditions",
      html: "<p><strong>DMXplay is an official brand of KendiesData Technologies Inc.</strong></p>" +
        "<h4>Free Streaming &amp; Downloads</h4><p>Streaming on the DMXplay web portal is free for all viewers. Free offline downloads require the official DMXplay Android app. Premium members enjoy unrestricted web downloads and HD/4K quality options.</p>" +
        "<h4>Accounts &amp; Subscriptions</h4><p>Keep your account credentials private. Subscriptions sync across Android and web using Firebase Authentication.</p>"
    },
    privacy: {
      title: "Privacy Policy",
      html: "<p>Your account, favourites, and watch history are synced securely using Firebase Authentication and owner-only Firestore rules.</p>" +
        "<h4>Data Control</h4><p>We never sell personal data. When signed out, favourites and history remain strictly in your browser's local storage.</p>"
    },
    support: {
      title: "Help & Support",
      html: "<p>Need assistance with your account, Premium activation, or the Android APK?</p>" +
        "<h4>Direct Channels</h4>" +
        "<p>WhatsApp Business: <a href='https://wa.me/256707756855' target='_blank' rel='noopener'>+256 707 756 855</a><br>" +
        "Updates Channel: <a href='https://whatsapp.com/channel/0029VbBiSUsCnA7n30eNn51i' target='_blank' rel='noopener'>Join WhatsApp Channel</a><br>" +
        "Email: <a href='mailto:donmckenz20@gmail.com'>donmckenz20@gmail.com</a><br>" +
        "Encrypted Support Inbox: <a href='./inbox.html'>Open E2EE Inbox</a></p>"
    },
    dmca: {
      title: "DMCA & Content Disclaimer",
      html: "<p>DMXplay respects intellectual property rights. DMXplay is an official brand of KendiesData Technologies Inc.</p>" +
        "<h4>Takedown Requests</h4><p>Copyright holders may contact <a href='mailto:donmckenz20@gmail.com'>donmckenz20@gmail.com</a> with ownership proof and exact URLs for prompt review and removal.</p>"
    }
  };

  function openLegalModal(key) {
    var doc = LEGAL_DOCS[key] || LEGAL_DOCS.terms;
    document.getElementById("legal-title").textContent = doc.title;
    document.getElementById("legal-content").innerHTML = doc.html;
    openModal("legal-modal");
  }

  // ---------- Wire Event Listeners ----------
  document.querySelectorAll(".side-link[data-view], .pill-btn[data-view]").forEach(function (btn) {
    btn.addEventListener("click", function () { switchView(btn.getAttribute("data-view")); });
  });

  document.getElementById("menu-toggle-btn").addEventListener("click", function () { setSidebarOpen(true); });
  document.getElementById("sidebar-scrim").addEventListener("click", function () { setSidebarOpen(false); });

  document.getElementById("category-select").addEventListener("change", function (ev) {
    state.filter = ev.target.value;
    switchView("explore");
    document.querySelectorAll(".filter-chip").forEach(function (ch) {
      ch.classList.toggle("active", ch.getAttribute("data-filter") === state.filter);
    });
    renderGrid();
  });

  document.getElementById("search-input").addEventListener("input", function (ev) {
    state.search = ev.target.value;
    if (state.view === "watch" || state.view === "profile" || state.view === "settings") {
      switchView("explore");
    } else {
      renderGrid();
    }
  });

  document.querySelectorAll(".filter-chip").forEach(function (chip) {
    chip.addEventListener("click", function () {
      state.filter = chip.getAttribute("data-filter");
      document.querySelectorAll(".filter-chip").forEach(function (c) { c.classList.remove("active"); });
      chip.classList.add("active");
      renderGrid();
    });
  });

  // Notifications Popover
  document.getElementById("notif-btn").addEventListener("click", function (ev) {
    ev.stopPropagation();
    var pop = document.getElementById("notif-popover");
    pop.hidden = !pop.hidden;
  });
  document.addEventListener("click", function () {
    var pop = document.getElementById("notif-popover");
    if (pop) pop.hidden = true;
  });

  // Watch View Buttons
  document.getElementById("watch-back-btn").addEventListener("click", function () { switchView("home"); });
  document.getElementById("watch-fav-btn").addEventListener("click", function () { toggleFav(state.watchItem); });
  document.getElementById("watch-download-btn").addEventListener("click", function () {
    if (state.watchItem) openDownloadModal(state.watchItem);
  });
  document.getElementById("watch-upgrade-btn").addEventListener("click", function () { openModal("upgrade-modal"); });
  document.getElementById("watch-share-btn").addEventListener("click", function () {
    var text = "Watch " + (state.watchItem ? state.watchItem.title : "DMXplay") + " on DMXplay — https://www.dmxplay.site/";
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () { toast("Link copied to clipboard!"); });
    } else {
      toast(text);
    }
  });
  document.getElementById("watch-desc-toggle").addEventListener("click", function (ev) {
    var box = document.getElementById("watch-desc-box");
    var collapsed = box.classList.toggle("collapsed");
    ev.target.textContent = collapsed ? "Show more" : "Show less";
  });

  // Review Form
  document.getElementById("review-form").addEventListener("submit", async function (ev) {
    ev.preventDefault();
    if (!state.watchItem) return;
    var text = document.getElementById("review-text").value.trim();
    if (!text) return;
    var name = document.getElementById("reviewer-name").value.trim() ||
      (state.user && (state.user.displayName || state.user.email)) || "Viewer";

    saveLocalReview(state.watchItem.id, { name: name, rating: state.rating, text: text, time: "Just now" });
    if (window.DMXFirebase && window.DMXFirebase.currentUser()) {
      await window.DMXFirebase.postReview(state.watchItem.id, state.rating, text);
    }
    document.getElementById("review-text").value = "";
    toast("Comment posted!");
    loadAndRenderReviews(state.watchItem);
  });

  // Auth Modal & User Buttons
  document.getElementById("topbar-user-btn").addEventListener("click", function () {
    if (state.user) switchView("profile");
    else openModal("auth-modal");
  });
  document.getElementById("profile-signin-btn").addEventListener("click", function () { openModal("auth-modal"); });
  document.getElementById("profile-upgrade-btn").addEventListener("click", function () { openModal("upgrade-modal"); });
  document.getElementById("profile-signout-btn").addEventListener("click", async function () {
    if (window.DMXFirebase) await window.DMXFirebase.signOut();
    toast("Signed out of DMXplay");
  });
  document.getElementById("dl-upgrade-btn").addEventListener("click", function () {
    closeModal("download-modal");
    openModal(state.user ? "upgrade-modal" : "auth-modal");
  });
  document.getElementById("upgrade-signin-btn").addEventListener("click", function () {
    closeModal("upgrade-modal");
    openModal("auth-modal");
  });

  document.querySelectorAll(".auth-tab").forEach(function (tab) {
    tab.addEventListener("click", function () {
      state.authMode = tab.getAttribute("data-auth-tab");
      document.querySelectorAll(".auth-tab").forEach(function (t) { t.classList.remove("active"); });
      tab.classList.add("active");
      var isSignUp = state.authMode === "signup";
      document.getElementById("auth-name-field").hidden = !isSignUp;
      document.getElementById("auth-submit-btn").textContent = isSignUp ? "Create Account" : "Sign In";
      document.getElementById("auth-forgot-btn").hidden = isSignUp;
      document.getElementById("auth-error").hidden = true;
      document.getElementById("auth-success").hidden = true;
    });
  });

  document.getElementById("auth-form").addEventListener("submit", async function (ev) {
    ev.preventDefault();
    var errEl = document.getElementById("auth-error");
    var okEl = document.getElementById("auth-success");
    errEl.hidden = true;
    okEl.hidden = true;

    var email = document.getElementById("auth-email").value.trim();
    var pass = document.getElementById("auth-password").value;
    var name = document.getElementById("auth-name").value.trim();
    var btn = document.getElementById("auth-submit-btn");
    btn.disabled = true;

    try {
      if (!window.DMXFirebase) throw new Error("Firebase is still loading. Please try again.");
      if (state.authMode === "signup") {
        await window.DMXFirebase.signUpEmail(name, email, pass);
        toast("Account created! Verification email sent.");
      } else {
        await window.DMXFirebase.signInEmail(email, pass);
        toast("Welcome back to DMXplay!");
      }
      closeModal("auth-modal");
    } catch (e) {
      errEl.textContent = e.message || "Authentication failed.";
      errEl.hidden = false;
    } finally {
      btn.disabled = false;
    }
  });

  document.getElementById("auth-forgot-btn").addEventListener("click", async function () {
    var errEl = document.getElementById("auth-error");
    var okEl = document.getElementById("auth-success");
    errEl.hidden = true;
    okEl.hidden = true;
    var email = document.getElementById("auth-email").value.trim();
    if (!email) {
      errEl.textContent = "Enter your email address above first to receive a reset link.";
      errEl.hidden = false;
      return;
    }
    try {
      await window.DMXFirebase.resetPassword(email);
      okEl.textContent = "Password reset link sent to " + email;
      okEl.hidden = false;
    } catch (e) {
      errEl.textContent = e.message || "Could not send reset email.";
      errEl.hidden = false;
    }
  });

  document.getElementById("google-signin-btn").addEventListener("click", async function () {
    var errEl = document.getElementById("auth-error");
    errEl.hidden = true;
    try {
      if (!window.DMXFirebase) throw new Error("Firebase is still loading. Please try again.");
      await window.DMXFirebase.signInGoogle();
      closeModal("auth-modal");
      toast("Signed in with Google!");
    } catch (e) {
      errEl.textContent = e.message || "Google sign-in failed.";
      errEl.hidden = false;
    }
  });

  // Custom Stream URL Modal
  document.getElementById("open-custom-stream-btn").addEventListener("click", function () { openModal("custom-stream-modal"); });
  document.getElementById("settings-stream-btn").addEventListener("click", function () { openModal("custom-stream-modal"); });
  document.getElementById("custom-stream-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var url = document.getElementById("custom-stream-url").value.trim();
    var title = document.getElementById("custom-stream-title-input").value.trim() || "Custom Web Stream";
    if (!url) return;
    closeModal("custom-stream-modal");
    openWatchPage({
      id: "custom-" + Date.now(),
      title: title,
      type: "movie",
      year: "Live",
      duration: "Stream",
      rating: 5.0,
      badge: "URL",
      genres: ["Direct Stream"],
      desc: "Playing direct stream from " + url,
      poster: CATALOG[0].poster,
      streamUrl: url,
      cast: [],
      sizes: { p360: "N/A", p460: "N/A", p720: "N/A", p1080: "N/A", p2160: "N/A" }
    });
  });

  // Settings Toggles
  var prefAuto = document.getElementById("pref-autoplay");
  var prefTheater = document.getElementById("pref-theater");
  var autoToggle = document.getElementById("autoplay-toggle");
  prefAuto.checked = state.prefs.autoplay !== false;
  autoToggle.checked = prefAuto.checked;
  prefTheater.checked = Boolean(state.prefs.theater);

  prefAuto.addEventListener("change", function () {
    state.prefs.autoplay = prefAuto.checked;
    autoToggle.checked = prefAuto.checked;
    saveJson(PREFS_KEY, state.prefs);
  });
  autoToggle.addEventListener("change", function () {
    state.prefs.autoplay = autoToggle.checked;
    prefAuto.checked = autoToggle.checked;
    saveJson(PREFS_KEY, state.prefs);
  });
  prefTheater.addEventListener("change", function () {
    state.prefs.theater = prefTheater.checked;
    saveJson(PREFS_KEY, state.prefs);
  });

  // Legal Links
  document.querySelectorAll("[data-legal]").forEach(function (btn) {
    btn.addEventListener("click", function () { openLegalModal(btn.getAttribute("data-legal")); });
  });

  // Modal Close Buttons & Backdrop Click
  [
    ["auth-close-btn", "auth-modal"],
    ["dl-close-btn", "download-modal"],
    ["upgrade-close-btn", "upgrade-modal"],
    ["actor-close-btn", "actor-modal"],
    ["custom-close-btn", "custom-stream-modal"],
    ["legal-close-btn", "legal-modal"]
  ].forEach(function (pair) {
    var b = document.getElementById(pair[0]);
    var m = document.getElementById(pair[1]);
    if (b && m) b.addEventListener("click", function () { closeModal(pair[1]); });
    if (m) m.addEventListener("click", function (ev) { if (ev.target === m) closeModal(pair[1]); });
  });

  // Initial Render
  renderStarPicker();
  renderHero(CATALOG[0]);
  renderContinueWatching();
  renderGrid();
  updateTierUI();
})();
