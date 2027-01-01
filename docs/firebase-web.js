// Firebase Web SDK bridge for DMXplay Desktop & Responsive Web App
// Uses the EXACT same Firebase Auth project AND named Firestore database as the DMXplay Android app.
import { initializeApp } from "https://www.gstatic.com/firebasejs/10.12.5/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  updateProfile,
  sendEmailVerification,
  sendPasswordResetEmail,
  signOut,
  onAuthStateChanged
} from "https://www.gstatic.com/firebasejs/10.12.5/firebase-auth.js";
import {
  getFirestore,
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  getDocs,
  query,
  where,
  orderBy,
  limit,
  onSnapshot,
  writeBatch,
  serverTimestamp
} from "https://www.gstatic.com/firebasejs/10.12.5/firebase-firestore.js";

const FIRESTORE_DATABASE_ID = "ai-studio-android-dmxplay2-94ae57e6-a987-4ee6-80d5-64913de80d25";

// Firebase Auth popups load `<authDomain>/__/auth/*`. The branded proxy host
// (auth.dmxplay.site) is not deployed or listed in Firebase authorized domains,
// so use the project's default auth handler host that Firebase authorizes.
const firebaseConfig = {
  apiKey: "AIzaSyBkjS_Q7hNbFuICuV6dIaX-S5eMzv-IUSU",
  authDomain: "gen-lang-client-0963903017.firebaseapp.com",
  projectId: "gen-lang-client-0963903017",
  storageBucket: "gen-lang-client-0963903017.firebasestorage.app",
  messagingSenderId: "576582588380",
  appId: "1:576582588380:android:c55934b48ed72c92466119"
};

let app = null;
let auth = null;
let db = null;
let ready = false;

try {
  app = initializeApp(firebaseConfig);
  auth = getAuth(app);
  db = getFirestore(app, FIRESTORE_DATABASE_ID);
  ready = true;
} catch (err) {
  console.warn("DMXplay Firebase Web init skipped:", err);
}

function mapAuthError(err) {
  const code = (err && err.code) || "";
  const raw = String((err && err.message) || "");
  if (/app[- ]?check|attestation|recaptcha/i.test(raw) || code === "auth/firebase-app-check-token-is-invalid") {
    return "Security check (App Check) rejected this request. Check App Check settings or enforcement in Firebase Console.";
  }
  switch (code) {
    case "auth/invalid-credential":
    case "auth/wrong-password":
    case "auth/user-not-found":
      return "Invalid email or password. Please check your credentials and try again.";
    case "auth/email-already-in-use":
      return "An account with this email already exists. Try signing in instead.";
    case "auth/weak-password":
      return "Please choose a password with at least 6 characters.";
    case "auth/invalid-email":
      return "Please enter a valid email address.";
    case "auth/operation-not-allowed":
      return "Email/Password sign-in is disabled in Firebase Console → Authentication → Sign-in method. Enable it or use Google Sign-In.";
    case "auth/unauthorized-domain": {
      const origin = (typeof location !== "undefined" && location.origin) || "this site";
      return "Looks like an authorized domain issue for " + origin + ". Add it in Firebase Console → Authentication → Settings → Authorized domains, then try again.";
    }
    case "auth/network-request-failed":
      return "Could not reach " + firebaseConfig.authDomain + ". Check your connection and try again.";
    case "auth/invalid-app-credential":
    case "auth/missing-app-credential":
      return "App verification failed. Check the App Check settings in Firebase Console.";
    case "auth/popup-blocked":
      return "Your browser blocked the DMXplay sign-in pop-up. Allow pop-ups for dmxplay.site and try again.";
    case "auth/popup-closed-by-user":
      return "Sign-in window was closed before completing.";
    case "auth/too-many-requests":
    case "auth/quota-exceeded":
      return "Too many attempts. Please wait a moment and try again.";
    case "auth/internal-error":
      return "Authentication service error. Confirm Google Sign-In is enabled in Firebase Console.";
    default:
      return raw || "Authentication failed. Please try again.";
  }
}

function computeTierFromProfile(data) {
  if (!data) {
    return { isPremium: false, planId: "free", planName: "Free Tier", lifetime: false, expiresAtMillis: 0 };
  }
  const now = Date.now();
  const lifetime = data.lifetime === true;
  const expiresAtMillis = Number(data.expiresAtMillis || 0);
  const activeExpiry = lifetime || expiresAtMillis === 0 || expiresAtMillis > now;
  const isPremium = Boolean(data.paidPremium === true && activeExpiry);
  return {
    isPremium,
    planId: data.planId || (isPremium ? "monthly" : "free"),
    planName: data.planName || (isPremium ? "DMXplay Premium" : "Free Tier"),
    lifetime,
    expiresAtMillis
  };
}

async function fetchUserTier(user) {
  if (!ready || !user) return computeTierFromProfile(null);
  try {
    const snap = await getDoc(doc(db, "users", user.uid));
    if (snap.exists()) return computeTierFromProfile(snap.data());
    return computeTierFromProfile(null);
  } catch (err) {
    console.warn("Could not read Firestore user profile:", err);
    return computeTierFromProfile(null);
  }
}

function sanitizeId(raw) {
  return String(raw || "item").replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 120) || "item";
}

function deriveDefaultHandle(displayName, email, uid) {
  const base = String(displayName || (email ? email.split("@")[0] : "") || "viewer")
    .toLowerCase()
    .replace(/[^a-z0-9._]/g, "")
    .slice(0, 18) || "viewer";
  const suffix = String(uid || "dmx").replace(/[^a-zA-Z0-9]/g, "").toLowerCase().slice(0, 4) || "dmx";
  return (base + "_" + suffix).slice(0, 30);
}

function randomId(prefix) {
  return prefix + "_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 8);
}

function tsMillis(ts) {
  if (!ts) return 0;
  if (typeof ts.toMillis === "function") return ts.toMillis();
  if (typeof ts.seconds === "number") return ts.seconds * 1000;
  return 0;
}

function extractRawHandles(text) {
  const cleaned = String(text || "").replace(/@\[(user|movie|series|anime|iptv|music|rating):[^:\]]+:[^\]]+\]/gi, " ").toLowerCase();
  const out = new Set();
  const re = /@([a-z0-9_.]{3,32})/g;
  let m;
  while ((m = re.exec(cleaned)) !== null) out.add(m[1]);
  return out;
}

function extractMentionedUserUids(text) {
  const out = new Set();
  const re = /@\[user:([^:\]]+):[^\]]+\]/gi;
  let m;
  while ((m = re.exec(String(text || ""))) !== null) {
    if (m[1].trim()) out.add(m[1].trim());
  }
  return Array.from(out).slice(0, 10);
}

async function sendAlertDoc(targetUid, payload) {
  const u = auth && auth.currentUser;
  if (!ready || !u || !targetUid || targetUid === u.uid) return;
  try {
    const safeTarget = sanitizeId(targetUid);
    const alertId = randomId("a");
    const body = {
      fromUid: u.uid,
      fromName: String(payload.fromName || u.displayName || "DMXplay Viewer").slice(0, 80),
      alertType: ["MENTION", "RATING_MENTION", "DM", "GROUP_INVITE", "REPLY"].includes(payload.alertType)
        ? payload.alertType
        : "MENTION",
      title: String(payload.title || "DMXplay Alert").slice(0, 120),
      preview: String(payload.preview || "Tap to view.").slice(0, 160),
      readState: false,
      createdAt: serverTimestamp()
    };
    if (payload.fromHandle) body.fromHandle = String(payload.fromHandle).slice(0, 40);
    if (payload.roomId) body.roomId = String(payload.roomId).slice(0, 128);
    if (payload.subjectId) body.subjectId = String(payload.subjectId).slice(0, 128);
    await setDoc(doc(db, "users", safeTarget, "chatAlerts", alertId), body);
  } catch (err) {
    console.warn("Alert dispatch skipped:", err);
  }
}

async function dispatchRatingMentions(titleId, text, senderName) {
  const u = auth && auth.currentUser;
  if (!ready || !u) return;
  const handles = extractRawHandles(text);
  const targets = new Set(extractMentionedUserUids(text));
  if (!handles.size && !targets.size) return;
  try {
    if (handles.size) {
      const snap = await getDocs(query(collection(db, "publicProfiles"), limit(100)));
      snap.forEach((d) => {
        const data = d.data();
        if (data && data.handle && handles.has(String(data.handle).toLowerCase())) {
          targets.add(data.uid || d.id);
        }
      });
    }
    const preview = String(text || "").replace(/@\[[a-z]+:[^:\]]+:([^\]]+)\]/gi, "@$1").slice(0, 140);
    for (const targetUid of Array.from(targets).slice(0, 10)) {
      await sendAlertDoc(targetUid, {
        fromName: senderName,
        alertType: "RATING_MENTION",
        subjectId: sanitizeId(titleId),
        title: senderName + " mentioned you in a rating",
        preview: preview || "Tap to view the review."
      });
    }
  } catch (_) {}
}

window.DMXFirebase = {
  isReady: () => ready,
  currentUser: () => (ready && auth ? auth.currentUser : null),

  onAuthChange(callback) {
    if (!ready || !auth) {
      callback(null, computeTierFromProfile(null));
      return () => {};
    }
    return onAuthStateChanged(auth, async (user) => {
      if (!user) {
        callback(null, computeTierFromProfile(null));
        return;
      }
      const tier = await fetchUserTier(user);
      callback(user, tier);
    });
  },

  async refreshTier() {
    const u = this.currentUser();
    if (!u) return computeTierFromProfile(null);
    return fetchUserTier(u);
  },

  authDomain: () => firebaseConfig.authDomain,

  async signInGoogle() {
    if (!ready) throw new Error("DMXplay authentication is unavailable in this browser.");
    try {
      const provider = new GoogleAuthProvider();
      provider.setCustomParameters({ prompt: "select_account" });
      const res = await signInWithPopup(auth, provider);
      const tier = await fetchUserTier(res.user);
      return { user: res.user, tier };
    } catch (err) {
      throw new Error(mapAuthError(err));
    }
  },

  async signInEmail(email, password) {
    if (!ready) throw new Error("Firebase is unavailable in this browser.");
    try {
      const res = await signInWithEmailAndPassword(auth, email.trim(), password);
      const tier = await fetchUserTier(res.user);
      return { user: res.user, tier };
    } catch (err) {
      throw new Error(mapAuthError(err));
    }
  },

  async signUpEmail(name, email, password) {
    if (!ready) throw new Error("Firebase is unavailable in this browser.");
    try {
      const res = await createUserWithEmailAndPassword(auth, email.trim(), password);
      if (name && name.trim()) {
        await updateProfile(res.user, { displayName: name.trim().slice(0, 80) });
      }
      try { await sendEmailVerification(res.user); } catch (_) {}
      try {
        await setDoc(doc(db, "users", res.user.uid), {
          userId: res.user.uid,
          displayName: (name && name.trim() ? name.trim() : email.split("@")[0]).slice(0, 80),
          email: res.user.email || "",
          planId: "free",
          planName: "Free Tier",
          paidPremium: false,
          lifetime: false,
          expiresAtMillis: 0,
          rewardAdsWatched: 0,
          rewardUnlockUntilMillis: 0,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp()
        });
      } catch (e) {
        console.warn("Profile seed skipped:", e);
      }
      return { user: res.user, tier: computeTierFromProfile(null) };
    } catch (err) {
      throw new Error(mapAuthError(err));
    }
  },

  async resetPassword(email) {
    if (!ready) throw new Error("Firebase is unavailable in this browser.");
    try {
      await sendPasswordResetEmail(auth, email.trim());
    } catch (err) {
      throw new Error(mapAuthError(err));
    }
  },

  async signOut() {
    if (!ready || !auth) return;
    await signOut(auth);
  },

  async loadFavorites() {
    const u = this.currentUser();
    if (!ready || !u) return null;
    try {
      const snap = await getDocs(collection(db, "users", u.uid, "favorites"));
      return snap.docs.map((d) => d.data().subjectId).filter(Boolean);
    } catch (_) {
      return null;
    }
  },

  async setFavorite(item, isAdding) {
    const u = this.currentUser();
    if (!ready || !u || !item) return;
    const itemId = sanitizeId(item.id);
    const ref = doc(db, "users", u.uid, "favorites", itemId);
    try {
      if (isAdding) {
        await setDoc(ref, {
          subjectId: String(item.id),
          title: String(item.title || "Untitled").slice(0, 200),
          posterUrl: String(item.poster || "").slice(0, 600),
          tvShow: item.type === "series",
          provider: "DMXplay Web",
          rating: String(item.rating || "4.8"),
          year: String(item.year || "2025"),
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp()
        });
      } else {
        await deleteDoc(ref);
      }
    } catch (err) {
      console.warn("Favorite sync failed:", err);
    }
  },

  async saveHistory(item, seeTimeMs, totalTimeMs) {
    const u = this.currentUser();
    if (!ready || !u || !item) return;
    const itemId = sanitizeId(item.id);
    const ref = doc(db, "users", u.uid, "history", itemId);
    try {
      await setDoc(ref, {
        subjectId: String(item.id),
        title: String(item.title || "Untitled").slice(0, 200),
        posterUrl: String(item.poster || "").slice(0, 600),
        tvShow: item.type === "series",
        season: 1,
        episode: 1,
        seeTimeMs: Math.max(0, Math.round(seeTimeMs || 0)),
        totalTimeMs: Math.max(0, Math.round(totalTimeMs || 0)),
        provider: "DMXplay Web",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
    } catch (_) {}
  },

  async loadReviews(titleId) {
    const u = this.currentUser();
    if (!ready || !u) return null;
    try {
      const q = query(
        collection(db, "titleReviews", sanitizeId(titleId), "comments"),
        orderBy("createdAt", "desc"),
        limit(40)
      );
      const snap = await getDocs(q);
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    } catch (_) {
      return null;
    }
  },

  async postReview(titleId, rating, text) {
    const u = this.currentUser();
    if (!ready || !u) return false;
    try {
      const commentId = "web_" + Date.now() + "_" + Math.random().toString(36).slice(2, 7);
      const authorName = (u.displayName || (u.email || "Viewer").split("@")[0]).slice(0, 80);
      const cleanText = String(text || "").trim().slice(0, 1000);
      const ref = doc(db, "titleReviews", sanitizeId(titleId), "comments", commentId);
      await setDoc(ref, {
        authorUid: u.uid,
        authorName,
        authorPhoto: u.photoURL || "",
        rating: Math.max(1, Math.min(5, Number(rating) || 5)),
        text: cleanText,
        replyCount: 0,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
      await dispatchRatingMentions(titleId, cleanText, authorName);
      return true;
    } catch (err) {
      console.warn("Firestore review post failed:", err);
      return false;
    }
  },

  // --- LIVE SOCIAL CHATS, GROUPS, DMs, @MENTIONS & ALERTS ---
  async ensurePublicProfile(tierLabel) {
    const u = this.currentUser();
    if (!ready || !u) return null;
    try {
      const ref = doc(db, "publicProfiles", u.uid);
      const snap = await getDoc(ref);
      const existingHandle = snap.exists() && snap.data().handle && snap.data().handle.length >= 3
        ? snap.data().handle
        : null;
      const handle = existingHandle || deriveDefaultHandle(u.displayName, u.email, u.uid);
      const displayName = String(u.displayName || (u.email ? u.email.split("@")[0] : "") || "DMXplay Viewer").slice(0, 80);
      const safeTier = ["FREE", "PREMIUM", "LIFETIME"].includes(tierLabel) ? tierLabel : "FREE";
      const payload = {
        uid: u.uid,
        handle,
        displayName,
        tierLabel: safeTier,
        updatedAt: serverTimestamp()
      };
      if (u.photoURL) payload.photoUrl = String(u.photoURL).slice(0, 600);
      await setDoc(ref, payload);
      return { uid: u.uid, handle, displayName, photoUrl: payload.photoUrl || "", tierLabel: safeTier };
    } catch (err) {
      console.warn("Public profile sync failed:", err);
      return null;
    }
  },

  listenPublicProfiles(callback) {
    if (!ready || !this.currentUser()) return () => {};
    const q = query(collection(db, "publicProfiles"), limit(80));
    return onSnapshot(q, (snap) => {
      const list = snap.docs.map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => String(a.displayName || "").localeCompare(String(b.displayName || "")));
      callback(list);
    }, () => callback([]));
  },

  listenRooms(uid, callback) {
    if (!ready || !uid || !this.currentUser()) return () => {};
    let pubList = [];
    let memList = [];
    const emit = () => {
      const map = new Map();
      pubList.forEach((r) => map.set(r.id, r));
      memList.forEach((r) => map.set(r.id, r));
      const merged = Array.from(map.values()).sort((a, b) => tsMillis(b.lastMessageAt) - tsMillis(a.lastMessageAt));
      callback(merged);
    };
    const u1 = onSnapshot(
      query(collection(db, "chatRooms"), where("roomType", "==", "PUBLIC"), limit(60)),
      (snap) => { pubList = snap.docs.map((d) => ({ id: d.id, ...d.data() })); emit(); },
      () => { pubList = []; emit(); }
    );
    const u2 = onSnapshot(
      query(collection(db, "chatRooms"), where("memberUids", "array-contains", uid), limit(80)),
      (snap) => { memList = snap.docs.map((d) => ({ id: d.id, ...d.data() })); emit(); },
      () => { memList = []; emit(); }
    );
    return () => { u1(); u2(); };
  },

  listenMessages(room, uid, callback) {
    if (!ready || !room || !room.id || !uid) return () => {};
    const col = collection(db, "chatRooms", room.id, "messages");
    const q = room.roomType === "PUBLIC"
      ? query(col, where("roomType", "==", "PUBLIC"), limit(120))
      : query(col, where("memberUids", "array-contains", uid), limit(120));
    return onSnapshot(q, (snap) => {
      const list = snap.docs.map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => tsMillis(a.createdAt) - tsMillis(b.createdAt));
      callback(list);
    }, () => callback([]));
  },

  listenReactions(room, messageId, uid, callback) {
    if (!ready || !room || !room.id || !messageId || !uid) return () => {};
    const col = collection(db, "chatRooms", room.id, "messages", messageId, "reactions");
    const q = room.roomType === "PUBLIC"
      ? query(col, where("roomType", "==", "PUBLIC"), limit(40))
      : query(col, where("memberUids", "array-contains", uid), limit(40));
    return onSnapshot(q, (snap) => {
      callback(snap.docs.map((d) => ({ id: d.id, ...d.data() })));
    }, () => callback([]));
  },

  listenAlerts(uid, callback) {
    if (!ready || !uid || !this.currentUser()) return () => {};
    const q = query(collection(db, "users", uid, "chatAlerts"), limit(60));
    return onSnapshot(q, (snap) => {
      const list = snap.docs.map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => tsMillis(b.createdAt) - tsMillis(a.createdAt));
      callback(list);
    }, () => callback([]));
  },

  async createChatRoom(opts) {
    const u = this.currentUser();
    if (!ready || !u) throw new Error("Sign in to create a room.");
    const roomId = opts.roomId || randomId("room");
    const roomType = ["PUBLIC", "GROUP", "DM"].includes(opts.roomType) ? opts.roomType : "GROUP";
    const locked = Boolean(opts.passphraseLocked);
    const payload = {
      roomType,
      name: String(opts.name || "DMXplay Group").trim().slice(0, 80),
      iconEmoji: String(opts.iconEmoji || (roomType === "PUBLIC" ? "🎬" : "💬")).slice(0, 16),
      ownerUid: u.uid,
      memberUids: Array.from(new Set([u.uid, ...(opts.memberUids || [])])).slice(0, 100),
      passphraseLocked: locked,
      keyFingerprint: String(opts.keyFingerprint || "000000000000").slice(0, 64),
      lastSenderName: String(opts.senderName || u.displayName || "DMXplay Viewer").slice(0, 80),
      lastPreview: locked ? "Encrypted room created" : "Room created — say hi!",
      lastMessageAt: serverTimestamp(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    };
    if (opts.description) payload.description = String(opts.description).trim().slice(0, 240);
    if (roomType === "GROUP" && opts.inviteCode) payload.inviteCode = String(opts.inviteCode).slice(0, 24);
    if (!locked && opts.autoKeyB64) payload.autoKeyB64 = String(opts.autoKeyB64).slice(0, 80);

    await setDoc(doc(db, "chatRooms", roomId), payload);
    return { id: roomId, ...payload };
  },

  async openDmRoom(dmId) {
    const u = this.currentUser();
    if (!ready || !u) return null;
    try {
      const snap = await getDoc(doc(db, "chatRooms", dmId));
      return snap.exists() ? { id: snap.id, ...snap.data() } : null;
    } catch (_) {
      return null;
    }
  },

  async addMemberToGroup(room, peer, myProfile) {
    const u = this.currentUser();
    if (!ready || !u || !room || room.roomType !== "GROUP") return;
    const members = Array.from(new Set([...(room.memberUids || []), peer.uid])).slice(0, 100);
    await updateDoc(doc(db, "chatRooms", room.id), { memberUids: members, updatedAt: serverTimestamp() });
    await sendAlertDoc(peer.uid, {
      fromName: (myProfile && myProfile.displayName) || u.displayName || "A friend",
      fromHandle: myProfile && myProfile.handle,
      alertType: "GROUP_INVITE",
      roomId: room.id,
      title: "Invited to " + room.name,
      preview: ((myProfile && myProfile.displayName) || "Someone") + " added you to " + room.name + "."
    });
  },

  async sendChatMessage(opts) {
    const u = this.currentUser();
    if (!ready || !u) throw new Error("Sign in to send messages.");
    const room = opts.room;
    const msgId = randomId("msg");
    const msgRef = doc(db, "chatRooms", room.id, "messages", msgId);
    const roomRef = doc(db, "chatRooms", room.id);
    const msgMembers = room.roomType === "PUBLIC" ? [] : (room.memberUids || [u.uid]).slice(0, 100);
    const senderName = String(opts.senderName || u.displayName || "DMXplay Viewer").slice(0, 80);
    const senderHandle = String(opts.senderHandle || deriveDefaultHandle(u.displayName, u.email, u.uid)).slice(0, 40);
    const payload = {
      roomType: room.roomType,
      memberUids: msgMembers,
      senderUid: u.uid,
      senderName,
      senderHandle,
      messageType: ["TEXT", "PHOTO", "STICKER", "LINK"].includes(opts.messageType) ? opts.messageType : "TEXT",
      ciphertext: String(opts.ciphertext),
      iv: String(opts.iv),
      keyFingerprint: String(opts.keyFingerprint),
      encryptionMode: room.passphraseLocked ? "LOCKED_PBKDF2" : "AUTO_AES",
      mentionedUids: (opts.mentionedUids || []).slice(0, 10),
      createdAt: serverTimestamp()
    };
    if (u.photoURL) payload.senderPhoto = String(u.photoURL).slice(0, 600);
    if (opts.replyToId) payload.replyToId = String(opts.replyToId).slice(0, 128);
    if (opts.replyPreview) payload.replyPreview = String(opts.replyPreview).slice(0, 120);
    if (opts.stickerId) payload.stickerId = String(opts.stickerId).slice(0, 48);

    const lastPreview = String(opts.lastPreview || "Sent a message").slice(0, 120);
    const batch = writeBatch(db);
    batch.set(msgRef, payload);
    batch.update(roomRef, {
      lastSenderName: senderName,
      lastPreview,
      lastMessageAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    });
    await batch.commit();

    const safePreview = room.passphraseLocked ? ("New encrypted message in " + room.name) : lastPreview;
    const mentioned = (opts.mentionedUids || []).filter((id) => id && id !== u.uid);
    for (const targetUid of mentioned) {
      await sendAlertDoc(targetUid, {
        fromName: senderName,
        fromHandle: senderHandle,
        alertType: "MENTION",
        roomId: room.id,
        title: senderName + " mentioned you",
        preview: room.passphraseLocked ? ("In locked room " + room.name) : ("In " + room.name + ": " + safePreview)
      });
    }
    if (opts.replyTargetUid && opts.replyTargetUid !== u.uid && !mentioned.includes(opts.replyTargetUid)) {
      await sendAlertDoc(opts.replyTargetUid, {
        fromName: senderName,
        fromHandle: senderHandle,
        alertType: "REPLY",
        roomId: room.id,
        title: senderName + " replied to you",
        preview: safePreview
      });
    }
    if (room.roomType === "DM") {
      for (const peerUid of (room.memberUids || [])) {
        if (peerUid !== u.uid && !mentioned.includes(peerUid) && peerUid !== opts.replyTargetUid) {
          await sendAlertDoc(peerUid, {
            fromName: senderName,
            fromHandle: senderHandle,
            alertType: "DM",
            roomId: room.id,
            title: "New DM from " + senderName,
            preview: safePreview
          });
        }
      }
    }
    return msgId;
  },

  async toggleReaction(room, messageId, emoji) {
    const u = this.currentUser();
    if (!ready || !u || !room) return;
    const ref = doc(db, "chatRooms", room.id, "messages", messageId, "reactions", u.uid);
    const snap = await getDoc(ref);
    if (snap.exists() && snap.data().emoji === emoji) {
      await deleteDoc(ref);
    } else {
      await setDoc(ref, {
        roomType: room.roomType,
        memberUids: room.roomType === "PUBLIC" ? [] : (room.memberUids || [u.uid]).slice(0, 100),
        senderUid: u.uid,
        emoji: String(emoji).slice(0, 16),
        updatedAt: serverTimestamp()
      });
    }
  },

  async deleteChatMessage(roomId, messageId) {
    if (!ready || !this.currentUser()) return;
    await deleteDoc(doc(db, "chatRooms", roomId, "messages", messageId));
  },

  async deleteChatRoom(roomId) {
    if (!ready || !this.currentUser()) return;
    await deleteDoc(doc(db, "chatRooms", roomId));
  },

  async markAlertRead(alertId) {
    const u = this.currentUser();
    if (!ready || !u) return;
    await updateDoc(doc(db, "users", u.uid, "chatAlerts", alertId), { readState: true });
  },

  async markAllAlertsRead(alerts) {
    const u = this.currentUser();
    if (!ready || !u) return;
    const unread = (alerts || []).filter((a) => !a.readState && a.id).slice(0, 50);
    if (!unread.length) return;
    const batch = writeBatch(db);
    unread.forEach((a) => batch.update(doc(db, "users", u.uid, "chatAlerts", a.id), { readState: true }));
    await batch.commit();
  },

  async fetchActivePromos() {
    if (!ready || !db) return [];
    try {
      const snap = await getDocs(query(collection(db, "promos"), limit(30)));
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    } catch (_) {
      return [];
    }
  },

  listenPromos(callback) {
    if (!ready || !db || typeof callback !== "function") return () => {};
    try {
      return onSnapshot(query(collection(db, "promos"), limit(30)), (snap) => {
        callback(snap.docs.map((d) => ({ id: d.id, ...d.data() })));
      }, () => callback([]));
    } catch (_) {
      return () => {};
    }
  }
};

window.dispatchEvent(new Event("dmx-firebase-ready"));
