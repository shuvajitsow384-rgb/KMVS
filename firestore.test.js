import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { describe, it, before, after, beforeEach } from "node:test";

const require = createRequire(import.meta.url);
let rulesTesting;
try {
  rulesTesting = require("@firebase/rules-unit-testing");
} catch {
  rulesTesting = require("/usr/local/lib/node_modules/@firebase/rules-unit-testing");
}
const { initializeTestEnvironment, assertSucceeds, assertFails } = rulesTesting;

const PROJECT_ID = "demo-no-project";
const [HOST, PORT] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");

const OWNER_EMAIL = "shuvajitsow384@gmail.com";
const STAFF_EMAIL = "cashier.staff@example.com";
const PREASSIGNED_STAFF_EMAIL = "preassigned.staff@example.com";

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: HOST,
      port: Number(PORT),
      rules: readFileSync("firestore.rules", "utf8"),
    },
  });
});

after(async () => {
  await testEnv?.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${STAFF_EMAIL}`).set({
      email: STAFF_EMAIL,
      role: "cashier",
      active: true,
      disabled: false,
    });
    await db.doc(`preassigned_roles/${PREASSIGNED_STAFF_EMAIL}`).set({
      email: PREASSIGNED_STAFF_EMAIL,
      role: "employee",
    });
    await db.doc("customers/c-internal-a").set({
      id: "c-internal-a",
      name: "Customer A",
      phone: "9876543210",
      balance: 450,
      creditLimit: 5000,
      shareToken: "tok-customer-a-32chars-valid-token",
    });
    await db.doc("shareLinks/tok-customer-a-32chars-valid-token").set({
      token: "tok-customer-a-32chars-valid-token",
      customerId: "c-internal-a",
    });
    await db.doc("customers/c-internal-a/public_ledger/pl-1").set({
      id: "pl-1",
      partyType: "CUSTOMER",
      partyId: "c-internal-a",
      partyName: "Customer A",
      type: "CREDIT",
      amount: 450,
      datetime: 1700000000000,
      note: "Rice 10kg",
      referenceId: "BILL-101",
    });
    await db.doc("public_catalog/prod-1").set({
      id: "prod-1",
      nameEn: "Potato",
      sellingPrice: 16,
      currentStock: 10,
      isOnlineVisible: true,
    });
    await db.doc("store_settings/main_store_profile").set({
      storeName: "Kali Mata Variety Store",
      upiId: "kmvs@upi",
    });
    await db.doc("customer_accounts/custA").set({
      name: "Customer A",
      phone: "9876543210",
      email: "a@example.com",
      linkedCustomerId: "c-internal-a",
      khataStatus: "APPROVED",
      completedOrderCount: 2,
    });
    await db.doc("customer_accounts/custB").set({
      name: "Customer B",
      phone: "9123456789",
      email: "b@example.com",
      linkedCustomerId: "c-internal-b",
      khataStatus: "APPROVED",
      completedOrderCount: 1,
    });
    await db.doc("khata_accounts/custA").set({
      customerId: "c-internal-a",
      displayName: "Customer A",
      balance: 450,
      creditLimit: 5000,
      availableCredit: 4550,
      updatedAt: 1700000000000,
    });
    await db.doc("khata_accounts/custA/entries/e1").set({
      id: "e1",
      type: "CREDIT",
      amount: 450,
      datetime: 1700000000000,
      note: "Rice 10kg",
      referenceId: "BILL-101",
    });
    await db.doc("khata_accounts/custB").set({
      customerId: "c-internal-b",
      displayName: "Customer B",
      balance: 1200,
      creditLimit: 3000,
      availableCredit: 1800,
      updatedAt: 1700000000000,
    });
    await db.doc("khata_accounts/custB/entries/e2").set({
      id: "e2",
      type: "CREDIT",
      amount: 1200,
      datetime: 1700000000000,
      note: "Oil tin",
      referenceId: "BILL-102",
    });
  });
});

function ctxCustomer(uid, email) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: true,
    firebase: { sign_in_provider: "google.com" },
  });
}

function ctxOwner() {
  return testEnv.authenticatedContext("owner-uid", {
    email: OWNER_EMAIL,
    email_verified: true,
    firebase: { sign_in_provider: "google.com" },
  });
}

function ctxStaff() {
  return testEnv.authenticatedContext("staff-uid", {
    email: STAFF_EMAIL,
    email_verified: true,
    firebase: { sign_in_provider: "google.com" },
  });
}

function ctxPreassignedStaff() {
  return testEnv.authenticatedContext("preassigned-uid", {
    email: PREASSIGNED_STAFF_EMAIL,
    email_verified: true,
    firebase: { sign_in_provider: "google.com" },
  });
}

describe("Private Customer Khata Firestore Security Rules", () => {
  it("denies unauthenticated reads/writes on khata_accounts, entries, khata_requests, customer_accounts", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    await assertFails(anonDb.doc("khata_accounts/custA").get());
    await assertFails(anonDb.collection("khata_accounts").get());
    await assertFails(anonDb.doc("khata_accounts/custA/entries/e1").get());
    await assertFails(anonDb.collection("khata_accounts/custA/entries").get());
    await assertFails(anonDb.doc("khata_requests/custA").get());
    await assertFails(anonDb.doc("customer_accounts/custA").get());
  });

  it("enforces strict two-account isolation between Customer A and Customer B", async () => {
    const dbA = ctxCustomer("custA", "a@example.com").firestore();
    const dbB = ctxCustomer("custB", "b@example.com").firestore();

    // Customer A reads own khata summary & entries -> allowed
    await assertSucceeds(dbA.doc("khata_accounts/custA").get());
    await assertSucceeds(dbA.collection("khata_accounts/custA/entries").get());
    await assertSucceeds(dbA.doc("khata_accounts/custA/entries/e1").get());
    await assertSucceeds(dbA.doc("customer_accounts/custA").get());

    // Customer A CANNOT read Customer B's khata summary, entries, request, or account
    await assertFails(dbA.doc("khata_accounts/custB").get());
    await assertFails(dbA.doc("khata_accounts/custB/entries/e2").get());
    await assertFails(dbA.collection("khata_accounts/custB/entries").get());
    await assertFails(dbA.doc("khata_requests/custB").get());
    await assertFails(dbA.doc("customer_accounts/custB").get());
    await assertFails(dbA.collection("khata_accounts").get());
    await assertFails(dbA.collection("khata_requests").get());

    // Customer B reads own data, cannot read Customer A
    await assertSucceeds(dbB.doc("khata_accounts/custB").get());
    await assertSucceeds(dbB.collection("khata_accounts/custB/entries").get());
    await assertFails(dbB.doc("khata_accounts/custA").get());
    await assertFails(dbB.collection("khata_accounts/custA/entries").get());
  });

  it("prevents customers from writing khata_accounts mirrors or forging approval/links", async () => {
    const dbA = ctxCustomer("custA", "a@example.com").firestore();
    const dbNew = ctxCustomer("custNew", "new@example.com").firestore();

    // Customer A cannot write own khata_accounts or entries
    await assertFails(dbA.doc("khata_accounts/custA").set({ balance: 0 }, { merge: true }));
    await assertFails(dbA.doc("khata_accounts/custA/entries/fake").set({ type: "PAYMENT", amount: 500 }));
    await assertFails(dbA.doc("khata_accounts/custA/entries/e1").delete());

    // Customer A can update own profile fields (name, phone, address)
    await assertSucceeds(
      dbA.doc("customer_accounts/custA").set({ name: "Customer A Updated", phone: "9876543211" }, { merge: true })
    );
    // Customer A CANNOT tamper with linkedCustomerId, khataStatus, or completedOrderCount
    await assertFails(
      dbA.doc("customer_accounts/custA").set({ linkedCustomerId: "c-internal-b" }, { merge: true })
    );
    await assertFails(
      dbA.doc("customer_accounts/custA").set({ khataStatus: "REVOKED" }, { merge: true })
    );
    await assertFails(
      dbA.doc("customer_accounts/custA").set({ completedOrderCount: 999 }, { merge: true })
    );

    // New customer can create own profile WITHOUT privileged fields
    await assertSucceeds(
      dbNew.doc("customer_accounts/custNew").set({
        name: "New User",
        phone: "9988776655",
        email: "new@example.com",
        updatedAt: Date.now(),
      })
    );
    // New customer CANNOT self-link on create
    await assertFails(
      ctxCustomer("custForge", "forge@example.com").firestore()
        .doc("customer_accounts/custForge")
        .set({
          name: "Forger",
          phone: "9988776644",
          linkedCustomerId: "c-internal-a",
          khataStatus: "APPROVED",
        })
    );
  });

  it("enforces khata_requests single-doc create (PENDING only) and blocks self-approval", async () => {
    const dbNew = ctxCustomer("custNew", "new@example.com").firestore();

    // Cannot create with non-PENDING status
    await assertFails(
      dbNew.doc("khata_requests/custNew").set({
        uid: "custNew",
        name: "New User",
        phone: "9988776655",
        email: "new@example.com",
        status: "APPROVED",
        requestedAt: Date.now(),
      })
    );

    // Cannot create with invalid phone (not 10-digit Indian)
    await assertFails(
      dbNew.doc("khata_requests/custNew").set({
        uid: "custNew",
        name: "New User",
        phone: "+919988776655",
        email: "new@example.com",
        status: "PENDING",
        requestedAt: Date.now(),
      })
    );

    // Valid PENDING request succeeds
    await assertSucceeds(
      dbNew.doc("khata_requests/custNew").set({
        uid: "custNew",
        name: "New User",
        phone: "9988776655",
        email: "new@example.com",
        status: "PENDING",
        requestedAt: Date.now(),
      })
    );
    await assertSucceeds(dbNew.doc("khata_requests/custNew").get());

    // Customer CANNOT update/approve their own request or create one for another uid
    await assertFails(
      dbNew.doc("khata_requests/custNew").update({ status: "APPROVED" })
    );
    await assertFails(
      dbNew.doc("khata_requests/otherUid").set({
        uid: "otherUid",
        name: "Other",
        phone: "9988776655",
        email: "new@example.com",
        status: "PENDING",
        requestedAt: Date.now(),
      })
    );
  });

  it("allows owner & approved staff to review requests, link accounts, write mirrors, and revoke", async () => {
    const dbNew = ctxCustomer("custNew", "new@example.com").firestore();
    await assertSucceeds(
      dbNew.doc("khata_requests/custNew").set({
        uid: "custNew",
        name: "New User",
        phone: "9988776655",
        email: "new@example.com",
        status: "PENDING",
        requestedAt: Date.now(),
      })
    );

    const staffDb = ctxStaff().firestore();
    const ownerDb = ctxOwner().firestore();

    // Staff can list pending requests & approve
    await assertSucceeds(staffDb.collection("khata_requests").get());
    await assertSucceeds(
      staffDb.doc("khata_requests/custNew").update({
        status: "APPROVED",
        linkedCustomerId: "c-new-1",
        reviewedBy: STAFF_EMAIL,
      })
    );
    await assertSucceeds(
      staffDb.doc("customer_accounts/custNew").set(
        { linkedCustomerId: "c-new-1", khataStatus: "APPROVED" },
        { merge: true }
      )
    );
    await assertSucceeds(
      staffDb.doc("khata_accounts/custNew").set({
        customerId: "c-new-1",
        displayName: "New User",
        balance: 100,
        creditLimit: 2000,
        availableCredit: 1900,
      })
    );
    await assertSucceeds(
      staffDb.doc("khata_accounts/custNew/entries/en1").set({
        id: "en1",
        type: "CREDIT",
        amount: 100,
        datetime: Date.now(),
        note: "Opening bill",
      })
    );

    // Approved customer can now read their own mirror
    await assertSucceeds(dbNew.doc("khata_accounts/custNew").get());
    await assertSucceeds(dbNew.collection("khata_accounts/custNew/entries").get());

    // Owner revokes & deletes mirror
    await assertSucceeds(ownerDb.doc("khata_accounts/custNew/entries/en1").delete());
    await assertSucceeds(ownerDb.doc("khata_accounts/custNew").delete());
    await assertSucceeds(
      ownerDb.doc("customer_accounts/custNew").set(
        { linkedCustomerId: "", khataStatus: "REVOKED" },
        { merge: true }
      )
    );
  });

  it("enforces order paymentPreference safety and keeps public storefront routes working", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const dbA = ctxCustomer("custA", "a@example.com").firestore();

    // Public storefront reads still work
    await assertSucceeds(anonDb.collection("public_catalog").get());
    await assertSucceeds(anonDb.doc("store_settings/main_store_profile").get());

    // Payment claim submit still works
    await assertSucceeds(
      dbA.doc("customers/c-internal-a/payment_claims/claim-1").set({
        id: "claim-1",
        customerId: "c-internal-a",
        customerName: "Customer A",
        claimedAmount: 200,
        amount: 200,
        status: "pending",
        timestamp: Date.now(),
        note: "UPI paid",
      })
    );

    // Customer can place COD order with paymentPreference: "KHATA"
    await assertSucceeds(
      dbA.doc("orders/ord-1").set({
        orderNumber: "ORD-1001",
        customerId: "custA",
        customerName: "Customer A",
        customerPhone: "9876543210",
        status: "PENDING",
        paymentMode: "COD",
        paymentStatus: "PENDING",
        paymentPreference: "KHATA",
        totalAmount: 120,
      })
    );

    // Customer CANNOT forge paymentMode: "CREDIT" or status: "COMPLETED"
    await assertFails(
      dbA.doc("orders/ord-2").set({
        orderNumber: "ORD-1002",
        customerId: "custA",
        status: "PENDING",
        paymentMode: "CREDIT",
        paymentStatus: "PENDING",
        totalAmount: 120,
      })
    );
    await assertFails(
      dbA.doc("orders/ord-3").set({
        orderNumber: "ORD-1003",
        customerId: "custA",
        status: "COMPLETED",
        paymentMode: "COD",
        paymentStatus: "PAID",
        totalAmount: 120,
      })
    );
  });

  it("blocks collectionGroup(public_ledger) while preserving per-customer /khata/?t= reads", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const dbA = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();

    // collectionGroup("public_ledger") is removed and must be denied across roles
    await assertFails(anonDb.collectionGroup("public_ledger").get());
    await assertFails(dbA.collectionGroup("public_ledger").get());
    await assertFails(staffDb.collectionGroup("public_ledger").get());

    // Per-customer /khata/?t= token lookup and public_ledger reads still succeed
    await assertSucceeds(anonDb.doc("shareLinks/tok-customer-a-32chars-valid-token").get());
    await assertSucceeds(anonDb.doc("customers/c-internal-a").get());
    await assertSucceeds(anonDb.doc("customers/c-internal-a/public_ledger/pl-1").get());
    await assertSucceeds(anonDb.collection("customers/c-internal-a/public_ledger").get());

    // collectionGroup("payment_claims") still works for staff and stays denied for anon/customers
    await assertSucceeds(staffDb.collectionGroup("payment_claims").get());
    await assertFails(anonDb.collectionGroup("payment_claims").get());
    await assertFails(dbA.collectionGroup("payment_claims").get());
  });

  it("prevents staff from modifying role, active, disabled, or isPermanentAdmin on users/{email}", async () => {
    const staffDb = ctxStaff().firestore();
    const ownerDb = ctxOwner().firestore();
    const preDb = ctxPreassignedStaff().firestore();

    // Approved staff can still update benign self-profile fields (name, uid, lastSignInAt)
    await assertSucceeds(
      staffDb.doc(`users/${STAFF_EMAIL}`).set(
        {
          uid: "staff-uid",
          email: STAFF_EMAIL,
          name: "Cashier Staff",
          lastSignInAt: Date.now(),
        },
        { merge: true }
      )
    );

    // Approved staff CANNOT change role, active, disabled, or isPermanentAdmin
    await assertFails(
      staffDb.doc(`users/${STAFF_EMAIL}`).update({ role: "owner" })
    );
    await assertFails(
      staffDb.doc(`users/${STAFF_EMAIL}`).set({ role: "store_manager" }, { merge: true })
    );
    await assertFails(
      staffDb.doc(`users/${STAFF_EMAIL}`).update({ active: false })
    );
    await assertFails(
      staffDb.doc(`users/${STAFF_EMAIL}`).update({ disabled: true })
    );
    await assertFails(
      staffDb.doc(`users/${STAFF_EMAIL}`).set({ isPermanentAdmin: true }, { merge: true })
    );
    await assertFails(
      staffDb.doc(`users/${STAFF_EMAIL}`).set({ isPermanentAdmin: false }, { merge: true })
    );

    // Approved staff CANNOT edit another user's doc
    await assertFails(
      staffDb.doc(`users/${OWNER_EMAIL}`).set({ name: "Hijacked" }, { merge: true })
    );

    // Preassigned staff CANNOT escalate role or set isPermanentAdmin on initial create
    await assertFails(
      preDb.doc(`users/${PREASSIGNED_STAFF_EMAIL}`).set({
        email: PREASSIGNED_STAFF_EMAIL,
        role: "owner",
        active: true,
        disabled: false,
      })
    );
    await assertFails(
      preDb.doc(`users/${PREASSIGNED_STAFF_EMAIL}`).set({
        email: PREASSIGNED_STAFF_EMAIL,
        role: "store_manager",
        active: true,
        disabled: false,
      })
    );
    await assertFails(
      preDb.doc(`users/${PREASSIGNED_STAFF_EMAIL}`).set({
        email: PREASSIGNED_STAFF_EMAIL,
        role: "employee",
        active: true,
        disabled: false,
        isPermanentAdmin: true,
      })
    );
    await assertFails(
      preDb.doc(`users/${PREASSIGNED_STAFF_EMAIL}`).set({
        email: PREASSIGNED_STAFF_EMAIL,
        role: "employee",
        active: false,
        disabled: false,
      })
    );
    await assertFails(
      preDb.doc(`users/${PREASSIGNED_STAFF_EMAIL}`).set({
        email: PREASSIGNED_STAFF_EMAIL,
        role: "employee",
        active: true,
        disabled: true,
      })
    );

    // Preassigned staff CAN activate their own doc with the exact preassigned non-owner role
    await assertSucceeds(
      preDb.doc(`users/${PREASSIGNED_STAFF_EMAIL}`).set({
        uid: "preassigned-uid",
        email: PREASSIGNED_STAFF_EMAIL,
        name: "Preassigned Employee",
        role: "employee",
        active: true,
        disabled: false,
        lastSignInAt: Date.now(),
      })
    );

    // Verified owner CAN change role, active, disabled, and isPermanentAdmin on staff docs
    await assertSucceeds(
      ownerDb.doc(`users/${STAFF_EMAIL}`).set(
        {
          role: "store_manager",
          active: false,
          disabled: true,
          isPermanentAdmin: false,
        },
        { merge: true }
      )
    );
  });

  it("allows staff/owner to reset rejected or revoked Khata requests so customers can ask again", async () => {
    const dbRetry = ctxCustomer("custRetry", "retry@example.com").firestore();
    const staffDb = ctxStaff().firestore();

    // Customer submits initial request
    await assertSucceeds(
      dbRetry.doc("khata_requests/custRetry").set({
        uid: "custRetry",
        name: "Retry Customer",
        phone: "9876500001",
        email: "retry@example.com",
        status: "PENDING",
        requestedAt: Date.now(),
      })
    );

    // Staff rejects the request
    await assertSucceeds(
      staffDb.doc("khata_requests/custRetry").update({
        status: "REJECTED",
        reviewedBy: STAFF_EMAIL,
      })
    );
    await assertSucceeds(
      staffDb.doc("customer_accounts/custRetry").set(
        { khataStatus: "REJECTED", updatedAt: Date.now() },
        { merge: true }
      )
    );

    // Customer CANNOT self-delete their rejected request
    await assertFails(dbRetry.doc("khata_requests/custRetry").delete());

    // Staff resets the request (deletes khata_requests/{uid} and clears khataStatus)
    await assertSucceeds(staffDb.doc("khata_requests/custRetry").delete());
    await assertSucceeds(
      staffDb.doc("customer_accounts/custRetry").set(
        { khataStatus: "", linkedCustomerId: "", updatedAt: Date.now() },
        { merge: true }
      )
    );

    // Customer can now submit a fresh PENDING request
    await assertSucceeds(
      dbRetry.doc("khata_requests/custRetry").set({
        uid: "custRetry",
        name: "Retry Customer",
        phone: "9876500001",
        email: "retry@example.com",
        status: "PENDING",
        requestedAt: Date.now(),
      })
    );
  });

  it("allows compact itemized mirror fields (<= 60 items) on public_ledger and khata_accounts entries and blocks > 60 items", async () => {
    const staffDb = ctxStaff().firestore();
    const dbA = ctxCustomer("custA", "a@example.com").firestore();
    const anonDb = testEnv.unauthenticatedContext().firestore();

    const validItems = [
      { n: "Mustard Oil", nb: "সরিষার তেল", q: "500 g", r: 160, a: 80 },
      { n: "Rice", q: "2 kg", r: 60, a: 120 },
    ];
    const detailedPayload = {
      id: "entry-items-1",
      partyType: "CUSTOMER",
      partyId: "c-internal-a",
      partyName: "Customer A",
      type: "SALE_CREDIT",
      amount: 150,
      datetime: Date.now(),
      note: "Sale Invoice #D7F326 (Credit)",
      referenceId: "sale-d7f326",
      dueDate: "2026-12-31",
      items: validItems,
      subtotal: 200,
      discount: 10,
      total: 190,
      paidNow: 40,
      dueAdded: 150,
      paymentMode: "Credit (Khata)",
      billNo: "#D7F326",
    };

    // Staff writes itemized payload to both mirrors -> allowed
    await assertSucceeds(
      staffDb.doc("customers/c-internal-a/public_ledger/entry-items-1").set(detailedPayload, { merge: true })
    );
    await assertSucceeds(
      staffDb.doc("khata_accounts/custA/entries/entry-items-1").set({
        id: "entry-items-1",
        type: "SALE_CREDIT",
        amount: 150,
        datetime: Date.now(),
        note: "Sale Invoice #D7F326 (Credit)",
        referenceId: "sale-d7f326",
        dueDate: "2026-12-31",
        items: validItems,
        subtotal: 200,
        discount: 10,
        total: 190,
        paidNow: 40,
        dueAdded: 150,
        paymentMode: "Credit (Khata)",
        billNo: "#D7F326",
      }, { merge: true })
    );

    // Reads work for customer and share-link reader
    await assertSucceeds(dbA.doc("khata_accounts/custA/entries/entry-items-1").get());
    await assertSucceeds(anonDb.doc("customers/c-internal-a/public_ledger/entry-items-1").get());

    // > 60 items rejected on both collections
    const tooManyItems = Array.from({ length: 61 }, (_, i) => ({
      n: `Item ${i + 1}`,
      q: "1 piece",
      r: 10,
      a: 10,
    }));
    await assertFails(
      staffDb.doc("customers/c-internal-a/public_ledger/entry-too-many").set({
        ...detailedPayload,
        id: "entry-too-many",
        items: tooManyItems,
      })
    );
    await assertFails(
      staffDb.doc("khata_accounts/custA/entries/entry-too-many").set({
        id: "entry-too-many",
        type: "SALE_CREDIT",
        amount: 610,
        datetime: Date.now(),
        items: tooManyItems,
      })
    );

    // Customers still cannot write itemized entries
    await assertFails(
      dbA.doc("customers/c-internal-a/public_ledger/entry-items-1").set({ discount: 100 }, { merge: true })
    );
    await assertFails(
      dbA.doc("khata_accounts/custA/entries/entry-items-1").set({ discount: 100 }, { merge: true })
    );
  });

  it("allows owner two-phase Approve & Link batch and itemized entry backfill with timestamps", async () => {
    const custUid = "ownerApproveTargetUid123";
    const custDb = ctxCustomer(custUid, "kalimthavaraitystores@gmail.com").firestore();
    const ownerDb = ctxOwner().firestore();

    // Customer submits request from web shop
    await assertSucceeds(
      custDb.doc(`khata_requests/${custUid}`).set({
        uid: custUid,
        name: "Shuvajit show",
        phone: "9609319228",
        email: "kalimthavaraitystores@gmail.com",
        status: "PENDING",
        requestedAt: new Date(Date.now() - 1000),
      })
    );

    // Phase 1: Owner commits core 3-document approval batch (merge)
    const coreBatch = ownerDb.batch();
    coreBatch.set(
      ownerDb.doc(`khata_requests/${custUid}`),
      {
        uid: custUid,
        status: "APPROVED",
        linkedCustomerId: "cust-dilip-1",
        reviewedAt: Date.now(),
        reviewedBy: OWNER_EMAIL,
      },
      { merge: true }
    );
    coreBatch.set(
      ownerDb.doc(`customer_accounts/${custUid}`),
      {
        linkedCustomerId: "cust-dilip-1",
        khataStatus: "APPROVED",
        updatedAt: Date.now(),
      },
      { merge: true }
    );
    coreBatch.set(
      ownerDb.doc(`khata_accounts/${custUid}`),
      {
        customerId: "cust-dilip-1",
        displayName: "দিলীপ সাহা",
        balance: 2046.0,
        creditLimit: 5000.0,
        availableCredit: 2954.0,
        updatedAt: new Date(Date.now() - 1000),
      },
      { merge: true }
    );
    await assertSucceeds(coreBatch.commit());

    // Phase 2: Owner backfills sanitized historical entries including items & null-safe optional fields
    const entryBatch = ownerDb.batch();
    entryBatch.set(
      ownerDb.doc(`khata_accounts/${custUid}/entries/leg_entry_1`),
      {
        id: "leg_entry_1",
        type: "SALE_CREDIT",
        amount: 350.0,
        datetime: Date.now() - 5000,
        note: "Sale Invoice #D7F326 (Credit)",
        referenceId: "sale-d7f326",
        dueDate: "2026-12-31",
        updatedAt: new Date(Date.now() - 1000),
        items: [{ n: "Rice", nb: "চাল", q: "5 kg", r: 70, a: 350 }],
        subtotal: 350,
        discount: 0,
        total: 350,
        paidNow: 0,
        dueAdded: 350,
        paymentMode: "Credit (Khata)",
        billNo: "#D7F326",
      },
      { merge: true }
    );
    await assertSucceeds(entryBatch.commit());

    // Linked customer reads their approved summary and entries
    await assertSucceeds(custDb.doc(`khata_accounts/${custUid}`).get());
    await assertSucceeds(custDb.collection(`khata_accounts/${custUid}/entries`).get());
  });
});
