/* DMXplay Web Social Chats — Live synced with Android app via Firebase Firestore + Web Crypto E2EE */
(function () {
  "use strict";

  const STICKERS = [
    { id: "popcorn", emoji: "🍿", label: "Popcorn Time" },
    { id: "fire", emoji: "🔥", label: "Pure Fire" },
    { id: "heart", emoji: "💖", label: "Loved It" },
    { id: "mindblown", emoji: "🤯", label: "Plot Twist" },
    { id: "laugh", emoji: "😂", label: "So Funny" },
    { id: "clap", emoji: "👏", label: "Masterpiece" },
    { id: "anime", emoji: "⚡", label: "Anime Hype" },
    { id: "music", emoji: "🎧", label: "Vibe Check" },
    { id: "livetv", emoji: "📺", label: "Live Now" },
    { id: "trophy", emoji: "🏆", label: "5 Stars" }
  ];
  const QUICK_REACTIONS = ["❤️", "🔥", "😂", "😮", "👍", "🎬"];
  const MENTION_META = {
    user: { emoji: "👤", label: "User", cls: "mp-user" },
    movie: { emoji: "🎬", label: "Movie", cls: "mp-movie" },
    series: { emoji: "📺", label: "Series", cls: "mp-series" },
    anime: { emoji: "⚡", label: "Anime", cls: "mp-anime" },
    iptv: { emoji: "📡", label: "Live TV", cls: "mp-iptv" },
    music: { emoji: "🎵", label: "Music", cls: "mp-music" },
    rating: { emoji: "⭐", label: "Rating", cls: "mp-rating" }
  };

  // --- Cross-platform Web Crypto AES-256-GCM + PBKDF2-SHA256 ---
  function bytesToB64(bytes) {
    let bin = "";
    const arr = new Uint8Array(bytes);
    for (let i = 0; i < arr.length; i++) bin += String.fromCharCode(arr[i]);
    return btoa(bin);
  }
  function b64ToUrlSafe(b64) {
    return b64.replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  }
  function b64ToBytes(str) {
    let clean = String(str || "").trim().replace(/-/g, "+").replace(/_/g, "/");
    while (clean.length % 4) clean += "=";
    const bin = atob(clean);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }
  async function fingerprint(rawKey) {
    const hash = await crypto.subtle.digest("SHA-256", rawKey);
    return Array.from(new Uint8Array(hash)).slice(0, 6).map((b) => b.toString(16).padStart(2, "0")).join("");
  }
  function generateKeyBytes() {
    const k = new Uint8Array(32);
    crypto.getRandomValues(k);
    return k;
  }
  async function derivePassphraseKey(passphrase, roomId) {
    const enc = new TextEncoder();
    const baseKey = await crypto.subtle.importKey("raw", enc.encode(passphrase.trim()), "PBKDF2", false, ["deriveBits"]);
    const bits = await crypto.subtle.deriveBits(
      { name: "PBKDF2", salt: enc.encode("dmxplay-chat-v1:" + roomId), iterations: 100000, hash: "SHA-256" },
      baseKey,
      256
    );
    return new Uint8Array(bits);
  }
  async function encryptEnvelope(text, rawKey, extra) {
    const iv = new Uint8Array(12);
    crypto.getRandomValues(iv);
    const payload = { t: text || "" };
    if (extra && extra.photo) payload.p = extra.photo;
    if (extra && extra.linkUrl) payload.u = extra.linkUrl;
    if (extra && extra.linkLabel) payload.l = extra.linkLabel;
    const aesKey = await crypto.subtle.importKey("raw", rawKey, "AES-GCM", false, ["encrypt"]);
    const ct = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, aesKey, new TextEncoder().encode(JSON.stringify(payload)));
    return {
      ciphertext: bytesToB64(ct),
      iv: bytesToB64(iv),
      keyFingerprint: await fingerprint(rawKey)
    };
  }
  async function decryptEnvelope(doc, rawKey) {
    if (!rawKey) return { ok: false, text: "Locked message — enter room passphrase to decrypt." };
    try {
      const aesKey = await crypto.subtle.importKey("raw", rawKey, "AES-GCM", false, ["decrypt"]);
      const plainBuf = await crypto.subtle.decrypt(
        { name: "AES-GCM", iv: b64ToBytes(doc.iv) },
        aesKey,
        b64ToBytes(doc.ciphertext)
      );
      const plain = new TextDecoder().decode(plainBuf);
      if (plain.startsWith("{")) {
        const obj = JSON.parse(plain);
        return {
          ok: true,
          text: String(obj.t || ""),
          photo: obj.p ? String(obj.p) : null,
          linkUrl: sanitizeUrl(obj.u),
          linkLabel: obj.l ? String(obj.l) : null
        };
      }
      return { ok: true, text: plain };
    } catch (_) {
      return { ok: false, text: "Encrypted with a different key." };
    }
  }
  function sanitizeUrl(raw) {
    if (!raw) return null;
    const s = String(raw).trim();
    return /^https?:\/\//i.test(s) ? s.slice(0, 500) : null;
  }

  function extractMentionUids(text) {
    const out = new Set();
    const re = /@\[user:([^:\]]+):[^\]]+\]/gi;
    let m;
    while ((m = re.exec(text)) !== null) if (m[1].trim()) out.add(m[1].trim());
    return Array.from(out).slice(0, 10);
  }
  function extractRawHandles(text) {
    const cleaned = text.replace(/@\[[a-z]+:[^:\]]+:[^\]]+\]/gi, " ").toLowerCase();
    const out = new Set();
    const re = /@([a-z0-9_.]{3,32})/g;
    let m;
    while ((m = re.exec(cleaned)) !== null) out.add(m[1]);
    return out;
  }
  function previewText(input, maxLen) {
    return String(input || "").replace(/@\[[a-z]+:[^:\]]+:([^\]]+)\]/gi, "@$1").replace(/\s+/g, " ").trim().slice(0, maxLen || 90);
  }
  function activeAtQuery(text) {
    const idx = text.lastIndexOf("@");
    if (idx < 0) return null;
    if (idx > 0 && !/\s/.test(text[idx - 1])) return null;
    const tail = text.slice(idx + 1);
    if (tail.includes("[") || tail.includes("]") || tail.includes("\n") || tail.length > 28) return null;
    return tail;
  }

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  // --- Module State (strictly wiped on sign-out / account change) ---
  const state = {
    user: null,
    myProfile: null,
    profiles: [],
    rooms: [],
    alerts: [],
    seenAlertIds: new Set(),
    initialAlertsLoaded: false,
    filter: "ALL",
    activeRoom: null,
    messages: [],
    keyCache: new Map(), // roomId -> Uint8Array
    reactionUnsubs: [],
    mentionCategory: null,
    replyTarget: null,
    stickersOpen: false,
    unsubs: []
  };

  function keyStorageKey(uid, roomId) {
    return "dmx_chat_k_" + uid + "_" + roomId;
  }
  function saveLocalKey(roomId, rawKey) {
    state.keyCache.set(roomId, rawKey);
    if (state.user) {
      try { sessionStorage.setItem(keyStorageKey(state.user.uid, roomId), b64ToUrlSafe(bytesToB64(rawKey))); } catch (_) {}
    }
  }
  function resolveRoomKey(room) {
    if (!room) return null;
    if (state.keyCache.has(room.id)) return state.keyCache.get(room.id);
    if (state.user) {
      try {
        const stored = sessionStorage.getItem(keyStorageKey(state.user.uid, room.id));
        if (stored) {
          const b = b64ToBytes(stored);
          if (b.length === 32) { state.keyCache.set(room.id, b); return b; }
        }
      } catch (_) {}
    }
    if (!room.passphraseLocked && room.autoKeyB64) {
      try {
        const b = b64ToBytes(room.autoKeyB64);
        if (b.length === 32) { saveLocalKey(room.id, b); return b; }
      } catch (_) {}
    }
    return null;
  }

  function clearSession() {
    state.unsubs.forEach((fn) => { try { fn(); } catch (_) {} });
    state.unsubs = [];
    clearMsgUnsubs();
    state.user = null;
    state.myProfile = null;
    state.profiles = [];
    state.rooms = [];
    state.alerts = [];
    state.seenAlertIds.clear();
    state.initialAlertsLoaded = false;
    state.activeRoom = null;
    state.messages = [];
    state.keyCache.clear();
    state.replyTarget = null;
    updateBadges();
    renderAll();
  }
  function clearMsgUnsubs() {
    state.reactionUnsubs.forEach((fn) => { try { fn(); } catch (_) {} });
    state.reactionUnsubs = [];
  }

  function notify(msg) {
    const box = document.getElementById("toast-box");
    if (!box) return;
    const t = el("div", "toast", msg);
    box.appendChild(t);
    setTimeout(() => t.remove(), 3400);
  }

  function showLiveBanner(alert) {
    const existing = document.getElementById("web-chat-live-banner");
    if (existing) existing.remove();
    const banner = el("div", "chat-live-banner glass-panel");
    banner.id = "web-chat-live-banner";
    const meta = el("div", "chat-live-banner-meta");
    meta.appendChild(el("strong", "", alert.title || "DMXplay Alert"));
    meta.appendChild(el("span", "", alert.preview || "Tap to open"));
    banner.appendChild(meta);
    const openBtn = el("button", "btn btn-primary btn-sm", "Open");
    openBtn.type = "button";
    openBtn.onclick = () => {
      banner.remove();
      if (window.DMXFirebase) window.DMXFirebase.markAlertRead(alert.id).catch(() => {});
      const chatsBtn = document.querySelector('[data-view="chats"]');
      if (chatsBtn) chatsBtn.click();
      if (alert.roomId) {
        const r = state.rooms.find((x) => x.id === alert.roomId);
        if (r) openRoom(r);
      }
    };
    const closeBtn = el("button", "circle-btn", "×");
    closeBtn.type = "button";
    closeBtn.onclick = () => banner.remove();
    banner.appendChild(openBtn);
    banner.appendChild(closeBtn);
    document.body.appendChild(banner);
    setTimeout(() => { if (banner.parentNode) banner.remove(); }, 6500);

    if (typeof Notification !== "undefined" && Notification.permission === "granted") {
      try {
        new Notification(alert.title || "DMXplay Alert", { body: alert.preview || "", icon: "./assets/favicon.png" });
      } catch (_) {}
    }
  }

  function updateBadges() {
    const unread = state.alerts.filter((a) => !a.readState).length;
    document.querySelectorAll(".js-chats-badge").forEach((b) => {
      b.hidden = unread <= 0;
      b.textContent = unread > 99 ? "99+" : String(unread);
    });
  }

  function roomDisplayName(room) {
    if (!room) return "";
    if (room.roomType !== "DM" || !state.user) return room.name || "Chat";
    const peerUid = (room.memberUids || []).find((id) => id !== state.user.uid);
    const peer = state.profiles.find((p) => p.uid === peerUid);
    return (peer && peer.displayName) || room.name || "Direct Message";
  }

  function buildMentionCatalog() {
    const list = [];
    state.profiles.filter((p) => !state.user || p.uid !== state.user.uid).forEach((p) => {
      list.push({ category: "user", targetId: p.uid, title: p.handle, subtitle: p.displayName + " • " + (p.tierLabel || "FREE") });
    });
    const catalog = window.DMX_CATALOG_ITEMS || [];
    catalog.slice(0, 36).forEach((m) => {
      const cat = m.type === "animation" ? "anime" : (m.type === "series" ? "series" : "movie");
      list.push({ category: cat, targetId: m.id, title: m.title, subtitle: (m.year || "") + " • ★ " + (m.rating || "4.8") });
      list.push({ category: "rating", targetId: m.id, title: m.title + " (" + (m.rating || "4.8") + "★)", subtitle: "User Ratings & Reviews" });
    });
    list.push({ category: "iptv", targetId: "live_tv", title: "DMXplay Live TV", subtitle: "IPTV Channels" });
    list.push({ category: "music", targetId: "music_hub", title: "DMXplay Music", subtitle: "Stream Songs & Radio" });
    return list;
  }

  function openRoom(room) {
    state.activeRoom = room;
    state.replyTarget = null;
    state.messages = [];
    clearMsgUnsubs();
    if (state.msgUnsub) { try { state.msgUnsub(); } catch (_) {} state.msgUnsub = null; }
    if (!state.user || !window.DMXFirebase) return;
    state.msgUnsub = window.DMXFirebase.listenMessages(room, state.user.uid, async (rawList) => {
      const key = resolveRoomKey(room);
      const dec = await Promise.all(rawList.map(async (d) => ({ doc: d, dec: await decryptEnvelope(d, key) })));
      state.messages = dec;
      renderThread();
    });
    renderAll();
  }

  async function bindUser(user, tier) {
    if (state.user && state.user.uid === user.uid) return;
    clearSession();
    state.user = user;
    const tierLabel = tier && tier.lifetime ? "LIFETIME" : (tier && tier.isPremium ? "PREMIUM" : "FREE");
    state.myProfile = await window.DMXFirebase.ensurePublicProfile(tierLabel);
    state.unsubs.push(
      window.DMXFirebase.listenPublicProfiles((list) => { state.profiles = list; renderInbox(); renderHeaderHandle(); }),
      window.DMXFirebase.listenRooms(user.uid, (list) => {
        state.rooms = list;
        if (state.activeRoom) {
          const fresh = list.find((r) => r.id === state.activeRoom.id);
          if (fresh) state.activeRoom = fresh;
        }
        renderInbox();
      }),
      window.DMXFirebase.listenAlerts(user.uid, (list) => {
        state.alerts = list;
        updateBadges();
        if (!state.initialAlertsLoaded) {
          list.forEach((a) => state.seenAlertIds.add(a.id));
          state.initialAlertsLoaded = true;
        } else {
          const newest = list.find((a) => !a.readState && !state.seenAlertIds.has(a.id));
          if (newest) {
            state.seenAlertIds.add(newest.id);
            showLiveBanner(newest);
          }
        }
        if (state.filter === "ALERTS") renderInbox();
      })
    );
    renderAll();
  }

  function renderHeaderHandle() {
    const h = document.getElementById("web-chat-handle");
    if (h) h.textContent = state.myProfile ? ("@" + state.myProfile.handle + " • E2EE Active") : "Encrypted Rooms & DMs";
  }

  function renderAll() {
    const signedOut = document.getElementById("web-chats-signed-out");
    const shell = document.getElementById("web-chats-shell");
    if (!signedOut || !shell) return;
    if (!state.user) {
      signedOut.hidden = false;
      shell.hidden = true;
      return;
    }
    signedOut.hidden = true;
    shell.hidden = false;
    renderHeaderHandle();
    renderInbox();
    renderThread();
  }

  function renderInbox() {
    const listEl = document.getElementById("web-chat-list");
    if (!listEl) return;
    listEl.textContent = "";

    document.querySelectorAll(".chat-filter-pill").forEach((btn) => {
      const f = btn.dataset.chatFilter;
      btn.classList.toggle("active", f === state.filter);
      if (f === "ALERTS") {
        const unread = state.alerts.filter((a) => !a.readState).length;
        btn.textContent = unread > 0 ? ("Alerts (" + unread + ")") : "Alerts";
      }
    });

    if (state.filter === "ALERTS") {
      if (!state.alerts.length) {
        listEl.appendChild(el("div", "chat-empty-note", "No @mention or invite alerts yet."));
        return;
      }
      state.alerts.forEach((a) => {
        const row = el("button", "chat-room-row" + (a.readState ? "" : " is-unread"));
        row.type = "button";
        const body = el("div", "chat-room-meta");
        body.appendChild(el("strong", "", a.title || "Alert"));
        body.appendChild(el("span", "", a.preview || ""));
        row.appendChild(body);
        row.onclick = () => {
          window.DMXFirebase.markAlertRead(a.id).catch(() => {});
          if (a.roomId) {
            const found = state.rooms.find((r) => r.id === a.roomId);
            if (found) openRoom(found);
          } else if (a.subjectId && window.DMX_OPEN_TITLE_BY_ID) {
            window.DMX_OPEN_TITLE_BY_ID(a.subjectId);
          }
        };
        listEl.appendChild(row);
      });
      return;
    }

    const filtered = state.rooms.filter((r) => state.filter === "ALL" || r.roomType === state.filter);
    if (!filtered.length) {
      listEl.appendChild(el("div", "chat-empty-note", "No conversations here yet. Create a fun-base group or start a private DM."));
      return;
    }
    filtered.forEach((r) => {
      const row = el("button", "chat-room-row" + (state.activeRoom && state.activeRoom.id === r.id ? " active" : ""));
      row.type = "button";
      const av = el("span", "chat-room-avatar", r.iconEmoji || "💬");
      const meta = el("div", "chat-room-meta");
      const titleLine = el("div", "chat-room-title-line");
      titleLine.appendChild(el("strong", "", roomDisplayName(r)));
      if (r.passphraseLocked) titleLine.appendChild(el("span", "chat-lock-tag", "LOCKED"));
      meta.appendChild(titleLine);
      meta.appendChild(el("span", "", r.lastPreview || "Encrypted chat"));
      row.appendChild(av);
      row.appendChild(meta);
      row.appendChild(el("span", "chat-type-pill", r.roomType));
      row.onclick = () => openRoom(r);
      listEl.appendChild(row);
    });
  }

  function renderRichText(container, text) {
    const re = /@\[(user|movie|series|anime|iptv|music|rating):([^:\]]+):([^\]]+)\]/gi;
    let cursor = 0;
    let m;
    const pills = [];
    const textWrap = el("div", "chat-bubble-text");
    while ((m = re.exec(text)) !== null) {
      if (m.index > cursor) textWrap.appendChild(document.createTextNode(text.slice(cursor, m.index)));
      const cat = m[1].toLowerCase();
      const targetId = m[2].trim();
      const label = m[3].trim();
      const meta = MENTION_META[cat] || MENTION_META.movie;
      const pill = el("button", "mention-pill " + meta.cls, meta.emoji + " @" + label);
      pill.type = "button";
      pill.onclick = (e) => {
        e.stopPropagation();
        if (cat === "user") {
          const peer = state.profiles.find((p) => p.uid === targetId);
          if (peer) startDm(peer);
        } else if (cat === "movie" || cat === "series" || cat === "anime" || cat === "rating") {
          if (window.DMX_OPEN_TITLE_BY_ID) window.DMX_OPEN_TITLE_BY_ID(targetId);
        } else {
          notify("Open the DMXplay mobile app for Live TV & Music!");
        }
      };
      pills.push(pill);
      cursor = re.lastIndex;
    }
    if (cursor < text.length) textWrap.appendChild(document.createTextNode(text.slice(cursor)));
    if (textWrap.textContent.trim()) container.appendChild(textWrap);
    if (pills.length) {
      const strip = el("div", "mention-pill-strip");
      pills.forEach((p) => strip.appendChild(p));
      container.appendChild(strip);
    }
  }

  function renderThread() {
    const empty = document.getElementById("web-chat-thread-empty");
    const active = document.getElementById("web-chat-thread-active");
    if (!empty || !active) return;
    const room = state.activeRoom;
    if (!room) {
      empty.hidden = false;
      active.hidden = true;
      return;
    }
    empty.hidden = true;
    active.hidden = false;

    const titleEl = document.getElementById("web-chat-room-title");
    const subEl = document.getElementById("web-chat-room-sub");
    const addBtn = document.getElementById("web-chat-add-member-btn");
    const delBtn = document.getElementById("web-chat-delete-room-btn");
    if (titleEl) titleEl.textContent = (room.iconEmoji || "💬") + " " + roomDisplayName(room);
    if (subEl) {
      subEl.textContent = (room.passphraseLocked ? "🔒 Locked E2EE" : "🛡️ AES-256 E2EE") +
        " • #" + String(room.keyFingerprint || "").slice(0, 6) +
        (room.inviteCode ? (" • Code: " + room.inviteCode) : "");
    }
    if (addBtn) addBtn.hidden = room.roomType !== "GROUP";
    if (delBtn) delBtn.hidden = !state.user || room.ownerUid !== state.user.uid;

    const lockBar = document.getElementById("web-chat-unlock-bar");
    const needsUnlock = Boolean(room.passphraseLocked && !resolveRoomKey(room));
    if (lockBar) lockBar.hidden = !needsUnlock;

    const stream = document.getElementById("web-chat-messages");
    if (!stream) return;
    stream.textContent = "";
    clearMsgUnsubs();

    state.messages.forEach(({ doc: m, dec }) => {
      const mine = state.user && m.senderUid === state.user.uid;
      const wrap = el("div", "chat-msg-wrap" + (mine ? " mine" : ""));
      if (!mine) wrap.appendChild(el("div", "chat-msg-sender", m.senderName + " • @" + m.senderHandle));
      const bubble = el("div", "chat-bubble" + (mine ? " mine" : ""));
      if (m.replyPreview) bubble.appendChild(el("div", "chat-reply-quote", m.replyPreview));

      if (m.messageType === "STICKER") {
        const st = STICKERS.find((x) => x.id === m.stickerId);
        bubble.appendChild(el("div", "chat-sticker-big", st ? st.emoji : "✨"));
        bubble.appendChild(el("div", "chat-sticker-label", st ? st.label : dec.text));
      } else if (m.messageType === "PHOTO" && dec.photo) {
        const img = document.createElement("img");
        img.className = "chat-photo-img";
        img.alt = "Shared encrypted photo";
        img.src = "data:image/jpeg;base64," + dec.photo;
        bubble.appendChild(img);
        if (dec.text) renderRichText(bubble, dec.text);
      } else if (m.messageType === "LINK" && dec.linkUrl) {
        const a = document.createElement("a");
        a.className = "chat-link-card";
        a.href = dec.linkUrl;
        a.target = "_blank";
        a.rel = "noopener noreferrer";
        a.appendChild(el("strong", "", dec.linkLabel || "Open Media Link"));
        a.appendChild(el("span", "", dec.linkUrl));
        bubble.appendChild(a);
      } else {
        renderRichText(bubble, dec.text || "");
      }

      // Reaction chips container
      const reactRow = el("div", "chat-reactions-row");
      const unsubR = window.DMXFirebase.listenReactions(room, m.id, state.user.uid, (list) => {
        reactRow.textContent = "";
        const counts = {};
        list.forEach((r) => { counts[r.emoji] = (counts[r.emoji] || 0) + 1; });
        Object.keys(counts).forEach((emoji) => {
          const pill = el("button", "chat-react-pill", emoji + " " + counts[emoji]);
          pill.type = "button";
          pill.onclick = () => window.DMXFirebase.toggleReaction(room, m.id, emoji).catch(() => {});
          reactRow.appendChild(pill);
        });
      });
      state.reactionUnsubs.push(unsubR);

      // Quick actions bar on hover/click
      const actions = el("div", "chat-bubble-actions");
      QUICK_REACTIONS.forEach((emoji) => {
        const b = el("button", "", emoji);
        b.type = "button";
        b.title = "React " + emoji;
        b.onclick = () => window.DMXFirebase.toggleReaction(room, m.id, emoji).catch(() => {});
        actions.appendChild(b);
      });
      const repBtn = el("button", "", "Reply");
      repBtn.type = "button";
      repBtn.onclick = () => {
        state.replyTarget = { id: m.id, senderUid: m.senderUid, senderName: m.senderName, text: dec.text };
        renderReplyBar();
      };
      actions.appendChild(repBtn);
      if (mine) {
        const del = el("button", "danger-act", "Delete");
        del.type = "button";
        del.onclick = () => window.DMXFirebase.deleteChatMessage(room.id, m.id).catch(() => {});
        actions.appendChild(del);
      }

      wrap.appendChild(bubble);
      wrap.appendChild(reactRow);
      wrap.appendChild(actions);
      stream.appendChild(wrap);
    });
    stream.scrollTop = stream.scrollHeight;
    renderReplyBar();
  }

  function renderReplyBar() {
    const bar = document.getElementById("web-chat-reply-bar");
    if (!bar) return;
    if (!state.replyTarget) { bar.hidden = true; return; }
    bar.hidden = false;
    const txt = document.getElementById("web-chat-reply-text");
    if (txt) txt.textContent = "Replying to " + state.replyTarget.senderName + ": " + previewText(state.replyTarget.text, 60);
  }

  function renderMentionTray() {
    const tray = document.getElementById("web-chat-mention-tray");
    const input = document.getElementById("web-chat-input");
    if (!tray || !input) return;
    const q = activeAtQuery(input.value);
    if (q === null) { tray.hidden = true; return; }
    tray.hidden = false;
    tray.textContent = "";

    const tabs = el("div", "mention-tray-tabs");
    ["all", "user", "movie", "series", "anime", "iptv", "music", "rating"].forEach((cat) => {
      const active = (cat === "all" && !state.mentionCategory) || state.mentionCategory === cat;
      const b = el("button", "mention-tab" + (active ? " active" : ""), cat === "all" ? "All" : MENTION_META[cat].emoji + " " + MENTION_META[cat].label);
      b.type = "button";
      b.onclick = () => { state.mentionCategory = cat === "all" ? null : cat; renderMentionTray(); };
      tabs.appendChild(b);
    });
    tray.appendChild(tabs);

    const ql = q.trim().toLowerCase();
    const matches = buildMentionCatalog().filter((it) => {
      if (state.mentionCategory && it.category !== state.mentionCategory) return false;
      return !ql || it.title.toLowerCase().includes(ql) || it.subtitle.toLowerCase().includes(ql);
    }).slice(0, 10);

    const itemsBox = el("div", "mention-tray-list");
    if (!matches.length) {
      itemsBox.appendChild(el("div", "chat-empty-note", "No matches yet."));
    } else {
      matches.forEach((it) => {
        const row = el("button", "mention-tray-item");
        row.type = "button";
        const meta = MENTION_META[it.category];
        row.appendChild(el("span", "mention-tray-emoji", meta.emoji));
        const txt = el("div", "mention-tray-copy");
        txt.appendChild(el("strong", "", it.category === "user" ? ("@" + it.title) : it.title));
        txt.appendChild(el("span", "", it.subtitle));
        row.appendChild(txt);
        row.onclick = () => {
          const safeTitle = it.title.replace(/[\]:]/g, " ").trim().slice(0, 60);
          const token = "@[" + it.category + ":" + it.targetId + ":" + safeTitle + "] ";
          const idx = input.value.lastIndexOf("@");
          input.value = idx >= 0 ? input.value.slice(0, idx) + token : input.value + " " + token;
          tray.hidden = true;
          input.focus();
        };
        itemsBox.appendChild(row);
      });
    }
    tray.appendChild(itemsBox);
  }

  async function sendMessage(text, messageType, extra) {
    const room = state.activeRoom;
    if (!room || !state.user) return;
    const key = resolveRoomKey(room);
    if (!key) { notify("Unlock this room with its passphrase first."); return; }
    const cleanText = String(text || "").trim().slice(0, 1600);
    if (messageType === "TEXT" && !cleanText) return;
    const enc = await encryptEnvelope(cleanText, key, extra);
    const mentioned = new Set(extractMentionUids(cleanText));
    const handles = extractRawHandles(cleanText);
    state.profiles.forEach((p) => { if (handles.has(String(p.handle || "").toLowerCase())) mentioned.add(p.uid); });
    const lastPreview = room.passphraseLocked
      ? "🔒 Encrypted message"
      : messageType === "PHOTO" ? "📷 Sent a photo"
      : messageType === "STICKER" ? ((STICKERS.find((s) => s.id === (extra && extra.stickerId)) || {}).emoji || "✨") + " Sticker"
      : messageType === "LINK" ? "🔗 Shared a link"
      : previewText(cleanText, 90);
    await window.DMXFirebase.sendChatMessage({
      room,
      senderName: (state.myProfile && state.myProfile.displayName) || state.user.displayName || "Viewer",
      senderHandle: (state.myProfile && state.myProfile.handle) || "viewer",
      messageType,
      ciphertext: enc.ciphertext,
      iv: enc.iv,
      keyFingerprint: enc.keyFingerprint,
      mentionedUids: Array.from(mentioned),
      stickerId: extra && extra.stickerId,
      replyToId: state.replyTarget && state.replyTarget.id,
      replyPreview: state.replyTarget ? (room.passphraseLocked ? "Encrypted message" : (state.replyTarget.senderName + ": " + previewText(state.replyTarget.text, 55))) : "",
      replyTargetUid: state.replyTarget && state.replyTarget.senderUid,
      lastPreview
    });
    state.replyTarget = null;
    renderReplyBar();
  }

  async function startDm(peer) {
    if (!state.user || !peer || peer.uid === state.user.uid) return;
    const sorted = [state.user.uid, peer.uid].sort();
    const dmId = ("dm_" + sorted[0].slice(0, 16) + "_" + sorted[1].slice(0, 16)).replace(/[^a-zA-Z0-9_-]/g, "_");
    const existing = await window.DMXFirebase.openDmRoom(dmId);
    if (existing) { openRoom(existing); return; }
    const keyBytes = generateKeyBytes();
    const fp = await fingerprint(keyBytes);
    const created = await window.DMXFirebase.createChatRoom({
      roomId: dmId,
      roomType: "DM",
      name: ((state.myProfile && state.myProfile.displayName) || "Viewer").slice(0, 36) + " & " + peer.displayName.slice(0, 36),
      iconEmoji: "🔒",
      memberUids: sorted,
      passphraseLocked: false,
      autoKeyB64: b64ToUrlSafe(bytesToB64(keyBytes)),
      keyFingerprint: fp
    });
    saveLocalKey(dmId, keyBytes);
    openRoom(created);
  }

  function compressImageFile(file) {
    return new Promise((resolve) => {
      const reader = new FileReader();
      reader.onload = () => {
        const img = new Image();
        img.onload = () => {
          const scale = Math.min(1, 640 / Math.max(img.width, img.height));
          const canvas = document.createElement("canvas");
          canvas.width = Math.max(1, Math.round(img.width * scale));
          canvas.height = Math.max(1, Math.round(img.height * scale));
          canvas.getContext("2d").drawImage(img, 0, 0, canvas.width, canvas.height);
          let q = 0.72;
          let dataUrl = canvas.toDataURL("image/jpeg", q);
          while (dataUrl.length > 210000 && q > 0.25) { q -= 0.1; dataUrl = canvas.toDataURL("image/jpeg", q); }
          resolve(dataUrl.length <= 215000 ? dataUrl.split(",")[1] : null);
        };
        img.onerror = () => resolve(null);
        img.src = reader.result;
      };
      reader.onerror = () => resolve(null);
      reader.readAsDataURL(file);
    });
  }

  function wireDom() {
    document.querySelectorAll(".chat-filter-pill").forEach((btn) => {
      btn.addEventListener("click", () => { state.filter = btn.dataset.chatFilter; renderInbox(); });
    });

    const input = document.getElementById("web-chat-input");
    if (input) {
      input.addEventListener("input", renderMentionTray);
      input.addEventListener("keydown", (e) => {
        if (e.key === "Enter" && !e.shiftKey) {
          e.preventDefault();
          const val = input.value;
          input.value = "";
          renderMentionTray();
          sendMessage(val, "TEXT").catch((err) => notify(err.message));
        }
      });
    }

    const sendBtn = document.getElementById("web-chat-send-btn");
    if (sendBtn && input) {
      sendBtn.addEventListener("click", () => {
        const val = input.value;
        input.value = "";
        renderMentionTray();
        sendMessage(val, "TEXT").catch((err) => notify(err.message));
      });
    }

    const atBtn = document.getElementById("web-chat-at-btn");
    if (atBtn && input) {
      atBtn.addEventListener("click", () => {
        input.value = (input.value && !input.value.endsWith(" ")) ? (input.value + " @") : (input.value + "@");
        input.focus();
        renderMentionTray();
      });
    }

    const stickerBtn = document.getElementById("web-chat-sticker-btn");
    const stickerRow = document.getElementById("web-chat-sticker-row");
    if (stickerRow) {
      STICKERS.forEach((st) => {
        const b = el("button", "chat-sticker-pick", st.emoji + " " + st.label);
        b.type = "button";
        b.onclick = () => {
          stickerRow.hidden = true;
          sendMessage(st.label, "STICKER", { stickerId: st.id }).catch((err) => notify(err.message));
        };
        stickerRow.appendChild(b);
      });
    }
    if (stickerBtn && stickerRow) stickerBtn.addEventListener("click", () => { stickerRow.hidden = !stickerRow.hidden; });

    const photoInput = document.getElementById("web-chat-photo-input");
    const photoBtn = document.getElementById("web-chat-photo-btn");
    if (photoBtn && photoInput) photoBtn.addEventListener("click", () => photoInput.click());
    if (photoInput) {
      photoInput.addEventListener("change", async () => {
        const file = photoInput.files && photoInput.files[0];
        photoInput.value = "";
        if (!file) return;
        const b64 = await compressImageFile(file);
        if (!b64) { notify("Photo is too large to encrypt inside chat."); return; }
        await sendMessage(input ? input.value : "", "PHOTO", { photo: b64 }).catch((err) => notify(err.message));
        if (input) input.value = "";
      });
    }

    const linkBtn = document.getElementById("web-chat-link-btn");
    if (linkBtn) {
      linkBtn.addEventListener("click", () => {
        const url = window.prompt("Paste an https:// media link to share:");
        if (!url) return;
        const safe = sanitizeUrl(url);
        if (!safe) { notify("Only http:// or https:// links are allowed."); return; }
        const label = window.prompt("Optional title for this link:") || safe.replace(/^https?:\/\//i, "").slice(0, 42);
        sendMessage(label, "LINK", { linkUrl: safe, linkLabel: label }).catch((err) => notify(err.message));
      });
    }

    const replyCancel = document.getElementById("web-chat-reply-cancel");
    if (replyCancel) replyCancel.addEventListener("click", () => { state.replyTarget = null; renderReplyBar(); });

    const unlockBtn = document.getElementById("web-chat-unlock-btn");
    const unlockInput = document.getElementById("web-chat-unlock-input");
    if (unlockBtn && unlockInput) {
      unlockBtn.addEventListener("click", async () => {
        const room = state.activeRoom;
        if (!room || unlockInput.value.trim().length < 3) return;
        const derived = await derivePassphraseKey(unlockInput.value, room.id);
        const fp = await fingerprint(derived);
        if (room.keyFingerprint && fp !== room.keyFingerprint) {
          notify("Passphrase does not match this room's key.");
          return;
        }
        saveLocalKey(room.id, derived);
        unlockInput.value = "";
        notify("Room unlocked on this browser.");
        openRoom(room);
      });
    }

    const newGroupBtn = document.getElementById("web-chat-new-group-btn");
    if (newGroupBtn) {
      newGroupBtn.addEventListener("click", async () => {
        const name = window.prompt("Group / Public Room Name (e.g., Anime Night Squad):");
        if (!name || !name.trim()) return;
        const isPublic = window.confirm("OK = Public Lounge (open to everyone)\nCancel = Invite-Only Private Group");
        const passphrase = window.prompt("Optional E2EE Lock Passphrase (leave blank for automatic cross-device encryption):") || "";
        const roomId = "grp_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 6);
        const locked = passphrase.trim().length >= 3;
        const keyBytes = locked ? await derivePassphraseKey(passphrase, roomId) : generateKeyBytes();
        const fp = await fingerprint(keyBytes);
        const inviteCode = !isPublic ? Math.random().toString(36).slice(2, 8).toUpperCase() : "";
        const created = await window.DMXFirebase.createChatRoom({
          roomId,
          roomType: isPublic ? "PUBLIC" : "GROUP",
          name: name.trim(),
          iconEmoji: isPublic ? "🎬" : "💬",
          inviteCode,
          passphraseLocked: locked,
          autoKeyB64: locked ? "" : b64ToUrlSafe(bytesToB64(keyBytes)),
          keyFingerprint: fp,
          senderName: (state.myProfile && state.myProfile.displayName) || "DMXplay Viewer"
        });
        saveLocalKey(roomId, keyBytes);
        notify(locked ? "Passphrase-locked E2EE room created!" : "Room created!");
        openRoom(created);
      });
    }

    const newDmBtn = document.getElementById("web-chat-new-dm-btn");
    if (newDmBtn) {
      newDmBtn.addEventListener("click", () => {
        const others = state.profiles.filter((p) => !state.user || p.uid !== state.user.uid);
        if (!others.length) { notify("No other signed-in members found yet."); return; }
        const listText = others.slice(0, 12).map((p, i) => (i + 1) + ". " + p.displayName + " (@" + p.handle + ")").join("\n");
        const pick = window.prompt("Start Private DM — enter number:\n" + listText);
        const idx = parseInt(pick || "", 10) - 1;
        if (idx >= 0 && others[idx]) startDm(others[idx]).catch((err) => notify(err.message));
      });
    }

    const addMemBtn = document.getElementById("web-chat-add-member-btn");
    if (addMemBtn) {
      addMemBtn.addEventListener("click", () => {
        if (!state.activeRoom) return;
        const avail = state.profiles.filter((p) => !(state.activeRoom.memberUids || []).includes(p.uid));
        if (!avail.length) { notify("Everyone available is already in this group."); return; }
        const listText = avail.slice(0, 12).map((p, i) => (i + 1) + ". " + p.displayName + " (@" + p.handle + ")").join("\n");
        const pick = window.prompt("Add member — enter number:\n" + listText);
        const idx = parseInt(pick || "", 10) - 1;
        if (idx >= 0 && avail[idx]) {
          window.DMXFirebase.addMemberToGroup(state.activeRoom, avail[idx], state.myProfile)
            .then(() => notify("Added " + avail[idx].displayName + "!"))
            .catch((err) => notify(err.message));
        }
      });
    }

    const delRoomBtn = document.getElementById("web-chat-delete-room-btn");
    if (delRoomBtn) {
      delRoomBtn.addEventListener("click", () => {
        if (!state.activeRoom || !window.confirm("Delete this chat room?")) return;
        const id = state.activeRoom.id;
        window.DMXFirebase.deleteChatRoom(id).then(() => {
          state.activeRoom = null;
          renderThread();
          notify("Chat room deleted.");
        }).catch((err) => notify(err.message));
      });
    }

    const webSignInBtn = document.getElementById("web-chats-signin-btn");
    if (webSignInBtn) {
      webSignInBtn.addEventListener("click", () => {
        const authTrigger = document.getElementById("topbar-user-btn");
        if (authTrigger) authTrigger.click();
      });
    }

    const markAllBtn = document.getElementById("web-chat-mark-read-btn");
    if (markAllBtn) {
      markAllBtn.addEventListener("click", () => {
        window.DMXFirebase.markAllAlertsRead(state.alerts).catch(() => {});
      });
    }

    const notifEnableBtn = document.getElementById("web-chat-notif-perm-btn");
    if (notifEnableBtn && typeof Notification !== "undefined") {
      notifEnableBtn.addEventListener("click", () => {
        Notification.requestPermission().then((p) => {
          notify(p === "granted" ? "Browser mention alerts enabled!" : "Browser notifications remain off.");
        });
      });
    }
  }

  function initFirebaseHook() {
    if (!window.DMXFirebase) return;
    window.DMXFirebase.onAuthChange((user, tier) => {
      if (user) bindUser(user, tier);
      else clearSession();
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    wireDom();
    if (window.DMXFirebase) initFirebaseHook();
    else window.addEventListener("dmx-firebase-ready", initFirebaseHook, { once: true });
  });
})();
