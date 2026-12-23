// Firebase Web SDK bridge for DMXplay Desktop & Responsive Web App
// Uses the exact same Firebase Auth & Firestore project as the DMXplay Android app.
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
  deleteDoc,
  collection,
  getDocs,
  query,
  orderBy,
  limit,
  serverTimestamp
} from "https://www.gstatic.com/firebasejs/10.12.5/firebase-firestore.js";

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
  db = getFirestore(app);
  ready = true;
} catch (err) {
  console.warn("DMXplay Firebase Web init skipped:", err);
}

function mapAuthError(err) {
  const code = (err && err.code) || "";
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
      return "Email/Password sign-in is not yet enabled in Firebase Console. Please use Google Sign-In.";
    case "auth/unauthorized-domain":
      return "This domain needs to be added to Firebase Console -> Authentication -> Authorized domains.";
    case "auth/popup-closed-by-user":
      return "Sign-in window was closed before completing.";
    case "auth/too-many-requests":
      return "Too many attempts. Please wait a moment and try again.";
    default:
      return (err && err.message) || "Authentication failed. Please try again.";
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
    if (snap.exists()) {
      return computeTierFromProfile(snap.data());
    }
    return computeTierFromProfile(null);
  } catch (err) {
    console.warn("Could not read Firestore user profile:", err);
    return computeTierFromProfile(null);
  }
}

function sanitizeId(raw) {
  return String(raw || "item").replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 120) || "item";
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

  async signInGoogle() {
    if (!ready) throw new Error("Firebase is unavailable in this browser.");
    try {
      const provider = new GoogleAuthProvider();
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
      try {
        await sendEmailVerification(res.user);
      } catch (_) {}
      // Seed owner-only Free Tier profile matching firestore.rules schema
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
      const ref = doc(db, "titleReviews", sanitizeId(titleId), "comments", commentId);
      await setDoc(ref, {
        authorUid: u.uid,
        authorName: (u.displayName || (u.email || "Viewer").split("@")[0]).slice(0, 80),
        authorPhoto: u.photoURL || "",
        rating: Math.max(1, Math.min(5, Number(rating) || 5)),
        text: String(text || "").trim().slice(0, 1000),
        replyCount: 0,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      });
      return true;
    } catch (err) {
      console.warn("Firestore review post failed:", err);
      return false;
    }
  }
};

window.dispatchEvent(new Event("dmx-firebase-ready"));
