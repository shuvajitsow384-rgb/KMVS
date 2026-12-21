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

  it("allows owner & approved staff to sync held_bills with device attribution and blocks customers, anon, and invalid payloads", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const ownerDb = ctxOwner().firestore();

    const validHeldBill = {
      id: "held-bill-1",
      datetime: Date.now(),
      updatedAt: Date.now(),
      totalAmount: 60.0,
      discount: 0.0,
      discountType: "",
      discountValue: 0.0,
      discountPaise: 0,
      discountPercent: 0.0,
      finalAmount: 60.0,
      roundOffPaise: 0,
      paymentMode: "HOLD",
      isHeld: true,
      customerId: "",
      customerName: "Walk-in Customer",
      previousBalance: 0.0,
      notes: "[HELD_MODE:CASH]",
      staffId: STAFF_EMAIL,
      staffName: "Cashier",
      heldByDeviceId: "dev-tablet-1",
      heldByDeviceName: "Samsung Galaxy Tab",
      items: [
        {
          id: "hi-1",
          saleId: "held-bill-1",
          productId: "prod-1",
          productNameEn: "Potato",
          unitType: "kg",
          quantity: 5.0,
          unitPrice: 12.0,
          subtotal: 60.0,
        },
      ],
    };

    // Staff creates held bill -> succeeds; owner & staff can read/list -> succeeds
    await assertSucceeds(staffDb.doc("held_bills/held-bill-1").set(validHeldBill));
    await assertSucceeds(ownerDb.doc("held_bills/held-bill-1").get());
    await assertSucceeds(ownerDb.collection("held_bills").get());

    // Anon and signed-in customers CANNOT read, list, create, update, or delete held_bills
    await assertFails(anonDb.doc("held_bills/held-bill-1").get());
    await assertFails(anonDb.collection("held_bills").get());
    await assertFails(anonDb.doc("held_bills/held-anon").set(validHeldBill));
    await assertFails(custDb.doc("held_bills/held-bill-1").get());
    await assertFails(custDb.collection("held_bills").get());
    await assertFails(custDb.doc("held_bills/held-cust").set(validHeldBill));
    await assertFails(custDb.doc("held_bills/held-bill-1").delete());

    // Invalid types or > 200 items rejected for staff
    await assertFails(
      staffDb.doc("held_bills/held-bad-type").set({
        ...validHeldBill,
        id: "held-bad-type",
        finalAmount: "not-a-number",
      })
    );
    const tooManyHeldItems = Array.from({ length: 201 }, (_, i) => ({
      id: `hi-${i}`,
      productId: `p-${i}`,
      quantity: 1,
      unitPrice: 10,
      subtotal: 10,
    }));
    await assertFails(
      staffDb.doc("held_bills/held-too-many").set({
        ...validHeldBill,
        id: "held-too-many",
        items: tooManyHeldItems,
      })
    );

    // Owner/staff can delete held bill when resumed or discarded
    await assertSucceeds(ownerDb.doc("held_bills/held-bill-1").delete());
  });

  it("allows owner & approved staff to write sales with device attribution and duplicateDismissed and validates field types", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const ownerDb = ctxOwner().firestore();

    const validSale = {
      id: "sale-dedupe-1",
      datetime: Date.now(),
      totalAmount: 100.0,
      discount: 0.0,
      finalAmount: 100.0,
      receivedAmount: 100.0,
      dueAmount: 0.0,
      paymentMode: "CASH",
      customerId: "",
      customerName: "Walk-in Customer",
      createdByDeviceId: "dev-phone-1",
      createdByDeviceName: "Redmi Note",
      duplicateDismissed: false,
    };

    // Staff can create a sale and later sync duplicateDismissed = true; owner can read & update
    await assertSucceeds(staffDb.doc("sales/sale-dedupe-1").set(validSale));
    await assertSucceeds(
      ownerDb.doc("sales/sale-dedupe-1").set({ duplicateDismissed: true }, { merge: true })
    );
    await assertSucceeds(staffDb.doc("sales/sale-dedupe-1").get());

    // Invalid types rejected
    await assertFails(
      staffDb.doc("sales/sale-dedupe-bad").set({
        ...validSale,
        id: "sale-dedupe-bad",
        duplicateDismissed: "yes",
      })
    );
    await assertFails(
      staffDb.doc("sales/sale-dedupe-bad2").set({
        ...validSale,
        id: "sale-dedupe-bad2",
        createdByDeviceId: 12345,
      })
    );

    // Anon and customers cannot read or modify /sales
    await assertFails(anonDb.doc("sales/sale-dedupe-1").get());
    await assertFails(custDb.doc("sales/sale-dedupe-1").set({ duplicateDismissed: true }, { merge: true }));
    await assertFails(custDb.doc("sales/sale-dedupe-1").delete());

    // Cleanup by owner succeeds
    await assertSucceeds(ownerDb.doc("sales/sale-dedupe-1").delete());
  });

  it("validates isDeleted/deletedAt on sales and allows authorized staff to delete sales, items, ledger, and public_ledger mirrors", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const ownerDb = ctxOwner().firestore();

    await assertSucceeds(
      staffDb.doc("sales/sale-del-1").set({
        id: "sale-del-1",
        datetime: Date.now(),
        totalAmount: 100,
        discount: 0,
        finalAmount: 100,
        receivedAmount: 40,
        dueAmount: 60,
        paymentMode: "CREDIT",
        customerId: "c-internal-a",
        customerName: "Customer A",
        isDeleted: false,
        deletedAt: 0,
      })
    );
    await assertSucceeds(
      staffDb.doc("sale_items/si-del-1").set({
        id: "si-del-1",
        saleId: "sale-del-1",
        productId: "p1",
        quantity: 2,
        subtotal: 100,
      })
    );
    await assertSucceeds(
      staffDb.doc("ledger_entries/le-del-1").set({
        id: "le-del-1",
        partyType: "CUSTOMER",
        partyId: "c-internal-a",
        type: "CREDIT",
        amount: 60,
        datetime: Date.now(),
        referenceId: "sale-del-1",
      })
    );
    await assertSucceeds(
      staffDb.doc("customers/c-internal-a/public_ledger/le-del-1").set({
        id: "le-del-1",
        partyType: "CUSTOMER",
        partyId: "c-internal-a",
        type: "CREDIT",
        amount: 60,
        datetime: Date.now(),
        referenceId: "sale-del-1",
      })
    );

    // Optional soft-delete fields validate cleanly on update; invalid types rejected
    await assertSucceeds(
      staffDb.doc("sales/sale-del-1").set(
        { isDeleted: true, deletedAt: Date.now() },
        { merge: true }
      )
    );
    await assertFails(
      staffDb.doc("sales/sale-del-bad-1").set({
        id: "sale-del-bad-1",
        isDeleted: "yes",
      })
    );
    await assertFails(
      staffDb.doc("sales/sale-del-bad-2").set({
        id: "sale-del-bad-2",
        deletedAt: "not-a-number",
      })
    );

    // Anon and customers cannot delete sales or public_ledger mirrors
    await assertFails(anonDb.doc("sales/sale-del-1").delete());
    await assertFails(custDb.doc("sales/sale-del-1").delete());
    await assertFails(custDb.doc("customers/c-internal-a/public_ledger/le-del-1").delete());

    // Staff/owner can delete sale, sub-item, ledger entry, and public_ledger mirror
    await assertSucceeds(staffDb.doc("sales/sale-del-1").delete());
    await assertSucceeds(staffDb.doc("sale_items/si-del-1").delete());
    await assertSucceeds(staffDb.doc("ledger_entries/le-del-1").delete());
    await assertSucceeds(ownerDb.doc("customers/c-internal-a/public_ledger/le-del-1").delete());
  });

  it("supports incremental updatedAt > watermark queries, 30-day sales queries, and soft-delete tombstones across core collections", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const now = Date.now();
    const watermark = now - 60_000;

    // Staff writes soft-delete tombstones with updatedAt across products, customers, ledger_entries, sales
    await assertSucceeds(
      staffDb.doc("products/prod-tomb-1").set(
        { id: "prod-tomb-1", isDeleted: true, deletedAt: now, updatedAt: now },
        { merge: true }
      )
    );
    await assertSucceeds(
      staffDb.doc("customers/c-tomb-1").set(
        { id: "c-tomb-1", isDeleted: true, deletedAt: now, updatedAt: now },
        { merge: true }
      )
    );
    await assertSucceeds(
      staffDb.doc("ledger_entries/le-tomb-1").set(
        { id: "le-tomb-1", isDeleted: true, deletedAt: now, updatedAt: now },
        { merge: true }
      )
    );
    await assertSucceeds(
      staffDb.doc("sales/sale-tomb-1").set(
        { id: "sale-tomb-1", datetime: now - 5_000, isDeleted: true, deletedAt: now, updatedAt: now },
        { merge: true }
      )
    );

    // Invalid tombstone field types rejected
    await assertFails(
      staffDb.doc("products/prod-bad-tomb").set({ id: "prod-bad-tomb", isDeleted: "true", updatedAt: now })
    );
    await assertFails(
      staffDb.doc("customers/c-bad-tomb").set({ id: "c-bad-tomb", deletedAt: "invalid", updatedAt: now })
    );
    await assertFails(
      staffDb.doc("ledger_entries/le-bad-tomb").set({ id: "le-bad-tomb", updatedAt: "not-epoch" })
    );

    // Incremental updatedAt > watermark queries succeed for staff
    await assertSucceeds(staffDb.collection("products").where("updatedAt", ">", watermark).get());
    await assertSucceeds(staffDb.collection("customers").where("updatedAt", ">", watermark).get());
    await assertSucceeds(staffDb.collection("ledger_entries").where("updatedAt", ">", watermark).get());
    await assertSucceeds(staffDb.collection("sales").where("updatedAt", ">", watermark).get());

    // 30-day live sales initial seed & on-demand older sales queries succeed for staff
    const thirtyDaysAgo = now - 30 * 24 * 60 * 60 * 1000;
    await assertSucceeds(staffDb.collection("sales").where("datetime", ">=", thirtyDaysAgo).get());
    await assertSucceeds(
      staffDb.collection("sales").where("datetime", "<", thirtyDaysAgo).orderBy("datetime", "desc").get()
    );

    // Anon and customers CANNOT run incremental collection queries
    await assertFails(anonDb.collection("products").where("updatedAt", ">", watermark).get());
    await assertFails(anonDb.collection("sales").where("updatedAt", ">", watermark).get());
    await assertFails(custDb.collection("products").where("updatedAt", ">", watermark).get());
    await assertFails(custDb.collection("ledger_entries").where("updatedAt", ">", watermark).get());
    await assertFails(custDb.collection("sales").where("updatedAt", ">", watermark).get());
    await assertFails(custDb.collection("customers").where("updatedAt", ">", watermark).get());
  });

  it("enforces staff-only access and schema validation on cash_register_closings, cash_drawer_movements, reward_coupons, loyalty_transactions, and customer/sale loyalty fields", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const ownerDb = ctxOwner().firestore();
    const now = Date.now();

    // Customer & Sale loyalty/coupon fields validate cleanly
    await assertSucceeds(
      staffDb.doc("customers/cust-loyal-1").set({
        id: "cust-loyal-1",
        name: "Ramesh Pal",
        phone: "9876543210",
        balance: 0,
        loyaltyPoints: 45,
        lifetimeLoyaltyPoints: 260,
        lastPurchaseAt: now,
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
    await assertFails(
      staffDb.doc("customers/cust-loyal-bad").set({
        id: "cust-loyal-bad",
        loyaltyPoints: "fifty",
      })
    );
    await assertSucceeds(
      staffDb.doc("sales/sale-loyal-1").set({
        id: "sale-loyal-1",
        datetime: now,
        totalAmount: 500,
        discount: 0,
        finalAmount: 430,
        receivedAmount: 430,
        dueAmount: 0,
        paymentMode: "CASH",
        customerId: "cust-loyal-1",
        customerName: "Ramesh Pal",
        loyaltyPointsEarned: 4,
        loyaltyPointsRedeemed: 20,
        loyaltyDiscountAmount: 20,
        appliedCouponCode: "FEST50",
        couponDiscountAmount: 50,
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
    await assertFails(
      staffDb.doc("sales/sale-loyal-bad").set({
        id: "sale-loyal-bad",
        couponDiscountAmount: "50",
      })
    );

    // 1. cash_register_closings
    await assertSucceeds(
      staffDb.doc("cash_register_closings/close-1").set({
        id: "close-1",
        shiftDate: "2026-12-12",
        openedAt: now - 3600_000,
        closedAt: now,
        openingFloat: 500,
        expectedCash: 2500,
        countedCash: 2500,
        variance: 0,
        retainedFloatForNextDay: 500,
        handedOverAmount: 2000,
        denominationsJson: '{"notes":{"500":4,"100":5},"coinsRupees":0}',
        closedByStaffId: STAFF_EMAIL,
        closedByStaffName: "Cashier",
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
    await assertFails(
      staffDb.doc("cash_register_closings/close-bad").set({
        id: "close-bad",
        countedCash: "invalid",
      })
    );
    await assertFails(anonDb.doc("cash_register_closings/close-1").get());
    await assertFails(custDb.collection("cash_register_closings").get());
    await assertFails(
      custDb.doc("cash_register_closings/close-cust").set({ id: "close-cust", countedCash: 100 })
    );

    // 2. cash_drawer_movements
    await assertSucceeds(
      staffDb.doc("cash_drawer_movements/mv-1").set({
        id: "mv-1",
        datetime: now,
        type: "CASH_DROP",
        amount: 1000,
        note: "Safe drop",
        staffId: STAFF_EMAIL,
        staffName: "Cashier",
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
    await assertFails(
      staffDb.doc("cash_drawer_movements/mv-bad-type").set({
        id: "mv-bad-type",
        type: "UNKNOWN_TYPE",
        amount: 100,
      })
    );
    await assertFails(
      staffDb.doc("cash_drawer_movements/mv-neg").set({
        id: "mv-neg",
        type: "FLOAT_IN",
        amount: -50,
      })
    );
    await assertFails(anonDb.collection("cash_drawer_movements").get());
    await assertFails(custDb.doc("cash_drawer_movements/mv-1").get());

    // 3. reward_coupons
    await assertSucceeds(
      staffDb.doc("reward_coupons/cpn-1").set({
        id: "cpn-1",
        code: "FEST50",
        titleEn: "Festival Flat 50",
        titleBn: "উৎসব ৫০ টাকা ছাড়",
        discountType: "FLAT",
        discountValue: 50,
        minBillAmount: 300,
        maxDiscountAmount: 50,
        maxTotalUses: 100,
        usedCount: 1,
        expiryTimestamp: 0,
        isActive: true,
        createdAt: now,
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
    await assertFails(
      staffDb.doc("reward_coupons/cpn-bad").set({
        id: "cpn-bad",
        discountType: "BOGO",
        discountValue: 50,
      })
    );
    await assertFails(anonDb.doc("reward_coupons/cpn-1").get());
    await assertFails(custDb.collection("reward_coupons").get());

    // 4. loyalty_transactions
    await assertSucceeds(
      staffDb.doc("loyalty_transactions/ltx-1").set({
        id: "ltx-1",
        customerId: "cust-loyal-1",
        customerName: "Ramesh Pal",
        saleId: "sale-loyal-1",
        type: "EARN",
        pointsDelta: 4,
        rupeeValue: 4,
        datetime: now,
        note: "Earned on Bill #LOYAL1",
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
    await assertFails(
      staffDb.doc("loyalty_transactions/ltx-bad").set({
        id: "ltx-bad",
        type: "HACK",
        pointsDelta: 999,
      })
    );
    await assertFails(anonDb.collection("loyalty_transactions").get());
    await assertFails(custDb.doc("loyalty_transactions/ltx-1").get());

    // Incremental updatedAt queries succeed for owner/staff & fail for customers
    await assertSucceeds(ownerDb.collection("cash_register_closings").where("updatedAt", ">", 0).get());
    await assertSucceeds(staffDb.collection("cash_drawer_movements").where("updatedAt", ">", 0).get());
    await assertSucceeds(staffDb.collection("reward_coupons").where("updatedAt", ">", 0).get());
    await assertSucceeds(staffDb.collection("loyalty_transactions").where("updatedAt", ">", 0).get());
    await assertFails(custDb.collection("reward_coupons").where("updatedAt", ">", 0).get());
    await assertFails(custDb.collection("loyalty_transactions").where("updatedAt", ">", 0).get());
  });

  it("enforces strict RBAC and schema validation on private_ai_config/gemini (staff get only, Admin/Owner write & delete only, no public/list access)", async () => {
    const ADMIN_EMAIL = "store.admin@example.com";
    const DISABLED_ADMIN_EMAIL = "disabled.admin@example.com";

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await db.doc(`users/${ADMIN_EMAIL}`).set({
        email: ADMIN_EMAIL,
        role: "admin",
        active: true,
        disabled: false,
      });
      await db.doc(`users/${DISABLED_ADMIN_EMAIL}`).set({
        email: DISABLED_ADMIN_EMAIL,
        role: "admin",
        active: false,
        disabled: true,
      });
    });

    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const preStaffDb = ctxPreassignedStaff().firestore();
    const ownerDb = ctxOwner().firestore();
    const adminDb = testEnv.authenticatedContext("admin-uid", {
      email: ADMIN_EMAIL,
      email_verified: true,
      firebase: { sign_in_provider: "google.com" },
    }).firestore();
    const disabledAdminDb = testEnv.authenticatedContext("disabled-admin-uid", {
      email: DISABLED_ADMIN_EMAIL,
      email_verified: true,
      firebase: { sign_in_provider: "google.com" },
    }).firestore();
    const spoofedOwnerDb = testEnv.authenticatedContext("spoof-uid", {
      email: OWNER_EMAIL,
      email_verified: false,
      firebase: { sign_in_provider: "password" },
    }).firestore();

    const validTs = new Date(Date.now() - 1000);
    const futureTs = new Date(Date.now() + 60_000);

    // Owner can create private_ai_config/gemini with valid payload (both AIza and AQ formats)
    await assertSucceeds(
      ownerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AQ.Ab8RN6ExampleValidFreeKey1234567890ruKQ",
        updatedAt: validTs,
        updatedByEmail: OWNER_EMAIL,
        updatedByName: "Store Owner",
      })
    );

    // Active Admin can update private_ai_config/gemini
    await assertSucceeds(
      adminDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSyExampleRotatedKey1234567890ABCDEFGH",
        updatedAt: validTs,
        updatedByEmail: ADMIN_EMAIL,
        updatedByName: "Store Admin",
      })
    );

    // Owner, Admin, regular Staff, and Preassigned Staff can GET private_ai_config/gemini
    await assertSucceeds(ownerDb.doc("private_ai_config/gemini").get());
    await assertSucceeds(adminDb.doc("private_ai_config/gemini").get());
    await assertSucceeds(staffDb.doc("private_ai_config/gemini").get());
    await assertSucceeds(preStaffDb.doc("private_ai_config/gemini").get());

    // Collection LIST is denied for EVERYONE (even Owner and Admin)
    await assertFails(ownerDb.collection("private_ai_config").get());
    await assertFails(adminDb.collection("private_ai_config").get());
    await assertFails(staffDb.collection("private_ai_config").get());
    await assertFails(custDb.collection("private_ai_config").get());
    await assertFails(anonDb.collection("private_ai_config").get());

    // Unauthenticated, Customers, Disabled Admin, and Unverified Spoofed Owner CANNOT read or write
    await assertFails(anonDb.doc("private_ai_config/gemini").get());
    await assertFails(custDb.doc("private_ai_config/gemini").get());
    await assertFails(disabledAdminDb.doc("private_ai_config/gemini").get());
    await assertFails(spoofedOwnerDb.doc("private_ai_config/gemini").get());
    await assertFails(
      spoofedOwnerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSySpoofedAttempt1234567890",
        updatedAt: validTs,
        updatedByEmail: OWNER_EMAIL,
      })
    );
    await assertFails(
      disabledAdminDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSyDisabledAdmin1234567890",
        updatedAt: validTs,
        updatedByEmail: DISABLED_ADMIN_EMAIL,
      })
    );

    // Regular Staff and Preassigned Staff CANNOT create, update, or delete
    await assertFails(
      staffDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSyStaffOverride1234567890",
        updatedAt: validTs,
        updatedByEmail: STAFF_EMAIL,
      })
    );
    await assertFails(
      preStaffDb.doc("private_ai_config/gemini").update({
        geminiApiKey: "AIzaSyPreStaffOverride1234567890",
        updatedAt: validTs,
      })
    );
    await assertFails(staffDb.doc("private_ai_config/gemini").delete());
    await assertFails(custDb.doc("private_ai_config/gemini").delete());

    // Schema & security invariants: invalid docId, ghost field, oversized key, short key, future timestamp, spoofed updatedByEmail all fail
    await assertFails(
      ownerDb.doc("private_ai_config/other_doc").set({
        geminiApiKey: "AIzaSyValidKey1234567890",
        updatedAt: validTs,
      })
    );
    await assertFails(
      ownerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSyValidKey1234567890",
        updatedAt: validTs,
        ghostField: true,
      })
    );
    await assertFails(
      ownerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "short",
        updatedAt: validTs,
      })
    );
    await assertFails(
      ownerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "A".repeat(257),
        updatedAt: validTs,
      })
    );
    await assertFails(
      ownerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSyValidKey1234567890",
        updatedAt: futureTs,
      })
    );
    await assertFails(
      ownerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSyValidKey1234567890",
        updatedAt: validTs,
        updatedByEmail: ADMIN_EMAIL,
      })
    );

    // Admin and Owner CAN delete private_ai_config/gemini to clear key across all devices
    await assertSucceeds(adminDb.doc("private_ai_config/gemini").delete());
    await assertSucceeds(
      ownerDb.doc("private_ai_config/gemini").set({
        geminiApiKey: "AIzaSyRestoredByOwner1234567890",
        updatedAt: validTs,
        updatedByEmail: OWNER_EMAIL,
        updatedByName: "Owner",
      })
    );
    await assertSucceeds(ownerDb.doc("private_ai_config/gemini").delete());
  });

  it("enforces staff-only access and strict schema validation on voice_aliases/{aliasId}", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const preStaffDb = ctxPreassignedStaff().firestore();
    const ownerDb = ctxOwner().firestore();

    const validTs = new Date(Date.now() - 1000);
    const futureTs = new Date(Date.now() + 60_000);

    const validAlias = {
      phraseNormalized: "deshi alu",
      displayPhrase: "Deshi Alu",
      productId: "prod-1",
      productName: "Potato",
      useCount: 1,
      updatedAt: validTs,
    };

    // Staff and Owner can create, update, get, list, and delete valid aliases
    await assertSucceeds(staffDb.doc("voice_aliases/deshi_alu").set(validAlias));
    await assertSucceeds(staffDb.doc("voice_aliases/deshi_alu").get());
    await assertSucceeds(staffDb.collection("voice_aliases").get());
    await assertSucceeds(preStaffDb.collection("voice_aliases").get());
    await assertSucceeds(
      ownerDb.doc("voice_aliases/deshi_alu").set({
        ...validAlias,
        useCount: 4,
        updatedAt: validTs,
      })
    );

    // Unauthenticated users and customers CANNOT get, list, create, update, or delete voice_aliases
    await assertFails(anonDb.doc("voice_aliases/deshi_alu").get());
    await assertFails(anonDb.collection("voice_aliases").get());
    await assertFails(anonDb.doc("voice_aliases/anon_alias").set(validAlias));
    await assertFails(custDb.doc("voice_aliases/deshi_alu").get());
    await assertFails(custDb.collection("voice_aliases").get());
    await assertFails(custDb.doc("voice_aliases/cust_alias").set(validAlias));
    await assertFails(custDb.doc("voice_aliases/deshi_alu").delete());

    // Schema & ID invariants: bad ID, ghost field, short phrase, oversized phrase, invalid useCount, future timestamp all fail
    await assertFails(
      staffDb.doc("voice_aliases/bad.alias!id").set(validAlias)
    );
    await assertFails(
      staffDb.doc("voice_aliases/ghost_alias").set({
        ...validAlias,
        extraField: "not-allowed",
      })
    );
    await assertFails(
      staffDb.doc("voice_aliases/short_alias").set({
        ...validAlias,
        phraseNormalized: "a",
      })
    );
    await assertFails(
      staffDb.doc("voice_aliases/long_alias").set({
        ...validAlias,
        displayPhrase: "x".repeat(81),
      })
    );
    await assertFails(
      staffDb.doc("voice_aliases/bad_count").set({
        ...validAlias,
        useCount: 0,
      })
    );
    await assertFails(
      staffDb.doc("voice_aliases/future_ts").set({
        ...validAlias,
        updatedAt: futureTs,
      })
    );

    // Authorized staff can delete learned aliases
    await assertSucceeds(staffDb.doc("voice_aliases/deshi_alu").delete());
  });

  it("enforces staff-only access and strict schema on cash_ledger, cash_balances/main, and all Galla movement types", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const custDb = ctxCustomer("custA", "a@example.com").firestore();
    const staffDb = ctxStaff().firestore();
    const ownerDb = ctxOwner().firestore();
    const now = Date.now();

    // All new Galla movement types (including BANK_WITHDRAWAL, CASH_ADDED, BANK_DEPOSIT, UDHAR_GIVEN) succeed for staff
    await assertSucceeds(
      staffDb.doc("cash_drawer_movements/mv-bank-wd").set({
        id: "mv-bank-wd",
        datetime: now,
        type: "BANK_WITHDRAWAL",
        amount: 2000,
        pocket: "BANK",
        targetPocket: "DRAWER",
        shiftId: "shift_1",
        sourceRef: "mv-bank-wd",
        note: "ATM withdrawal to drawer",
        staffId: STAFF_EMAIL,
        staffName: "Cashier",
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
    await assertSucceeds(
      staffDb.doc("cash_drawer_movements/mv-cash-added").set({
        id: "mv-cash-added",
        datetime: now,
        type: "CASH_ADDED",
        amount: 500,
        pocket: "RESERVE",
        targetPocket: "RESERVE",
        shiftId: "shift_1",
        updatedAt: now,
      })
    );
    await assertFails(
      staffDb.doc("cash_drawer_movements/mv-bad-pocket").set({
        id: "mv-bad-pocket",
        type: "CASH_ADDED",
        pocket: "OWNER",
        amount: 500,
      })
    );

    // Valid cash_ledger entries across DRAWER, RESERVE, BANK succeed for staff
    const validLedger = {
      id: "cl-drawer-1",
      pocket: "DRAWER",
      direction: "IN",
      amount: 3174,
      type: "SALE_CASH",
      note: "Day sales",
      shiftId: "shift_close_prev",
      createdAt: now,
      createdByName: "Cashier",
      sourceRef: "sale-1",
      updatedAt: now,
      isDeleted: false,
      deletedAt: 0,
    };
    await assertSucceeds(staffDb.doc("cash_ledger/cl-drawer-1").set(validLedger));
    await assertSucceeds(
      staffDb.doc("cash_ledger/cl-reserve-1").set({
        ...validLedger,
        id: "cl-reserve-1",
        pocket: "RESERVE",
        direction: "OUT",
        amount: 3036,
        type: "SUPPLIER_PAYMENT",
      })
    );
    await assertSucceeds(
      staffDb.doc("cash_ledger/cl-bank-1").set({
        ...validLedger,
        id: "cl-bank-1",
        pocket: "BANK",
        direction: "IN",
        amount: 1200,
        type: "SALE_UPI",
      })
    );

    // Shift-scoped query and pocket list succeed for staff
    await assertSucceeds(
      staffDb.collection("cash_ledger").where("shiftId", "==", "shift_close_prev").get()
    );
    await assertSucceeds(
      staffDb.collection("cash_ledger").where("pocket", "==", "RESERVE").get()
    );

    // Invalid pocket (e.g. OWNER), invalid direction, negative amount, ghost field, mismatched id fail
    await assertFails(
      staffDb.doc("cash_ledger/cl-owner-invalid").set({
        ...validLedger,
        id: "cl-owner-invalid",
        pocket: "OWNER",
      })
    );
    await assertFails(
      staffDb.doc("cash_ledger/cl-bad-dir").set({
        ...validLedger,
        id: "cl-bad-dir",
        direction: "TRANSFER",
      })
    );
    await assertFails(
      staffDb.doc("cash_ledger/cl-neg-amt").set({
        ...validLedger,
        id: "cl-neg-amt",
        amount: -10,
      })
    );
    await assertFails(
      staffDb.doc("cash_ledger/cl-ghost").set({
        ...validLedger,
        id: "cl-ghost",
        pendingBalanceDelta: 500,
      })
    );
    await assertFails(
      staffDb.doc("cash_ledger/cl-mismatch").set({
        ...validLedger,
        id: "other-id",
      })
    );

    // cash_balances/main: staff can read/set/merge; non-'main' docId rejected
    await assertSucceeds(
      staffDb.doc("cash_balances/main").set(
        {
          id: "main",
          reserveBalance: 5000,
          bankBalance: 12000,
          reserveOpeningSet: true,
          bankOpeningSet: true,
          updatedAt: now,
          updatedByName: "Cashier",
        },
        { merge: true }
      )
    );
    await assertSucceeds(staffDb.doc("cash_balances/main").get());
    await assertFails(
      staffDb.doc("cash_balances/other").set({
        id: "other",
        reserveBalance: 5000,
        bankBalance: 0,
      })
    );
    await assertFails(
      staffDb.doc("cash_balances/main").set({
        id: "main",
        reserveBalance: "5000",
      })
    );
    await assertFails(
      staffDb.doc("cash_balances/main").set(
        {
          id: "main",
          ghostField: 1,
        },
        { merge: true }
      )
    );

    // Anon and customers CANNOT read or write cash_ledger or cash_balances
    await assertFails(anonDb.doc("cash_ledger/cl-drawer-1").get());
    await assertFails(anonDb.collection("cash_ledger").get());
    await assertFails(anonDb.doc("cash_balances/main").get());
    await assertFails(custDb.doc("cash_ledger/cl-drawer-1").get());
    await assertFails(custDb.collection("cash_ledger").where("shiftId", "==", "shift_close_prev").get());
    await assertFails(custDb.doc("cash_balances/main").get());
    await assertFails(
      custDb.doc("cash_balances/main").set({ id: "main", reserveBalance: 99999 }, { merge: true })
    );
    await assertFails(staffDb.doc("cash_balances/main").delete());
    await assertSucceeds(ownerDb.doc("cash_balances/main").delete());
  });

  it("allows staff to write CREDIT_GIVEN cash_drawer_movements with valid schema", async () => {
    const staffDb = ctxStaff().firestore();
    const now = Date.now();
    await assertSucceeds(
      staffDb.doc("cash_drawer_movements/cred-1").set({
        id: "cred-1",
        datetime: now,
        type: "CREDIT_GIVEN",
        amount: 450,
        note: "Groceries on credit",
        customerId: "cust-1",
        customerName: "Ramesh",
        linkedLedgerId: "cred-1",
        pocket: "DRAWER",
        targetPocket: "",
        shiftId: "shift-1",
        sourceRef: "cred-1",
        isDeleted: false,
        deletedAt: 0,
        updatedAt: now,
      })
    );
  });
});




