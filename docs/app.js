(function () {
  var REPO = "DonMcKendiez/DMXplay256";
  var VERSION_URL = "https://cdn.jsdelivr.net/gh/" + REPO + "@main/version.json?t=" + Date.now();
  var FALLBACK_APK = "https://github.com/" + REPO + "/releases/latest/download/DMXplay.apk";
  var FAVS_KEY = "dmxplay_web_favs_v1";
  var REVIEWS_KEY = "dmxplay_web_reviews_v1";
  var HISTORY_KEY = "dmxplay_web_history_v1";

  var isAndroidDevice = /android/i.test(navigator.userAgent || "");

  // Open-licensed showcase streams so direct web streaming works immediately on non-Android devices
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
      desc: "A young shepherd and her loyal dog confront ancient spirits to guide the turning of the seasons.",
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
      badge: "FREE HD",
      genres: ["Fantasy", "Action", "Drama"],
      desc: "A lone wanderer crosses harsh peaks and sunken temples searching for the baby dragon she raised.",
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
      badge: "FREE HD",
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
      duration: "12m",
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
      badge: "FREE HD",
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
      id: "ocean-blazes",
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

  var latestApkUrl = FALLBACK_APK;
  var activeFilter = "all";
  var searchQuery = "";
  var currentItem = null;
  var selectedRating = 5;
  var activeHls = null;
  var customHls = null;

  function loadJson(key, fallback) {
    try {
      var raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (_) {
      return fallback;
    }
  }

  function saveJson(key, val) {
    try {
      localStorage.setItem(key, JSON.stringify(val));
    } catch (_) {}
  }

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function clearNode(node) {
    while (node.firstChild) node.removeChild(node.firstChild);
  }

  function updateReleaseMetadata() {
    fetch(VERSION_URL, { cache: "no-store" })
      .then(function (r) {
        if (!r.ok) throw new Error("version fetch failed");
        return r.json();
      })
      .then(function (data) {
        var ver = data && data.versionName ? String(data.versionName).trim() : "";
        var apk = data && data.downloadUrl ? String(data.downloadUrl).trim() : FALLBACK_APK;
        var log = data && data.changelog ? String(data.changelog).trim() : "";
        latestApkUrl = apk || FALLBACK_APK;

        var badge = document.getElementById("android-version-badge");
        var btn = document.getElementById("android-download-btn");
        var meta = document.getElementById("android-release-meta");
        var sideBtn = document.getElementById("sidebar-apk-btn");

        if (badge && ver) badge.textContent = "Latest Version v" + ver;
        if (btn) {
          btn.href = latestApkUrl;
          if (ver) btn.textContent = "Download DMXplay v" + ver;
        }
        if (sideBtn) {
          sideBtn.href = latestApkUrl;
          if (ver) sideBtn.textContent = "Android APK v" + ver;
        }
        if (meta && log) meta.textContent = log;
      })
      .catch(function () {});
  }

  // Strictly gate Android devices to download-only mode
  if (isAndroidDevice) {
    var gate = document.getElementById("android-gate");
    var ws = document.getElementById("web-workspace");
    if (ws) ws.remove(); // Ensure no streaming DOM exists on Android browsers
    if (gate) gate.hidden = false;
    updateReleaseMetadata();
    return;
  }

  // Non-Android direct streaming workspace
  var workspace = document.getElementById("web-workspace");
  var androidGate = document.getElementById("android-gate");
  if (androidGate) androidGate.remove();
  if (workspace) workspace.hidden = false;
  updateReleaseMetadata();

  function getFavs() { return loadJson(FAVS_KEY, []); }
  function isFav(id) { return getFavs().indexOf(id) !== -1; }
  function toggleFav(id) {
    var favs = getFavs();
    var idx = favs.indexOf(id);
    if (idx === -1) favs.push(id); else favs.splice(idx, 1);
    saveJson(FAVS_KEY, favs);
    renderGrid();
    updateModalFavButton();
  }

  function recordHistory(item) {
    var hist = loadJson(HISTORY_KEY, []);
    hist = hist.filter(function (h) { return h.id !== item.id; });
    hist.unshift({ id: item.id, title: item.title, poster: item.poster, sub: item.duration + " • " + item.year });
    saveJson(HISTORY_KEY, hist.slice(0, 4));
    renderContinueWatching();
  }

  function renderContinueWatching() {
    var list = document.getElementById("continue-list");
    if (!list) return;
    clearNode(list);
    var hist = loadJson(HISTORY_KEY, []);
    var source = hist.length ? hist : CATALOG.slice(0, 3).map(function (c) {
      return { id: c.id, title: c.title, poster: c.poster, sub: c.duration + " • Ready" };
    });
    source.forEach(function (entry) {
      var btn = el("button", "continue-item");
      btn.type = "button";
      var img = el("img");
      img.src = entry.poster;
      img.alt = entry.title;
      var meta = el("div", "continue-meta");
      meta.appendChild(el("strong", "", entry.title));
      meta.appendChild(el("span", "", entry.sub));
      btn.appendChild(img);
      btn.appendChild(meta);
      btn.addEventListener("click", function () {
        var found = CATALOG.find(function (c) { return c.id === entry.id; });
        if (found) openDetailModal(found, true);
      });
      list.appendChild(btn);
    });
  }

  function renderHero(item) {
    if (!item) return;
    var heroImg = document.getElementById("hero-img");
    var heroTitle = document.getElementById("hero-title");
    var heroDesc = document.getElementById("hero-desc");
    var heroTags = document.getElementById("hero-tags");
    heroImg.src = item.poster;
    heroImg.alt = item.title;
    heroTitle.textContent = item.title;
    heroDesc.textContent = item.desc;
    clearNode(heroTags);
    item.genres.forEach(function (g) {
      heroTags.appendChild(el("span", "frosted-pill", g));
    });
    heroTags.appendChild(el("span", "frosted-pill", "★ " + item.rating.toFixed(1)));
    document.getElementById("hero-watch-btn").onclick = function () { openDetailModal(item, true); };
    document.getElementById("hero-download-btn").onclick = function () { openDownloadModal(item); };
    document.getElementById("hero-details-btn").onclick = function () { openDetailModal(item, false); };
  }

  function getFilteredItems() {
    var q = searchQuery.trim().toLowerCase();
    return CATALOG.filter(function (item) {
      if (activeFilter === "favorites" && !isFav(item.id)) return false;
      if (activeFilter !== "all" && activeFilter !== "favorites" && activeFilter !== "explore" && item.type !== activeFilter) return false;
      if (!q) return true;
      var hay = (item.title + " " + item.genres.join(" ") + " " + item.cast.map(function (c) { return c.name; }).join(" ")).toLowerCase();
      return hay.indexOf(q) !== -1;
    });
  }

  function renderGrid() {
    var grid = document.getElementById("media-grid");
    var empty = document.getElementById("empty-msg");
    clearNode(grid);
    var items = getFilteredItems();
    empty.hidden = items.length > 0;
    items.forEach(function (item) {
      var card = el("article", "media-card");
      card.tabIndex = 0;
      var img = el("img");
      img.src = item.poster;
      img.alt = item.title;
      var scrim = el("div", "media-card-scrim");
      var favBtn = el("button", "card-fav-btn" + (isFav(item.id) ? " is-fav" : ""), isFav(item.id) ? "♥" : "♡");
      favBtn.type = "button";
      favBtn.setAttribute("aria-label", isFav(item.id) ? "Remove favourite" : "Add favourite");
      favBtn.addEventListener("click", function (ev) {
        ev.stopPropagation();
        toggleFav(item.id);
      });

      var info = el("div", "media-card-info");
      info.appendChild(el("div", "media-card-title", item.title + " (" + item.year + ")"));
      var bottom = el("div", "media-card-bottom");
      bottom.appendChild(el("span", "star-rating", "★ " + item.rating.toFixed(1)));
      bottom.appendChild(el("span", "type-badge", item.badge));
      info.appendChild(bottom);

      card.appendChild(img);
      card.appendChild(scrim);
      card.appendChild(favBtn);
      card.appendChild(info);
      card.addEventListener("click", function () { openDetailModal(item, false); });
      card.addEventListener("keydown", function (ev) {
        if (ev.key === "Enter" || ev.key === " ") {
          ev.preventDefault();
          openDetailModal(item, false);
        }
      });
      grid.appendChild(card);
    });
  }

  function setFilter(nextFilter) {
    if (nextFilter === "plans") {
      document.getElementById("plans-section").scrollIntoView({ behavior: "smooth" });
      return;
    }
    activeFilter = nextFilter;
    document.querySelectorAll(".filter-chip").forEach(function (b) {
      b.classList.toggle("active", b.getAttribute("data-filter") === nextFilter);
    });
    document.querySelectorAll(".side-link[data-view], .pill-btn[data-view]").forEach(function (b) {
      b.classList.toggle("active", b.getAttribute("data-view") === (nextFilter === "all" ? "home" : nextFilter));
    });
    var headline = document.getElementById("section-headline");
    var labels = {
      all: "Featured Worlds",
      explore: "Explore Catalog",
      animation: "Animation Worlds",
      movie: "Movies",
      series: "Series",
      favorites: "Your Favourites"
    };
    headline.textContent = labels[nextFilter] || "Featured Worlds";
    renderGrid();
  }

  document.querySelectorAll(".filter-chip").forEach(function (btn) {
    btn.addEventListener("click", function () {
      setFilter(btn.getAttribute("data-filter"));
    });
  });

  document.querySelectorAll(".side-link[data-view], .pill-btn[data-view]").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var view = btn.getAttribute("data-view");
      setFilter(view === "home" ? "all" : view);
    });
  });

  document.getElementById("category-select").addEventListener("change", function (e) {
    setFilter(e.target.value);
  });

  document.getElementById("search-input").addEventListener("input", function (e) {
    searchQuery = e.target.value || "";
    renderGrid();
  });

  function stopVideo(videoEl, hlsRefName) {
    if (hlsRefName === "main" && activeHls) {
      activeHls.destroy();
      activeHls = null;
    }
    if (hlsRefName === "custom" && customHls) {
      customHls.destroy();
      customHls = null;
    }
    if (videoEl) {
      videoEl.pause();
      videoEl.removeAttribute("src");
      videoEl.load();
    }
  }

  function attachStream(videoEl, url, hlsRefName) {
    stopVideo(videoEl, hlsRefName);
    if (/\.m3u8(\?|$)/i.test(url) && window.Hls && window.Hls.isSupported()) {
      var instance = new window.Hls();
      instance.loadSource(url);
      instance.attachMedia(videoEl);
      if (hlsRefName === "main") activeHls = instance; else customHls = instance;
      videoEl.play().catch(function () {});
    } else {
      videoEl.src = url;
      videoEl.play().catch(function () {});
    }
  }

  function updateModalFavButton() {
    var btn = document.getElementById("modal-fav-btn");
    if (!btn || !currentItem) return;
    var f = isFav(currentItem.id);
    btn.textContent = f ? "♥" : "♡";
    btn.style.color = f ? "#ff5c8a" : "#ffffff";
  }

  function getTitleReviews(titleId) {
    var all = loadJson(REVIEWS_KEY, {});
    if (!all[titleId]) {
      all[titleId] = [
        {
          id: "seed_" + titleId,
          author: "Daniel K.",
          rating: 5,
          text: "Super crisp quality and smooth playback on desktop. Love the blue sapphire layout!",
          createdAt: Date.now() - 3600000 * 5,
          replies: [
            { id: "r_seed", author: "DMXplay Team", text: "Thanks for watching with us!", createdAt: Date.now() - 3600000 * 2 }
          ]
        }
      ];
      saveJson(REVIEWS_KEY, all);
    }
    return all[titleId].slice().sort(function (a, b) { return b.createdAt - a.createdAt; });
  }

  function saveTitleReviews(titleId, list) {
    var all = loadJson(REVIEWS_KEY, {});
    all[titleId] = list;
    saveJson(REVIEWS_KEY, all);
  }

  function relativeTime(ts) {
    var diff = Math.max(0, Date.now() - ts);
    var mins = Math.floor(diff / 60000);
    if (mins < 1) return "Just now";
    if (mins < 60) return mins + "m ago";
    var hrs = Math.floor(mins / 60);
    if (hrs < 24) return hrs + "h ago";
    return Math.floor(hrs / 24) + "d ago";
  }

  function renderStarPicker() {
    var wrap = document.getElementById("star-picker");
    clearNode(wrap);
    for (var s = 1; s <= 5; s++) {
      (function (starVal) {
        var b = el("button", "star-btn" + (starVal <= selectedRating ? " active" : ""), "★");
        b.type = "button";
        b.setAttribute("aria-label", starVal + " star" + (starVal > 1 ? "s" : ""));
        b.addEventListener("click", function () {
          selectedRating = starVal;
          renderStarPicker();
        });
        wrap.appendChild(b);
      })(s);
    }
  }

  function renderReviews(titleId) {
    var reviews = getTitleReviews(titleId);
    var total = reviews.length;
    var sum = reviews.reduce(function (acc, r) { return acc + Number(r.rating || 0); }, 0);
    var avg = total ? (sum / total) : 0;

    document.getElementById("rating-avg").textContent = avg.toFixed(1);
    document.getElementById("rating-avg-stars").textContent = "★★★★★".slice(0, Math.round(avg)) + "☆☆☆☆☆".slice(0, 5 - Math.round(avg));
    document.getElementById("rating-count").textContent = total + (total === 1 ? " review" : " reviews");

    var bars = document.getElementById("rating-bars");
    clearNode(bars);
    for (var star = 5; star >= 1; star--) {
      var count = reviews.filter(function (r) { return Number(r.rating) === star; }).length;
      var pct = total ? Math.round((count / total) * 100) : 0;
      var row = el("div", "bar-row");
      row.appendChild(el("span", "", String(star)));
      var track = el("div", "bar-track");
      var fill = el("div", "bar-fill");
      fill.style.width = pct + "%";
      track.appendChild(fill);
      row.appendChild(track);
      bars.appendChild(row);
    }

    var listEl = document.getElementById("comments-list");
    clearNode(listEl);
    reviews.forEach(function (rev) {
      var card = el("div", "comment-card");
      var top = el("div", "comment-top");
      top.appendChild(el("span", "comment-author", rev.author || "Viewer"));
      top.appendChild(el("span", "comment-time", relativeTime(rev.createdAt)));
      card.appendChild(top);

      var stars = "★".repeat(Math.max(1, Math.min(5, rev.rating))) + "☆".repeat(Math.max(0, 5 - rev.rating));
      card.appendChild(el("div", "comment-stars", stars));
      card.appendChild(el("p", "comment-body", rev.text));

      var replyCount = (rev.replies || []).length;
      var toggleBtn = el("button", "reply-toggle", replyCount ? ("Replies (" + replyCount + ") • Reply") : "Reply");
      toggleBtn.type = "button";
      var repliesWrap = el("div", "replies-wrap");
      repliesWrap.hidden = replyCount === 0;

      (rev.replies || []).forEach(function (rep) {
        var rItem = el("div", "reply-item");
        var rStrong = el("strong", "", (rep.author || "Viewer") + ": ");
        rItem.appendChild(rStrong);
        rItem.appendChild(document.createTextNode(rep.text));
        repliesWrap.appendChild(rItem);
      });

      var replyForm = el("form", "reply-form");
      replyForm.hidden = true;
      var replyInput = el("input");
      replyInput.type = "text";
      replyInput.placeholder = "Write a reply...";
      replyInput.maxLength = 300;
      replyInput.required = true;
      var replySend = el("button", "btn btn-primary btn-sm", "Send");
      replySend.type = "submit";
      replyForm.appendChild(replyInput);
      replyForm.appendChild(replySend);

      toggleBtn.addEventListener("click", function () {
        repliesWrap.hidden = false;
        replyForm.hidden = !replyForm.hidden;
        if (!replyForm.hidden) replyInput.focus();
      });

      replyForm.addEventListener("submit", function (ev) {
        ev.preventDefault();
        var msg = replyInput.value.trim();
        if (!msg) return;
        var currentList = getTitleReviews(titleId);
        var target = currentList.find(function (c) { return c.id === rev.id; });
        if (!target) return;
        target.replies = target.replies || [];
        target.replies.push({
          id: "rep_" + Date.now(),
          author: (document.getElementById("reviewer-name").value.trim() || "Viewer"),
          text: msg,
          createdAt: Date.now()
        });
        saveTitleReviews(titleId, currentList);
        renderReviews(titleId);
      });

      repliesWrap.appendChild(replyForm);
      card.appendChild(toggleBtn);
      card.appendChild(repliesWrap);
      listEl.appendChild(card);
    });
  }

  document.getElementById("review-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    if (!currentItem) return;
    var textEl = document.getElementById("review-text");
    var nameEl = document.getElementById("reviewer-name");
    var body = textEl.value.trim();
    if (!body) return;
    var list = getTitleReviews(currentItem.id);
    list.unshift({
      id: "rev_" + Date.now(),
      author: nameEl.value.trim() || "Viewer",
      rating: selectedRating,
      text: body,
      createdAt: Date.now(),
      replies: []
    });
    saveTitleReviews(currentItem.id, list);
    textEl.value = "";
    renderReviews(currentItem.id);
  });

  function openActorModal(member) {
    document.getElementById("actor-img").src = member.img;
    document.getElementById("actor-img").alt = member.name;
    document.getElementById("actor-name").textContent = member.name;
    document.getElementById("actor-role").textContent = member.role;
    document.getElementById("actor-bio").textContent = member.bio;

    var creditsEl = document.getElementById("actor-credits");
    clearNode(creditsEl);
    CATALOG.filter(function (c) {
      return c.cast.some(function (m) { return m.name === member.name; });
    }).forEach(function (c) {
      var card = el("div", "credit-card");
      var img = el("img");
      img.src = c.poster;
      img.alt = c.title;
      card.appendChild(img);
      card.appendChild(el("div", "", c.title));
      card.addEventListener("click", function () {
        document.getElementById("actor-modal").hidden = true;
        openDetailModal(c, false);
      });
      creditsEl.appendChild(card);
    });

    document.getElementById("actor-modal").hidden = false;
  }

  function openDownloadModal(item) {
    document.getElementById("dl-modal-sub").textContent = item.title + " (" + item.year + ")";
    var listEl = document.getElementById("dl-quality-list");
    clearNode(listEl);

    var qualities = [
      { label: "360p Data Saver", height: 360, size: item.sizes.p360, free: true },
      { label: "460p SD", height: 460, size: item.sizes.p460, free: true },
      { label: "HD 720p", height: 720, size: item.sizes.p720, free: false },
      { label: "Full HD 1080p", height: 1080, size: item.sizes.p1080, free: false },
      { label: "4K Ultra HD", height: 2160, size: item.sizes.p2160, free: false }
    ];

    qualities.forEach(function (q) {
      var row = el("button", "dl-row" + (q.free ? "" : " locked"));
      row.type = "button";
      var left = el("div");
      var titleRow = el("div", "dl-row-title", q.label);
      titleRow.appendChild(el("span", q.free ? "badge-free" : "badge-premium", q.free ? "FREE" : "PREMIUM"));
      left.appendChild(titleRow);
      left.appendChild(el("div", "dl-row-size", "Size: " + q.size));

      var right = el("span", "", q.free ? "↓" : "🔒");
      row.appendChild(left);
      row.appendChild(right);

      row.addEventListener("click", function () {
        if (q.free) {
          var a = document.createElement("a");
          a.href = item.streamUrl;
          a.download = item.id + "_" + q.height + "p.mp4";
          a.target = "_blank";
          a.rel = "noopener";
          document.body.appendChild(a);
          a.click();
          a.remove();
          document.getElementById("download-modal").hidden = true;
        } else {
          document.getElementById("download-modal").hidden = true;
          document.getElementById("detail-modal").hidden = true;
          document.getElementById("plans-section").scrollIntoView({ behavior: "smooth" });
        }
      });
      listEl.appendChild(row);
    });

    document.getElementById("download-modal").hidden = false;
  }

  function openDetailModal(item, autoPlay) {
    currentItem = item;
    selectedRating = 5;
    document.getElementById("modal-poster").src = item.poster;
    document.getElementById("modal-poster").alt = item.title;
    document.getElementById("modal-title").textContent = item.title;
    document.getElementById("modal-meta").textContent = item.year + " • " + item.duration + " • " + item.genres.join(", ");
    document.getElementById("modal-badge").textContent = item.badge === "SERIES" ? "TV" : "HD";
    document.getElementById("modal-desc").textContent = item.desc;
    updateModalFavButton();

    var castEl = document.getElementById("modal-cast");
    clearNode(castEl);
    item.cast.forEach(function (member) {
      var chip = el("button", "cast-chip");
      chip.type = "button";
      var img = el("img");
      img.src = member.img;
      img.alt = member.name;
      chip.appendChild(img);
      chip.appendChild(el("strong", "", member.name));
      chip.appendChild(el("span", "", member.role));
      chip.addEventListener("click", function () { openActorModal(member); });
      castEl.appendChild(chip);
    });

    var shell = document.getElementById("player-shell");
    var video = document.getElementById("web-video-player");
    stopVideo(video, "main");
    shell.hidden = !autoPlay;
    if (autoPlay) {
      recordHistory(item);
      attachStream(video, item.streamUrl, "main");
    }

    document.getElementById("modal-play-btn").onclick = function () {
      shell.hidden = false;
      recordHistory(item);
      attachStream(video, item.streamUrl, "main");
    };
    document.getElementById("modal-dl-btn").onclick = function () { openDownloadModal(item); };
    document.getElementById("modal-fav-btn").onclick = function () { toggleFav(item.id); };

    renderStarPicker();
    renderReviews(item.id);
    document.getElementById("detail-modal").hidden = false;
  }

  // Modal close handlers
  document.getElementById("detail-close-btn").addEventListener("click", function () {
    stopVideo(document.getElementById("web-video-player"), "main");
    document.getElementById("detail-modal").hidden = true;
  });
  document.getElementById("dl-close-btn").addEventListener("click", function () {
    document.getElementById("download-modal").hidden = true;
  });
  document.getElementById("actor-close-btn").addEventListener("click", function () {
    document.getElementById("actor-modal").hidden = true;
  });
  document.getElementById("open-custom-stream-btn").addEventListener("click", function () {
    document.getElementById("custom-stream-modal").hidden = false;
  });
  document.getElementById("custom-close-btn").addEventListener("click", function () {
    stopVideo(document.getElementById("custom-video-player"), "custom");
    document.getElementById("custom-stream-modal").hidden = true;
  });
  document.getElementById("custom-stream-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var rawUrl = document.getElementById("custom-stream-url").value.trim();
    if (!/^https?:\/\//i.test(rawUrl)) return;
    document.getElementById("custom-player-shell").hidden = false;
    attachStream(document.getElementById("custom-video-player"), rawUrl, "custom");
  });

  // Initial render
  renderHero(CATALOG[0]);
  renderGrid();
  renderContinueWatching();
})();
