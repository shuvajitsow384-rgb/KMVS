import test from "node:test";
import assert from "node:assert/strict";
import {
  buildKhataWhatsAppSummary,
  countOrdersForTab,
  deleteSavedAddress,
  filterKhataLedgerEntries,
  filterOrdersForTab,
  getDefaultAddressText,
  getOrderStepProgress,
  loadFavorites,
  loadSavedAddresses,
  mergeGuestFavoritesIntoUser,
  normalizeCustomerOrderDoc,
  pickPrimaryActiveOrder,
  reconcileReorderIntoCart,
  recordRecentSearch,
  removeRecentSearch,
  saveFavorites,
  saveSavedAddresses,
  setDefaultSavedAddress,
  toggleFavoriteId,
  upsertSavedAddress
} from "./shop-features.js";
import { findMatchingPurchaseOption, setCartLineQuantity } from "./cart.js";

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => { map.set(k, String(v)); },
    removeItem: (k) => { map.delete(k); }
  };
}

test("favorites toggle, save, and guest-to-user merge", () => {
  const storage = createMemoryStorage();
  let favs = loadFavorites("", storage);
  assert.equal(favs.size, 0);

  ({ favorites: favs } = toggleFavoriteId(favs, "prod_1"));
  ({ favorites: favs } = toggleFavoriteId(favs, "prod_2"));
  saveFavorites("", favs, storage);

  const userInitial = new Set(["prod_3"]);
  saveFavorites("uid_abc", userInitial, storage);

  const merged = mergeGuestFavoritesIntoUser("uid_abc", storage);
  assert.deepEqual([...merged].sort(), ["prod_1", "prod_2", "prod_3"]);

  const afterRemove = toggleFavoriteId(merged, "prod_2");
  assert.equal(afterRemove.isFavorite, false);
  assert.equal(afterRemove.favorites.has("prod_2"), false);
});

test("recent searches deduplicate case-insensitively and cap at 8", () => {
  let list = [];
  for (let i = 1; i <= 10; i += 1) {
    list = recordRecentSearch(list, `item ${i}`);
  }
  assert.equal(list.length, 8);
  assert.equal(list[0], "item 10");

  list = recordRecentSearch(list, "ITEM 5");
  assert.equal(list[0], "ITEM 5");
  assert.equal(list.length, 8);

  list = removeRecentSearch(list, "item 5");
  assert.equal(list.includes("ITEM 5"), false);
});

test("multiple saved addresses upsert, default sync, and deletion fallback", () => {
  const storage = createMemoryStorage();
  let list = loadSavedAddresses("u1", "Near Bus Stand, Kurmitha", storage);
  assert.equal(list.length, 1);
  assert.equal(list[0].label, "Home");
  assert.equal(getDefaultAddressText(list), "Near Bus Stand, Kurmitha");

  list = upsertSavedAddress(list, { label: "Work", text: "Station Road Market, Shop 4", isDefault: true });
  assert.equal(list.length, 2);
  assert.equal(getDefaultAddressText(list), "Station Road Market, Shop 4");
  assert.equal(list.filter((a) => a.isDefault).length, 1);

  saveSavedAddresses("u1", list, storage);
  const reloaded = loadSavedAddresses("u1", "", storage);
  assert.equal(reloaded.length, 2);

  const workId = reloaded.find((a) => a.label === "Work").id;
  const homeId = reloaded.find((a) => a.label === "Home").id;
  list = setDefaultSavedAddress(reloaded, homeId);
  assert.equal(getDefaultAddressText(list), "Near Bus Stand, Kurmitha");

  list = deleteSavedAddress(list, homeId);
  assert.equal(list.length, 1);
  assert.equal(list[0].id, workId);
  assert.equal(list[0].isDefault, true);
});

test("order normalization, active selection, step progress, and tab filtering", () => {
  const o1 = normalizeCustomerOrderDoc({
    orderNumber: "KM-261209-AAA11",
    status: "OUT_FOR_DELIVERY",
    orderType: "DELIVERY",
    items: [{ productId: "p1", nameEn: "Rice", quantity: 2, unitType: "kg", unitPrice: 60, subtotal: 120 }],
    itemsSubtotalPaise: 12000,
    deliveryChargePaise: 2000,
    roundOffPaise: 0,
    totalPaise: 14000,
    createdAt: 2000
  }, "doc1");

  const o2 = normalizeCustomerOrderDoc({
    orderNumber: "KM-261208-BBB22",
    status: "COMPLETED",
    orderType: "PICKUP",
    publicBillToken: "tok_48chars",
    totalAmount: 50,
    finalTotal: 50,
    createdAt: 1000
  }, "doc2");

  const o3 = normalizeCustomerOrderDoc({
    orderNumber: "KM-261207-CCC33",
    status: "CANCELLED",
    createdAt: 500
  }, "doc3");

  const { primary, activeCount } = pickPrimaryActiveOrder([o2, o1, o3]);
  assert.equal(activeCount, 1);
  assert.equal(primary.orderNumber, "KM-261209-AAA11");
  assert.equal(o2.publicBillToken, "tok_48chars");

  const prog = getOrderStepProgress(o1.status, o1.orderType);
  assert.equal(prog.stepIndex, 2);
  assert.equal(prog.isCancelled, false);

  const counts = countOrdersForTab([o1, o2, o3]);
  assert.deepEqual(counts, { ALL: 3, ACTIVE: 1, COMPLETED: 1, CANCELLED: 1 });
  assert.equal(filterOrdersForTab([o1, o2, o3], "ACTIVE").length, 1);
  assert.equal(filterOrdersForTab([o1, o2, o3], "COMPLETED").length, 1);
});

test("1-tap reorder reconciles live stock and skips unavailable items", () => {
  const catalog = new Map([
    ["p1", {
      id: "p1", nameEn: "Biscuit", nameBn: "বিস্কুট", unit: "packet", price: 10, mrp: 12,
      packs: [], imageUrl: "", inStock: true, availableQty: 2, minOrderQty: 1, maxOrderQty: 10, visible: true
    }],
    ["p2", {
      id: "p2", nameEn: "Milk", nameBn: "দুধ", unit: "litre", price: 60, mrp: 60,
      packs: [], imageUrl: "", inStock: false, availableQty: 0, minOrderQty: 1, maxOrderQty: 5, visible: true
    }]
  ]);

  const res = reconcileReorderIntoCart({
    orderItems: [
      { productId: "p1", nameEn: "Biscuit", quantity: 5, unitType: "packet" },
      { productId: "p2", nameEn: "Milk", quantity: 1, unitType: "litre" }
    ],
    currentCart: [],
    productsById: catalog,
    setCartLineQuantityFn: setCartLineQuantity,
    findMatchingPurchaseOptionFn: findMatchingPurchaseOption
  });

  assert.equal(res.addedCount, 1);
  assert.equal(res.adjustedCount, 1);
  assert.deepEqual(res.skippedItems, ["Milk"]);
  assert.equal(res.lines.length, 1);
  assert.equal(res.lines[0].qty, 2);
});

test("khata ledger filtering and WhatsApp summary formatting", () => {
  const now = new Date("2026-12-09T10:00:00Z").getTime();
  const entries = [
    { id: "e1", datetime: now - 2 * 86400000, note: "Sale #A1", _amt: 120, _isPay: false, _runningBal: 220, _items: [] },
    { id: "e2", datetime: now - 20 * 86400000, note: "Old Bill", _amt: 100, _isPay: false, _runningBal: 100, _items: [] }
  ];
  const last7d = filterKhataLedgerEntries(entries, "7D", "", now);
  assert.equal(last7d.length, 1);
  assert.equal(last7d[0].id, "e1");

  const summary = buildKhataWhatsAppSummary({
    storeName: "Kali Mata Variety Store",
    customerName: "Dilip",
    periodLabel: "Last 7 days",
    balance: 220,
    creditLimit: 5000,
    availableCredit: 4780,
    entries: last7d,
    lang: "en"
  });
  assert.match(summary, /Kali Mata Variety Store/);
  assert.match(summary, /Total Due: ₹220\.00/);
  assert.match(summary, /Sale #A1/);
});
