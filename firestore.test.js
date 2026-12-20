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

