import { classifyOrderStatusBucket, roundClean, roundMoney } from "./cart.js";

export const FAVORITES_KEY_PREFIX = "kmvs_shop_favs_v1_";
export const RECENT_SEARCHES_KEY = "kmvs_shop_recent_searches_v1";
export const SAVED_ADDRESSES_KEY_PREFIX = "kmvs_shop_addresses_v1_";
export const ADDRESS_LABELS = ["Home", "Work", "Other"];

function getStorage(customStorage) {
  if (customStorage) return customStorage;
  try {
    return typeof window !== "undefined" ? window.localStorage : null;
  } catch {
    return null;
  }
}

/* ===========================
 * 1. Saved Favorites / Wishlist
 * =========================== */

function favoritesKey(uid) {
  const cleanUid = String(uid || "").trim();
  return `${FAVORITES_KEY_PREFIX}${cleanUid || "guest"}`;
}

export function loadFavorites(uid = "", customStorage = null) {
  const storage = getStorage(customStorage);
  if (!storage) return new Set();
  try {
    const raw = storage.getItem(favoritesKey(uid));
    if (!raw) return new Set();
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return new Set();
    return new Set(parsed.map((id) => String(id || "").trim()).filter(Boolean));
  } catch {
    return new Set();
  }
}

export function saveFavorites(uid = "", favSet, customStorage = null) {
  const storage = getStorage(customStorage);
  if (!storage) return false;
  try {
    const list = [...(favSet instanceof Set ? favSet : new Set(favSet || []))]
      .map((id) => String(id || "").trim())
      .filter(Boolean)
      .slice(0, 500);
    storage.setItem(favoritesKey(uid), JSON.stringify(list));
    return true;
  } catch {
    return false;
  }
}

export function toggleFavoriteId(favSet, productId) {
  const id = String(productId || "").trim();
  const next = new Set(favSet instanceof Set ? favSet : []);
  if (!id) return { favorites: next, isFavorite: false };
  let isFavorite = false;
  if (next.has(id)) {
    next.delete(id);
    isFavorite = false;
  } else {
    next.add(id);
    isFavorite = true;
  }
  return { favorites: next, isFavorite };
}

export function mergeGuestFavoritesIntoUser(uid, customStorage = null) {
  const cleanUid = String(uid || "").trim();
  if (!cleanUid) return loadFavorites("", customStorage);
  const guestFavs = loadFavorites("", customStorage);
  const userFavs = loadFavorites(cleanUid, customStorage);
  if (guestFavs.size > 0) {
    for (const id of guestFavs) userFavs.add(id);
    saveFavorites(cleanUid, userFavs, customStorage);
  }
  return userFavs;
}

/* ===========================
 * 2. Recent Search History
 * =========================== */

export function loadRecentSearches(customStorage = null) {
  const storage = getStorage(customStorage);
  if (!storage) return [];
  try {
    const raw = storage.getItem(RECENT_SEARCHES_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.map((q) => String(q || "").trim()).filter((q) => q.length >= 2).slice(0, 8);
  } catch {
    return [];
  }
}

export function saveRecentSearches(list, customStorage = null) {
  const storage = getStorage(customStorage);
  if (!storage) return false;
  try {
    const clean = (Array.isArray(list) ? list : [])
      .map((q) => String(q || "").trim())
      .filter((q) => q.length >= 2)
      .slice(0, 8);
    storage.setItem(RECENT_SEARCHES_KEY, JSON.stringify(clean));
    return true;
  } catch {
    return false;
  }
}

export function recordRecentSearch(list, rawTerm, maxItems = 8) {
  const term = String(rawTerm || "").trim().replace(/\s+/g, " ");
  if (term.length < 2) return Array.isArray(list) ? list.slice(0, maxItems) : [];
  const lower = term.toLowerCase();
  const filtered = (Array.isArray(list) ? list : []).filter(
    (item) => String(item || "").trim().toLowerCase() !== lower
  );
  return [term.slice(0, 60), ...filtered].slice(0, maxItems);
}

export function removeRecentSearch(list, rawTerm) {
  const lower = String(rawTerm || "").trim().toLowerCase();
  return (Array.isArray(list) ? list : []).filter(
    (item) => String(item || "").trim().toLowerCase() !== lower
  );
}

/* ===========================
 * 3. Multiple Saved Addresses
 * =========================== */

function addressesKey(uid) {
  const cleanUid = String(uid || "").trim();
  return `${SAVED_ADDRESSES_KEY_PREFIX}${cleanUid || "guest"}`;
}

function normalizeAddressLabel(label) {
  const raw = String(label || "").trim().toLowerCase();
  if (raw === "work" || raw === "office") return "Work";
  if (raw === "other") return "Other";
  return "Home";
}

function normalizeAddressList(rawList) {
  const list = (Array.isArray(rawList) ? rawList : [])
    .map((entry, idx) => {
      if (!entry || typeof entry !== "object") return null;
      const text = String(entry.text || "").trim().slice(0, 300);
      if (!text) return null;
      return {
        id: String(entry.id || `addr_${idx + 1}`).trim(),
        label: normalizeAddressLabel(entry.label),
        text,
        isDefault: Boolean(entry.isDefault)
      };
    })
    .filter(Boolean)
    .slice(0, 10);

  if (list.length > 0 && !list.some((a) => a.isDefault)) {
    list[0].isDefault = true;
  }
  let seenDefault = false;
  for (const item of list) {
    if (item.isDefault) {
      if (seenDefault) item.isDefault = false;
      else seenDefault = true;
    }
  }
  return list;
}

export function loadSavedAddresses(uid = "", fallbackFirestoreAddress = "", customStorage = null) {
  const storage = getStorage(customStorage);
  let parsedList = [];
  if (storage) {
    try {
      const raw = storage.getItem(addressesKey(uid));
      if (raw) parsedList = normalizeAddressList(JSON.parse(raw));
    } catch {
      parsedList = [];
    }
  }
  const fallback = String(fallbackFirestoreAddress || "").trim().slice(0, 300);
  if (parsedList.length === 0 && fallback) {
    parsedList = [{ id: "addr_default", label: "Home", text: fallback, isDefault: true }];
  } else if (fallback && !parsedList.some((a) => a.text.toLowerCase() === fallback.toLowerCase())) {
    // Keep any newly synced address from another device visible without wiping local entries
    parsedList = normalizeAddressList([
      ...parsedList,
      { id: `addr_sync_${Date.now()}`, label: "Other", text: fallback, isDefault: false }
    ]);
  }
  return parsedList;
}

export function saveSavedAddresses(uid = "", addresses = [], customStorage = null) {
  const storage = getStorage(customStorage);
  const clean = normalizeAddressList(addresses);
  if (!storage) return clean;
  try {
    storage.setItem(addressesKey(uid), JSON.stringify(clean));
  } catch { /* ignore quota */ }
  return clean;
}

export function upsertSavedAddress(addresses, draft) {
  const text = String(draft?.text || "").trim().slice(0, 300);
  if (!text) return normalizeAddressList(addresses);
  const label = normalizeAddressLabel(draft?.label);
  const wantDefault = Boolean(draft?.isDefault);
  const existing = normalizeAddressList(addresses).map((a) => ({ ...a }));
  const targetId = String(draft?.id || "").trim();
  const idx = targetId ? existing.findIndex((a) => a.id === targetId) : -1;

  if (wantDefault || existing.length === 0) {
    for (const a of existing) a.isDefault = false;
  }

  if (idx >= 0) {
    existing[idx] = {
      ...existing[idx],
      label,
      text,
      isDefault: wantDefault || existing[idx].isDefault
    };
  } else {
    existing.push({
      id: targetId || `addr_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
      label,
      text,
      isDefault: wantDefault || existing.length === 0
    });
  }
  return normalizeAddressList(existing);
}

export function deleteSavedAddress(addresses, id) {
  const targetId = String(id || "").trim();
  const next = normalizeAddressList(addresses).filter((a) => a.id !== targetId);
  return normalizeAddressList(next);
}

export function setDefaultSavedAddress(addresses, id) {
  const targetId = String(id || "").trim();
  const next = normalizeAddressList(addresses).map((a) => ({
    ...a,
    isDefault: a.id === targetId
  }));
  return normalizeAddressList(next);
}

export function getDefaultAddressText(addresses) {
  const clean = normalizeAddressList(addresses);
  if (clean.length === 0) return "";
  const def = clean.find((a) => a.isDefault) || clean[0];
  return def.text;
}

/* ===========================
 * 4. Order Normalization & Status
 * =========================== */

function toSafePaise(paiseVal, rupeesFallback = 0) {
  if (paiseVal !== null && paiseVal !== undefined && paiseVal !== "" && Number.isFinite(Number(paiseVal))) {
    return Math.round(Number(paiseVal));
  }
  const r = Number(rupeesFallback);
  return Number.isFinite(r) ? Math.round(r * 100) : 0;
}

function toSafeMillis(raw) {
  if (typeof raw === "number" && Number.isFinite(raw)) return raw > 1e12 ? raw : Math.round(raw * 1000);
  if (raw && typeof raw.toMillis === "function") {
    const ms = raw.toMillis();
    return Number.isFinite(ms) ? ms : 0;
  }
  if (raw && typeof raw.seconds === "number") return Math.round(raw.seconds * 1000);
  return 0;
}

export function normalizeCustomerOrderDoc(docSnapOrData, fallbackId = "") {
  const d = typeof docSnapOrData?.data === "function" ? (docSnapOrData.data() || {}) : (docSnapOrData || {});
  const id = String(docSnapOrData?.id || d.id || fallbackId || "").trim();
  const orderNumber = String(d.orderNumber || id).trim();
  const status = String(d.status || "PENDING").trim().toUpperCase();
  const bucket = classifyOrderStatusBucket(status);
  const rawType = String(d.orderType || "PICKUP").trim().toUpperCase();
  const orderType = rawType.includes("DELIV") ? "DELIVERY" : "PICKUP";

  const items = Array.isArray(d.items)
    ? d.items
        .filter((it) => it && typeof it === "object")
        .map((it) => {
          const qty = roundClean(Number(it.quantity ?? it.qty ?? 0) || 0);
          const unitPrice = roundMoney(Number(it.unitPrice ?? it.price ?? 0) || 0);
          const subtotal = roundMoney(
            Number.isFinite(Number(it.subtotal)) ? Number(it.subtotal) : qty * unitPrice
          );
          return {
            productId: String(it.productId || "").trim(),
            nameEn: String(it.nameEn || it.name || "").trim(),
            nameBn: String(it.nameBn || "").trim(),
            quantity: qty,
            unitType: String(it.unitType || it.unit || "piece").trim() || "piece",
            unitPrice,
            subtotal
          };
        })
    : [];

  const computedItemsPaise = items.reduce((sum, it) => sum + Math.round(it.subtotal * 100), 0);
  const itemsSubtotalPaise = toSafePaise(d.itemsSubtotalPaise, d.totalAmount ?? computedItemsPaise / 100);
  const discountPaise = Math.max(0, toSafePaise(d.discountPaise, d.discountAmount ?? 0));
  const deliveryChargePaise = Math.max(0, toSafePaise(d.deliveryChargePaise, 0));
  const freeDeliveryApplied = Boolean(d.freeDeliveryApplied);
  const roundOffPaise = toSafePaise(d.roundOffPaise, 0);
  const fallbackTotalRupees = Number.isFinite(Number(d.finalTotal)) && Number(d.finalTotal) > 0
    ? Number(d.finalTotal)
    : Math.max(0, (itemsSubtotalPaise - discountPaise + deliveryChargePaise + roundOffPaise) / 100);
  const totalPaise = Math.max(0, toSafePaise(d.totalPaise, fallbackTotalRupees));

  return {
    id,
    orderNumber,
    status,
    bucket,
    orderType,
    customerName: String(d.customerName || "").trim(),
    customerPhone: String(d.customerPhone || "").trim(),
    deliveryAddress: String(d.deliveryAddress || "").trim(),
    deliveryTimeSlot: String(d.deliveryTimeSlot || "").trim(),
    note: String(d.note || "").trim(),
    paymentMode: String(d.paymentMode || "COD").trim().toUpperCase(),
    paymentStatus: String(d.paymentStatus || "PENDING").trim().toUpperCase(),
    paymentPreference: String(d.paymentPreference || "").trim().toUpperCase(),
    publicBillToken: String(d.publicBillToken || "").trim(),
    items,
    itemsSubtotalPaise,
    discountPaise,
    deliveryChargePaise,
    freeDeliveryApplied,
    roundOffPaise,
    totalPaise,
    createdMs: toSafeMillis(d.createdAt),
    updatedMs: toSafeMillis(d.updatedAt || d.createdAt)
  };
}

export function isOrderActive(order) {
  const bucket = order?.bucket || classifyOrderStatusBucket(order?.status);
  return bucket === "PENDING" || bucket === "IN_PROGRESS";
}

export function pickPrimaryActiveOrder(orders) {
  const active = (Array.isArray(orders) ? orders : [])
    .filter(isOrderActive)
    .sort((a, b) => (b.createdMs || 0) - (a.createdMs || 0));
  return {
    primary: active[0] || null,
    activeCount: active.length
  };
}

export function getOrderStepProgress(rawStatus, orderType = "PICKUP") {
  const s = String(rawStatus || "").trim().toUpperCase();
  const bucket = classifyOrderStatusBucket(s);
  const isDelivery = String(orderType || "").toUpperCase().includes("DELIV");
  const steps = isDelivery
    ? [
        { key: "placed", en: "Placed", bn: "অর্ডার হয়েছে" },
        { key: "confirmed", en: "Packing", bn: "প্যাকিং হচ্ছে" },
        { key: "out", en: "On the way", bn: "ডেলিভারির পথে" },
        { key: "done", en: "Delivered", bn: "ডেলিভারি সম্পন্ন" }
      ]
    : [
        { key: "placed", en: "Placed", bn: "অর্ডার হয়েছে" },
        { key: "confirmed", en: "Packing", bn: "প্যাকিং হচ্ছে" },
        { key: "ready", en: "Ready", bn: "পিকআপের জন্য প্রস্তুত" },
        { key: "done", en: "Picked up", bn: "সম্পন্ন" }
      ];

  if (bucket === "CANCELLED") {
    return { stepIndex: -1, isCancelled: true, steps };
  }
  if (bucket === "COMPLETED") {
    return { stepIndex: 3, isCancelled: false, steps };
  }
  if (s === "OUT_FOR_DELIVERY" || s === "READY" || s === "READY_FOR_PICKUP") {
    return { stepIndex: 2, isCancelled: false, steps };
  }
  if (bucket === "IN_PROGRESS") {
    return { stepIndex: 1, isCancelled: false, steps };
  }
  return { stepIndex: 0, isCancelled: false, steps };
}

export const ORDERS_TAB_FILTERS = ["ALL", "ACTIVE", "COMPLETED", "CANCELLED"];

export function countOrdersForTab(orders) {
  const counts = { ALL: 0, ACTIVE: 0, COMPLETED: 0, CANCELLED: 0 };
  for (const order of Array.isArray(orders) ? orders : []) {
    counts.ALL += 1;
    const bucket = order?.bucket || classifyOrderStatusBucket(order?.status);
    if (bucket === "COMPLETED") counts.COMPLETED += 1;
    else if (bucket === "CANCELLED") counts.CANCELLED += 1;
    else counts.ACTIVE += 1;
  }
  return counts;
}

export function filterOrdersForTab(orders, tabKey = "ALL") {
  const key = ORDERS_TAB_FILTERS.includes(String(tabKey || "").toUpperCase())
    ? String(tabKey).toUpperCase()
    : "ALL";
  const list = Array.isArray(orders) ? orders : [];
  if (key === "ALL") return list.slice();
  if (key === "ACTIVE") return list.filter(isOrderActive);
  return list.filter((o) => (o?.bucket || classifyOrderStatusBucket(o?.status)) === key);
}

/* ===========================
 * 5. 1-Tap Reorder Reconciliation
 * =========================== */

export function reconcileReorderIntoCart({
  orderItems,
  currentCart,
  productsById,
  setCartLineQuantityFn,
  findMatchingPurchaseOptionFn
}) {
  let nextCart = Array.isArray(currentCart) ? currentCart.map((l) => ({ ...l })) : [];
  const skippedItems = [];
  const addedProductIds = [];
  let addedCount = 0;
  let adjustedCount = 0;

  // Build fallback name lookup once for older orders missing productId
  const byNameLower = new Map();
  if (productsById instanceof Map) {
    for (const p of productsById.values()) {
      if (p?.nameEn) byNameLower.set(p.nameEn.trim().toLowerCase(), p);
      if (p?.nameBn) byNameLower.set(p.nameBn.trim().toLowerCase(), p);
    }
  }

  for (const item of Array.isArray(orderItems) ? orderItems : []) {
    const label = item.nameEn || item.nameBn || item.productId || "Item";
    let product = item.productId && productsById instanceof Map ? productsById.get(item.productId) : null;
    if (!product && item.nameEn) product = byNameLower.get(item.nameEn.trim().toLowerCase()) || null;
    if (!product && item.nameBn) product = byNameLower.get(item.nameBn.trim().toLowerCase()) || null;

    if (!product || product.visible !== true || !product.inStock || product.availableQty <= 0) {
      skippedItems.push(label);
      continue;
    }

    const option = findMatchingPurchaseOptionFn(product, item.unitType)
      || { unit: product.unit, qty: 1, price: product.price, isBase: true };
    if (!(option.price > 0)) {
      skippedItems.push(label);
      continue;
    }

    const reqQty = Math.max(0.001, Number(item.quantity) || 1);
    const existingLine = nextCart.find(
      (l) => l.productId === product.id && String(l.unit).toLowerCase() === String(option.unit).toLowerCase()
    );
    const targetQty = existingLine ? roundClean(existingLine.qty + reqQty) : reqQty;
    const res = setCartLineQuantityFn(nextCart, product, option, targetQty);
    nextCart = res.lines;

    if (res.acceptedQty > 0) {
      addedCount += 1;
      addedProductIds.push(product.id);
      if (res.warningType === "stock" || res.warningType === "max" || res.warningType === "min_adjusted") {
        adjustedCount += 1;
      }
    } else {
      skippedItems.push(label);
    }
  }

  return {
    lines: nextCart,
    addedCount,
    adjustedCount,
    skippedItems,
    addedProductIds: [...new Set(addedProductIds)]
  };
}

/* ===========================
 * 6. Khata Statement Filtering & WhatsApp Text
 * =========================== */

export function filterKhataLedgerEntries(withBal, periodFilter = "ALL", searchQuery = "", nowMs = Date.now()) {
  const nowDate = new Date(nowMs);
  const startOfMonthMs = new Date(nowDate.getFullYear(), nowDate.getMonth(), 1).getTime();
  const last7dMs = nowMs - 7 * 24 * 60 * 60 * 1000;
  const qLower = String(searchQuery || "").trim().toLowerCase();

  return (Array.isArray(withBal) ? withBal : []).filter((entry) => {
    const ms = Number(entry.datetime) || 0;
    if (periodFilter === "MONTH" && ms < startOfMonthMs) return false;
    if (periodFilter === "7D" && ms < last7dMs) return false;
    if (!qLower) return true;
    if (String(entry.note || "").toLowerCase().includes(qLower)) return true;
    if (entry._billNo && entry._billNo.toLowerCase().includes(qLower)) return true;
    if (String(entry.referenceId || "").toLowerCase().includes(qLower)) return true;
    if (entry._paymentMode && entry._paymentMode.toLowerCase().includes(qLower)) return true;
    for (const it of entry._items || []) {
      if (String(it.n || "").toLowerCase().includes(qLower)) return true;
      if (it.nb && String(it.nb).toLowerCase().includes(qLower)) return true;
    }
    return false;
  });
}

export function buildKhataWhatsAppSummary({
  storeName,
  customerName,
  periodLabel,
  balance,
  creditLimit,
  availableCredit,
  entries,
  lang = "en",
  fmtDigitsFn = (s) => String(s)
}) {
  const isBn = lang === "bn";
  const fmtRs = (n) => {
    const val = Number.isFinite(Number(n)) ? Number(n) : 0;
    const str = Math.abs(val).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    return `${val < -0.005 ? "-" : ""}₹${fmtDigitsFn(str)}`;
  };

  const lines = [];
  lines.push(isBn ? `📒 *${storeName} — খাতা স্টেটমেন্ট*` : `📒 *${storeName} — Khata Statement*`);
  if (customerName) {
    lines.push(isBn ? `গ্রাহক: ${customerName}` : `Customer: ${customerName}`);
  }
  if (periodLabel) {
    lines.push(isBn ? `সময়কাল: ${periodLabel}` : `Period: ${periodLabel}`);
  }
  lines.push("");

  const dueHeading = balance > 0.005
    ? (isBn ? "মোট বাকি" : "Total Due")
    : balance < -0.005
      ? (isBn ? "অগ্রিম জমা" : "Advance Balance")
      : (isBn ? "বর্তমান ব্যালেন্স" : "Current Balance");
  lines.push(`*${dueHeading}: ${fmtRs(Math.abs(balance))}*`);
  if (creditLimit > 0) {
    lines.push(
      isBn
        ? `ক্রেডিট সীমা: ${fmtRs(creditLimit)} | উপলব্ধ: ${fmtRs(availableCredit)}`
        : `Credit Limit: ${fmtRs(creditLimit)} | Available: ${fmtRs(availableCredit)}`
    );
  }

  const list = Array.isArray(entries) ? entries : [];
  if (list.length > 0) {
    lines.push("");
    lines.push(isBn ? `সাম্প্রতিক লেনদেন (${fmtDigitsFn(list.length)}):` : `Recent Entries (${fmtDigitsFn(list.length)}):`);
    const preview = list.slice(0, 12);
    for (const e of preview) {
      const dStr = e.datetime
        ? fmtDigitsFn(new Date(Number(e.datetime)).toLocaleDateString("en-IN", { day: "2-digit", month: "short" }))
        : "—";
      const sign = e._isPay ? "−" : "+";
      const desc = String(e.note || "").trim().slice(0, 36)
        || (e._isPay ? (isBn ? "পেমেন্ট" : "Payment") : (isBn ? "বাকি" : "Credit"));
      lines.push(`• ${dStr} | ${desc}: ${sign}${fmtRs(e._amt)} (${isBn ? "ব্যালেন্স" : "Bal"} ${fmtRs(e._runningBal)})`);
    }
    if (list.length > preview.length) {
      lines.push(
        isBn
          ? `… এবং আরও ${fmtDigitsFn(list.length - preview.length)}টি লেনদেন`
          : `… and ${fmtDigitsFn(list.length - preview.length)} more entries`
      );
    }
  } else {
    lines.push("");
    lines.push(isBn ? "এই সময়ে কোনো লেনদেন নেই।" : "No transactions in this period.");
  }

  return lines.join("\n");
}
