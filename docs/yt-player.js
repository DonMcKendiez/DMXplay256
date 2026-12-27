/* DMXplay Unified Snaptube-Style YouTube Embed Player (Web Portal)
 * - Fixes Error 153 via strict-origin-when-cross-origin referrer + youtube-nocookie host + origin param
 * - Custom obsidian-blue + cyan overlay controls (controls: 0)
 * - Quality & speed selector (persisted in localStorage)
 * - Mini floating player & Audio-Only mode toggle
 * - One-tap Download handoff & Up-Next queue with auto-play
 * - Automatic video-ID re-lookup on errors 100 / 101 / 150 / 153 (<= 3 attempts)
 */
(function () {
  "use strict";

  var PREFS_KEY = "dmx_yt_player_prefs";
  var QUALITY_LABELS = {
    auto: "Auto",
    hd1080: "1080p HD",
    hd720: "720p HD",
    large: "480p",
    medium: "360p",
    small: "240p",
    tiny: "144p"
  };
  var SPEED_OPTIONS = [0.5, 0.75, 1, 1.25, 1.5, 2];

  function ensureReferrerMeta() {
    if (document.querySelector('meta[name="referrer"]')) return;
    var meta = document.createElement("meta");
    meta.name = "referrer";
    meta.content = "strict-origin-when-cross-origin";
    document.head.appendChild(meta);
  }

  function loadPrefs() {
    try {
      return JSON.parse(localStorage.getItem(PREFS_KEY) || "{}") || {};
    } catch (_) {
      return {};
    }
  }

  function savePrefs(patch) {
    try {
      var merged = Object.assign({}, loadPrefs(), patch || {});
      localStorage.setItem(PREFS_KEY, JSON.stringify(merged));
    } catch (_) {}
  }

  function sanitizeId(raw) {
    return String(raw || "").replace(/[^A-Za-z0-9_-]/g, "").slice(0, 11);
  }

  function esc(v) {
    return String(v || "").replace(/[&<>"']/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c];
    });
  }

  function fmt(sec) {
    if (!isFinite(sec) || sec < 0) return "0:00";
    var s = Math.floor(sec);
    var h = Math.floor(s / 3600);
    var m = Math.floor((s % 3600) / 60);
    var rs = String(s % 60).padStart(2, "0");
    return h > 0 ? h + ":" + String(m).padStart(2, "0") + ":" + rs : m + ":" + rs;
  }

  var apiReadyCallbacks = [];
  var apiLoading = false;

  function ensureYouTubeApi(cb) {
    if (window.YT && window.YT.Player) return cb();
    apiReadyCallbacks.push(cb);
    if (apiLoading) return;
    apiLoading = true;
    var prev = window.onYouTubeIframeAPIReady;
    window.onYouTubeIframeAPIReady = function () {
      if (typeof prev === "function") try { prev(); } catch (_) {}
      var list = apiReadyCallbacks.slice();
      apiReadyCallbacks = [];
      list.forEach(function (fn) { try { fn(); } catch (_) {} });
    };
    if (!document.getElementById("dmx-yt-iframe-api")) {
      var s = document.createElement("script");
      s.id = "dmx-yt-iframe-api";
      s.src = "https://www.youtube.com/iframe_api";
      s.async = true;
      document.head.appendChild(s);
    }
  }

  var activeInstance = null;

  function destroyActive() {
    if (activeInstance && typeof activeInstance.destroy === "function") {
      try { activeInstance.destroy(); } catch (_) {}
    }
    activeInstance = null;
  }

  async function lookupReplacementVideo(title, subtitle, triedSet) {
    var q = [title, subtitle].filter(Boolean).join(" ").trim();
    if (!q) return null;
    try {
      if (window.DMXPortalAPI && typeof window.DMXPortalAPI.getNollywood === "function") {
        var res = await window.DMXPortalAPI.getNollywood(q);
        var items = (res && res.items) || [];
        var pick = items.find(function (it) {
          var id = sanitizeId(it.videoId);
          return id.length === 11 && !triedSet.has(id);
        });
        if (pick) return { videoId: sanitizeId(pick.videoId), title: pick.title || title, channel: pick.channel || subtitle, poster: pick.poster || pick.thumbnail || "" };
      }
      var workerBase = (window.DMXPortalAPI && window.DMXPortalAPI.getWorkerUrl && window.DMXPortalAPI.getWorkerUrl()) ||
        (window.DMXCatalogAPI && window.DMXCatalogAPI.getWorkerBase && window.DMXCatalogAPI.getWorkerBase()) ||
        "https://api.dmxplay.site";
      var r = await fetch(workerBase + "/api/nollywood?q=" + encodeURIComponent(q));
      if (r.ok) {
        var data = await r.json();
        var list = (data && data.items) || [];
        var match = list.find(function (it) {
          var id = sanitizeId(it.videoId);
          return id.length === 11 && !triedSet.has(id);
        });
        if (match) return { videoId: sanitizeId(match.videoId), title: match.title || title, channel: match.channel || subtitle, poster: match.poster || match.thumbnail || "" };
      }
    } catch (_) {}
    return null;
  }

  async function fetchUpNextQueue(title, subtitle, currentId) {
    var q = [title, subtitle].filter(Boolean).join(" ").trim();
    if (!q) return [];
    try {
      if (window.DMXPortalAPI && typeof window.DMXPortalAPI.getNollywood === "function") {
        var res = await window.DMXPortalAPI.getNollywood(q);
        return ((res && res.items) || []).filter(function (it) {
          var id = sanitizeId(it.videoId);
          return id.length === 11 && id !== currentId;
        }).slice(0, 8);
      }
    } catch (_) {}
    return [];
  }

  function mount(container, opts) {
    if (!container) return null;
    ensureReferrerMeta();
    destroyActive();

    var prefs = loadPrefs();
    var state = {
      videoId: sanitizeId(opts.videoId),
      title: opts.title || "DMXplay Stream",
      subtitle: opts.subtitle || "",
      poster: opts.poster || ("https://i.ytimg.com/vi/" + sanitizeId(opts.videoId) + "/hqdefault.jpg"),
      badge: opts.badge || "YOUTUBE HD",
      quality: prefs.quality || "auto",
      speed: Number(prefs.speed || 1),
      autoNext: prefs.autoNext !== false,
      muted: false,
      playing: true,
      buffering: true,
      locked: false,
      mini: false,
      audioOnly: false,
      duration: 0,
      currentTime: 0,
      buffered: 0,
      qualities: ["auto"],
      triedIds: new Set([sanitizeId(opts.videoId)]),
      errorCode: null,
      recovering: false,
      queue: Array.isArray(opts.queue) ? opts.queue.slice() : [],
      destroyed: false,
      menuOpen: false,
      queueOpen: false
    };

    var hideTimer = null;
    var pollTimer = null;
    var ytPlayer = null;
    var lastTap = { time: 0, side: "" };
    var slotId = "dmx-yt-slot-" + Math.random().toString(36).slice(2, 9);

    var root = document.createElement("div");
    root.className = "dmx-yt-shell";
    root.innerHTML =
      '<div class="dmx-yt-frame-wrap"><div id="' + slotId + '"></div></div>' +
      '<div class="dmx-yt-gesture" aria-label="Video controls surface"></div>' +
      '<div class="dmx-yt-audio-face" hidden>' +
        '<img class="dmx-yt-audio-art" src="' + esc(state.poster) + '" alt="">' +
        '<div class="dmx-yt-audio-meta">' +
          '<span class="dmx-yt-badge">AUDIO MODE</span>' +
          '<strong class="dmx-yt-audio-title">' + esc(state.title) + '</strong>' +
          '<span class="dmx-yt-audio-sub">' + esc(state.subtitle || "Streaming background audio") + '</span>' +
        '</div>' +
      '</div>' +
      '<div class="dmx-yt-skip-pill" hidden></div>' +
      '<div class="dmx-yt-spinner" hidden><div class="dmx-yt-ring"></div></div>' +
      '<div class="dmx-yt-chrome">' +
        '<div class="dmx-yt-top">' +
          '<div class="dmx-yt-heading">' +
            '<span class="dmx-yt-title">' + esc(state.title) + '</span>' +
            '<span class="dmx-yt-badge">' + esc(state.badge) + '</span>' +
          '</div>' +
          '<div class="dmx-yt-top-actions">' +
            '<button type="button" class="dmx-yt-ibtn" data-act="mini" title="Mini floating player" aria-label="Mini player">⧉</button>' +
            '<button type="button" class="dmx-yt-ibtn" data-act="audio" title="Audio-only mode" aria-label="Audio only">♫</button>' +
            '<button type="button" class="dmx-yt-ibtn" data-act="lock" title="Lock controls" aria-label="Lock controls">🔒</button>' +
            '<button type="button" class="dmx-yt-ibtn" data-act="full" title="Fullscreen" aria-label="Fullscreen">⛶</button>' +
          '</div>' +
        '</div>' +
        '<div class="dmx-yt-center">' +
          '<button type="button" class="dmx-yt-cbtn" data-act="rew" aria-label="Rewind 10 seconds">−10</button>' +
          '<button type="button" class="dmx-yt-playbtn" data-act="toggle" aria-label="Play or pause">❚❚</button>' +
          '<button type="button" class="dmx-yt-cbtn" data-act="fwd" aria-label="Forward 10 seconds">+10</button>' +
        '</div>' +
        '<div class="dmx-yt-bottom">' +
          '<div class="dmx-yt-scrub-wrap">' +
            '<div class="dmx-yt-buf-bar"></div>' +
            '<input type="range" class="dmx-yt-seek" min="0" max="1000" value="0" aria-label="Seek">' +
          '</div>' +
          '<div class="dmx-yt-bar-row">' +
            '<span class="dmx-yt-time">0:00 / 0:00</span>' +
            '<button type="button" class="dmx-yt-ibtn sm" data-act="mute" aria-label="Mute">🔊</button>' +
            '<span class="dmx-yt-spacer"></span>' +
            '<button type="button" class="dmx-yt-pill" data-act="menu">' + esc((QUALITY_LABELS[state.quality] || "Auto") + " • " + (state.speed === 1 ? "1x" : state.speed + "x")) + '</button>' +
            '<a class="dmx-yt-pill" href="./downloads.html" title="Download in DMXplay">↓ Save</a>' +
            '<button type="button" class="dmx-yt-pill" data-act="queue">Up Next</button>' +
          '</div>' +
        '</div>' +
      '</div>' +
      '<button type="button" class="dmx-yt-unlock" hidden aria-label="Unlock controls">🔓 Unlock</button>' +
      '<div class="dmx-yt-popover" hidden></div>' +
      '<div class="dmx-yt-queue-panel" hidden></div>' +
      '<div class="dmx-yt-error" hidden>' +
        '<div class="dmx-yt-err-text"></div>' +
        '<div class="dmx-yt-err-actions">' +
          '<button type="button" class="btn btn-primary btn-sm" data-act="relookup">Retry Lookup</button>' +
          '<a class="btn btn-glass btn-sm" data-act="ext" target="_blank" rel="noopener">Open YouTube</a>' +
        '</div>' +
      '</div>';

    container.innerHTML = "";
    container.appendChild(root);

    var gesture = root.querySelector(".dmx-yt-gesture");
    var chrome = root.querySelector(".dmx-yt-chrome");
    var spinner = root.querySelector(".dmx-yt-spinner");
    var skipPill = root.querySelector(".dmx-yt-skip-pill");
    var playBtn = root.querySelector('[data-act="toggle"]');
    var muteBtn = root.querySelector('[data-act="mute"]');
    var seekEl = root.querySelector(".dmx-yt-seek");
    var bufEl = root.querySelector(".dmx-yt-buf-bar");
    var timeEl = root.querySelector(".dmx-yt-time");
    var menuBtn = root.querySelector('[data-act="menu"]');
    var popover = root.querySelector(".dmx-yt-popover");
    var queuePanel = root.querySelector(".dmx-yt-queue-panel");
    var unlockBtn = root.querySelector(".dmx-yt-unlock");
    var errBox = root.querySelector(".dmx-yt-error");
    var errText = root.querySelector(".dmx-yt-err-text");
    var extLink = root.querySelector('[data-act="ext"]');
    var audioFace = root.querySelector(".dmx-yt-audio-face");
    var titleEl = root.querySelector(".dmx-yt-title");
    var audioTitleEl = root.querySelector(".dmx-yt-audio-title");
    var audioSubEl = root.querySelector(".dmx-yt-audio-sub");
    var audioArtEl = root.querySelector(".dmx-yt-audio-art");

    function updateMetaUi() {
      if (titleEl) titleEl.textContent = state.title;
      if (audioTitleEl) audioTitleEl.textContent = state.title;
      if (audioSubEl) audioSubEl.textContent = state.subtitle || "Streaming background audio";
      if (audioArtEl) audioArtEl.src = state.poster || ("https://i.ytimg.com/vi/" + state.videoId + "/hqdefault.jpg");
      if (extLink) extLink.href = "https://www.youtube.com/watch?v=" + encodeURIComponent(state.videoId);
    }
    updateMetaUi();

    function scheduleAutoHide() {
      if (hideTimer) clearTimeout(hideTimer);
      root.classList.remove("is-idle");
      if (state.playing && !state.buffering && !state.menuOpen && !state.queueOpen && !state.audioOnly && !state.mini && !state.errorCode) {
        hideTimer = setTimeout(function () {
          root.classList.add("is-idle");
        }, 3200);
      }
    }

    function flashSkip(txt) {
      skipPill.textContent = txt;
      skipPill.hidden = false;
      setTimeout(function () { skipPill.hidden = true; }, 700);
    }

    function syncProgressUi() {
      timeEl.textContent = fmt(state.currentTime) + " / " + fmt(state.duration);
      if (state.duration > 0) {
        seekEl.value = String(Math.round((state.currentTime / state.duration) * 1000));
      }
      bufEl.style.width = Math.min(100, Math.max(0, state.buffered * 100)) + "%";
    }

    function showError(msg) {
      errText.textContent = msg;
      errBox.hidden = false;
      spinner.hidden = true;
    }

    function hideError() {
      errBox.hidden = true;
    }

    async function performRelookup() {
      if (state.recovering || state.destroyed) return;
      state.recovering = true;
      showError("Switching to a playable upload…");
      var hit = await lookupReplacementVideo(state.title, state.subtitle, state.triedIds);
      state.recovering = false;
      if (state.destroyed) return;
      if (hit && hit.videoId) {
        state.triedIds.add(hit.videoId);
        state.videoId = hit.videoId;
        state.errorCode = null;
        hideError();
        updateMetaUi();
        if (ytPlayer && ytPlayer.loadVideoById) {
          ytPlayer.loadVideoById({ videoId: hit.videoId, startSeconds: 0 });
        }
        if (typeof opts.onVideoReplaced === "function") opts.onVideoReplaced(hit.videoId);
      } else {
        showError("Video embed was blocked by the uploader. Retry lookup or open on YouTube.");
      }
    }

    function switchToVideo(item) {
      var id = sanitizeId(item.videoId);
      if (id.length !== 11) return;
      state.videoId = id;
      state.title = item.title || state.title;
      state.subtitle = item.channel || item.subtitle || state.subtitle;
      state.poster = item.poster || item.thumbnail || ("https://i.ytimg.com/vi/" + id + "/hqdefault.jpg");
      state.triedIds = new Set([id]);
      state.errorCode = null;
      state.currentTime = 0;
      state.duration = 0;
      state.queueOpen = false;
      queuePanel.hidden = true;
      hideError();
      updateMetaUi();
      if (ytPlayer && ytPlayer.loadVideoById) {
        ytPlayer.loadVideoById({ videoId: id, startSeconds: 0 });
      }
      scheduleAutoHide();
    }

    function renderPopover() {
      if (!state.menuOpen) { popover.hidden = true; return; }
      var qHtml = state.qualities.map(function (q) {
        return '<button type="button" class="dmx-yt-opt' + (q === state.quality ? " is-active" : "") + '" data-q="' + esc(q) + '">' + esc(QUALITY_LABELS[q] || q) + "</button>";
      }).join("");
      var sHtml = SPEED_OPTIONS.map(function (sp) {
        return '<button type="button" class="dmx-yt-opt' + (sp === state.speed ? " is-active" : "") + '" data-s="' + sp + '">' + (sp === 1 ? "1x" : sp + "x") + "</button>";
      }).join("");
      popover.innerHTML =
        '<div class="dmx-yt-pop-label">Quality</div><div class="dmx-yt-pop-row">' + qHtml + '</div>' +
        '<div class="dmx-yt-pop-label">Speed</div><div class="dmx-yt-pop-row">' + sHtml + "</div>";
      popover.hidden = false;
      popover.querySelectorAll("[data-q]").forEach(function (b) {
        b.addEventListener("click", function () {
          state.quality = b.getAttribute("data-q") || "auto";
          savePrefs({ quality: state.quality });
          if (ytPlayer && ytPlayer.setPlaybackQuality) try { ytPlayer.setPlaybackQuality(state.quality); } catch (_) {}
          menuBtn.textContent = (QUALITY_LABELS[state.quality] || "Auto") + " • " + (state.speed === 1 ? "1x" : state.speed + "x");
          state.menuOpen = false;
          popover.hidden = true;
          scheduleAutoHide();
        });
      });
      popover.querySelectorAll("[data-s]").forEach(function (b) {
        b.addEventListener("click", function () {
          state.speed = Number(b.getAttribute("data-s") || 1);
          savePrefs({ speed: state.speed });
          if (ytPlayer && ytPlayer.setPlaybackRate) try { ytPlayer.setPlaybackRate(state.speed); } catch (_) {}
          menuBtn.textContent = (QUALITY_LABELS[state.quality] || "Auto") + " • " + (state.speed === 1 ? "1x" : state.speed + "x");
          state.menuOpen = false;
          popover.hidden = true;
          scheduleAutoHide();
        });
      });
    }

    function renderQueuePanel() {
      if (!state.queueOpen) { queuePanel.hidden = true; return; }
      var rows = state.queue.length
        ? state.queue.map(function (it, idx) {
            return '<button type="button" class="dmx-yt-qitem" data-qidx="' + idx + '">' +
              '<img src="' + esc(it.poster || it.thumbnail || ("https://i.ytimg.com/vi/" + sanitizeId(it.videoId) + "/hqdefault.jpg")) + '" alt="">' +
              '<div><strong>' + esc(it.title) + '</strong><span>' + esc(it.channel || it.subtitle || "YouTube") + "</span></div>" +
            "</button>";
          }).join("")
        : '<div style="color:var(--muted);font-size:0.82rem;padding:12px;">No related uploads found yet.</div>';
      queuePanel.innerHTML =
        '<div class="dmx-yt-qhead"><strong>Up Next</strong><label><input type="checkbox" class="dmx-yt-autonext"' + (state.autoNext ? " checked" : "") + '> Auto-play</label></div>' +
        '<div class="dmx-yt-qlist">' + rows + "</div>";
      queuePanel.hidden = false;
      var chk = queuePanel.querySelector(".dmx-yt-autonext");
      if (chk) chk.addEventListener("change", function () { state.autoNext = chk.checked; savePrefs({ autoNext: state.autoNext }); });
      queuePanel.querySelectorAll("[data-qidx]").forEach(function (btn) {
        btn.addEventListener("click", function () {
          var item = state.queue[Number(btn.getAttribute("data-qidx"))];
          if (item) switchToVideo(item);
        });
      });
    }

    gesture.addEventListener("click", function (ev) {
      if (state.locked) { unlockBtn.hidden = false; return; }
      var rect = gesture.getBoundingClientRect();
      var side = (ev.clientX - rect.left) < rect.width / 2 ? "left" : "right";
      var now = Date.now();
      if (now - lastTap.time < 280 && lastTap.side === side) {
        var delta = side === "left" ? -10 : 10;
        var target = Math.max(0, Math.min(state.duration || state.currentTime + 10, state.currentTime + delta));
        state.currentTime = target;
        if (ytPlayer && ytPlayer.seekTo) try { ytPlayer.seekTo(target, true); } catch (_) {}
        flashSkip(delta < 0 ? "« 10s" : "10s »");
        syncProgressUi();
        lastTap = { time: 0, side: "" };
        return;
      }
      lastTap = { time: now, side: side };
      state.menuOpen = false;
      popover.hidden = true;
      state.queueOpen = false;
      queuePanel.hidden = true;
      if (root.classList.contains("is-idle")) scheduleAutoHide();
      else if (state.playing && !state.audioOnly && !state.mini) root.classList.add("is-idle");
    });

    seekEl.addEventListener("input", function () {
      if (state.duration <= 0) return;
      state.currentTime = (Number(seekEl.value) / 1000) * state.duration;
      timeEl.textContent = fmt(state.currentTime) + " / " + fmt(state.duration);
      scheduleAutoHide();
    });
    seekEl.addEventListener("change", function () {
      if (ytPlayer && ytPlayer.seekTo && state.duration > 0) {
        try { ytPlayer.seekTo(state.currentTime, true); } catch (_) {}
      }
      scheduleAutoHide();
    });

    root.addEventListener("click", function (ev) {
      var target = ev.target.closest("[data-act]");
      if (!target) return;
      var act = target.getAttribute("data-act");
      if (act === "toggle") {
        if (!ytPlayer) return;
        if (state.playing) ytPlayer.pauseVideo(); else ytPlayer.playVideo();
        scheduleAutoHide();
      } else if (act === "rew" || act === "fwd") {
        var delta = act === "rew" ? -10 : 10;
        var next = Math.max(0, Math.min(state.duration || state.currentTime + 10, state.currentTime + delta));
        state.currentTime = next;
        if (ytPlayer && ytPlayer.seekTo) ytPlayer.seekTo(next, true);
        flashSkip(delta < 0 ? "« 10s" : "10s »");
        syncProgressUi();
        scheduleAutoHide();
      } else if (act === "mute") {
        state.muted = !state.muted;
        if (ytPlayer) { if (state.muted) ytPlayer.mute(); else ytPlayer.unMute(); }
        muteBtn.textContent = state.muted ? "🔇" : "🔊";
        scheduleAutoHide();
      } else if (act === "lock") {
        state.locked = true;
        chrome.hidden = true;
        unlockBtn.hidden = false;
      } else if (act === "full") {
        if (document.fullscreenElement) document.exitFullscreen().catch(function () {});
        else if (root.requestFullscreen) root.requestFullscreen().catch(function () {});
        scheduleAutoHide();
      } else if (act === "mini") {
        state.mini = !state.mini;
        root.classList.toggle("is-mini", state.mini);
        scheduleAutoHide();
      } else if (act === "audio") {
        state.audioOnly = !state.audioOnly;
        root.classList.toggle("is-audio-only", state.audioOnly);
        audioFace.hidden = !state.audioOnly;
        scheduleAutoHide();
      } else if (act === "menu") {
        state.queueOpen = false;
        queuePanel.hidden = true;
        state.menuOpen = !state.menuOpen;
        renderPopover();
        scheduleAutoHide();
      } else if (act === "queue") {
        state.menuOpen = false;
        popover.hidden = true;
        state.queueOpen = !state.queueOpen;
        renderQueuePanel();
        scheduleAutoHide();
      } else if (act === "relookup") {
        performRelookup();
      }
    });

    unlockBtn.addEventListener("click", function () {
      state.locked = false;
      chrome.hidden = false;
      unlockBtn.hidden = true;
      scheduleAutoHide();
    });

    ensureYouTubeApi(function () {
      if (state.destroyed) return;
      var origin = /^https?:/i.test(window.location.origin) ? window.location.origin : "https://dmxplay.site";
      ytPlayer = new window.YT.Player(slotId, {
        videoId: state.videoId,
        host: "https://www.youtube-nocookie.com",
        playerVars: {
          autoplay: 1,
          controls: 0,
          disablekb: 1,
          fs: 0,
          playsinline: 1,
          rel: 0,
          modestbranding: 1,
          iv_load_policy: 3,
          enablejsapi: 1,
          origin: origin
        },
        events: {
          onReady: function (ev) {
            if (state.destroyed) return;
            var ifr = ev.target.getIframe && ev.target.getIframe();
            if (ifr) ifr.setAttribute("referrerpolicy", "strict-origin-when-cross-origin");
            try { ev.target.setPlaybackRate(state.speed); } catch (_) {}
            try { ev.target.playVideo(); } catch (_) {}
            state.buffering = false;
            spinner.hidden = true;
            pollTimer = setInterval(function () {
              if (state.destroyed || !ytPlayer || !ytPlayer.getCurrentTime) return;
              try {
                state.currentTime = Number(ytPlayer.getCurrentTime() || 0);
                state.duration = Number(ytPlayer.getDuration() || 0);
                state.buffered = Number(ytPlayer.getVideoLoadedFraction() || 0);
                if (ytPlayer.getAvailableQualityLevels) {
                  var lvls = ytPlayer.getAvailableQualityLevels() || [];
                  if (lvls.length > 0) state.qualities = ["auto"].concat(lvls.filter(function (x, i, a) { return x && x !== "auto" && a.indexOf(x) === i; }));
                }
                syncProgressUi();
              } catch (_) {}
            }, 350);
            scheduleAutoHide();
          },
          onStateChange: function (ev) {
            if (state.destroyed) return;
            if (ev.data === 1) {
              state.playing = true;
              state.buffering = false;
              playBtn.textContent = "❚❚";
              spinner.hidden = true;
              hideError();
              scheduleAutoHide();
            } else if (ev.data === 2) {
              state.playing = false;
              state.buffering = false;
              playBtn.textContent = "▶";
              spinner.hidden = true;
              scheduleAutoHide();
            } else if (ev.data === 3) {
              state.buffering = true;
              spinner.hidden = false;
            } else if (ev.data === 0) {
              state.playing = false;
              state.buffering = false;
              playBtn.textContent = "▶";
              spinner.hidden = true;
              if (state.autoNext && state.queue.length > 0) {
                switchToVideo(state.queue[0]);
              }
            }
          },
          onError: function (ev) {
            if (state.destroyed) return;
            var code = parseInt(ev && ev.data, 10) || 153;
            state.errorCode = code;
            state.playing = false;
            state.buffering = false;
            if ((code === 100 || code === 101 || code === 150 || code === 153) && state.triedIds.size < 3) {
              performRelookup();
            } else {
              showError("YouTube playback error " + code + ". Retry lookup or open on YouTube.");
            }
          }
        }
      });
    });

    if (state.queue.length === 0) {
      fetchUpNextQueue(state.title, state.subtitle, state.videoId).then(function (list) {
        if (!state.destroyed && list.length > 0) {
          state.queue = list;
          if (state.queueOpen) renderQueuePanel();
        }
      });
    }

    var instance = {
      destroy: function () {
        state.destroyed = true;
        if (hideTimer) clearTimeout(hideTimer);
        if (pollTimer) clearInterval(pollTimer);
        if (ytPlayer && ytPlayer.destroy) try { ytPlayer.destroy(); } catch (_) {}
        if (root.parentNode) root.parentNode.removeChild(root);
      }
    };
    activeInstance = instance;
    return instance;
  }

  window.DMXYouTubePlayer = {
    mount: mount,
    destroyActive: destroyActive,
    ensureReferrerMeta: ensureReferrerMeta
  };
})();
