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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (msAgo = 5000) => new Date(Date.now() - msAgo);
const futureDate = () => new Date(Date.now() + 60000);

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

test("Unauthenticated user: denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate();

  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      regionCode: "US",
      darkMode: true,
      cacheCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("api_cache").get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("profiles").get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("watchlist").get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("ratings").get()
  );
});

test("User account: create, partial update, shadow & immutability guards", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  // Valid create
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      regionCode: "SA",
      darkMode: true,
      cacheCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid owner read
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).get());

  // Cross-user read & list denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());

  // Valid partial update
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      regionCode: "AE",
      cacheCount: 5,
      updatedAt: pastDate(1000),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Reject shadow ghost field
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Reject future timestamp
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      darkMode: false,
      updatedAt: futureDate(),
    })
  );
});

test("API Cache: create, update, list, cross-user & validation bounds", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);
  const key = "tmdb_trending_all_day";
  const payload = JSON.stringify({ results: [{ id: 550, title: "Fight Club" }] });

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").doc(key).set({
      userId: ALICE_UID,
      cacheKey: key,
      source: "tmdb",
      endpoint: "/trending/all/day",
      payload,
      payloadSize: payload.length,
      expiresAtMs: Date.now() + 3600000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Owner get & list succeed
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").doc(key).get()
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").get()
  );

  // Partial update succeeds while preserving createdAt & cacheKey
  const nextPayload = JSON.stringify({ results: [{ id: 278, title: "Shawshank" }] });
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").doc(key).update({
      source: "tmdb",
      endpoint: "/trending/all/day",
      payload: nextPayload,
      payloadSize: nextPayload.length,
      expiresAtMs: Date.now() + 7200000,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user access denied
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("api_cache").doc(key).get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("api_cache").get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("api_cache").doc(key).delete()
  );

  // Reject invalid source enum
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").doc("bad_src").set({
      userId: ALICE_UID,
      cacheKey: "bad_src",
      source: "evil_api",
      endpoint: "/x",
      payload: "{}",
      payloadSize: 2,
      expiresAtMs: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject oversized payload (> 350000 chars)
  const huge = "a".repeat(350001);
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").doc("too_big").set({
      userId: ALICE_UID,
      cacheKey: "too_big",
      source: "tmdb",
      endpoint: "/huge",
      payload: huge,
      payloadSize: 350001,
      expiresAtMs: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject cacheKey mismatch with document ID
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").doc("doc_a").set({
      userId: ALICE_UID,
      cacheKey: "doc_b",
      source: "tmdb",
      endpoint: "/mismatch",
      payload: "{}",
      payloadSize: 2,
      expiresAtMs: Date.now(),
      createdAt: created,
      updatedAt: created,
    })
  );

  // Owner delete succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("api_cache").doc(key).delete()
  );
});

test("Profiles, Watchlist & Ratings: Kotlin-aligned CRUD & negative bounds", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  // Profile (no @DocumentId `id` field)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("profiles").doc("default").set({
      userId: ALICE_UID,
      name: "Guest",
      colorHex: 0xffe50914,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject extra `id` field on profile
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("profiles").doc("p2").set({
      id: "p2",
      userId: ALICE_UID,
      name: "Extra",
      colorHex: 0xffe50914,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Watchlist item with optional posterPath omitted
  const wlRef = alice
    .collection("users")
    .doc(ALICE_UID)
    .collection("watchlist")
    .doc("default_movie_550");
  await assertSucceeds(
    wlRef.set({
      userId: ALICE_UID,
      profileId: "default",
      mediaId: 550,
      mediaType: "movie",
      title: "Fight Club",
      originalTitle: "Fight Club",
      year: "1999",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Watchlist list query succeeds for owner, fails for Bob
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("watchlist").get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("watchlist").get()
  );

  // Reject invalid mediaType
  await assertFails(
    alice
      .collection("users")
      .doc(ALICE_UID)
      .collection("watchlist")
      .doc("default_book_1")
      .set({
        userId: ALICE_UID,
        profileId: "default",
        mediaId: 1,
        mediaType: "book",
        title: "Invalid",
        originalTitle: "",
        year: "2020",
        createdAt: created,
        updatedAt: created,
      })
  );

  // Rating CRUD
  const rtRef = alice
    .collection("users")
    .doc(ALICE_UID)
    .collection("ratings")
    .doc("default_movie_550");
  await assertSucceeds(
    rtRef.set({
      userId: ALICE_UID,
      profileId: "default",
      mediaKey: "movie_550",
      score: 9,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    rtRef.update({
      score: 10,
      updatedAt: pastDate(500),
    })
  );

  // Reject out-of-range rating score
  await assertFails(
    rtRef.update({
      score: 11,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(
    bob
      .collection("users")
      .doc(ALICE_UID)
      .collection("ratings")
      .doc("default_movie_550")
      .get()
  );
});

test("Shared Cloud Cache: Alice writes Spider-Man search, Bob reads & increments hitCount", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);
  const key = "search_spider_man_hash";
  const payload = JSON.stringify({ results: [{ id: 634649, title: "Spider-Man: No Way Home" }] });

  // Unauthenticated read/write denied
  await assertFails(unauth.collection("shared_cache").doc(key).get());
  await assertFails(
    unauth.collection("shared_cache").doc(key).set({
      cacheKey: key,
      source: "search",
      endpoint: "/search/multi?query=spider%20man",
      payload,
      payloadSize: payload.length,
      expiresAtMs: Date.now() + 86400000,
      contributedBy: ALICE_UID,
      hitCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice creates shared entry
  await assertSucceeds(
    alice.collection("shared_cache").doc(key).set({
      cacheKey: key,
      source: "search",
      endpoint: "/search/multi?query=spider%20man",
      payload,
      payloadSize: payload.length,
      expiresAtMs: Date.now() + 86400000,
      contributedBy: ALICE_UID,
      hitCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bulk list scraping denied
  await assertFails(bob.collection("shared_cache").get());

  // Bob reads Alice's cached Spider-Man search directly without API call
  await assertSucceeds(bob.collection("shared_cache").doc(key).get());

  // Bob increments hitCount by 1
  await assertSucceeds(
    bob.collection("shared_cache").doc(key).update({
      hitCount: 1,
      updatedAt: pastDate(500),
    })
  );

  // Bob cannot jump hitCount by 50
  await assertFails(
    bob.collection("shared_cache").doc(key).update({
      hitCount: 51,
      updatedAt: pastDate(300),
    })
  );

  // Bob cannot overwrite a fresh (non-expired) payload
  await assertFails(
    bob.collection("shared_cache").doc(key).update({
      source: "search",
      endpoint: "/search/multi?query=spider%20man",
      payload: JSON.stringify({ results: [] }),
      payloadSize: 14,
      expiresAtMs: Date.now() + 86400000,
      contributedBy: BOB_UID,
      updatedAt: pastDate(200),
    })
  );

  // Bob can refresh an expired entry
  const expiredKey = "search_expired_entry";
  await assertSucceeds(
    alice.collection("shared_cache").doc(expiredKey).set({
      cacheKey: expiredKey,
      source: "search",
      endpoint: "/search/multi?query=dune",
      payload,
      payloadSize: payload.length,
      expiresAtMs: Date.now() - 10000,
      contributedBy: ALICE_UID,
      hitCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    bob.collection("shared_cache").doc(expiredKey).update({
      source: "search",
      endpoint: "/search/multi?query=dune",
      payload: JSON.stringify({ results: [{ id: 438631, title: "Dune" }] }),
      payloadSize: 38,
      expiresAtMs: Date.now() + 86400000,
      contributedBy: BOB_UID,
      updatedAt: pastDate(200),
    })
  );

  // Deletes are forbidden
  await assertFails(alice.collection("shared_cache").doc(key).delete());
});

test("Shared Catalog: cross-user searchable movie vault & strict bounds", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);
  const mediaKey = "movie_634649";

  // Alice indexes Spider-Man from her search
  await assertSucceeds(
    alice.collection("shared_catalog").doc(mediaKey).set({
      mediaKey,
      mediaId: 634649,
      mediaType: "movie",
      visibility: "shared_public",
      title: "Spider-Man: No Way Home",
      originalTitle: "Spider-Man: No Way Home",
      posterPath: "/1g0dhYtq4irTY1GPXvft6k4YLjm.jpg",
      overview: "Peter Parker asks Doctor Strange for help.",
      voteAverage: 8.0,
      voteCount: 19000,
      releaseDate: "2021-12-15",
      originalLanguage: "en",
      popularity: 120.5,
      searchTokens: ["spider", "man", "spiderman", "no", "way", "home"],
      contributedBy: ALICE_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Unauthenticated query denied
  await assertFails(
    unauth
      .collection("shared_catalog")
      .where("visibility", "==", "shared_public")
      .where("searchTokens", "array-contains", "spider")
      .get()
  );

  // Bob queries shared catalog by visibility + token
  await assertSucceeds(
    bob
      .collection("shared_catalog")
      .where("visibility", "==", "shared_public")
      .where("searchTokens", "array-contains", "spider")
      .limit(20)
      .get()
  );

  // Unfiltered list without visibility fails security check
  await assertFails(bob.collection("shared_catalog").get());

  // Bob enriches existing item with Arabic overview & Arabic search tokens
  await assertSucceeds(
    bob.collection("shared_catalog").doc(mediaKey).update({
      arabicOverview: "بيتر باركر يطلب مساعدة دكتور سترينج.",
      searchTokens: ["spider", "man", "spiderman", "no", "way", "home", "سبايدر", "مان"],
      updatedAt: pastDate(500),
    })
  );

  // Reject immutable mediaId change & shadow field
  await assertFails(
    bob.collection("shared_catalog").doc(mediaKey).update({
      mediaId: 999,
      updatedAt: pastDate(300),
    })
  );
  await assertFails(
    bob.collection("shared_catalog").doc(mediaKey).update({
      isFeatured: true,
      updatedAt: pastDate(300),
    })
  );

  // Reject delete
  await assertFails(alice.collection("shared_catalog").doc(mediaKey).delete());
});

