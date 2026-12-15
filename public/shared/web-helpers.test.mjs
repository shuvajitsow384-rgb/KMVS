import test from "node:test";
import assert from "node:assert/strict";
import {
  buildProductWhatsAppText,
  buildSafeUpiUrl,
  buildShopCartWhatsAppText,
  buildSingleBillWhatsAppText,
  buildStandaloneKhataWhatsAppText,
  buildWhatsAppShareUrl,
  computeKhataHealthMetrics,
  extractAvailableMonths,
  filterStandaloneKhataEntries,
  matchesProductSearch,
  reconcileLocalClaims,
  validateUpiVpa
} from "./web-helpers.js";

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
