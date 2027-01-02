import test from "node:test";
import assert from "node:assert/strict";
import {
  buildProductWhatsAppText,
  buildSafeUpiUrl,
  buildShopCartWhatsAppText,
  buildSingleBillWhatsAppText,
  buildStandaloneKhataWhatsAppText,
  buildWhatsAppShareUrl,
  computeDueReminderInfo,
  computeKhataHealthMetrics,
  computeKhataMonthlySummary,
  extractAvailableMonths,
  filterStandaloneKhataEntries,
  getCategoryIcon,
  getInstantSearchSuggestions,
  isShareLinkRevokedOrExpired,
  matchesProductSearch,
  normalizePublicLedgerDocs,
  reconcileLocalClaims,
  validateUpiVpa
} from "./web-helpers.js";
import {
  CATALOG_CACHE_TTL_MS,
  loadCatalogCacheAsync,
  saveCatalogCacheAsync
} from "../shop/catalog-cache.js";

test("Banglish and Bengali grocery alias search matches localized products", () => {
  const potato = { nameEn: "Fresh Potato", nameBn: "আলু", category: "Vegetables" };
  const sugar = { nameEn: "Refined Sugar 1kg", nameBn: "চিনি", category: "Staples" };
  const oil = { nameEn: "Mustard Oil 1L", nameBn: "সরিষার তেল", category: "Oil" };

  assert.equal(matchesProductSearch(potato, "alu"), true);
  assert.equal(matchesProductSearch(potato, "aloo"), true);
  assert.equal(matchesProductSearch(potato, "আলু"), true);
  assert.equal(matchesProductSearch(sugar, "chini"), true);
  assert.equal(matchesProductSearch(oil, "tel"), true);
  assert.equal(matchesProductSearch(oil, "sorshe"), true);
  assert.equal(matchesProductSearch(sugar, "alu"), false);
});

test("WhatsApp cart, product, bill, and Khata summary builders produce valid share URLs", () => {
  const cartText = buildShopCartWhatsAppText({
    storeName: "Kali Mata Store",
    items: [{ name: "Potato", qtyLabel: "2 kg", lineTotal: 60 }],
    subtotal: 60,
    deliveryFee: 20,
    total: 80,
    savings: 10,
    lang: "en",
    shopUrl: "https://kmvs-49221.web.app/shop/"
  });
  assert.match(cartText, /Kali Mata Store/);
  assert.match(cartText, /Potato \(2 kg\)/);
  assert.match(cartText, /₹80\.00/);

  const waUrl = buildWhatsAppShareUrl("9876543210", cartText);
  assert.ok(waUrl.startsWith("https://wa.me/919876543210?text="));

  const prodText = buildProductWhatsAppText({
    storeName: "Kali Mata Store",
    productName: "চিনি",
    price: 48,
    mrp: 55,
    unitLabel: "kg",
    lang: "bn"
  });
  assert.match(prodText, /চিনি/);
  assert.match(prodText, /₹৪৮\.০০/);

  const billText = buildSingleBillWhatsAppText({
    storeName: "Kali Mata Store",
    customerName: "Raju",
    entry: {
      type: "DEBIT",
      billNo: "102",
      dateText: "15 Dec 2026",
      amount: 250,
      balanceAfter: 450,
      items: [{ name: "Rice", qty: "5 kg", lineTotal: 250 }]
    },
    lang: "en"
  });
  assert.match(billText, /#102/);
  assert.match(billText, /Rice/);

  const khataText = buildStandaloneKhataWhatsAppText({
    storeName: "Kali Mata Store",
    customerName: "Raju",
    currentDue: 450,
    totalCharged: 1200,
    totalPaid: 750,
    entries: [{ type: "DEBIT", amount: 250, description: "Bill 102" }],
    lang: "en"
  });
  assert.match(khataText, /Total Due: ₹450\.00/);
});

test("UPI validation blocks placeholders/malformed VPAs and builds safe UPI deep links", () => {
  assert.equal(validateUpiVpa("store@upi"), "");
  assert.equal(validateUpiVpa("not-a-vpa"), "");
  assert.equal(validateUpiVpa("kalimata.shop@okaxis"), "kalimata.shop@okaxis");

  const upiUrl = buildSafeUpiUrl({
    vpa: "kalimata.shop@okaxis",
    payeeName: "Kali Mata Store",
    amount: 350.5,
    note: "Khata Payment"
  });
  assert.ok(upiUrl.startsWith("upi://pay?"));
  assert.match(upiUrl, /pa=kalimata\.shop%40okaxis/);
  assert.match(upiUrl, /am=350\.50/);
  assert.equal(buildSafeUpiUrl({ vpa: "store@upi", amount: 100 }), "");
  assert.equal(buildSafeUpiUrl({ vpa: "kalimata.shop@okaxis", amount: -10 }), "");
});

test("Khata monthly filters, health meter, and local claim reconciliation work accurately", () => {
  const dec10 = new Date(2026, 11, 10, 12, 0).getTime();
  const nov15 = new Date(2026, 10, 15, 12, 0).getTime();
  const nowMs = new Date(2026, 11, 15, 12, 0).getTime();

  const entries = [
    { id: "1", type: "DEBIT", amount: 500, timestampMs: dec10, description: "Bill #55", items: [{ name: "Atta", unit: "5kg" }] },
    { id: "2", type: "CREDIT", amount: 300, timestampMs: dec10 + 3600000, description: "UPI Paid" },
    { id: "3", type: "DEBIT", amount: 200, timestampMs: nov15, description: "Bill #40", items: [{ name: "Tea", unit: "250g" }] }
  ];

  const months = extractAvailableMonths(entries, "en");
  assert.deepEqual(months.map((m) => m.key), ["2026-12", "2026-11"]);

  const thisMonth = filterStandaloneKhataEntries(entries, { monthFilter: "THIS_MONTH", nowMs });
  assert.equal(thisMonth.length, 2);

  const lastMonth = filterStandaloneKhataEntries(entries, { monthFilter: "LAST_MONTH", nowMs });
  assert.equal(lastMonth.length, 1);
  assert.equal(lastMonth[0].id, "3");

  const byItem = filterStandaloneKhataEntries(entries, { searchQuery: "atta", nowMs });
  assert.equal(byItem.length, 1);
  assert.equal(byItem[0].id, "1");

  const health = computeKhataHealthMetrics({ currentDue: 400, totalCharged: 1000, totalPaid: 600 });
  assert.equal(health.status, "due");
  assert.equal(health.paidPercent, 60);

  const claims = [
    { claimId: "c1", amount: 300, reportedAt: dec10 + 3550000 },
    { claimId: "c2", amount: 150, reportedAt: nowMs }
  ];
  const reconciled = reconcileLocalClaims(claims, entries);
  assert.equal(reconciled[0].status, "confirmed");
  assert.equal(reconciled[1].status, "pending");
});

test("Category icon mapping and instant search suggestions rank localized matches accurately", () => {
  assert.equal(getCategoryIcon("all"), "🛒");
  assert.equal(getCategoryIcon("Agarbatti"), "🪔");
  assert.equal(getCategoryIcon("Back And Polythene"), "🛍️");
  assert.equal(getCategoryIcon("Mustard Oil"), "🫗");
  assert.equal(getCategoryIcon("Biscuits & Snacks"), "🍪");
  assert.equal(getCategoryIcon("Misc Unknown"), "🧺");

  const catalog = [
    { id: "p1", nameEn: "Refined Sugar 1kg", nameBn: "চিনি ১ কেজি", category: "Staples", price: 48, unit: "kg", inStock: true },
    { id: "p2", nameEn: "Sugar Free Gold", nameBn: "সুগার ফ্রি", category: "Health", price: 150, unit: "pack", inStock: true },
    { id: "p3", nameEn: "Fresh Potato", nameBn: "আলু", category: "Vegetables", price: 30, unit: "kg", inStock: true }
  ];

  const sugs = getInstantSearchSuggestions(catalog, "sugar", "en", 5);
  assert.equal(sugs.length, 2);
  assert.equal(sugs[0].id, "p2"); // prefix match ranks first

  const banglishSugs = getInstantSearchSuggestions(catalog, "chini", "bn", 5);
  assert.equal(banglishSugs.length, 2);
  assert.ok(banglishSugs.some((s) => s.id === "p1" && s.name === "চিনি ১ কেজি"));

  const aluSugs = getInstantSearchSuggestions(catalog, "alu", "bn", 5);
  assert.equal(aluSugs.length, 1);
  assert.equal(aluSugs[0].id, "p3");
  assert.equal(aluSugs[0].name, "আলু");
});

test("Khata monthly spending summary and smart due reminder badge calculate accurately", () => {
  const dayMs = 24 * 60 * 60 * 1000;
  const nowMs = new Date(2026, 11, 20, 12, 0).getTime();
  const dec5 = new Date(2026, 11, 5, 12, 0).getTime();
  const dec18 = new Date(2026, 11, 18, 12, 0).getTime();
  const nov10 = new Date(2026, 10, 10, 12, 0).getTime();

  const entries = [
    { type: "DEBIT", amount: 600, timestampMs: nov10, balanceAfter: 600 },
    { type: "DEBIT", amount: 450, timestampMs: dec5, balanceAfter: 1050 },
    { type: "CREDIT", amount: 250, timestampMs: dec18, balanceAfter: 800 }
  ];

  const monthly = computeKhataMonthlySummary(entries, nowMs);
  assert.equal(monthly.thisMonthAdded, 450);
  assert.equal(monthly.thisMonthPaid, 250);
  assert.equal(monthly.netChange, 200);
  assert.equal(monthly.entryCount, 2);

  // Recent payment 2 days ago -> no nag reminder
  const recentPayReminder = computeDueReminderInfo({ currentDue: 800, entries, nowMs, minDays: 7 });
  assert.equal(recentPayReminder.shouldRemind, false);
  assert.equal(recentPayReminder.daysPending, 2);

  // Unpaid debit 15 days ago with no payment -> triggers reminder
  const oldEntries = [{ type: "DEBIT", amount: 450, timestampMs: nowMs - 15 * dayMs, balanceAfter: 450 }];
  const oldReminder = computeDueReminderInfo({ currentDue: 450, entries: oldEntries, nowMs, minDays: 7 });
  assert.equal(oldReminder.shouldRemind, true);
  assert.equal(oldReminder.daysPending, 15);

  // Zero due -> never reminds
  const settledReminder = computeDueReminderInfo({ currentDue: 0, entries: oldEntries, nowMs, minDays: 7 });
  assert.equal(settledReminder.shouldRemind, false);
});

test("Catalog SWR cache returns stale products immediately with isFresh flag for background refresh", async () => {
  const mem = new Map();
  const fakeStorage = {
    getItem: (k) => (mem.has(k) ? mem.get(k) : null),
    setItem: (k, v) => mem.set(k, String(v)),
    removeItem: (k) => mem.delete(k)
  };
  const t0 = 1700000000000;
  const products = [{ id: "a1", nameEn: "Rice", visible: true }];
  const saved = await saveCatalogCacheAsync("ns_test", products, t0, fakeStorage);
  assert.equal(saved, true);

  const freshHit = await loadCatalogCacheAsync("ns_test", t0 + 60_000, fakeStorage);
  assert.ok(freshHit);
  assert.equal(freshHit.isFresh, true);
  assert.equal(freshHit.products.length, 1);

  // After TTL expires, SWR still returns cached products immediately with isFresh: false
  const staleHit = await loadCatalogCacheAsync("ns_test", t0 + CATALOG_CACHE_TTL_MS + 60_000, fakeStorage);
  assert.ok(staleHit);
  assert.equal(staleHit.isFresh, false);
  assert.equal(staleHit.products[0].id, "a1");
});

test("Public ledger normalizer skips soft-deleted entries and share link validator catches revoked/expired links", () => {
  const docs = [
    {
      id: "e1",
      data: () => ({
        id: "e1",
        type: "SALE_CREDIT",
        amount: 389,
        datetime: 1700000001000,
        note: "Older bill",
        isDeleted: false
      })
    },
    {
      id: "e_deleted",
      data: () => ({
        id: "e_deleted",
        type: "SALE_CREDIT",
        amount: 99,
        datetime: 1700000002000,
        isDeleted: true
      })
    },
    {
      id: "e2",
      data: () => ({
        id: "e2",
        type: "SALE_CREDIT",
        amount: 45,
        datetime: { seconds: 1700000003 },
        billNo: "#4E7E5C",
        items: [{ n: "Rice", q: "1 kg", r: 45, a: 45 }]
      })
    }
  ];

  const normalized = normalizePublicLedgerDocs(docs, "cust_nil");
  assert.equal(normalized.length, 2);
  assert.deepEqual(normalized.map((e) => e.id), ["e1", "e2"]);
  assert.equal(normalized[1].datetime, 1700000003000);
  assert.equal(normalized[1].billNo, "#4E7E5C");

  const now = 1700000010000;
  assert.equal(isShareLinkRevokedOrExpired({ customerId: "cust_nil", active: true, revoked: false }, now), false);
  assert.equal(isShareLinkRevokedOrExpired({ customerId: "cust_nil", revoked: true }, now), true);
  assert.equal(isShareLinkRevokedOrExpired({ customerId: "cust_nil", active: false }, now), true);
  assert.equal(isShareLinkRevokedOrExpired({ customerId: "cust_nil", status: "revoked" }, now), true);
  assert.equal(isShareLinkRevokedOrExpired({ customerId: "cust_nil", expiresAt: now - 1000 }, now), true);
  assert.equal(isShareLinkRevokedOrExpired({ customerId: "" }, now), true);
});


