const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const ADMIN_UID = "admin_789";
const ADMIN_TOKEN = { email: "donmckenz20@gmail.com", email_verified: true };

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("encryptedThreads").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      planId: "free",
      planName: "Free",
      paidPremium: false,
      lifetime: false,
      expiresAtMillis: 0,
      rewardAdsWatched: 0,
      rewardUnlockUntilMillis: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("User profile supports owner create/update and blocks cross-user access & future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      planId: "free",
      planName: "Free",
      paidPremium: false,
      lifetime: false,
      expiresAtMillis: 0,
      rewardAdsWatched: 1,
      rewardUnlockUntilMillis: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Partial update allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      rewardAdsWatched: 3,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Bob",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future Alice",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Extra ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Favorites, history, and immutable payments are strictly owner-scoped", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("mov_1").set({
      subjectId: "mov_1",
      title: "Inception",
      posterUrl: "https://example.com/poster.jpg",
      tvShow: false,
      provider: "moviebox",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("favorites").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("payments").doc("pay_1").set({
      planId: "monthly",
      planName: "Monthly",
      amountUgx: 8000,
      method: "MTN MoMo",
      referenceCode: "REF12345",
      status: "ACTIVE",
      createdAt: past,
    })
  );
  // Payments are immutable
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("payments").doc("pay_1").update({
      amountUgx: 1000,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("payments").doc("pay_1").delete()
  );
});

test("E2EE encryptedThreads and messages enforce participant isolation and support admin replies", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, ADMIN_TOKEN).firestore();
  const spoofedAdminDb = testEnv
    .authenticatedContext("spoof_999", { email: "donmckenz20@gmail.com", email_verified: false })
    .firestore();
  const past = new Date(Date.now() - 5000);

  // Alice creates E2EE support thread
  await assertSucceeds(
    aliceDb.collection("encryptedThreads").doc("thr_1").set({
      ownerUid: ALICE_UID,
      ownerName: "Alice",
      subject: "Stream request",
      status: "OPEN",
      keyFingerprint: "a1b2c3d4e5f6",
      whatsappLinked: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Alice sends encrypted message
  await assertSucceeds(
    aliceDb.collection("encryptedThreads").doc("thr_1").collection("messages").doc("msg_1").set({
      ownerUid: ALICE_UID,
      senderUid: ALICE_UID,
      senderRole: "USER",
      ciphertext: "bXlzZWNyZXRjaXBoZXI=",
      iv: "MDEyMzQ1Njc4OWFi",
      keyFingerprint: "a1b2c3d4e5f6",
      createdAt: past,
    })
  );

  // Scoped list query succeeds for Alice; unfiltered list fails
  await assertSucceeds(
    aliceDb.collection("encryptedThreads").where("ownerUid", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("encryptedThreads").get());

  // Bob & unverified email spoof rejected
  await assertFails(bobDb.collection("encryptedThreads").doc("thr_1").get());
  await assertFails(spoofedAdminDb.collection("encryptedThreads").doc("thr_1").get());

  // Verified support admin can read and reply
  await assertSucceeds(adminDb.collection("encryptedThreads").doc("thr_1").get());
  await assertSucceeds(
    adminDb.collection("encryptedThreads").doc("thr_1").collection("messages").doc("msg_2").set({
      ownerUid: ALICE_UID,
      senderUid: ADMIN_UID,
      senderRole: "SUPPORT",
      ciphertext: "cmVwbHljaXBoZXI=",
      iv: "YWJjZGVmMDEyMzQ1",
      keyFingerprint: "a1b2c3d4e5f6",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    adminDb.collection("encryptedThreads").doc("thr_1").update({
      status: "REPLIED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice cannot spoof SUPPORT senderRole
  await assertFails(
    aliceDb.collection("encryptedThreads").doc("thr_1").collection("messages").doc("msg_spoof").set({
      ownerUid: ALICE_UID,
      senderUid: ALICE_UID,
      senderRole: "SUPPORT",
      ciphertext: "ZmFrZQ==",
      iv: "MDEyMzQ1Njc4OWFi",
      keyFingerprint: "a1b2c3d4e5f6",
      createdAt: new Date(Date.now() - 500),
    })
  );
});

test("titleReviews comments and nested replies enforce Play Store-style rating bounds and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 5000);

  const commentRef = aliceDb
    .collection("titleReviews")
    .doc("movie_101")
    .collection("comments")
    .doc("c_1");

  await assertSucceeds(
    commentRef.set({
      authorUid: ALICE_UID,
      authorName: "Alice",
      rating: 5,
      text: "Amazing pacing and visuals!",
      replyCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Unauthenticated cannot read or write reviews
  await assertFails(
    unauthDb.collection("titleReviews").doc("movie_101").collection("comments").get()
  );

  // Bob can read and add a reply + increment replyCount
  await assertSucceeds(
    bobDb.collection("titleReviews").doc("movie_101").collection("comments").get()
  );
  await assertSucceeds(
    bobDb
      .collection("titleReviews")
      .doc("movie_101")
      .collection("comments")
      .doc("c_1")
      .collection("replies")
      .doc("r_1")
      .set({
        authorUid: BOB_UID,
        authorName: "Bob",
        text: "Totally agree!",
        createdAt: new Date(Date.now() - 1000),
      })
  );
  await assertSucceeds(
    bobDb.collection("titleReviews").doc("movie_101").collection("comments").doc("c_1").update({
      replyCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob cannot delete Alice's comment or spoof rating > 5
  await assertFails(
    bobDb.collection("titleReviews").doc("movie_101").collection("comments").doc("c_1").delete()
  );
  await assertFails(
    bobDb.collection("titleReviews").doc("movie_101").collection("comments").doc("c_bad").set({
      authorUid: BOB_UID,
      authorName: "Bob",
      rating: 6,
      text: "Too many stars",
      replyCount: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Alice can delete her own comment
  await assertSucceeds(commentRef.delete());
});

test("Public profiles allow signed-in discovery but strictly owner-only writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("publicProfiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      handle: "alice_dmx",
      displayName: "Alice",
      tierLabel: "PREMIUM",
      updatedAt: now,
    })
  );

  // Bob can search/read; unauth cannot
  await assertSucceeds(bobDb.collection("publicProfiles").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("publicProfiles").doc(ALICE_UID).get());

  // Bob cannot overwrite Alice's public profile
  await assertFails(
    bobDb.collection("publicProfiles").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject PII ghost field (email) on publicProfiles
  await assertFails(
    bobDb.collection("publicProfiles").doc(BOB_UID).set({
      uid: BOB_UID,
      handle: "bob_dmx",
      displayName: "Bob",
      tierLabel: "FREE",
      email: "bob@example.com",
      updatedAt: now,
    })
  );
});

test("DM and invite-only group chats isolate non-members, enforce passphrase lock rules, and allow public rooms", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext("eve_999").firestore();
  const past = new Date(Date.now() - 5000);

  // Private DM between Alice and Bob
  await assertSucceeds(
    aliceDb.collection("chatRooms").doc("dm_alice_bob").set({
      roomType: "DM",
      name: "Alice & Bob",
      ownerUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      passphraseLocked: false,
      autoKeyB64: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
      keyFingerprint: "112233445566",
      lastMessageAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Alice sends encrypted message into DM
  await assertSucceeds(
    aliceDb.collection("chatRooms").doc("dm_alice_bob").collection("messages").doc("m1").set({
      roomType: "DM",
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      senderName: "Alice",
      senderHandle: "alice_dmx",
      messageType: "TEXT",
      ciphertext: "YWJjMTIz",
      iv: "MDEyMzQ1Njc4OWFi",
      keyFingerprint: "112233445566",
      encryptionMode: "AUTO_AES",
      mentionedUids: [BOB_UID],
      createdAt: past,
    })
  );

  // Bob can read DM & filtered message query; Eve cannot
  await assertSucceeds(bobDb.collection("chatRooms").doc("dm_alice_bob").get());
  await assertSucceeds(
    bobDb
      .collection("chatRooms")
      .doc("dm_alice_bob")
      .collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
  await assertFails(eveDb.collection("chatRooms").doc("dm_alice_bob").get());
  await assertFails(
    eveDb.collection("chatRooms").doc("dm_alice_bob").collection("messages").get()
  );
  await assertFails(
    eveDb.collection("chatRooms").doc("dm_alice_bob").collection("messages").doc("m_evil").set({
      roomType: "DM",
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: "eve_999",
      senderName: "Eve",
      senderHandle: "eve",
      messageType: "TEXT",
      ciphertext: "aGFjaw==",
      iv: "MDEyMzQ1Njc4OWFi",
      keyFingerprint: "112233445566",
      encryptionMode: "AUTO_AES",
      mentionedUids: [],
      createdAt: new Date(Date.now() - 500),
    })
  );

  // Passphrase-locked room MUST NOT include autoKeyB64
  await assertFails(
    aliceDb.collection("chatRooms").doc("grp_bad_lock").set({
      roomType: "GROUP",
      name: "Locked Bad",
      ownerUid: ALICE_UID,
      memberUids: [ALICE_UID],
      passphraseLocked: true,
      autoKeyB64: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
      keyFingerprint: "112233445566",
      lastMessageAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    aliceDb.collection("chatRooms").doc("grp_good_lock").set({
      roomType: "GROUP",
      name: "Locked Anime Club",
      ownerUid: ALICE_UID,
      memberUids: [ALICE_UID],
      passphraseLocked: true,
      keyFingerprint: "aabbccddeeff",
      lastMessageAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Public room readable via scoped roomType query
  await assertSucceeds(
    aliceDb.collection("chatRooms").doc("pub_movies").set({
      roomType: "PUBLIC",
      name: "Movie Buffs",
      ownerUid: ALICE_UID,
      memberUids: [ALICE_UID],
      passphraseLocked: false,
      autoKeyB64: "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB",
      keyFingerprint: "fedcba987654",
      lastMessageAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(
    eveDb.collection("chatRooms").where("roomType", "==", "PUBLIC").get()
  );
  // Unfiltered chatRooms list rejected
  await assertFails(eveDb.collection("chatRooms").get());

  // Reaction keyed by owner UID succeeds; spoofing another UID fails
  await assertSucceeds(
    bobDb
      .collection("chatRooms")
      .doc("dm_alice_bob")
      .collection("messages")
      .doc("m1")
      .collection("reactions")
      .doc(BOB_UID)
      .set({
        roomType: "DM",
        memberUids: [ALICE_UID, BOB_UID],
        senderUid: BOB_UID,
        emoji: "🔥",
        updatedAt: new Date(Date.now() - 500),
      })
  );
  await assertFails(
    eveDb
      .collection("chatRooms")
      .doc("dm_alice_bob")
      .collection("messages")
      .doc("m1")
      .collection("reactions")
      .doc(BOB_UID)
      .set({
        roomType: "DM",
        memberUids: [ALICE_UID, BOB_UID],
        senderUid: "eve_999",
        emoji: "💀",
        updatedAt: new Date(Date.now() - 500),
      })
  );
});

test("chatAlerts allow cross-user mention creation but strictly isolate reading and mark-read to recipient", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext("eve_999").firestore();
  const past = new Date(Date.now() - 2000);

  // Alice sends Bob a mention alert
  await assertSucceeds(
    aliceDb.collection("users").doc(BOB_UID).collection("chatAlerts").doc("a1").set({
      fromUid: ALICE_UID,
      fromName: "Alice",
      fromHandle: "alice_dmx",
      alertType: "RATING_MENTION",
      subjectId: "movie_101",
      title: "Alice mentioned you in a review",
      preview: "Check out this rating on Dune!",
      readState: false,
      createdAt: past,
    })
  );

  // Sender cannot spoof fromUid or read recipient's inbox
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("chatAlerts").doc("a_spoof").set({
      fromUid: "eve_999",
      fromName: "Spoof",
      alertType: "MENTION",
      title: "Spoof",
      preview: "Bad",
      readState: false,
      createdAt: past,
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("chatAlerts").get());
  await assertFails(eveDb.collection("users").doc(BOB_UID).collection("chatAlerts").get());

  // Bob can list, mark read, and delete his own alert
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).collection("chatAlerts").get());
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("chatAlerts").doc("a1").update({
      readState: true,
    })
  );
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("chatAlerts").doc("a1").delete()
  );
});

test("promos allow public read while restricting create, update, and delete to verified support admin", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, ADMIN_TOKEN).firestore();
  const past = new Date(Date.now() - 2000);

  const validPromo = {
    title: "DMXplay HD Weekend",
    subtitle: "Unlock ad-free 1080p & instant downloads this weekend.",
    badge: "LIMITED OFFER",
    accentHex: "#38BDF8",
    placement: "ALL",
    priority: 100,
    ctaLabel: "Unlock HD",
    ctaTarget: "subscription",
    promoCode: "DMXHD",
    active: true,
    platform: "all",
    updatedAt: past,
  };

  // Unauthenticated and regular users cannot write
  await assertFails(unauthDb.collection("promos").doc("p1").set(validPromo));
  await assertFails(aliceDb.collection("promos").doc("p1").set(validPromo));

  // Admin can create valid promo
  await assertSucceeds(adminDb.collection("promos").doc("p1").set(validPromo));

  // Invalid placement / future timestamp rejected even for admin
  await assertFails(
    adminDb.collection("promos").doc("p_bad").set({ ...validPromo, placement: "POPUP" })
  );
  await assertFails(
    adminDb.collection("promos").doc("p_future").set({ ...validPromo, updatedAt: new Date(Date.now() + 60000) })
  );

  // Public (signed out) and signed-in users can read promos
  await assertSucceeds(unauthDb.collection("promos").doc("p1").get());
  await assertSucceeds(unauthDb.collection("promos").get());
  await assertSucceeds(aliceDb.collection("promos").get());

  // Regular user cannot update or delete; admin can
  await assertFails(aliceDb.collection("promos").doc("p1").update({ active: false, updatedAt: past }));
  await assertFails(aliceDb.collection("promos").doc("p1").delete());
  await assertSucceeds(adminDb.collection("promos").doc("p1").update({ active: false, updatedAt: new Date(Date.now() - 500) }));
  await assertSucceeds(adminDb.collection("promos").doc("p1").delete());
});

test("likes, followedChannels, rewards wallet, and contentLikes enforce strict ownership and bounded deltas", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 1000);

  // User likes: owner-only
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("likes").doc("nolly_abc").set({
      contentId: "nolly_abc",
      title: "Royal Heir",
      channelName: "Uche Nancy TV",
      contentType: "nollywood",
      createdAt: past,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("likes").doc("nolly_abc").get()
  );

  // Followed channels: owner-only
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("followedChannels").doc("ch_uche_nancy_tv").set({
      channelId: "ch_uche_nancy_tv",
      channelName: "Uche Nancy TV",
      source: "youtube",
      createdAt: past,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("followedChannels").doc("ch_uche_nancy_tv").set({
      channelId: "ch_uche_nancy_tv",
      channelName: "Uche Nancy TV",
      source: "youtube",
      createdAt: past,
    })
  );

  // Rewards wallet: owner-only & bounded
  const validWallet = {
    points: 4,
    checkInStreak: 2,
    lastCheckInDate: "2026-12-27",
    watchMinutesToday: 30,
    watchDate: "2026-12-27",
    claimedMilestones: [30],
    adRewardsToday: 1,
    premiumBonusUntilMs: 0,
    redeemedCodes: ["DMXFREE"],
    updatedAt: past,
  };
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("rewards").doc("wallet").set(validWallet)
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("rewards").doc("wallet").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("rewards").doc("wallet").set({ ...validWallet, checkInStreak: 99 })
  );

  // contentLikes: create at 1, update by +/-1 only
  await assertSucceeds(
    aliceDb.collection("contentLikes").doc("nolly_abc").set({ count: 1, title: "Royal Heir", updatedAt: past })
  );
  await assertSucceeds(
    bobDb.collection("contentLikes").doc("nolly_abc").update({ count: 2, updatedAt: past })
  );
  await assertFails(
    bobDb.collection("contentLikes").doc("nolly_abc").update({ count: 999, updatedAt: past })
  );
});

