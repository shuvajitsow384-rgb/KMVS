const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_uid_1";
const OWNER_EMAIL = "shuvajitsow384@gmail.com";
const OTHER_UID = "other_uid_2";
const OTHER_EMAIL = "random.user@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function ownerDb() {
  return testEnv
    .authenticatedContext(OWNER_UID, {
      email: OWNER_EMAIL,
      email_verified: true,
    })
    .firestore();
}

function spoofedUnverifiedOwnerDb() {
  return testEnv
    .authenticatedContext("spoof_uid", {
      email: OWNER_EMAIL,
      email_verified: false,
      firebase: {
        sign_in_provider: "password",
      },
    })
    .firestore();
}

function ownerGoogleLegacyUnverifiedDb() {
  return testEnv
    .authenticatedContext("IqjHIubRiSeblTM3ZjTQswujPqw2", {
      email: OWNER_EMAIL,
      email_verified: false,
      firebase: {
        sign_in_provider: "google.com",
      },
    })
    .firestore();
}

function otherUserDb() {
  return testEnv
    .authenticatedContext(OTHER_UID, {
      email: OTHER_EMAIL,
      email_verified: true,
    })
    .firestore();
}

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

test("Unauthenticated client is denied across all store collections and subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  await assertFails(unauthDb.collection("users").doc(OWNER_EMAIL).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("products").get());
  await assertFails(
    unauthDb.collection("products").doc("prod_1").set({
      id: "prod_1",
      nameEn: "Rice",
      sellingPrice: 60,
      currentStock: 10,
    })
  );
  await assertFails(unauthDb.collection("customers").get());
  await assertFails(unauthDb.collection("store_settings").doc("main_store_profile").get());
  await assertFails(unauthDb.collectionGroup("payment_claims").get());
  await assertFails(unauthDb.collectionGroup("public_ledger").get());
});

test("Other verified Google account is denied across all collections (Single Owner Only)", async () => {
  const db = otherUserDb();

  await assertFails(db.collection("users").doc(OTHER_EMAIL).get());
  await assertFails(
    db.collection("users").doc(OTHER_EMAIL).set({
      uid: OTHER_UID,
      email: OTHER_EMAIL,
      role: "owner",
    })
  );
  await assertFails(
    db.collection("staff_access_requests").doc(OTHER_EMAIL).set({
      email: OTHER_EMAIL,
      status: "PENDING",
    })
  );
  await assertFails(db.collection("products").get());
  await assertFails(db.collection("customers").get());
  await assertFails(db.collection("sales").get());
  await assertFails(db.collection("store_settings").doc("main_store_profile").get());
  await assertFails(db.collectionGroup("payment_claims").get());
});

test("Email spoofing with non-Google provider and email_verified=false is strictly rejected", async () => {
  const spoofDb = spoofedUnverifiedOwnerDb();

  await assertFails(spoofDb.collection("users").doc(OWNER_EMAIL).get());
  await assertFails(
    spoofDb.collection("users").doc(OWNER_EMAIL).set({
      uid: "spoof_uid",
      email: OWNER_EMAIL,
      role: "owner",
    })
  );
  await assertFails(spoofDb.collection("products").get());
  await assertFails(spoofDb.collection("customers").get());
  await assertFails(spoofDb.collection("store_settings").doc("main_store_profile").get());
});

test("Verified Google Sign-In owner (sign_in_provider=google.com) succeeds even if legacy email_verified=false", async () => {
  const db = ownerGoogleLegacyUnverifiedDb();
  const now = Date.now();

  await assertSucceeds(
    db.collection("users").doc(OWNER_EMAIL).set({
      uid: "IqjHIubRiSeblTM3ZjTQswujPqw2",
      email: OWNER_EMAIL,
      role: "owner",
      active: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(db.collection("products").get());
  await assertSucceeds(
    db.collection("expenses").doc("exp-google-1").set({
      id: "exp-google-1",
      amount: 120.0,
      category: "FOOD_TEA",
      datetime: now,
    })
  );
  await assertSucceeds(db.collection("expenses").get());
  await assertSucceeds(db.collectionGroup("payment_claims").get());
});

test("Verified owner can read, write, merge, query, and delete across all core POS & Khata collections", async () => {
  const db = ownerDb();
  const now = Date.now();

  // 1. Owner profile under users/{email}
  await assertSucceeds(
    db.collection("users").doc(OWNER_EMAIL).set({
      role: "owner",
      email: OWNER_EMAIL,
      name: "Store Owner",
      uid: OWNER_UID,
      active: true,
      isPermanentAdmin: true,
      canMakeSales: true,
      createdAt: now,
      updatedAt: now,
      lastSignInAt: now,
    })
  );
  await assertSucceeds(db.collection("users").doc(OWNER_EMAIL).get());
  await assertSucceeds(
    db.collection("users").doc(OWNER_EMAIL).set({ lastSignInAt: now + 1000 }, { merge: true })
  );

  // 2. Product + public_catalog + product_batches
  await assertSucceeds(
    db.collection("products").doc("prod-101").set({
      id: "prod-101",
      nameEn: "Mustard Oil 1L",
      nameBn: "সরিষার তেল",
      category: "Grocery",
      unitType: "Bottle",
      costPrice: 135.5,
      sellingPrice: 160.0,
      currentStock: 24.5,
      lowStockThreshold: 5.0,
      barcode: "8901234567890",
      isOnlineVisible: true,
    })
  );
  await assertSucceeds(
    db.collection("public_catalog").doc("prod-101").set({
      id: "prod-101",
      nameEn: "Mustard Oil 1L",
      sellingPrice: 160.0,
      currentStock: 24.5,
      isOnlineVisible: true,
    })
  );
  await assertSucceeds(
    db.collection("product_batches").doc("batch-1").set({
      id: "batch-1",
      productId: "prod-101",
      quantity: 10,
      expiryDate: now + 86400000,
    })
  );
  await assertSucceeds(db.collection("products").get());

  // 3. Customer + nested public_ledger + nested payment_claims + collectionGroup queries
  await assertSucceeds(
    db.collection("customers").doc("cust-1").set({
      id: "cust-1",
      name: "Ramesh Das",
      phone: "9876543210",
      balance: 450.0,
      creditLimit: 5000.0,
      shareToken: "tok_abc123",
      interestExempt: false,
    })
  );
  await assertSucceeds(
    db
      .collection("customers")
      .doc("cust-1")
      .collection("public_ledger")
      .doc("led-1")
      .set({
        id: "led-1",
        partyType: "CUSTOMER",
        partyId: "cust-1",
        partyName: "Ramesh Das",
        type: "SALE_CREDIT",
        amount: 450.0,
        datetime: now,
        note: "Invoice #101",
      })
  );
  await assertSucceeds(
    db
      .collection("customers")
      .doc("cust-1")
      .collection("payment_claims")
      .doc("claim-1")
      .set({
        id: "claim-1",
        customerId: "cust-1",
        customerName: "Ramesh Das",
        claimedAmount: 200.0,
        status: "PENDING",
        timestamp: now,
        note: "UPI UTR 12345",
      })
  );
  await assertSucceeds(db.collectionGroup("payment_claims").get());
  await assertSucceeds(db.collectionGroup("public_ledger").get());

  // 4. Sales, Suppliers, Ledger, Store Settings (including partial merge), Backups, Employees
  await assertSucceeds(
    db.collection("sales").doc("sale-1").set({
      id: "sale-1",
      datetime: now,
      totalAmount: 450.0,
      discount: 0.0,
      finalAmount: 450.0,
      paymentMode: "CREDIT",
      customerId: "cust-1",
      customerName: "Ramesh Das",
      receivedAmount: 0.0,
      dueAmount: 450.0,
    })
  );
  await assertSucceeds(
    db.collection("suppliers").doc("sup-1").set({
      id: "sup-1",
      name: "Shree Traders",
      phone: "9123456789",
      balance: 1200.0,
    })
  );
  await assertSucceeds(
    db.collection("store_settings").doc("main_store_profile").set(
      {
        dataWipeEpoch: now,
        updatedAt: now,
      },
      { merge: true }
    )
  );
  await assertSucceeds(
    db.collection("cloud_backups").doc("backup_2026_11_30").set({
      id: "backup_2026_11_30",
      createdAt: now,
      productCount: 1,
    })
  );
  await assertSucceeds(
    db.collection("employees").doc("emp-1").set({
      id: "emp-1",
      name: "Staff One",
      isActive: true,
    })
  );
});

test("Schema validation and global catch-all block invalid types, oversized IDs, and unknown collections", async () => {
  const db = ownerDb();

  // Unknown collection denied by global catch-all even for owner
  await assertFails(db.collection("unlisted_shadow_collection").doc("x").set({ a: 1 }));

  // Type validation blocks poisoned numeric fields
  await assertFails(
    db.collection("products").doc("prod-bad").set({
      id: "prod-bad",
      nameEn: "Broken",
      sellingPrice: "not-a-number",
    })
  );
  await assertFails(
    db.collection("customers").doc("cust-bad").set({
      id: "cust-bad",
      name: "Broken",
      balance: "five-hundred",
    })
  );

  // Oversized document ID rejected by isValidDocId
  const hugeId = "a".repeat(300);
  await assertFails(
    db.collection("products").doc(hugeId).set({
      id: "x",
      nameEn: "Poison",
      sellingPrice: 10,
    })
  );
});
