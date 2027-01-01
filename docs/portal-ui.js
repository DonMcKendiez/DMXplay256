/* DMXplay Multi-Page Portal Shell, Universal Player & Page Controllers */
(function () {
  "use strict";

  var APK_URL = "https://github.com/DonMcKendiez/DMXplay256/releases/latest/download/DMXplay-latest.apk";
  var API = window.DMXPortalApi;
  var currentHls = null;

  var NAV_ITEMS = [
    { group: "Discover", items: [
      { id: "home", href: "./index.html", label: "Home", icon: '<path d="M3 10.5 12 3l9 7.5"/><path d="M5 10v10a1 1 0 0 0 1 1h4v-6h4v6h4a1 1 0 0 0 1-1V10"/>' },
      { id: "movies", href: "./movies.html", label: "Movies", icon: '<rect x="2" y="4" width="20" height="16" rx="2"/><path d="M7 4v16M17 4v16M2 12h20"/>' },
      { id: "series", href: "./series.html", label: "Series", icon: '<rect x="3" y="7" width="18" height="13" rx="2"/><path d="m8 3 4 4 4-4"/>' },
      { id: "nollywood", href: "./nollywood.html", label: "Nollywood Hub", icon: '<polygon points="5 3 19 12 5 21 5 3"/>' },
      { id: "music", href: "./music.html", label: "Music & Lyrics", icon: '<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>' },
      { id: "live-tv", href: "./live-tv.html", label: "Live TV", icon: '<rect x="2" y="7" width="20" height="14" rx="2"/><circle cx="12" cy="14" r="2"/><path d="M16 3l-4 4-4-4"/>' },
      { id: "search", href: "./search.html", label: "Search", icon: '<circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/>' }
    ]},
    { group: "Community & App", items: [
      { id: "chats", href: "./chats.html", label: "Chats", icon: '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>' },
      { id: "inbox", href: "./inbox.html", label: "Encrypted Inbox", icon: '<rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/>' },
      { id: "downloads", href: "./downloads.html", label: "Downloads & APK", icon: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/>' },
      { id: "playstore", href: "./playstore.html", label: "Google Play", icon: '<polygon points="6 3 20 12 6 21 6 3"/>' }
    ]},
    { group: "Account", items: [
      { id: "account", href: "./account.html", label: "Account", icon: '<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>' },
      { id: "settings", href: "./settings.html", label: "Settings", icon: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.604.852.997 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/>' }
    ]}
  ];

  var TAB_ITEMS = [
    { id: "home", href: "./index.html", label: "Home", icon: '<path d="M3 10.5 12 3l9 7.5"/><path d="M5 10v10a1 1 0 0 0 1 1h4v-6h4v6h4a1 1 0 0 0 1-1V10"/>' },
    { id: "movies", href: "./movies.html", label: "Movies", icon: '<rect x="2" y="4" width="20" height="16" rx="2"/><path d="M7 4v16M17 4v16M2 12h20"/>' },
    { id: "series", href: "./series.html", label: "Series", icon: '<rect x="3" y="7" width="18" height="13" rx="2"/><path d="m8 3 4 4 4-4"/>' },
    { id: "music", href: "./music.html", label: "Music", icon: '<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>' },
    { id: "live-tv", href: "./live-tv.html", label: "Live TV", icon: '<rect x="2" y="7" width="20" height="14" rx="2"/><circle cx="12" cy="14" r="2"/><path d="M16 3l-4 4-4-4"/>' }
  ];

  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c];
    });
  }

  function showToast(msg) {
    var existing = document.querySelector(".dmx-toast");
    if (existing) existing.remove();
    var el = document.createElement("div");
    el.className = "dmx-toast";
    el.setAttribute("role", "status");
    el.textContent = msg;
    document.body.appendChild(el);
    setTimeout(function () { if (el.parentNode) el.remove(); }, 3200);
  }

  function svgIcon(inner) {
    return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + inner + '</svg>';
  }

  var PLAY_GLYPH = '<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M8 5v14l11-7z"/></svg>';

  function prefersReducedMotion() {
    return !!(window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches);
  }

  function mountShell(pageId) {
    var content = document.getElementById("page-content");
    if (!content) return;

    var shell = document.createElement("div");
    shell.className = "dmx-shell";

    var navHtml = NAV_ITEMS.map(function (grp) {
      var links = grp.items.map(function (it) {
        var active = it.id === pageId ? " active" : "";
        return '<a class="dmx-nav-link' + active + '" href="' + it.href + '"' + (active ? ' aria-current="page"' : "") + '>' + svgIcon(it.icon) + '<span>' + esc(it.label) + '</span></a>';
      }).join("");
      return '<div class="dmx-nav-group-label">' + esc(grp.group) + '</div><nav class="dmx-nav" aria-label="' + esc(grp.group) + '">' + links + '</nav>';
    }).join("");

    var tabsHtml = TAB_ITEMS.map(function (it) {
      var active = it.id === pageId ? " active" : "";
      return '<a class="dmx-tab' + active + '" href="' + it.href + '"' + (active ? ' aria-current="page"' : "") + '>' + svgIcon(it.icon) + '<span>' + esc(it.label) + '</span></a>';
    }).join("");

    shell.innerHTML =
      '<div class="dmx-scrim" id="dmx-scrim" hidden></div>' +
      '<aside class="dmx-sidebar" id="dmx-sidebar" aria-label="Main navigation">' +
        '<a class="dmx-brand" href="./index.html">' +
          '<img class="dmx-brand-mark" src="./assets/favicon.png" alt="">' +
          '<span class="dmx-brand-text"><span class="dmx-brand-name">DMXplay</span><span class="dmx-brand-sub">Entertainment Portal</span></span>' +
        '</a>' +
        navHtml +
        '<div class="dmx-sidebar-cta">' +
          '<span class="dmx-sidebar-note">Get the mobile app</span>' +
          '<a class="btn btn-primary btn-sm btn-block" href="' + APK_URL + '">Download Android APK</a>' +
          '<a class="btn btn-glass btn-sm btn-block" href="./playstore.html">Google Play Status</a>' +
        '</div>' +
      '</aside>' +
      '<div class="dmx-main">' +
        '<header class="dmx-topbar">' +
          '<div class="dmx-topbar-left">' +
            '<button type="button" class="dmx-menu-btn" id="dmx-menu-btn" aria-label="Open navigation" aria-controls="dmx-sidebar" aria-expanded="false">' + svgIcon('<line x1="4" y1="7" x2="20" y2="7"/><line x1="4" y1="12" x2="20" y2="12"/><line x1="4" y1="17" x2="20" y2="17"/>') + '</button>' +
            '<form class="dmx-search-form" id="dmx-global-search" role="search">' +
              svgIcon('<circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/>') +
              '<input type="search" id="dmx-global-search-input" placeholder="Search movies, series, Nollywood, music, Live TV..." aria-label="Search DMXplay">' +
            '</form>' +
          '</div>' +
          '<div class="dmx-topbar-right">' +
            '<span class="dmx-region-pill" id="dmx-region-pill">Region: ' + esc(API.getRegion()) + '</span>' +
            '<a class="dmx-account-pill" id="dmx-account-pill" href="./account.html">' +
              '<span class="dmx-avatar-dot" id="dmx-avatar-dot">D</span>' +
              '<span id="dmx-account-label">Sign In</span>' +
            '</a>' +
          '</div>' +
        '</header>' +
        '<main class="dmx-content" id="dmx-main-slot"></main>' +
        '<div class="exoclick-slot" id="exoclick-banner-slot" aria-label="Advertisement"></div>' +
        '<footer class="dmx-footer">' +
          '<div class="dmx-footer-brand">' +
            '<strong>DMXplay</strong>' +
            '<span>Your Ultimate Entertainment Portal — movies, series, Nollywood, music with synced lyrics and live TV, from KendiesData Technologies Inc.</span>' +
          '</div>' +
          '<div class="dmx-footer-links">' +
            '<a href="./movies.html">Movies</a>' +
            '<a href="./series.html">Series</a>' +
            '<a href="./music.html">Music</a>' +
            '<a href="./live-tv.html">Live TV</a>' +
            '<a href="./nollywood.html">Nollywood</a>' +
            '<a href="./chats.html">Chats</a>' +
            '<a href="./downloads.html">Download App</a>' +
            '<a href="./settings.html">API Settings</a>' +
          '</div>' +
          '<div class="dmx-footer-meta">&copy; ' + new Date().getFullYear() + ' KendiesData Technologies Inc.</div>' +
        '</footer>' +
      '</div>' +
      '<nav class="dmx-tabbar" aria-label="Quick navigation">' + tabsHtml + '</nav>';

    var slot = shell.querySelector("#dmx-main-slot");
    content.parentNode.insertBefore(shell, content);
    slot.appendChild(content);
    content.hidden = false;

    // Mobile drawer
    var sidebar = shell.querySelector("#dmx-sidebar");
    var scrim = shell.querySelector("#dmx-scrim");
    var menuBtn = shell.querySelector("#dmx-menu-btn");
    function setDrawer(open) {
      sidebar.classList.toggle("open", open);
      scrim.hidden = !open;
      menuBtn.setAttribute("aria-expanded", open ? "true" : "false");
    }
    menuBtn.addEventListener("click", function () { setDrawer(!sidebar.classList.contains("open")); });
    scrim.addEventListener("click", function () { setDrawer(false); });
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape" && sidebar.classList.contains("open")) setDrawer(false);
    });

    // Global Search routing
    var qParam = new URLSearchParams(window.location.search).get("q") || "";
    var searchInput = shell.querySelector("#dmx-global-search-input");
    if (qParam) searchInput.value = qParam;
    shell.querySelector("#dmx-global-search").addEventListener("submit", function (e) {
      e.preventDefault();
      var q = searchInput.value.trim();
      if (!q) return;
      window.location.href = "./search.html?q=" + encodeURIComponent(q);
    });

    // Sync Firebase auth pill when ready
    function bindAuth() {
      if (!window.DMXFirebase) return;
      window.DMXFirebase.onAuthChange(function (user) {
        var lbl = document.getElementById("dmx-account-label");
        var dot = document.getElementById("dmx-avatar-dot");
        if (!lbl || !dot) return;
        if (user) {
          var name = user.displayName || (user.email ? user.email.split("@")[0] : "Member");
          lbl.textContent = name;
          dot.textContent = name.charAt(0).toUpperCase();
        } else {
          lbl.textContent = "Sign In";
          dot.textContent = "D";
        }
      });
    }
    if (window.DMXFirebase) bindAuth();
    else window.addEventListener("dmx-firebase-ready", bindAuth, { once: true });

    // Initialize ExoClick with hybrid Android WebView guard
    if (window.DMXExoClick && typeof window.DMXExoClick.init === "function") {
      try { window.DMXExoClick.init(); } catch (_) {}
    }
  }

  function cardMeta(item) {
    if (item.type === "music") return item.artist || "YouTube Music";
    if (item.type === "iptv") return item.group || "Live TV";
    if (item.type === "nollywood") return (item.channel || "Nollywood") + " • " + (item.duration || "Full");
    var genre = item.genre || (Array.isArray(item.genres) ? item.genres.join(", ") : "");
    return [item.year, genre].filter(Boolean).join(" • ");
  }

  function renderCard(item, variant) {
    var cls = "dmx-card" + (variant ? " " + variant : "");
    var badge = item.type === "iptv" ? "LIVE" : item.type === "nollywood" ? "NOLLYWOOD" : item.type === "music" ? (item.duration || "MUSIC") : (item.type === "series" ? "SERIES" : "MOVIE");
    var poster = item.poster || "./assets/favicon.png";
    var rating = item.rating ? '<span class="dmx-card-rating">★ ' + esc(item.rating) + '</span>' : "";
    return '<button type="button" class="' + cls + '" data-item-id="' + esc(item.id) + '">' +
      '<div class="dmx-card-media">' +
        '<img src="' + esc(poster) + '" alt="" loading="lazy" onerror="this.onerror=null;this.src=\'./assets/favicon.png\'">' +
        '<span class="dmx-card-badge">' + esc(badge) + '</span>' +
        rating +
        '<span class="dmx-card-play" aria-hidden="true"><span>' + PLAY_GLYPH + '</span></span>' +
      '</div>' +
      '<div class="dmx-card-body">' +
        '<div class="dmx-card-title">' + esc(item.title) + '</div>' +
        '<div class="dmx-card-meta">' + esc(cardMeta(item)) + '</div>' +
      '</div>' +
    '</button>';
  }

  function bindGridClicks(container, items) {
    if (!container) return;
    var map = new Map();
    items.forEach(function (it) { map.set(String(it.id), it); });
    container.querySelectorAll("[data-item-id]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        var it = map.get(btn.getAttribute("data-item-id"));
        if (it) openItemModal(it);
      });
    });
  }

  function renderSkeletons(container, count) {
    if (!container) return;
    container.innerHTML = new Array(count || 8).fill('<div class="dmx-skel"></div>').join("");
  }

  function destroyHls() {
    if (currentHls) {
      try { currentHls.destroy(); } catch (_) {}
      currentHls = null;
    }
  }

  function attachHlsOrVideo(videoEl, url) {
    destroyHls();
    if (/\.m3u8/i.test(url) && window.Hls && window.Hls.isSupported()) {
      currentHls = new window.Hls();
      currentHls.loadSource(url);
      currentHls.attachMedia(videoEl);
      currentHls.on(window.Hls.Events.MANIFEST_PARSED, function () {
        videoEl.play().catch(function () {});
      });
    } else {
      videoEl.src = url;
      videoEl.play().catch(function () {});
    }
  }

  function ensureHlsScript(cb) {
    if (window.Hls) return cb();
    var s = document.createElement("script");
    s.src = "https://cdn.jsdelivr.net/npm/hls.js@1.5.17/dist/hls.min.js";
    s.onload = cb;
    s.onerror = cb;
    document.head.appendChild(s);
  }

  async function openItemModal(item) {
    API.recordHistory(item);
    var old = document.querySelector(".dmx-modal-backdrop");
    if (old) { destroyHls(); old.remove(); }

    var previousFocus = document.activeElement;
    var fav = API.isFavorite(item.id);
    var backdrop = document.createElement("div");
    backdrop.className = "dmx-modal-backdrop";
    var metaBits = [item.year, item.genre || (Array.isArray(item.genres) ? item.genres.join(", ") : ""), item.rating ? "★ " + item.rating : "", item.source].filter(Boolean);
    backdrop.innerHTML =
      '<div class="dmx-modal" role="dialog" aria-modal="true" aria-label="' + esc(item.title) + '">' +
        '<button type="button" class="dmx-modal-close" aria-label="Close">&times;</button>' +
        '<div class="dmx-stage" id="dmx-modal-stage" style="border-radius:0;border:0;margin:0;">' +
          '<img src="' + esc(item.backdrop || item.poster || "./assets/favicon.png") + '" alt="" style="width:100%;height:100%;object-fit:cover;opacity:0.42;filter:blur(22px) saturate(1.25);transform:scale(1.15);">' +
          '<div style="position:absolute;text-align:center;padding:20px;">' +
            '<div style="font-size:0.9rem;color:#e2e8f0;margin-bottom:10px;">Resolving best stream source...</div>' +
          '</div>' +
        '</div>' +
        '<div class="dmx-modal-body">' +
          '<div style="display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:12px;">' +
            '<div>' +
              '<h2 style="margin:0;font-family:var(--dmx-font-display);font-size:1.4rem;letter-spacing:-0.02em;">' + esc(item.title) + '</h2>' +
              '<div style="color:var(--muted);font-size:0.86rem;margin-top:4px;">' + esc(metaBits.join(" • ")) + '</div>' +
            '</div>' +
            '<div style="display:flex;gap:8px;flex-wrap:wrap;">' +
              '<button type="button" class="btn btn-glass btn-sm" id="dmx-fav-btn">' + (fav ? "Saved" : "Save Favourite") + '</button>' +
              '<a class="btn btn-primary btn-sm" href="./downloads.html">Download in App</a>' +
            '</div>' +
          '</div>' +
          '<p style="color:#cbd5e1;font-size:0.92rem;margin:14px 0 0;line-height:1.6;">' + esc(item.description || item.artist || item.group || "Stream free on DMXplay.") + '</p>' +
          (item.type === "music" ? '<div id="dmx-lyrics-box" style="margin-top:18px;padding:14px;border-radius:14px;background:rgba(4,8,20,0.8);border:1px solid var(--border);max-height:220px;overflow-y:auto;white-space:pre-wrap;font-size:0.86rem;color:#cbd5e1;">Loading synced lyrics from LRCLIB...</div>' : '') +
        '</div>' +
      '</div>';

    document.body.appendChild(backdrop);
    document.body.style.overflow = "hidden";

    function close() {
      destroyHls();
      if (window.DMXYouTubePlayer && window.DMXYouTubePlayer.destroyActive) window.DMXYouTubePlayer.destroyActive();
      document.body.style.overflow = "";
      backdrop.remove();
      document.removeEventListener("keydown", onKey);
      if (previousFocus && previousFocus.focus) previousFocus.focus();
    }
    function onKey(e) {
      if (e.key === "Escape") close();
      if (e.key === "Tab") {
        var focusables = backdrop.querySelectorAll("button, a[href], input, video, audio");
        if (!focusables.length) return;
        var first = focusables[0];
        var last = focusables[focusables.length - 1];
        if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
        else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
      }
    }
    backdrop.querySelector(".dmx-modal-close").addEventListener("click", close);
    backdrop.addEventListener("click", function (e) { if (e.target === backdrop) close(); });
    document.addEventListener("keydown", onKey);
    backdrop.querySelector(".dmx-modal-close").focus();

    backdrop.querySelector("#dmx-fav-btn").addEventListener("click", function (e) {
      var added = API.toggleFavorite(item);
      e.currentTarget.textContent = added ? "Saved" : "Save Favourite";
      showToast(added ? "Added to Favourites" : "Removed from Favourites");
    });

    // Resolve stream
    var stage = backdrop.querySelector("#dmx-modal-stage");
    var stream = await API.resolveStream(item);
    if (!backdrop.parentNode) return;

    if (stream.kind === "youtube") {
      var mountYt = function () {
        if (window.DMXYouTubePlayer && typeof window.DMXYouTubePlayer.mount === "function") {
          window.DMXYouTubePlayer.mount(stage, {
            videoId: stream.videoId,
            title: item.title,
            subtitle: item.artist || item.source || "YouTube",
            poster: item.backdrop || item.poster || "",
            badge: item.type === "nollywood" ? "NOLLYWOOD" : (item.type === "music" ? "MUSIC VIDEO" : (stream.isTrailer ? "TRAILER" : "YOUTUBE HD"))
          });
        } else {
          stage.innerHTML = '<iframe referrerpolicy="strict-origin-when-cross-origin" src="https://www.youtube-nocookie.com/embed/' + encodeURIComponent(stream.videoId) + '?autoplay=1&rel=0&playsinline=1&enablejsapi=1&origin=' + encodeURIComponent(window.location.origin) + '" allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen title="' + esc(item.title) + '"></iframe>';
        }
      };
      if (window.DMXYouTubePlayer) mountYt();
      else {
        var ys = document.createElement("script");
        ys.src = "./yt-player.js";
        ys.onload = mountYt;
        ys.onerror = mountYt;
        document.head.appendChild(ys);
      }
    } else if (stream.kind === "audio") {
      stage.innerHTML =
        '<div class="dmx-modal-audio">' +
          '<img src="' + esc(item.poster || "./assets/favicon.png") + '" alt="">' +
          '<div class="dmx-modal-audio-info">' +
            '<strong>' + esc(item.title) + '</strong>' +
            '<span>' + esc([item.artist, item.album].filter(Boolean).join(" • ") || "Audio preview") + '</span>' +
            '<audio controls autoplay src="' + esc(stream.url) + '"></audio>' +
            '<span style="font-size:0.76rem;">30-second preview streamed directly from iTunes</span>' +
          '</div>' +
        '</div>';
    } else if (stream.kind === "hls" || stream.kind === "mp4") {
      stage.innerHTML = '<video id="dmx-modal-video" controls playsinline></video>';
      var v = stage.querySelector("#dmx-modal-video");
      if (stream.kind === "hls") ensureHlsScript(function () { attachHlsOrVideo(v, stream.url); });
      else { v.src = stream.url; v.play().catch(function () {}); }
    } else {
      stage.innerHTML =
        '<img src="' + esc(item.backdrop || item.poster || "./assets/favicon.png") + '" alt="" style="width:100%;height:100%;object-fit:cover;opacity:0.32;filter:blur(24px) saturate(1.2);transform:scale(1.15);">' +
        '<div style="position:absolute;text-align:center;max-width:460px;padding:20px;">' +
          '<div style="font-weight:700;margin-bottom:8px;">Direct browser stream unavailable</div>' +
          '<div style="font-size:0.84rem;color:#cbd5e1;margin-bottom:14px;line-height:1.6;">' + (item.type === "movie" || item.type === "series"
            ? "This title plays in the DMXplay Android app. You can also browse its details here, or add an optional TMDB key in Settings to unlock trailers."
            : "Connect your Live Media API Worker or add an optional TMDB key in Settings for trailers &amp; full streaming — or watch instantly in the Android app.") + '</div>' +
          '<div style="display:flex;gap:8px;justify-content:center;flex-wrap:wrap;">' +
            '<a class="btn btn-primary btn-sm" href="./downloads.html">Get Android App</a>' +
            '<a class="btn btn-glass btn-sm" href="./settings.html">Open API Settings</a>' +
          '</div>' +
        '</div>';
    }

    if (item.type === "music") {
      var lyrBox = backdrop.querySelector("#dmx-lyrics-box");
      var lyr = await API.fetchLyrics(item.title, item.artist);
      if (lyrBox) {
        if (lyr && (lyr.plainLyrics || lyr.syncedLyrics)) {
          var text = lyr.plainLyrics || lyr.syncedLyrics.replace(/\[\d{1,3}:\d{2}(?:\.\d{1,3})?\]/g, "");
          lyrBox.textContent = text.trim() + "\n\n— " + lyr.source;
        } else {
          lyrBox.textContent = "No lyrics found on LRCLIB for this track.";
        }
      }
    }
  }

  function setSourceBadge(id, text, state) {
    var el = document.getElementById(id);
    if (!el) return;
    el.textContent = text;
    el.className = "dmx-source-pill" + (state === "warn" ? " warn" : state === "err" ? " err" : "");
  }

  function renderPersonCard(person) {
    var initials = String(person.name || "?")
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map(function (p) { return p.charAt(0).toUpperCase(); })
      .join("");
    var media = person.avatar
      ? '<img src="' + esc(person.avatar) + '" alt="" loading="lazy">'
      : esc(initials);
    return '<button type="button" class="dmx-person-card" data-person-name="' + esc(person.name) + '" style="--person-accent:' + esc(person.accent || "#38bdf8") + ';">' +
      '<div class="dmx-person-avatar"><div class="dmx-person-avatar-inner">' + media + '</div></div>' +
      '<div class="dmx-person-name">' + esc(person.name) + '</div>' +
      '<div class="dmx-person-sub">' + esc(person.subtitle || "") + '</div>' +
    '</button>';
  }

  function bindPersonClicks(container, onPick) {
    if (!container) return;
    container.querySelectorAll("[data-person-name]").forEach(function (btn) {
      btn.addEventListener("click", function () {
        var name = btn.getAttribute("data-person-name") || "";
        if (onPick) onPick(name);
        else if (name) window.location.href = "./search.html?q=" + encodeURIComponent(name);
      });
    });
  }

  // ---- Hero Spotlight ----
  var heroState = { items: [], index: 0, timer: null };

  function heroPill(text, cls) {
    return '<span class="dmx-hero-pill' + (cls ? " " + cls : "") + '">' + esc(text) + '</span>';
  }

  function renderHero(index) {
    var item = heroState.items[index];
    if (!item) return;
    heroState.index = index;
    var bg = document.getElementById("hero-bg");
    var title = document.getElementById("hero-title");
    var desc = document.getElementById("hero-desc");
    var meta = document.getElementById("hero-meta");
    var poster = document.getElementById("hero-poster");
    var posterImg = document.getElementById("hero-poster-img");
    var playBtn = document.getElementById("hero-play-btn");
    var img = item.backdrop || item.poster || "";
    if (bg && img) bg.src = img;
    if (posterImg && item.poster) posterImg.src = item.poster;
    if (poster) poster.hidden = !item.poster;
    if (title) title.textContent = item.title;
    if (desc) desc.textContent = item.description || "Stream free on DMXplay.";
    if (meta) {
      var genre = item.genre || (Array.isArray(item.genres) ? item.genres.join(" • ") : "");
      meta.innerHTML = [
        item.year ? heroPill(item.year) : "",
        genre ? heroPill(genre) : "",
        item.rating ? heroPill("★ " + item.rating, "gold") : "",
        heroPill(item.type === "series" ? "Series" : "Feature Film")
      ].filter(Boolean).join("");
    }
    if (playBtn) playBtn.onclick = function () { openItemModal(item); };
    document.querySelectorAll(".dmx-hero-dot").forEach(function (dot, i) {
      dot.classList.toggle("active", i === index);
      dot.setAttribute("aria-current", i === index ? "true" : "false");
    });
  }

  function initHero(items, sourceLabel) {
    var dots = document.getElementById("hero-dots");
    var sourceText = document.getElementById("hero-source-text");
    var eyebrow = document.getElementById("hero-source");
    if (sourceText) sourceText.textContent = "Spotlight • " + (sourceLabel || "DMXplay");
    if (eyebrow && sourceLabel) eyebrow.title = sourceLabel;
    heroState.items = (items || []).slice(0, 5);
    if (!heroState.items.length) return;

    if (dots) {
      dots.innerHTML = heroState.items.map(function (it, i) {
        return '<button type="button" class="dmx-hero-dot" aria-label="Show spotlight ' + (i + 1) + ': ' + esc(it.title) + '"></button>';
      }).join("");
      dots.querySelectorAll(".dmx-hero-dot").forEach(function (dot, i) {
        dot.addEventListener("click", function () {
          renderHero(i);
          restartHeroTimer();
        });
      });
    }
    renderHero(0);

    if (heroState.items.length > 1 && !prefersReducedMotion()) restartHeroTimer();
    var heroEl = document.getElementById("dmx-hero");
    if (heroEl) {
      heroEl.addEventListener("mouseenter", stopHeroTimer);
      heroEl.addEventListener("mouseleave", restartHeroTimer);
      heroEl.addEventListener("focusin", stopHeroTimer);
      heroEl.addEventListener("focusout", restartHeroTimer);
    }
  }

  function stopHeroTimer() {
    if (heroState.timer) { clearInterval(heroState.timer); heroState.timer = null; }
  }

  function restartHeroTimer() {
    stopHeroTimer();
    if (heroState.items.length < 2 || prefersReducedMotion()) return;
    heroState.timer = setInterval(function () {
      renderHero((heroState.index + 1) % heroState.items.length);
    }, 6500);
  }

  // ---- Page Initializers ----
  async function initHome() {
    var moviesEl = document.getElementById("home-movies");
    var seriesEl = document.getElementById("home-series");
    var nollyEl = document.getElementById("home-nollywood");
    var musicEl = document.getElementById("home-music");
    var tvEl = document.getElementById("home-tv");
    var actorsEl = document.getElementById("home-actors");
    var artistsEl = document.getElementById("home-artists");
    var contWrap = document.getElementById("home-continue-wrap");
    var contEl = document.getElementById("home-continue");

    var history = API.getHistory().slice(0, 6);
    if (history.length > 0 && contWrap && contEl) {
      contWrap.hidden = false;
      contEl.innerHTML = history.map(function (it) { return renderCard(it, "wide"); }).join("");
      bindGridClicks(contEl, history);
    }

    [moviesEl, seriesEl, nollyEl, musicEl, tvEl].forEach(function (el) { renderSkeletons(el, 6); });

    var res = await Promise.all([
      API.getCatalog("movie"),
      API.getCatalog("series"),
      API.getNollywood(),
      API.getMusic(),
      API.getLiveTv(),
      API.getTrendingActors(),
      API.getTrendingArtists()
    ]);

    var movies = res[0].items.slice(0, 12);
    var series = res[1].items.slice(0, 12);
    var nolly = res[2].items.slice(0, 8);
    var music = res[3].items.slice(0, 8);
    var tv = res[4].items.slice(0, 8);
    var actors = res[5].items || [];
    var artists = res[6].items || [];

    // Populate Hero spotlight (falls back to series when movies are unavailable)
    var spotlight = movies.length ? movies : series;
    if (spotlight.length) {
      initHero(spotlight, res[0].items.length ? res[0].source : res[1].source);
      var sourceText = document.getElementById("hero-source-text");
      if (sourceText) sourceText.textContent = "Spotlight • " + (res[0].items.length ? res[0].source : res[1].source);
    } else {
      var fallbackSource = document.getElementById("hero-source-text");
      if (fallbackSource) fallbackSource.textContent = "DMXplay Entertainment Portal";
    }

    if (actorsEl) {
      actorsEl.innerHTML = actors.map(renderPersonCard).join("");
      bindPersonClicks(actorsEl);
    }
    if (artistsEl) {
      artistsEl.innerHTML = artists.map(renderPersonCard).join("");
      bindPersonClicks(artistsEl, function (name) {
        window.location.href = "./music.html?q=" + encodeURIComponent(name);
      });
    }

    moviesEl.innerHTML = movies.length ? movies.map(function (i) { return renderCard(i); }).join("") : '<div class="dmx-empty">Movie catalog is warming up. Open the Movies page to retry.</div>';
    bindGridClicks(moviesEl, movies);
    seriesEl.innerHTML = series.length ? series.map(function (i) { return renderCard(i); }).join("") : '<div class="dmx-empty">Series catalog is warming up. Open the Series page to retry.</div>';
    bindGridClicks(seriesEl, series);
    nollyEl.innerHTML = nolly.map(function (i) { return renderCard(i, "wide"); }).join("");
    bindGridClicks(nollyEl, nolly);
    musicEl.innerHTML = music.map(function (i) { return renderCard(i, "square"); }).join("");
    bindGridClicks(musicEl, music);
    tvEl.innerHTML = tv.length ? tv.map(function (i) { return renderCard(i, "wide"); }).join("") : '<div class="dmx-empty">No live TV channels responded right now. Try switching region on the Live TV page.</div>';
    bindGridClicks(tvEl, tv);
  }

  async function initCatalogPage(kind) {
    var grid = document.getElementById("catalog-grid");
    var actorsEl = document.getElementById("movies-actors");
    var state = { genre: "", decade: "", region: "", mood: "" };

    async function load() {
      renderSkeletons(grid, 12);
      var res = await API.getCatalog(kind, state.genre, {
        decade: state.decade,
        region: state.region,
        mood: state.mood
      });
      setSourceBadge("catalog-source", res.source + " (" + res.items.length + ")", res.items.length ? "ok" : "warn");
      grid.innerHTML = res.items.length ? res.items.map(function (i) { return renderCard(i); }).join("") : '<div class="dmx-empty">No titles match that combination yet. Try clearing a filter, or add an optional TMDB key in Settings for deeper discovery.</div>';
      bindGridClicks(grid, res.items);
    }

    function wireGroup(selector, key) {
      var list = document.querySelectorAll(selector);
      list.forEach(function (c) {
        c.addEventListener("click", function () {
          list.forEach(function (x) { x.classList.remove("active"); });
          c.classList.add("active");
          state[key] = c.getAttribute("data-" + key) || "";
          load();
        });
      });
    }

    wireGroup("[data-genre]", "genre");
    wireGroup("[data-decade]", "decade");
    wireGroup("[data-region]", "region");
    wireGroup("[data-mood]", "mood");

    if (actorsEl) {
      API.getTrendingActors().then(function (r) {
        actorsEl.innerHTML = (r.items || []).map(renderPersonCard).join("");
        bindPersonClicks(actorsEl);
      });
    }
    load();
  }

  async function initNollywood() {
    var grid = document.getElementById("nollywood-grid");
    var chips = document.querySelectorAll("[data-nq]");
    async function load(q) {
      renderSkeletons(grid, 9);
      var res = await API.getNollywood(q);
      setSourceBadge("nollywood-source", res.source + " (" + res.items.length + ")", res.items.length ? "ok" : "warn");
      grid.innerHTML = res.items.length ? res.items.map(function (i) { return renderCard(i, "wide"); }).join("") : '<div class="dmx-empty">No Nollywood titles responded right now. Try another category.</div>';
      bindGridClicks(grid, res.items);
    }
    chips.forEach(function (c) {
      c.addEventListener("click", function () {
        chips.forEach(function (x) { x.classList.remove("active"); });
        c.classList.add("active");
        load(c.getAttribute("data-nq"));
      });
    });
    load(chips.length ? chips[0].getAttribute("data-nq") : "");
  }

  async function initMusic() {
    var grid = document.getElementById("music-grid");
    var artistsEl = document.getElementById("music-artists");
    var form = document.getElementById("music-search-form");
    var input = document.getElementById("music-search-input");
    var initialQ = new URLSearchParams(window.location.search).get("q") || "";

    async function load(q) {
      renderSkeletons(grid, 10);
      var res = await API.getMusic(q);
      setSourceBadge("music-source", res.source + " (" + res.items.length + ")", res.items.length ? "ok" : "warn");
      grid.innerHTML = res.items.length ? res.items.map(function (i) { return renderCard(i, "square"); }).join("") : '<div class="dmx-empty">No tracks matched that search. Try another artist or genre.</div>';
      bindGridClicks(grid, res.items);
    }
    if (artistsEl) {
      API.getTrendingArtists().then(function (r) {
        artistsEl.innerHTML = (r.items || []).map(renderPersonCard).join("");
        bindPersonClicks(artistsEl, function (name) {
          if (input) input.value = name;
          load(name);
        });
      });
    }
    if (form) {
      form.addEventListener("submit", function (e) { e.preventDefault(); load(input.value.trim()); });
    }
    document.querySelectorAll("[data-mq]").forEach(function (c) {
      c.addEventListener("click", function () {
        document.querySelectorAll("[data-mq]").forEach(function (x) { x.classList.remove("active"); });
        c.classList.add("active");
        input.value = c.getAttribute("data-mq");
        load(input.value);
      });
    });
    if (initialQ && input) input.value = initialQ;
    load(initialQ);
  }

  async function initLiveTv() {
    var grid = document.getElementById("tv-grid");
    var countrySel = document.getElementById("tv-country");
    var stage = document.getElementById("tv-stage");
    var nowTitle = document.getElementById("tv-now-title");
    if (countrySel) countrySel.value = API.getRegion();

    function playChannel(ch) {
      if (nowTitle) nowTitle.textContent = ch.title + " • " + (ch.group || "Live TV");
      stage.innerHTML = '<video id="tv-live-video" controls playsinline></video>';
      var v = document.getElementById("tv-live-video");
      ensureHlsScript(function () { attachHlsOrVideo(v, ch.streamUrl); });
    }

    async function load(cc) {
      renderSkeletons(grid, 12);
      var res = await API.getLiveTv(cc);
      setSourceBadge("tv-source", res.source + " (" + res.items.length + " channels)", res.items.length ? "ok" : "err");
      if (!res.items.length) {
        grid.innerHTML = '<div class="dmx-empty">No streams returned for this country right now. Try selecting US, GB, or NG.</div>';
        return;
      }
      grid.innerHTML = res.items.map(function (i) { return renderCard(i, "wide"); }).join("");
      grid.querySelectorAll("[data-item-id]").forEach(function (btn, idx) {
        btn.addEventListener("click", function () { playChannel(res.items[idx]); });
      });
    }

    if (countrySel) countrySel.addEventListener("change", function () { load(countrySel.value); });
    load(countrySel ? countrySel.value : API.getRegion());
  }

  async function initSearch() {
    var q = new URLSearchParams(window.location.search).get("q") || "";
    var titleEl = document.getElementById("search-heading");
    var grid = document.getElementById("search-grid");
    var input = document.getElementById("dmx-global-search-input");
    var requestVersion = 0;
    var debounceTimer = null;

    async function runSearch(value) {
      var term = String(value || "").trim().slice(0, 120);
      var version = ++requestVersion;
      if (term.length < 2) {
        titleEl.textContent = "Search DMXplay";
        setSourceBadge("search-source", "Ready", "ok");
        grid.innerHTML = '<div class="dmx-empty">Enter at least 2 characters to search movies, series, music, and Nollywood.</div>';
        return;
      }
      titleEl.textContent = 'Results for "' + term + '"';
      renderSkeletons(grid, 12);
      try {
        var results = await Promise.all([
          API.searchMoviesAndSeries(term),
          API.getMusic(term),
          API.getNollywood(term)
        ]);
        if (version !== requestVersion) return;
        var all = [].concat(results[0], results[1].items.slice(0, 8), results[2].items.slice(0, 6));
        setSourceBadge("search-source", all.length + " matches found", all.length ? "ok" : "warn");
        grid.innerHTML = all.length ? all.map(function (i) { return renderCard(i, i.type === "nollywood" ? "wide" : i.type === "music" ? "square" : ""); }).join("") : '<div class="dmx-empty">No results matched "' + esc(term) + '". Try another title or add an optional TMDB key in Settings.</div>';
        bindGridClicks(grid, all);
      } catch (_) {
        if (version !== requestVersion) return;
        setSourceBadge("search-source", "Search unavailable", "warn");
        grid.innerHTML = '<div class="dmx-empty">Search is temporarily unavailable. Please try again.</div>';
      }
    }

    if (input) {
      input.value = q;
      input.addEventListener("input", function () {
        clearTimeout(debounceTimer);
        var term = input.value.trim().slice(0, 120);
        debounceTimer = setTimeout(function () {
          var nextUrl = new URL(window.location.href);
          if (term) nextUrl.searchParams.set("q", term);
          else nextUrl.searchParams.delete("q");
          window.history.replaceState(null, "", nextUrl);
          runSearch(term);
        }, 320);
      });
    }
    await runSearch(q);
  }

  function initAccount() {
    var signedOut = document.getElementById("acc-signed-out");
    var signedIn = document.getElementById("acc-signed-in");
    var favGrid = document.getElementById("acc-favorites");
    var histGrid = document.getElementById("acc-history");
    var statusEl = document.getElementById("acc-status");

    function renderLibrary() {
      var favs = API.getFavorites();
      var hist = API.getHistory();
      favGrid.innerHTML = favs.length ? favs.map(function (i) { return renderCard(i); }).join("") : '<div class="dmx-empty">No saved favourites yet. Tap Save Favourite on any title.</div>';
      bindGridClicks(favGrid, favs);
      histGrid.innerHTML = hist.length ? hist.map(function (i) { return renderCard(i, "wide"); }).join("") : '<div class="dmx-empty">Your recently opened titles will appear here.</div>';
      bindGridClicks(histGrid, hist);
    }
    renderLibrary();

    function bind() {
      if (!window.DMXFirebase) return;
      window.DMXFirebase.onAuthChange(function (user, tier) {
        if (user) {
          signedOut.hidden = true;
          signedIn.hidden = false;
          document.getElementById("acc-name").textContent = user.displayName || user.email || "DMXplay Member";
          document.getElementById("acc-email").textContent = user.email || "";
          document.getElementById("acc-tier").textContent = tier && tier.isPremium ? tier.planName : "Free Tier";
        } else {
          signedOut.hidden = false;
          signedIn.hidden = true;
        }
      });

      document.getElementById("acc-google-btn").addEventListener("click", async function () {
        statusEl.textContent = "Opening Google Sign-In...";
        try { await window.DMXFirebase.signInGoogle(); statusEl.textContent = ""; showToast("Signed in with Google!"); }
        catch (err) { statusEl.textContent = err.message; }
      });

      document.getElementById("acc-email-form").addEventListener("submit", async function (e) {
        e.preventDefault();
        var email = document.getElementById("acc-in-email").value.trim();
        var pass = document.getElementById("acc-in-pass").value;
        var isSignup = e.submitter && e.submitter.id === "acc-signup-btn";
        statusEl.textContent = isSignup ? "Creating account..." : "Signing in...";
        try {
          if (isSignup) await window.DMXFirebase.signUpEmail(email.split("@")[0], email, pass);
          else await window.DMXFirebase.signInEmail(email, pass);
          statusEl.textContent = "";
          showToast(isSignup ? "Account created!" : "Signed in!");
        } catch (err) {
          statusEl.textContent = err.message;
        }
      });

      document.getElementById("acc-signout-btn").addEventListener("click", async function () {
        await window.DMXFirebase.signOut();
        showToast("Signed out");
      });
    }
    if (window.DMXFirebase) bind();
    else window.addEventListener("dmx-firebase-ready", bind, { once: true });
  }

  function initSettings() {
    var cfg = API.getConfig();
    var workerEl = document.getElementById("set-worker-url");
    var tmdbEl = document.getElementById("set-tmdb-key");
    var regionEl = document.getElementById("set-region");
    var autoEl = document.getElementById("set-autoplay");
    var healthEl = document.getElementById("set-health-list");

    workerEl.value = cfg.customWorkerUrl;
    tmdbEl.value = cfg.tmdbKey;
    regionEl.value = cfg.regionOverride;
    autoEl.checked = cfg.autoplay;

    async function runProbe() {
      healthEl.innerHTML = '<div style="color:var(--muted);font-size:0.88rem;">Testing live endpoints...</div>';
      var report = await API.probeAllApis();
      healthEl.innerHTML = Object.keys(report).map(function (k) {
        var row = report[k];
        var cls = row.ok ? "" : (row.status === "OPTIONAL" ? " warn" : " err");
        var label = row.status || (row.ok ? "ONLINE" : "FALLBACK");
        return '<div class="dmx-setting-row">' +
          '<div><strong>' + esc(row.label) + '</strong><div style="color:var(--muted);font-size:0.8rem;">' + esc(row.detail) + '</div></div>' +
          '<span class="dmx-source-pill' + cls + '">' + label + '</span>' +
        '</div>';
      }).join("");
    }

    document.getElementById("set-save-btn").addEventListener("click", function () {
      API.setConfig({
        workerUrl: workerEl.value.trim(),
        tmdbKey: tmdbEl.value.trim(),
        region: regionEl.value,
        autoplay: autoEl.checked
      });
      var pill = document.getElementById("dmx-region-pill");
      if (pill) pill.textContent = "Region: " + API.getRegion();
      showToast("Settings saved & re-testing APIs");
      runProbe();
    });

    document.getElementById("set-probe-btn").addEventListener("click", runProbe);
    runProbe();
  }

  document.addEventListener("DOMContentLoaded", function () {
    var page = document.body.getAttribute("data-page") || "home";
    mountShell(page);
    switch (page) {
      case "home": initHome(); break;
      case "movies": initCatalogPage("movie"); break;
      case "series": initCatalogPage("series"); break;
      case "nollywood": initNollywood(); break;
      case "music": initMusic(); break;
      case "live-tv": initLiveTv(); break;
      case "search": initSearch(); break;
      case "account": initAccount(); break;
      case "settings": initSettings(); break;
      default: break;
    }
  });
})();
