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

  // Live catalog populated strictly from DMXCatalogAPI (zero demo / stand-in titles)
  var CATALOG = [];

  var state = {
    view: "home",
    filter: "all",
    search: "",
    currentItem: null,
    watchItem: null,
    rating: 5,
    authMode: "signin",
    user: null,
    tier: { isPremium: false, planId: "free", planName: "Free Tier", lifetime: false, expiresAtMillis: 0 },
    hls: null,
    hideTimer: null,
    prefs: loadJson(PREFS_KEY, { autoplay: true, theater: false }),
    latestVersion: "",
    loadingCatalog: true,
    workerOnline: false,
    searchResults: null,
    searchTimer: null,
    currentAudio: null,
    audioPausedByVideo: false,
    ytAudioPlayer: null,
    ytAudioReady: false,
    ytPendingVideoId: "",
    ytProgressTimer: null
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
      settings: document.getElementById("view-settings"),
      chats: document.getElementById("view-chats")
    };

    var isDiscovery = viewName === "home" || viewName === "explore" || viewName === "favorites";
    if (views.discovery) views.discovery.hidden = !isDiscovery;
    if (views.watch) views.watch.hidden = viewName !== "watch";
    if (views.profile) views.profile.hidden = viewName !== "profile";
    if (views.settings) views.settings.hidden = viewName !== "settings";
    if (views.chats) views.chats.hidden = viewName !== "chats";

    if (viewName !== "watch") pauseVideo();

    if (viewName === "home") {
      state.filter = "all";
      updateHead("For You", "Recommended for your region • IMDb, Live TV & YouTube Music");
    } else if (viewName === "explore") {
      state.filter = "all";
      updateHead("Explore Live Catalog", "IMDb, MovieBox, Castle, Live TV & YouTube Music synced live");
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

  // ---------- Synchronized Blurred-Edge Hero Carousel & Unified Promos ----------
  var PROMO_DISMISS_KEY = "dmxplay_dismissed_promos_v1";
  var DEFAULT_PROMOS = [
    {
      id: "dmx_hd_pass",
      title: "Unlock Ad-Free HD & Unlimited Downloads",
      subtitle: "Upgrade to DMXplay Premium for 1080p streaming, instant offline saves, and zero interruptions on Web & Android.",
      badge: "SPECIAL OFFER",
      accentHex: "#38bdf8",
      placement: "ALL",
      priority: 120,
      ctaLabel: "View Plans",
      ctaTarget: "subscription",
      promoCode: "DMXHD",
      active: true,
      platform: "all"
    },
    {
      id: "dmx_android_apk",
      title: "Get DMXplay on Android for Free Offline Downloads",
      subtitle: "Watch movies, anime, live TV & music even without data using the official DMXplay Android app.",
      badge: "ANDROID APP",
      accentHex: "#22d3ee",
      placement: "BANNER",
      priority: 95,
      ctaLabel: "Download APK",
      ctaTarget: "download_apk",
      active: true,
      platform: "web"
    },
    {
      id: "dmx_live_tv_web",
      title: "100+ Global Live TV Channels Streaming Free",
      subtitle: "Jump straight into live news, general TV, and entertainment HLS broadcasts directly in your browser.",
      badge: "PROMO",
      accentHex: "#60a5fa",
      placement: "HERO",
      priority: 85,
      ctaLabel: "Watch Live TV",
      ctaTarget: "live_tv",
      active: true,
      platform: "web"
    }
  ];

  var heroState = { slides: [], index: 0, timer: null, hovered: false, transitioning: false };
  var promoState = { list: DEFAULT_PROMOS.slice(), activeModal: null, didAutoOpenModal: false };

  function loadDismissedPromos() {
    var raw = loadJson(PROMO_DISMISS_KEY, []);
    return Array.isArray(raw) ? raw : [];
  }

  function promoVersionKey(p) {
    return String(p.id || "") + "_" + String((p.updatedAt && p.updatedAt.seconds) || 1) + "_" + String(p.priority || 0);
  }

  function isPromoDismissed(p) {
    var set = loadDismissedPromos();
    return set.indexOf(p.id) !== -1 || set.indexOf(promoVersionKey(p)) !== -1;
  }

  function dismissPromo(p) {
    if (!p) return;
    var set = loadDismissedPromos();
    if (set.indexOf(p.id) === -1) set.push(p.id);
    var vk = promoVersionKey(p);
    if (set.indexOf(vk) === -1) set.push(vk);
    saveJson(PROMO_DISMISS_KEY, set);
    renderPromosUi();
    rebuildHeroSlides();
  }

  function promoEligible(p) {
    if (!p || !p.active || !p.title || !p.ctaLabel) return false;
    var plat = String(p.platform || "all").toLowerCase();
    if (plat !== "all" && plat !== "web") return false;
    var now = Date.now();
    if (p.startsAtMillis && now < Number(p.startsAtMillis)) return false;
    if (p.endsAtMillis && now > Number(p.endsAtMillis)) return false;
    return true;
  }

  function matchesPlacement(p, target) {
    var pl = String(p.placement || "ALL").toUpperCase();
    return pl === "ALL" || pl === target;
  }

  function mergePromos(remoteList) {
    var byId = {};
    (Array.isArray(remoteList) ? remoteList : []).forEach(function (p) {
      if (promoEligible(p)) byId[p.id] = p;
    });
    DEFAULT_PROMOS.forEach(function (d) {
      if (!byId[d.id] && promoEligible(d)) byId[d.id] = d;
    });
    promoState.list = Object.keys(byId).map(function (k) { return byId[k]; })
      .sort(function (a, b) { return Number(b.priority || 0) - Number(a.priority || 0); });
    renderPromosUi();
    rebuildHeroSlides();
    maybeAutoOpenPromoModal();
  }

  function handlePromoAction(promo) {
    var target = String((promo && promo.ctaTarget) || "explore").trim();
    if (/^subscription$/i.test(target)) {
      openModal("upgrade-modal");
    } else if (/^download_apk$/i.test(target)) {
      window.open("https://github.com/DonMcKendiez/DMXplay256/releases/latest/download/DMXplay-latest.apk", "_blank", "noopener,noreferrer");
    } else if (/^live_tv$/i.test(target)) {
      state.filter = "iptv";
      switchView("home");
    } else if (/^music$/i.test(target)) {
      state.filter = "music";
      switchView("home");
    } else if (/^explore$/i.test(target) || /^watch_party$/i.test(target)) {
      switchView("explore");
    } else if (/^play_title:/i.test(target)) {
      var id = target.split(":")[1];
      var hit = CATALOG.find(function (c) { return String(c.id) === String(id); });
      if (hit) openWatchOrAudio(hit); else switchView("explore");
    } else if (/^https:\/\//i.test(target)) {
      window.open(target, "_blank", "noopener,noreferrer");
    } else {
      openModal("upgrade-modal");
    }
  }

  function openPromoModal(promo) {
    if (!promo) return;
    promoState.activeModal = promo;
    var modal = document.getElementById("promo-offer-modal");
    if (!modal) return;
    var card = modal.querySelector(".promo-modal-card");
    if (card && promo.accentHex) card.style.setProperty("--promo-accent", promo.accentHex);
    var img = document.getElementById("promo-modal-img");
    if (img) {
      if (promo.imageUrl) { img.src = promo.imageUrl; img.hidden = false; }
      else { img.hidden = true; img.src = ""; }
    }
    var badge = document.getElementById("promo-modal-badge");
    if (badge) badge.textContent = String(promo.badge || "SPECIAL OFFER").toUpperCase();
    var title = document.getElementById("promo-modal-title");
    if (title) title.textContent = promo.title;
    var sub = document.getElementById("promo-modal-subtitle");
    if (sub) sub.textContent = promo.subtitle || "";
    var codeBtn = document.getElementById("promo-modal-code-btn");
    var codeTxt = document.getElementById("promo-modal-code-text");
    if (codeBtn && codeTxt) {
      if (promo.promoCode) {
        codeTxt.textContent = promo.promoCode;
        codeBtn.hidden = false;
        codeBtn.onclick = function () {
          if (navigator.clipboard) navigator.clipboard.writeText(promo.promoCode).catch(function () {});
          toast("Promo code " + promo.promoCode + " copied");
        };
      } else {
        codeBtn.hidden = true;
      }
    }
    var cta = document.getElementById("promo-modal-cta-btn");
    if (cta) {
      cta.textContent = promo.ctaLabel || "Explore";
      cta.onclick = function () {
        dismissPromo(promo);
        closeModal("promo-offer-modal");
        handlePromoAction(promo);
      };
    }
    var dis = document.getElementById("promo-modal-dismiss-btn");
    if (dis) dis.onclick = function () { dismissPromo(promo); closeModal("promo-offer-modal"); };
    var cls = document.getElementById("promo-modal-close-btn");
    if (cls) cls.onclick = function () { dismissPromo(promo); closeModal("promo-offer-modal"); };
    openModal("promo-offer-modal");
  }

  function maybeAutoOpenPromoModal() {
    if (promoState.didAutoOpenModal || state.isPremium) return;
    var m = promoState.list.find(function (p) { return matchesPlacement(p, "MODAL") && !isPromoDismissed(p); });
    if (!m) return;
    promoState.didAutoOpenModal = true;
    setTimeout(function () {
      if (state.view === "home" && !document.querySelector(".modal-backdrop:not([hidden])")) {
        openPromoModal(m);
      }
    }, 2600);
  }

  function renderPromosUi() {
    var slot = document.getElementById("promo-banner-slot");
    var strip = document.getElementById("promo-cards-strip");
    var eligible = promoState.list.filter(function (p) { return matchesPlacement(p, "BANNER") && !isPromoDismissed(p); });
    if (slot) {
      clearNode(slot);
      if (eligible.length) {
        var top = eligible[0];
        var card = el("div", "promo-banner-card");
        if (top.accentHex) card.style.setProperty("--promo-accent", top.accentHex);
        var meta = el("div", "promo-banner-meta");
        var head = el("div", "promo-banner-head");
        head.appendChild(el("span", "promo-badge-pill", String(top.badge || "PROMO").toUpperCase()));
        if (top.promoCode) head.appendChild(el("span", "frosted-pill", "Code: " + top.promoCode));
        meta.appendChild(head);
        meta.appendChild(el("strong", "", top.title));
        meta.appendChild(el("p", "", top.subtitle));
        var actions = el("div", "promo-banner-actions");
        var cta = el("button", "btn btn-primary btn-sm", top.ctaLabel);
        cta.type = "button";
        cta.addEventListener("click", function (ev) { ev.stopPropagation(); handlePromoAction(top); });
        var xBtn = el("button", "promo-dismiss-btn", "×");
        xBtn.type = "button";
        xBtn.setAttribute("aria-label", "Dismiss promo");
        xBtn.addEventListener("click", function (ev) { ev.stopPropagation(); dismissPromo(top); });
        actions.appendChild(cta);
        actions.appendChild(xBtn);
        card.appendChild(meta);
        card.appendChild(actions);
        card.addEventListener("click", function () { openPromoModal(top); });
        slot.appendChild(card);
        slot.hidden = false;
      } else {
        slot.hidden = true;
      }
    }
    if (strip) {
      clearNode(strip);
      var rest = eligible.slice(1);
      if (rest.length) {
        rest.forEach(function (p) {
          var b = el("button", "promo-mini-card");
          b.type = "button";
          if (p.accentHex) b.style.setProperty("--promo-accent", p.accentHex);
          var topWrap = el("div", "");
          topWrap.appendChild(el("span", "promo-badge-pill", String(p.badge || "PROMO").toUpperCase()));
          topWrap.appendChild(el("h4", "", p.title));
          topWrap.appendChild(el("p", "", p.subtitle));
          var foot = el("span", "promo-code-copy", p.ctaLabel + " →");
          b.appendChild(topWrap);
          b.appendChild(foot);
          b.addEventListener("click", function () { openPromoModal(p); });
          strip.appendChild(b);
        });
        strip.hidden = false;
      } else {
        strip.hidden = true;
      }
    }
  }

  function applyHeroSlideContent(slide) {
    if (!slide) return;
    var hero = document.getElementById("hero-banner");
    var halo = document.getElementById("hero-border-halo");
    var img = document.getElementById("hero-img");
    var titleEl = document.getElementById("hero-title");
    var descEl = document.getElementById("hero-desc");
    var tags = document.getElementById("hero-tags");
    var badgePill = document.getElementById("hero-badge-pill");
    var heroWatchBtn = document.getElementById("hero-watch-btn");
    var heroDlBtn = document.getElementById("hero-download-btn");
    var heroMoreBtn = document.getElementById("hero-more-btn");

    if (hero) hero.style.setProperty("--hero-border-tint", slide.borderTint || "rgba(56, 189, 248, 0.45)");
    if (slide.poster) {
      if (img) { img.src = slide.poster; img.alt = slide.title || ""; }
      if (halo) halo.src = slide.poster;
    }
    if (titleEl) titleEl.textContent = slide.title || "";
    if (descEl) descEl.textContent = slide.desc || "";
    if (badgePill) badgePill.textContent = slide.isPromo ? (slide.badge || "PROMO") : "Now Popular";

    if (tags) {
      clearNode(tags);
      if (slide.isPromo) {
        tags.appendChild(el("span", "frosted-pill", "DMXplay Promo"));
        if (slide.promoCode) tags.appendChild(el("span", "frosted-pill", "Code: " + slide.promoCode));
      } else {
        (slide.genres || []).forEach(function (g) { tags.appendChild(el("span", "frosted-pill", g)); });
        if (slide.rating) tags.appendChild(el("span", "frosted-pill", "★ " + Number(slide.rating).toFixed(1)));
      }
    }

    if (heroWatchBtn) {
      var labelEl = heroWatchBtn.querySelector("span") || heroWatchBtn;
      if (slide.isPromo) {
        labelEl.textContent = slide.ctaLabel || "Explore";
        heroWatchBtn.onclick = function () { handlePromoAction(slide.rawPromo); };
      } else {
        var isHeroUpcoming = Boolean(window.DMXCatalogAPI && window.DMXCatalogAPI.isFutureRelease(slide.releaseDate, slide.year, slide.releaseStatus));
        labelEl.textContent = isHeroUpcoming ? "Watch Trailer" : "Watch Now";
        heroWatchBtn.onclick = function () { openWatchPage(slide.rawItem); };
      }
    }
    if (heroDlBtn) {
      if (slide.isPromo) {
        heroDlBtn.hidden = true;
      } else {
        var up = Boolean(window.DMXCatalogAPI && window.DMXCatalogAPI.isFutureRelease(slide.releaseDate, slide.year, slide.releaseStatus));
        heroDlBtn.hidden = up;
        heroDlBtn.onclick = function () { openDownloadModal(slide.rawItem); };
      }
    }
    if (heroMoreBtn) {
      heroMoreBtn.onclick = function () {
        if (slide.isPromo) openPromoModal(slide.rawPromo);
        else toggleFav(slide.rawItem);
      };
    }
    renderHeroDots();
  }

  function renderHeroDots() {
    var wrap = document.getElementById("hero-dots");
    if (!wrap) return;
    clearNode(wrap);
    if (heroState.slides.length <= 1) return;
    heroState.slides.forEach(function (_, idx) {
      var dot = el("button", "hero-dot" + (idx === heroState.index ? " is-active" : ""));
      dot.type = "button";
      dot.setAttribute("aria-label", "Go to hero slide " + (idx + 1));
      dot.addEventListener("click", function () { transitionHeroTo(idx); });
      wrap.appendChild(dot);
    });
  }

  function transitionHeroTo(targetIdx) {
    if (!heroState.slides.length || heroState.transitioning) return;
    var nextIdx = ((targetIdx % heroState.slides.length) + heroState.slides.length) % heroState.slides.length;
    if (nextIdx === heroState.index) return;
    var hero = document.getElementById("hero-banner");
    var nextImg = document.getElementById("hero-img-next");
    var halo = document.getElementById("hero-border-halo");
    var nextSlide = heroState.slides[nextIdx];
    heroState.transitioning = true;
    if (hero && nextSlide.borderTint) hero.style.setProperty("--hero-border-tint", nextSlide.borderTint);
    if (nextImg && nextSlide.poster) nextImg.src = nextSlide.poster;
    if (halo && nextSlide.poster) halo.src = nextSlide.poster;
    if (hero) hero.classList.add("is-transitioning");

    setTimeout(function () {
      heroState.index = nextIdx;
      state.currentItem = nextSlide.rawItem || state.currentItem;
      applyHeroSlideContent(nextSlide);
      if (hero) hero.classList.remove("is-transitioning");
      heroState.transitioning = false;
    }, 660);
  }

  function startHeroAutoScroll() {
    if (heroState.timer) clearInterval(heroState.timer);
    heroState.timer = setInterval(function () {
      if (heroState.hovered || document.hidden || state.view !== "home" || heroState.slides.length <= 1) return;
      transitionHeroTo(heroState.index + 1);
    }, 5200);
  }

  function rebuildHeroSlides() {
    var mediaSlides = CATALOG.filter(function (c) { return c.type === "movie" || c.type === "series"; })
      .slice(0, 5)
      .map(function (item) {
        return {
          id: item.id,
          isPromo: false,
          title: item.title,
          desc: item.desc,
          poster: item.poster,
          genres: item.genres,
          rating: item.rating,
          releaseDate: item.releaseDate,
          releaseStatus: item.releaseStatus,
          year: item.year,
          borderTint: "rgba(56, 189, 248, 0.48)",
          rawItem: item
        };
      });
    var heroPromos = promoState.list
      .filter(function (p) { return matchesPlacement(p, "HERO") && !isPromoDismissed(p); })
      .slice(0, 2)
      .map(function (p, idx) {
        var fallbackPoster = (mediaSlides[idx] && mediaSlides[idx].poster) || "./assets/logo.png";
        return {
          id: "promo_" + p.id,
          isPromo: true,
          title: p.title,
          desc: p.subtitle,
          poster: p.imageUrl || fallbackPoster,
          badge: p.badge,
          promoCode: p.promoCode,
          ctaLabel: p.ctaLabel,
          borderTint: p.accentHex || "#38bdf8",
          rawPromo: p
        };
      });
    var combined = [];
    mediaSlides.forEach(function (ms, i) {
      combined.push(ms);
      if (i === 1 && heroPromos[0]) combined.push(heroPromos[0]);
      if (i === 3 && heroPromos[1]) combined.push(heroPromos[1]);
    });
    if (mediaSlides.length < 2) combined = combined.concat(heroPromos);
    if (!combined.length && CATALOG.length) combined.push({ id: CATALOG[0].id, isPromo: false, title: CATALOG[0].title, desc: CATALOG[0].desc, poster: CATALOG[0].poster, genres: CATALOG[0].genres, rating: CATALOG[0].rating, borderTint: "rgba(56,189,248,0.48)", rawItem: CATALOG[0] });
    heroState.slides = combined;
    if (heroState.index >= combined.length) heroState.index = 0;
    if (combined.length) {
      applyHeroSlideContent(combined[heroState.index]);
      startHeroAutoScroll();
    }
  }

  function renderHero(item) {
    if (!item) return;
    state.currentItem = item;
    rebuildHeroSlides();
  }

  function renderContinueWatching() {
    var list = document.getElementById("continue-list");
    if (!list) return;
    clearNode(list);
    var hist = loadJson(HISTORY_KEY, []);
    var items = hist.length ? hist.slice(0, 3) : CATALOG.filter(function (c) { return c.type !== "music"; }).slice(0, 3).map(function (c) {
      return { id: c.id, title: c.title, poster: c.poster, sub: c.duration + " • Live" };
    });

    if (!items.length) {
      list.appendChild(el("p", "muted-small", "Live feed loading…"));
      return;
    }

    items.forEach(function (entry) {
      var btn = el("button", "continue-item");
      btn.type = "button";
      var img = el("img");
      img.src = entry.poster || "./assets/logo.png";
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
        if (found) openWatchOrAudio(found);
      });
      list.appendChild(btn);
    });
  }

  var SIGNALS_KEY = "dmxplay_user_signals_v1";
  function loadSignals() {
    return loadJson(SIGNALS_KEY, { likes: {}, watches: {}, searches: [] });
  }
  function recordSignalWatch(item, completion) {
    if (!item || !item.id) return;
    var s = loadSignals();
    var cur = s.watches[item.id] || { count: 0, maxComp: 0, lastMs: 0, genres: item.genres || [] };
    cur.count += 1;
    cur.maxComp = Math.max(cur.maxComp, Number(completion || 0.2));
    cur.lastMs = Date.now();
    cur.genres = item.genres || cur.genres;
    s.watches[item.id] = cur;
    saveJson(SIGNALS_KEY, s);
  }
  function rankForYou(items) {
    var s = loadSignals();
    var now = Date.now();
    var scored = items.map(function (it, idx) {
      var score = Number(it.rating || 4.0) * 6;
      if (it.regionBoost) score += 14;
      if (isFav(it.id)) score += 18;
      var w = s.watches[it.id];
      if (w) {
        score += w.maxComp * 22;
        if (w.count > 1) score += Math.min(12, (w.count - 1) * 4);
      }
      var recency = (now - (w ? w.lastMs : now)) / 86400000;
      if (w && recency < 7) score += (7 - recency);
      var qMatch = (s.searches || []).some(function (t) {
        return t && String(it.title || "").toLowerCase().indexOf(t) !== -1;
      });
      if (qMatch) score += 15;
      // Mild diversity slot jitter so feed stays fresh
      score += (idx % 5 === 0 ? 5 : 0);
      return { it: it, score: score };
    });
    scored.sort(function (a, b) { return b.score - a.score; });
    return scored.map(function (x) { return x.it; });
  }

  function getFilteredItems() {
    var pool = state.searchResults !== null ? state.searchResults : CATALOG;
    var q = state.search.trim().toLowerCase();
    var filtered = pool.filter(function (item) {
      if (state.filter === "favorites" && !isFav(item.id)) return false;
      if (state.filter !== "all" && state.filter !== "favorites" && item.type !== state.filter) return false;
      if (!q || state.searchResults !== null) return true;
      var hay = (item.title + " " + (item.artist || "") + " " + item.desc + " " + (item.genres || []).join(" ")).toLowerCase();
      return hay.indexOf(q) !== -1;
    });
    return state.filter === "all" && state.searchResults === null ? rankForYou(filtered) : filtered;
  }

  function renderSkeletonGrid(grid) {
    for (var i = 0; i < 8; i++) {
      var sk = el("div", "media-card skeleton-card");
      grid.appendChild(sk);
    }
  }

  function renderGrid() {
    var grid = document.getElementById("media-grid");
    var empty = document.getElementById("empty-msg");
    if (!grid) return;
    clearNode(grid);

    if (state.loadingCatalog && !CATALOG.length) {
      if (empty) empty.hidden = true;
      renderSkeletonGrid(grid);
      return;
    }

    var items = getFilteredItems();
    if (empty) {
      empty.hidden = items.length > 0;
      var emptyTitle = document.getElementById("empty-title");
      var emptyDesc = document.getElementById("empty-desc");
      if (!items.length && emptyTitle && emptyDesc) {
        if (state.filter === "favorites") {
          emptyTitle.textContent = "No favourites yet";
          emptyDesc.textContent = "Tap the heart on any live movie, series, anime, TV channel, or song.";
        } else if (state.search.trim()) {
          emptyTitle.textContent = "No live matches for \"" + state.search.trim() + "\"";
          emptyDesc.textContent = "Try a different title or reload the live catalogs.";
        } else {
          emptyTitle.textContent = "Live catalog temporarily unreachable";
          emptyDesc.textContent = "Check your connection or configure your Cloudflare API Worker URL in Settings.";
        }
      }
    }

    items.forEach(function (item) {
      var cardClass = "media-card" + (item.type === "music" ? " is-music" : "") + (item.type === "iptv" ? " is-iptv" : "");
      var card = el("article", cardClass);
      card.tabIndex = 0;
      var img = el("img");
      img.src = item.poster || "./assets/logo.png";
      img.alt = item.title;
      img.loading = "lazy";
      img.onerror = function () { this.src = "./assets/logo.png"; };
      var scrim = el("div", "media-card-scrim");
      var isCardUpcoming = Boolean(window.DMXCatalogAPI && window.DMXCatalogAPI.isFutureRelease(item.releaseDate, item.year, item.releaseStatus));
      var badgeText = isCardUpcoming ? "COMING SOON" : (item.badge || item.type.toUpperCase());
      var badge = el("span", "card-badge" + (item.isLive ? " is-live" : "") + (isCardUpcoming ? " is-upcoming" : ""), badgeText);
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
      if (item.type === "music") {
        meta.appendChild(el("span", "", (item.artist || "Music") + " • " + item.duration));
      } else if (item.type === "iptv") {
        meta.appendChild(el("span", "live-dot-label", "● LIVE"));
        meta.appendChild(el("span", "", (item.genres && item.genres[1]) || "TV"));
      } else {
        meta.appendChild(el("span", "star", "★ " + Number(item.rating || 4.5).toFixed(1)));
        meta.appendChild(el("span", "", item.year + " • " + item.duration));
      }
      info.appendChild(meta);

      card.appendChild(img);
      card.appendChild(scrim);
      card.appendChild(badge);
      card.appendChild(favBtn);
      card.appendChild(info);

      card.addEventListener("click", function () { openWatchOrAudio(item); });
      card.addEventListener("keydown", function (ev) {
        if (ev.key === "Enter" || ev.key === " ") {
          ev.preventDefault();
          openWatchOrAudio(item);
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

  function clearYouTubeEmbed() {
    var iframe = document.getElementById("yt-embed-iframe");
    if (iframe) {
      iframe.hidden = true;
      iframe.src = "";
    }
    if (playerWrap) playerWrap.classList.remove("is-embed-mode");
    if (videoEl) videoEl.hidden = false;
  }

  function mountYouTubeEmbed(embedUrl) {
    destroyHls();
    hidePlayerStatus();
    if (videoEl) {
      try { videoEl.pause(); } catch (_) {}
      videoEl.hidden = true;
    }
    var spinner = document.getElementById("yt-spinner");
    if (spinner) spinner.hidden = true;
    var iframe = document.getElementById("yt-embed-iframe");
    if (iframe) {
      iframe.src = embedUrl;
      iframe.hidden = false;
    }
    if (playerWrap) playerWrap.classList.add("is-embed-mode");
  }

  function pauseVideo() {
    if (videoEl) {
      try { videoEl.pause(); } catch (_) {}
    }
    clearYouTubeEmbed();
    resumeAudioAfterVideo();
  }

  function showPlayerStatus(title, desc) {
    var ov = document.getElementById("yt-status-overlay");
    var t = document.getElementById("yt-status-title");
    var d = document.getElementById("yt-status-desc");
    if (t) t.textContent = title || "";
    if (d) d.textContent = desc || "";
    if (ov) ov.hidden = false;
  }

  function hidePlayerStatus() {
    var ov = document.getElementById("yt-status-overlay");
    if (ov) ov.hidden = true;
  }

  function isAudioCurrentlyPlaying() {
    var audio = document.getElementById("web-audio-player");
    if (state.ytAudioPlayer && state.ytAudioReady) {
      try {
        if (state.ytAudioPlayer.getPlayerState && state.ytAudioPlayer.getPlayerState() === 1) return true;
      } catch (_) {}
    }
    return Boolean(audio && !audio.paused && audio.src);
  }

  function pauseAudioForVideo() {
    if (!isAudioCurrentlyPlaying()) return;
    state.audioPausedByVideo = true;
    var toggleBtn = document.getElementById("mini-audio-toggle-btn");
    if (state.ytAudioPlayer && state.ytAudioReady) {
      try { state.ytAudioPlayer.pauseVideo(); } catch (_) {}
    }
    var audio = document.getElementById("web-audio-player");
    if (audio) { try { audio.pause(); } catch (_) {} }
    if (toggleBtn) toggleBtn.textContent = "▶";
  }

  function resumeAudioAfterVideo() {
    if (!state.audioPausedByVideo) return;
    state.audioPausedByVideo = false;
    var toggleBtn = document.getElementById("mini-audio-toggle-btn");
    if (state.currentAudio && state.currentAudio.videoId && state.ytAudioPlayer && state.ytAudioReady) {
      try { state.ytAudioPlayer.playVideo(); if (toggleBtn) toggleBtn.textContent = "❚❚"; } catch (_) {}
      return;
    }
    var audio = document.getElementById("web-audio-player");
    if (audio && audio.src) {
      audio.play().then(function () { if (toggleBtn) toggleBtn.textContent = "❚❚"; }).catch(function () {});
    }
  }

  function ensureYouTubeAudioBridge(onReadyPlayId) {
    if (state.ytAudioPlayer && state.ytAudioReady) {
      if (onReadyPlayId) state.ytAudioPlayer.loadVideoById(onReadyPlayId);
      return;
    }
    if (onReadyPlayId) state.ytPendingVideoId = onReadyPlayId;
    if (document.getElementById("yt-iframe-api-script")) return;
    var s = document.createElement("script");
    s.id = "yt-iframe-api-script";
    s.src = "https://www.youtube.com/iframe_api";
    document.head.appendChild(s);
    window.onYouTubeIframeAPIReady = function () {
      var target = document.getElementById("yt-audio-bridge");
      if (!target || !window.YT || !window.YT.Player) return;
      state.ytAudioPlayer = new window.YT.Player("yt-audio-bridge", {
        height: "1",
        width: "1",
        videoId: state.ytPendingVideoId || "",
        playerVars: { autoplay: 1, controls: 0, playsinline: 1, modestbranding: 1, rel: 0 },
        events: {
          onReady: function () {
            state.ytAudioReady = true;
            if (state.ytPendingVideoId) {
              var id = state.ytPendingVideoId;
              state.ytPendingVideoId = "";
              state.ytAudioPlayer.loadVideoById(id);
            }
          },
          onStateChange: function (ev) {
            var toggleBtn = document.getElementById("mini-audio-toggle-btn");
            if (ev.data === 1) {
              if (toggleBtn) toggleBtn.textContent = "❚❚";
              startYtAudioProgressTimer();
            } else if (ev.data === 2 || ev.data === 0) {
              if (toggleBtn) toggleBtn.textContent = "▶";
              stopYtAudioProgressTimer();
            }
          }
        }
      });
    };
  }

  function startYtAudioProgressTimer() {
    stopYtAudioProgressTimer();
    var fill = document.getElementById("mini-audio-fill");
    state.ytProgressTimer = setInterval(function () {
      if (!state.ytAudioPlayer || !state.ytAudioReady || !fill) return;
      try {
        var cur = Number(state.ytAudioPlayer.getCurrentTime() || 0);
        var dur = Number(state.ytAudioPlayer.getDuration() || 0);
        if (dur > 0) fill.style.width = Math.min(100, (cur / dur) * 100) + "%";
      } catch (_) {}
    }, 500);
  }

  function stopYtAudioProgressTimer() {
    if (state.ytProgressTimer) {
      clearInterval(state.ytProgressTimer);
      state.ytProgressTimer = null;
    }
  }

  function loadStreamIntoPlayer(url, poster, isRetryViaProxy) {
    destroyHls();
    clearYouTubeEmbed();
    hidePlayerStatus();
    if (!videoEl) return;
    if (poster) videoEl.poster = poster;
    var spinner = document.getElementById("yt-spinner");
    if (!url) {
      if (spinner) spinner.hidden = true;
      showPlayerStatus("Live stream awaiting API Worker", "Deploy api.dmxplay.site (or set your Worker URL in Settings) to play MovieBox & Castle video streams.");
      return;
    }
    pauseAudioForVideo();
    if (spinner) spinner.hidden = false;

    var playTarget = url;
    if (isRetryViaProxy && window.DMXCatalogAPI && !/^https:\/\/api\.dmxplay\.site/i.test(url)) {
      playTarget = window.DMXCatalogAPI.getWorkerBase() + "/api/proxy?url=" + encodeURIComponent(url);
    }

    if (/\.m3u8(\?|$)/i.test(url) && window.Hls && window.Hls.isSupported()) {
      var hls = new window.Hls({ enableWorker: true });
      hls.loadSource(playTarget);
      hls.attachMedia(videoEl);
      state.hls = hls;
      hls.on(window.Hls.Events.MANIFEST_PARSED, function () {
        if (spinner) spinner.hidden = true;
        hidePlayerStatus();
        videoEl.play().catch(function () {});
      });
      hls.on(window.Hls.Events.ERROR, function (_, data) {
        if (data && data.fatal) {
          if (!isRetryViaProxy) {
            loadStreamIntoPlayer(url, poster, true);
          } else {
            if (spinner) spinner.hidden = true;
            showPlayerStatus("Stream unavailable", "This live channel blocked browser playback. Try another channel or configure the CORS API Worker.");
          }
        }
      });
    } else {
      videoEl.src = playTarget;
      videoEl.load();
      videoEl.play().catch(function () {
        if (spinner) spinner.hidden = true;
      });
    }
  }

  // Docked frosted-glass Mini Audio Player Bar driven by exact YouTube Music videoId embed
  function playAudioTrack(item) {
    var bar = document.getElementById("mini-audio-bar");
    var audio = document.getElementById("web-audio-player");
    var art = document.getElementById("mini-audio-art");
    var titleEl = document.getElementById("mini-audio-title");
    var artistEl = document.getElementById("mini-audio-artist");
    var toggleBtn = document.getElementById("mini-audio-toggle-btn");
    var videoBtn = document.getElementById("mini-audio-video-btn");
    if (!bar) return;

    state.currentAudio = item;
    state.audioPausedByVideo = false;
    if (art) art.src = item.poster || "./assets/logo.png";
    if (titleEl) titleEl.textContent = item.title;
    if (artistEl) artistEl.textContent = item.artist || "YouTube Music";
    bar.hidden = false;
    document.body.classList.add("has-mini-audio");

    var vid = item.videoId || (window.DMXCatalogAPI && window.DMXCatalogAPI.extractYouTubeId(item.videoUrl || item.streamUrl));
    if (videoBtn) {
      videoBtn.hidden = !vid;
      videoBtn.onclick = function () {
        if (!vid) return;
        pauseAudioForVideo();
        openWatchPage({
          id: "mv_" + vid,
          title: item.title,
          type: "music",
          year: "Music Video",
          duration: item.duration || "Video",
          rating: item.rating || 4.8,
          badge: "YT MUSIC",
          genres: ["Music Video"],
          desc: item.desc || (item.artist + " • YouTube Music"),
          poster: item.poster,
          trailerUrl: "https://www.youtube.com/watch?v=" + vid,
          cast: [],
          sizes: item.sizes || {}
        });
      };
    }

    if (vid) {
      if (audio) { try { audio.pause(); audio.src = ""; } catch (_) {} }
      if (toggleBtn) toggleBtn.textContent = "❚❚";
      ensureYouTubeAudioBridge(vid);
      recordSignalWatch(item, 0.25);
      recordHistory(item, 0, 0);
      return;
    }

    if (!audio) return;
    var src = item.previewUrl || item.streamUrl;
    if (!src) {
      toast("Track unavailable for \"" + item.title + "\"");
      return;
    }
    audio.src = src;
    audio.play().then(function () {
      if (toggleBtn) toggleBtn.textContent = "❚❚";
    }).catch(function () {
      if (toggleBtn) toggleBtn.textContent = "▶";
    });
    recordSignalWatch(item, 0.2);
    recordHistory(item, 0, 0);
  }

  function openMobileMovieCard(item) {
    var sheet = document.getElementById("mobile-movie-card");
    if (!sheet) {
      openWatchPage(item);
      return;
    }
    var bg = document.getElementById("mmc-bg");
    if (bg) bg.src = item.poster || item.backdrop || "";
    var t = document.getElementById("mmc-title");
    if (t) t.textContent = item.title || "";
    var yl = document.getElementById("mmc-year-line");
    if (yl) yl.textContent = [item.year, item.duration || (item.type === "series" ? "Series" : "HD Feature")].filter(Boolean).join("  |  ");
    var rt = document.getElementById("mmc-rating-text");
    if (rt) rt.textContent = Number(item.rating || 4.7).toFixed(1) + "/5";
    var desc = document.getElementById("mmc-desc");
    if (desc) desc.textContent = item.desc || "No description available for this title.";

    var castArr = (item.cast || []).map(function (c) { return c.name; }).filter(Boolean);
    var castRow = document.getElementById("mmc-cast-row");
    var castTxt = document.getElementById("mmc-cast-text");
    if (castRow && castTxt) {
      castRow.hidden = castArr.length === 0;
      castTxt.textContent = castArr.slice(0, 3).join(", ");
    }

    var genreRow = document.getElementById("mmc-genre-row");
    var genreTxt = document.getElementById("mmc-genre-text");
    if (genreRow && genreTxt) {
      genreRow.hidden = !item.genres || item.genres.length === 0;
      genreTxt.textContent = (item.genres || []).join(", ");
    }

    var chips = document.getElementById("mmc-genre-chips");
    if (chips) {
      clearNode(chips);
      (item.genres || []).forEach(function (g) { chips.appendChild(el("span", "frosted-pill", g)); });
    }

    var castBlock = document.getElementById("mmc-cast-block");
    var castList = document.getElementById("mmc-cast-list");
    if (castBlock && castList) {
      clearNode(castList);
      var hasCast = Array.isArray(item.cast) && item.cast.length > 0;
      castBlock.hidden = !hasCast;
      if (hasCast) {
        item.cast.forEach(function (member) {
          var b = el("button", "cast-card");
          b.type = "button";
          var im = el("img");
          im.src = member.img || "";
          im.alt = member.name || "";
          b.appendChild(im);
          b.appendChild(el("strong", "", member.name || ""));
          b.appendChild(el("span", "", member.role || "Cast"));
          b.addEventListener("click", function () { openActorModal(member); });
          castList.appendChild(b);
        });
      }
    }

    var related = CATALOG.filter(function (c) { return c.id !== item.id && c.type === item.type; }).slice(0, 8);
    var relBlock = document.getElementById("mmc-related-block");
    var relList = document.getElementById("mmc-related-list");
    var updPill = document.getElementById("mmc-updates-pill");
    var updSub = document.getElementById("mmc-updates-sub");
    if (relBlock && relList) {
      clearNode(relList);
      relBlock.hidden = related.length === 0;
      if (updPill) updPill.hidden = related.length === 0;
      if (updSub) updSub.textContent = related.length + " similar titles below";
      related.forEach(function (r) {
        var card = el("button", "mmc-related-card");
        card.type = "button";
        var img = el("img");
        img.src = r.poster || "";
        img.alt = r.title || "";
        card.appendChild(img);
        card.appendChild(el("span", "", r.title || ""));
        card.addEventListener("click", function () { openMobileMovieCard(r); });
        relList.appendChild(card);
      });
    }

    var isFuture = Boolean(window.DMXCatalogAPI && window.DMXCatalogAPI.isFutureRelease(item.releaseDate, item.year, item.releaseStatus));
    var wLbl = document.getElementById("mmc-watch-label");
    if (wLbl) wLbl.textContent = isFuture ? "Watch trailer" : (item.type === "series" ? "Watch Ep 1" : "Watch now");
    var dlBtn = document.getElementById("mmc-download-btn");
    if (dlBtn) {
      dlBtn.hidden = isFuture;
      dlBtn.onclick = function () { openDownloadModal(item); };
    }
    var watchBtn = document.getElementById("mmc-watch-btn");
    if (watchBtn) {
      watchBtn.onclick = function () {
        sheet.hidden = true;
        openWatchPage(item);
      };
    }
    var backBtn = document.getElementById("mmc-back-btn");
    if (backBtn) backBtn.onclick = function () { sheet.hidden = true; };
    var shareBtn = document.getElementById("mmc-share-btn");
    if (shareBtn) {
      shareBtn.onclick = function () {
        var txt = "Watch " + item.title + " on DMXplay: https://dmxplay.site/";
        if (navigator.share) navigator.share({ title: item.title, text: txt, url: "https://dmxplay.site/" }).catch(function () {});
        else if (navigator.clipboard) navigator.clipboard.writeText(txt).then(function () { toast("Share link copied"); }).catch(function () {});
      };
    }
    var favBtn = document.getElementById("mmc-fav-btn");
    if (favBtn) {
      favBtn.textContent = isFav(item.id) ? "Saved" : "Favourite";
      favBtn.onclick = function () {
        toggleFav(item.id);
        favBtn.textContent = isFav(item.id) ? "Saved" : "Favourite";
      };
    }
    var revBtn = document.getElementById("mmc-reviews-btn");
    if (revBtn) {
      revBtn.onclick = function () {
        sheet.hidden = true;
        openWatchPage(item);
      };
    }
    var upBtn = document.getElementById("mmc-upgrade-btn");
    if (upBtn) {
      upBtn.onclick = function () { openModal("upgrade-modal"); };
    }

    sheet.scrollTop = 0;
    sheet.hidden = false;
  }

  function openWatchOrAudio(item) {
    if (!item) return;
    recordSignalWatch(item, 0.2);
    if (item.type === "music") {
      playAudioTrack(item);
      return;
    }
    if (window.innerWidth <= 768) {
      openMobileMovieCard(item);
      return;
    }
    openWatchPage(item);
  }

  function syncWatchFavButton() {
    var btn = document.getElementById("watch-fav-btn");
    var lbl = document.getElementById("watch-fav-label");
    if (!btn || !lbl || !state.watchItem) return;
    var fav = isFav(state.watchItem.id);
    btn.classList.toggle("is-active", fav);
    lbl.textContent = fav ? "Saved" : "Favourite";
  }

  window.DMX_CATALOG_ITEMS = CATALOG;
  window.DMX_OPEN_TITLE_BY_ID = function (id) {
    var hit = CATALOG.find(function (m) { return String(m.id) === String(id); });
    if (hit) openWatchOrAudio(hit);
  };

  function setTrailerModeUi(enabled, item) {
    var dlBtn = document.getElementById("watch-download-btn");
    var upBtn = document.getElementById("watch-upgrade-btn");
    var qualSel = document.getElementById("yt-quality-select");
    var trBtn = document.getElementById("watch-trailer-btn");
    var soonPill = document.getElementById("watch-coming-soon-pill");
    var tierPill = document.getElementById("watch-tier-indicator");
    var rawTrailer = (item && (item.trailerUrl || item.embedTrailerUrl)) || "";
    var hasTrailer = Boolean(rawTrailer);
    if (dlBtn) dlBtn.hidden = Boolean(enabled);
    if (upBtn) upBtn.hidden = Boolean(enabled);
    if (qualSel) qualSel.hidden = Boolean(enabled);
    if (trBtn) {
      trBtn.hidden = !(enabled && hasTrailer);
      trBtn.onclick = function () { playTrailerInExistingPlayer(item); };
    }
    if (soonPill) {
      soonPill.hidden = !enabled;
      if (enabled && window.DMXCatalogAPI) {
        soonPill.textContent = window.DMXCatalogAPI.formatReleaseLabel(item.releaseDate, item.year);
      }
    }
    if (tierPill && enabled) {
      tierPill.textContent = hasTrailer ? "Trailer" : "Coming Soon";
    } else if (tierPill && !enabled) {
      tierPill.textContent = state.isPremium ? "HD Unlocked" : "Free Stream";
    }
  }

  function playTrailerInExistingPlayer(item) {
    var rawTrailer = (item && (item.trailerUrl || item.embedTrailerUrl)) || "";
    if (!rawTrailer) {
      clearYouTubeEmbed();
      if (videoEl) {
        videoEl.removeAttribute("src");
        if (item && item.poster) videoEl.poster = item.poster;
      }
      var label = (window.DMXCatalogAPI && item)
        ? window.DMXCatalogAPI.formatReleaseLabel(item.releaseDate, item.year)
        : "Coming Soon";
      showPlayerStatus(label, "No official trailer or full stream has been published yet. Check back closer to release.");
      return;
    }
    var ytId = window.DMXCatalogAPI ? window.DMXCatalogAPI.extractYouTubeId(rawTrailer) : "";
    if (ytId) {
      mountYouTubeEmbed(window.DMXCatalogAPI.buildYouTubeEmbedUrl(ytId));
    } else if (/^https?:\/\//i.test(rawTrailer) && /youtube(-nocookie)?\.com\/embed\//i.test(rawTrailer)) {
      mountYouTubeEmbed(rawTrailer);
    } else {
      loadStreamIntoPlayer(rawTrailer, item.poster, false);
    }
  }

  async function openWatchPage(item) {
    state.watchItem = item;
    switchView("watch");
    watchLayout.classList.toggle("theater-mode", Boolean(state.prefs.theater));

    var isFuture = Boolean(window.DMXCatalogAPI && window.DMXCatalogAPI.isFutureRelease(item.releaseDate, item.year, item.releaseStatus));
    document.getElementById("watch-title").textContent = item.title;
    document.getElementById("watch-submeta").textContent =
      "★ " + Number(item.rating || 4.5).toFixed(1) + "  •  " + item.year + "  •  " + item.duration + "  •  " + item.type.toUpperCase();
    document.getElementById("watch-quality-badge").textContent = isFuture ? "TRAILER" : (item.badge || "HD");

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
    recordHistory(item, 0, 0);

    if (isFuture) {
      setTrailerModeUi(true, item);
      playTrailerInExistingPlayer(item);
      return;
    }

    setTrailerModeUi(false, item);
    if (item.streamUrl) {
      loadStreamIntoPlayer(item.streamUrl, item.poster, false);
    } else if (window.DMXCatalogAPI) {
      showPlayerStatus("Resolving live stream…", "Fetching fastest mirror from MovieBox API.");
      var resolved = await window.DMXCatalogAPI.resolvePlayableItem(item);
      if (state.watchItem && state.watchItem.id === item.id) {
        if (resolved && resolved.url) {
          item.streamUrl = resolved.url;
          loadStreamIntoPlayer(resolved.url, item.poster, false);
        } else if (item.trailerUrl || item.embedTrailerUrl) {
          document.getElementById("watch-quality-badge").textContent = "TRAILER";
          setTrailerModeUi(true, item);
          playTrailerInExistingPlayer(item);
        } else {
          loadStreamIntoPlayer("", item.poster, false);
        }
      }
    } else if (item.trailerUrl || item.embedTrailerUrl) {
      document.getElementById("watch-quality-badge").textContent = "TRAILER";
      setTrailerModeUi(true, item);
      playTrailerInExistingPlayer(item);
    } else {
      loadStreamIntoPlayer("", item.poster, false);
    }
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
          ? '<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor"><rect x="5.6" y="5.2" width="5.4" height="13.6" rx="1.7"/><rect x="13" y="5.2" width="5.4" height="13.6" rx="1.7"/></svg>'
          : '<svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M8 6.2L18 12L8 17.8Z"/></svg>';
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
    document.getElementById("dl-modal-title").textContent = "Download Movie";
    document.getElementById("dl-modal-sub").textContent = (item.title || "") + " • " + (item.year || "") + " • " + (item.duration || "");
    var bgEl = document.getElementById("dl-modal-bg");
    if (bgEl) {
      if (item.poster) { bgEl.src = item.poster; bgEl.hidden = false; }
      else { bgEl.hidden = true; }
    }
    var descEl = document.getElementById("dl-modal-desc");
    if (descEl) {
      if (item.desc) { descEl.textContent = item.desc; descEl.hidden = false; }
      else { descEl.hidden = true; }
    }
    var contBtn = document.getElementById("dl-continue-btn");
    if (contBtn) contBtn.onclick = function () { closeModal("download-modal"); };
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
    var q = state.search.trim();
    if (state.view === "watch" || state.view === "profile" || state.view === "settings" || state.view === "chats") {
      switchView("explore");
    }
    clearTimeout(state.searchTimer);
    if (!q) {
      state.searchResults = null;
      renderGrid();
      return;
    }
    renderGrid();
    state.searchTimer = setTimeout(async function () {
      if (!window.DMXCatalogAPI || state.search.trim() !== q) return;
      var remote = await window.DMXCatalogAPI.searchAll(q);
      if (state.search.trim() !== q) return;
      if (remote && remote.length) {
        // Merge remote hits into master CATALOG so Watch/Favourites/@mentions work immediately
        var known = new Set(CATALOG.map(function (c) { return c.id; }));
        remote.forEach(function (it) {
          if (!known.has(it.id)) { known.add(it.id); CATALOG.push(it); }
        });
        window.DMX_CATALOG_ITEMS = CATALOG;
        state.searchResults = remote;
      } else {
        state.searchResults = [];
      }
      renderGrid();
    }, 340);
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
      poster: "./assets/logo.png",
      streamUrl: url,
      provider: "custom",
      cast: [],
      sizes: { p360: "N/A", p460: "N/A", p720: "N/A", p1080: "N/A", p2160: "N/A" }
    });
  });

  // Stream Retry & Settings Shortcuts inside Watch Player
  var retryStreamBtn = document.getElementById("yt-retry-stream-btn");
  if (retryStreamBtn) {
    retryStreamBtn.addEventListener("click", function () {
      if (state.watchItem) openWatchPage(state.watchItem);
    });
  }
  var openSettingsFromPlayer = document.getElementById("yt-open-settings-btn");
  if (openSettingsFromPlayer) {
    openSettingsFromPlayer.addEventListener("click", function () { switchView("settings"); });
  }
  var retryCatalogBtn = document.getElementById("retry-catalog-btn");
  if (retryCatalogBtn) {
    retryCatalogBtn.addEventListener("click", function () { hydrateLiveCatalog(true); });
  }

  // Mini Audio Player Bar Controls (supports exact YouTube Music bridge + local fallback)
  var audioEl = document.getElementById("web-audio-player");
  var audioToggleBtn = document.getElementById("mini-audio-toggle-btn");
  var audioCloseBtn = document.getElementById("mini-audio-close-btn");
  var audioFill = document.getElementById("mini-audio-fill");
  if (audioToggleBtn) {
    audioToggleBtn.addEventListener("click", function () {
      if (state.currentAudio && state.currentAudio.videoId && state.ytAudioPlayer && state.ytAudioReady) {
        var st = state.ytAudioPlayer.getPlayerState ? state.ytAudioPlayer.getPlayerState() : 0;
        if (st === 1) { state.ytAudioPlayer.pauseVideo(); audioToggleBtn.textContent = "▶"; }
        else { state.ytAudioPlayer.playVideo(); audioToggleBtn.textContent = "❚❚"; }
        return;
      }
      if (!audioEl) return;
      if (audioEl.paused) audioEl.play().catch(function () {});
      else audioEl.pause();
    });
  }
  if (audioEl && audioToggleBtn) {
    audioEl.addEventListener("play", function () { audioToggleBtn.textContent = "❚❚"; });
    audioEl.addEventListener("pause", function () { audioToggleBtn.textContent = "▶"; });
    audioEl.addEventListener("timeupdate", function () {
      if (!audioFill || !audioEl.duration) return;
      audioFill.style.width = Math.min(100, (audioEl.currentTime / audioEl.duration) * 100) + "%";
    });
  }
  if (audioCloseBtn) {
    audioCloseBtn.addEventListener("click", function () {
      stopYtAudioProgressTimer();
      state.audioPausedByVideo = false;
      state.currentAudio = null;
      if (state.ytAudioPlayer && state.ytAudioReady) {
        try { state.ytAudioPlayer.stopVideo(); } catch (_) {}
      }
      if (audioEl) { audioEl.pause(); audioEl.src = ""; }
      var bar = document.getElementById("mini-audio-bar");
      if (bar) bar.hidden = true;
      document.body.classList.remove("has-mini-audio");
    });
  }

  // Settings Toggles & Live Worker API Config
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

  var workerInput = document.getElementById("worker-url-input");
  var workerSaveBtn = document.getElementById("worker-save-btn");
  var workerStatusLbl = document.getElementById("worker-status-label");
  var regionSel = document.getElementById("region-override-select");
  if (regionSel && window.DMXCatalogAPI) {
    regionSel.value = window.DMXCatalogAPI.getManualRegion() || "";
    regionSel.addEventListener("change", function () {
      window.DMXCatalogAPI.setManualRegion(regionSel.value);
      toast("Region set to " + window.DMXCatalogAPI.getEffectiveRegion());
      hydrateLiveCatalog(true);
    });
  }
  if (workerInput && window.DMXCatalogAPI) {
    workerInput.value = window.DMXCatalogAPI.getWorkerBase();
  }
  if (workerSaveBtn && workerInput && window.DMXCatalogAPI) {
    workerSaveBtn.addEventListener("click", function () {
      window.DMXCatalogAPI.setWorkerBase(workerInput.value);
      toast("API Worker URL saved. Reloading live catalogs…");
      hydrateLiveCatalog(true);
    });
  }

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

  // Progressive Live Multi-Catalog Hydration (Zero Demo / Zero Stand-In Data)
  async function hydrateLiveCatalog(forceToast) {
    if (!window.DMXCatalogAPI) {
      state.loadingCatalog = false;
      renderGrid();
      return;
    }
    state.loadingCatalog = true;
    CATALOG = [];
    window.DMX_CATALOG_ITEMS = CATALOG;
    renderGrid();

    var seen = new Set();
    function mergeItems(list, promoteHero) {
      if (!Array.isArray(list) || !list.length) return;
      list.forEach(function (it) {
        if (it && !seen.has(it.id)) {
          seen.add(it.id);
          CATALOG.push(it);
        }
      });
      window.DMX_CATALOG_ITEMS = CATALOG;
      if (promoteHero && (!state.currentItem || state.currentItem.type === "music" || state.currentItem.type === "iptv")) {
        var firstFeature = CATALOG.find(function (c) { return c.type === "movie" || c.type === "series" || c.type === "anime"; }) || CATALOG[0];
        if (firstFeature) renderHero(firstFeature);
      }
      renderContinueWatching();
      renderGrid();
    }

    try { await window.DMXCatalogAPI.fetchRegionHint(); } catch (_) {}

    var tasks = [
      window.DMXCatalogAPI.fetchMoviesAndSeries().then(function (res) {
        state.workerOnline = Boolean(res && res.workerOnline);
        var activeRegion = (res && res.region) || window.DMXCatalogAPI.getEffectiveRegion();
        if (workerStatusLbl) {
          workerStatusLbl.textContent = state.workerOnline
            ? "Connected live to " + window.DMXCatalogAPI.getWorkerBase() + " (MovieBox, Castle, IMDb & YouTube Music • " + activeRegion + ")"
            : "Offline fallback (" + activeRegion + "). Deploy api.dmxplay.site for MovieBox, Castle & YouTube Music.";
        }
        mergeItems(res && res.items, true);
      }),
      window.DMXCatalogAPI.fetchIptv().then(function (list) { mergeItems(list, false); }),
      window.DMXCatalogAPI.fetchMusic().then(function (list) { mergeItems(list, false); })
    ];

    await Promise.allSettled(tasks);
    state.loadingCatalog = false;
    if (!state.currentItem && CATALOG.length) renderHero(CATALOG[0]);
    renderGrid();
    if (forceToast) toast(CATALOG.length ? ("Loaded " + CATALOG.length + " live items") : "Could not reach live APIs right now");
  }

  // Wire hero hover pause + promo modal backdrop close
  var heroBannerEl = document.getElementById("hero-banner");
  if (heroBannerEl) {
    heroBannerEl.addEventListener("mouseenter", function () { heroState.hovered = true; });
    heroBannerEl.addEventListener("mouseleave", function () { heroState.hovered = false; });
  }
  var promoModalEl = document.getElementById("promo-offer-modal");
  if (promoModalEl) {
    promoModalEl.addEventListener("click", function (ev) {
      if (ev.target === promoModalEl) {
        if (promoState.activeModal) dismissPromo(promoState.activeModal);
        closeModal("promo-offer-modal");
      }
    });
  }

  // Subscribe to live Firestore promos whenever ready
  function connectLivePromos() {
    if (window.DMXFirebase && typeof window.DMXFirebase.listenPromos === "function") {
      window.DMXFirebase.listenPromos(function (rows) {
        if (Array.isArray(rows) && rows.length) mergePromos(rows);
      });
    }
  }
  window.addEventListener("dmx-firebase-ready", connectLivePromos);

  // ExoClick Web Loader (strictly populates existing .exoclick-slot nodes when Zone IDs are configured)
  function initExoClickSlots() {
    var cfg = window.DMX_EXOCLICK_CONFIG || {};
    var hasValidZone = Object.keys(cfg).some(function (k) {
      var v = String(cfg[k] || "").trim();
      return v && v !== "NOT_CONFIGURED";
    });
    if (!hasValidZone) return;
    var slots = document.querySelectorAll(".exoclick-slot[data-exo-key]");
    if (!slots.length) return;
    slots.forEach(function (slot) {
      var key = slot.getAttribute("data-exo-key");
      var zid = String(cfg[key] || "").trim();
      if (!zid || zid === "NOT_CONFIGURED") return;
      var ins = document.createElement("ins");
      ins.className = "eas6a97888e2";
      ins.setAttribute("data-zoneid", zid);
      slot.appendChild(ins);
    });
    if (!document.getElementById("dmx-exoclick-provider")) {
      var s = document.createElement("script");
      s.id = "dmx-exoclick-provider";
      s.async = true;
      s.src = "https://a.magsrv.com/ad-provider.js";
      document.head.appendChild(s);
    }
    (window.AdProvider = window.AdProvider || []).push({ serve: {} });
  }

  // Initial Render
  renderStarPicker();
  renderContinueWatching();
  renderGrid();
  updateTierUI();
  mergePromos([]);
  connectLivePromos();
  initExoClickSlots();
  hydrateLiveCatalog(false);
})();
