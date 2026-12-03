const CART_STORAGE_KEY = "kmvs_shop_cart_v1";
const LANG_STORAGE_KEY = "kmvs_shop_lang_v1";

export const MAX_CART_ITEMS = 60;
export const MAX_ORDER_TOTAL = 200000;

const DECIMAL_UNITS = new Set([
  "kg", "kgs", "kilogram", "kilograms",
  "l", "lt", "ltr", "litre", "litres", "liter", "liters"
]);

const VOLUME_UNITS = new Set([
  "l", "lt", "ltr", "litre", "litres", "liter", "liters"
]);

export function roundClean(value, decimals = 3) {
  const num = Number(value);
  if (!Number.isFinite(num)) return 0;
  const factor = 10 ** decimals;
  return Math.round(num * factor) / factor;
}

export function roundMoney(value) {
  return roundClean(value, 2);
}

export function formatErrorDetail(err) {
  if (!err) return "";
  const code = err?.code ? `[${err.code}] ` : "";
  const msg = err?.message || String(err);
  return `${code}${msg}`.trim();
}

export function loadSavedLang() {
  try {
    return window.localStorage.getItem(LANG_STORAGE_KEY) === "bn" ? "bn" : "en";
  } catch {
    return "en";
  }
}

export function saveLang(lang) {
  try {
    window.localStorage.setItem(LANG_STORAGE_KEY, lang === "bn" ? "bn" : "en");
  } catch {
    /* ignore storage restrictions */
  }
}

export function isDecimalUnit(unit) {
  return DECIMAL_UNITS.has(String(unit || "").trim().toLowerCase());
}

export function isVolumeUnit(unit) {
  return VOLUME_UNITS.has(String(unit || "").trim().toLowerCase());
}

export function getQuickPresets(unit) {
  const norm = String(unit || "").trim().toLowerCase();
  if (isVolumeUnit(norm)) {
    return [
      { qty: 0.25, labelEn: "250 ml", labelBn: "২৫০ মিলি" },
      { qty: 0.5, labelEn: "500 ml", labelBn: "৫০০ মিলি" },
      { qty: 1, labelEn: "1 L", labelBn: "১ লি." }
    ];
  }
  if (isDecimalUnit(norm)) {
    return [
      { qty: 0.25, labelEn: "250 g", labelBn: "২৫০ গ্রাম" },
      { qty: 0.5, labelEn: "500 g", labelBn: "৫০০ গ্রাম" },
      { qty: 1, labelEn: "1 kg", labelBn: "১ কেজি" }
    ];
  }
  return [];
}

export function makeLineKey(productId, unit) {
  return `${productId}__${String(unit || "piece").trim().toLowerCase()}`;
}

export function loadCartFromStorage() {
  try {
    const raw = window.localStorage.getItem(CART_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((item) => item && typeof item.productId === "string" && item.productId.trim() && Number(item.qty) > 0)
      .map((item) => ({
        lineKey: String(item.lineKey || makeLineKey(item.productId, item.unit || item.baseUnit || "piece")),
        productId: String(item.productId).trim(),
        unit: String(item.unit || item.baseUnit || "piece").trim(),
        unitQtyInBase: Math.max(0.001, roundClean(Number(item.unitQtyInBase) || 1)),
        unitPrice: Math.max(0, roundMoney(Number(item.unitPrice) || 0)),
        nameEn: String(item.nameEn || ""),
        nameBn: String(item.nameBn || ""),
        baseUnit: String(item.baseUnit || item.unit || "piece").trim(),
        qty: roundClean(Number(item.qty) || 0),
        minOrderQty: Math.max(0.001, roundClean(Number(item.minOrderQty) || 1)),
        maxOrderQty: Math.max(0.001, roundClean(Number(item.maxOrderQty) || 50)),
        availableQty: Math.max(0, roundClean(Number(item.availableQty) || 0)),
        imageUrl: sanitizeProductImageUrl(item.imageUrl)
      }));
  } catch {
    return [];
  }
}

export function saveCartToStorage(lines) {
  try {
    // Strip large inline Base64 data URIs before writing to localStorage to avoid quota overflow;
    // thumbnails rehydrate automatically from the live public_catalog map in memory.
    const compact = (Array.isArray(lines) ? lines : []).map((line) => ({
      ...line,
      imageUrl: sanitizeHttpsUrl(line?.imageUrl)
    }));
    window.localStorage.setItem(CART_STORAGE_KEY, JSON.stringify(compact));
    return true;
  } catch {
    return false;
  }
}

export function getUsedBaseQtyForProduct(lines, productId, excludeLineKey = "") {
  let total = 0;
  for (const line of lines) {
    if (line.productId === productId && line.lineKey !== excludeLineKey) {
      total += line.qty * line.unitQtyInBase;
    }
  }
  return roundClean(total);
}

export function resolveEffectiveLimits(lines, product, option) {
  const unit = String(option.unit || product.unit || "piece").trim();
  const multiplier = Math.max(0.001, roundClean(Number(option.qty) || 1));
  const decimalAllowed = multiplier === 1 && isDecimalUnit(unit);
  const lineKey = makeLineKey(product.id, unit);
  const otherBaseQty = getUsedBaseQtyForProduct(lines, product.id, lineKey);

  const remainingStockBase = Math.max(0, roundClean((Number(product.availableQty) || 0) - otherBaseQty));
  const rawMaxBase = Math.max(0, roundClean((Number(product.maxOrderQty) || 50) - otherBaseQty));
  const minBase = Math.max(0.001, roundClean(Number(product.minOrderQty) || 1));

  const maxStockUnits = decimalAllowed
    ? roundClean(remainingStockBase / multiplier)
    : Math.floor((remainingStockBase + 1e-9) / multiplier);

  const maxOrderUnits = decimalAllowed
    ? roundClean(rawMaxBase / multiplier)
    : Math.floor((rawMaxBase + 1e-9) / multiplier);

  const minUnits = decimalAllowed
    ? roundClean(minBase / multiplier)
    : Math.max(1, Math.ceil((minBase - 1e-9) / multiplier));

  const maxAllowedUnits = roundClean(Math.min(maxStockUnits, maxOrderUnits));
  return {
    lineKey,
    unit,
    multiplier,
    decimalAllowed,
    step: decimalAllowed ? 0.25 : 1,
    minUnits,
    maxStockUnits,
    maxOrderUnits,
    maxAllowedUnits,
    remainingStockBase
  };
}

/**
 * Validates and applies a requested quantity for a product + purchase option (base unit or pack).
 * Returns { lines, acceptedQty, warningType, warningLimit }
 */
export function setCartLineQuantity(lines, product, option, requestedQty) {
  const limits = resolveEffectiveLimits(lines, product, option);
  const nextLines = lines.map((l) => ({ ...l }));
  const existingIdx = nextLines.findIndex((l) => l.lineKey === limits.lineKey);

  if (!product.inStock || product.availableQty <= 0) {
    if (existingIdx >= 0) nextLines.splice(existingIdx, 1);
    saveCartToStorage(nextLines);
    return { lines: nextLines, acceptedQty: 0, warningType: "out_of_stock", warningLimit: 0 };
  }

  let target = Number(requestedQty);
  if (!Number.isFinite(target) || target <= 0) {
    if (existingIdx >= 0) nextLines.splice(existingIdx, 1);
    saveCartToStorage(nextLines);
    return { lines: nextLines, acceptedQty: 0, warningType: null, warningLimit: 0 };
  }

  if (existingIdx < 0 && nextLines.length >= MAX_CART_ITEMS) {
    return { lines: nextLines, acceptedQty: 0, warningType: "max_items", warningLimit: MAX_CART_ITEMS };
  }

  target = limits.decimalAllowed ? roundClean(target) : Math.round(target);

  if (limits.maxAllowedUnits <= 0 || limits.maxStockUnits < limits.minUnits) {
    const type = limits.maxStockUnits <= limits.maxOrderUnits ? "stock" : "max";
    const limit = type === "stock" ? limits.maxStockUnits : limits.maxOrderUnits;
    if (existingIdx >= 0) nextLines.splice(existingIdx, 1);
    saveCartToStorage(nextLines);
    return { lines: nextLines, acceptedQty: 0, warningType: type, warningLimit: Math.max(0, limit) };
  }

  if (target < limits.minUnits) {
    if (existingIdx >= 0) {
      nextLines.splice(existingIdx, 1);
      saveCartToStorage(nextLines);
      return {
        lines: nextLines,
        acceptedQty: 0,
        warningType: limits.minUnits > limits.step ? "min_removed" : null,
        warningLimit: limits.minUnits
      };
    }
    target = limits.minUnits;
    const clampedTarget = Math.min(target, limits.maxAllowedUnits);
    const entry = buildCartEntry(product, option, limits, clampedTarget);
    nextLines.push(entry);
    saveCartToStorage(nextLines);
    return {
      lines: nextLines,
      acceptedQty: clampedTarget,
      warningType: "min_adjusted",
      warningLimit: limits.minUnits
    };
  }

  let warningType = null;
  let warningLimit = 0;

  if (target > limits.maxAllowedUnits) {
    if (limits.maxStockUnits <= limits.maxOrderUnits) {
      warningType = "stock";
      warningLimit = limits.maxStockUnits;
    } else {
      warningType = "max";
      warningLimit = limits.maxOrderUnits;
    }
    target = limits.maxAllowedUnits;
  }

  if (target <= 0) {
    if (existingIdx >= 0) nextLines.splice(existingIdx, 1);
    saveCartToStorage(nextLines);
    return { lines: nextLines, acceptedQty: 0, warningType, warningLimit };
  }

  const entry = buildCartEntry(product, option, limits, target);
  if (existingIdx >= 0) {
    nextLines[existingIdx] = entry;
  } else {
    nextLines.push(entry);
  }
  saveCartToStorage(nextLines);
  return { lines: nextLines, acceptedQty: target, warningType, warningLimit };
}

function buildCartEntry(product, option, limits, qty) {
  return {
    lineKey: limits.lineKey,
    productId: product.id,
    unit: limits.unit,
    unitQtyInBase: limits.multiplier,
    unitPrice: roundMoney(option.price),
    nameEn: product.nameEn,
    nameBn: product.nameBn,
    baseUnit: product.unit,
    qty,
    minOrderQty: product.minOrderQty,
    maxOrderQty: product.maxOrderQty,
    availableQty: product.availableQty,
    imageUrl: product.imageUrl || ""
  };
}

export function removeCartLine(lines, lineKey) {
  const nextLines = lines.filter((l) => l.lineKey !== lineKey);
  saveCartToStorage(nextLines);
  return nextLines;
}

export function computeCartSummary(lines) {
  let subtotal = 0;
  for (const line of lines) {
    subtotal = roundMoney(subtotal + roundMoney(line.qty * line.unitPrice));
  }
  return {
    lineCount: lines.length,
    subtotal: roundMoney(subtotal)
  };
}

export function reconcileCartWithCatalogMap(lines, catalogById) {
  const kept = [];
  let removedCount = 0;
  let adjustedCount = 0;
  const usedBaseByProduct = new Map();

  for (const line of lines) {
    const fresh = catalogById.get(line.productId);
    if (!fresh || fresh.visible !== true || !fresh.inStock || fresh.availableQty <= 0) {
      removedCount += 1;
      continue;
    }

    const matchingOption = findMatchingPurchaseOption(fresh, line.unit);
    if (!matchingOption || roundMoney(matchingOption.price) <= 0) {
      removedCount += 1;
      continue;
    }

    const usedSoFar = usedBaseByProduct.get(fresh.id) || 0;
    const remainingStockBase = Math.max(0, roundClean(fresh.availableQty - usedSoFar));
    const remainingMaxBase = Math.max(0, roundClean(fresh.maxOrderQty - usedSoFar));
    const decimalAllowed = matchingOption.qty === 1 && isDecimalUnit(matchingOption.unit);

    const maxStockUnits = decimalAllowed
      ? roundClean(remainingStockBase / matchingOption.qty)
      : Math.floor((remainingStockBase + 1e-9) / matchingOption.qty);
    const maxOrderUnits = decimalAllowed
      ? roundClean(remainingMaxBase / matchingOption.qty)
      : Math.floor((remainingMaxBase + 1e-9) / matchingOption.qty);
    const minUnits = decimalAllowed
      ? roundClean(fresh.minOrderQty / matchingOption.qty)
      : Math.max(1, Math.ceil((fresh.minOrderQty - 1e-9) / matchingOption.qty));

    const maxUnits = roundClean(Math.min(maxStockUnits, maxOrderUnits));
    if (maxUnits <= 0 || maxUnits < minUnits) {
      removedCount += 1;
      continue;
    }

    let nextQty = decimalAllowed ? roundClean(line.qty) : Math.round(line.qty);
    if (nextQty < minUnits) {
      nextQty = minUnits;
      adjustedCount += 1;
    } else if (nextQty > maxUnits) {
      nextQty = maxUnits;
      adjustedCount += 1;
    }
    if (nextQty <= 0) {
      removedCount += 1;
      continue;
    }

    usedBaseByProduct.set(fresh.id, roundClean(usedSoFar + nextQty * matchingOption.qty));
    kept.push({
      lineKey: makeLineKey(fresh.id, matchingOption.unit),
      productId: fresh.id,
      unit: matchingOption.unit,
      unitQtyInBase: matchingOption.qty,
      unitPrice: roundMoney(matchingOption.price),
      nameEn: fresh.nameEn,
      nameBn: fresh.nameBn,
      baseUnit: fresh.unit,
      qty: nextQty,
      minOrderQty: fresh.minOrderQty,
      maxOrderQty: fresh.maxOrderQty,
      availableQty: fresh.availableQty,
      imageUrl: fresh.imageUrl || ""
    });
  }

  if (removedCount > 0 || adjustedCount > 0 || kept.length !== lines.length) {
    saveCartToStorage(kept);
  }
  return { lines: kept, removedCount, adjustedCount };
}

export function findMatchingPurchaseOption(product, unit) {
  const target = String(unit || "").trim().toLowerCase();
  if (product.unit.trim().toLowerCase() === target) {
    return { unit: product.unit, qty: 1, price: product.price, isBase: true };
  }
  for (const pack of product.packs || []) {
    if (String(pack.unit || "").trim().toLowerCase() === target) {
      return { unit: pack.unit, qty: pack.qty, price: pack.price, isBase: false };
    }
  }
  return null;
}

export function getPurchaseOptions(product) {
  const options = [{ unit: product.unit, qty: 1, price: product.price, isBase: true }];
  for (const p of product.packs || []) {
    if (p.unit.toLowerCase() !== product.unit.toLowerCase()) {
      options.push({ unit: p.unit, qty: p.qty, price: p.price, isBase: false });
    }
  }
  return options;
}

export const toBnDigits = (s) => String(s).replace(/\d/g, (d) => "০১২৩৪৫৬৭৮৯"[Number(d)]);

const MAX_INLINE_IMAGE_CHARS = 950000;
const RASTER_DATA_IMAGE_RE = /^data:image\/(jpeg|jpg|png|webp)(?:;[a-z0-9._=-]+)*;base64,([A-Za-z0-9+/=_-]+)$/i;
const RAW_BASE64_RE = /^[A-Za-z0-9+/=_-]{64,}$/;

export function sanitizeHttpsUrl(raw) {
  const s = String(raw || "").trim();
  return /^https:\/\/[^\s/$.?#].[^\s]*$/i.test(s) ? s : "";
}

function normalizeBase64Payload(rawPayload) {
  let payload = String(rawPayload || "")
    .replace(/%2B/gi, "+")
    .replace(/%2F/gi, "/")
    .replace(/%3D/gi, "=")
    .replace(/-/g, "+")
    .replace(/_/g, "/");
  const mod = payload.length % 4;
  if (mod === 2) payload += "==";
  else if (mod === 3) payload += "=";
  return payload;
}

export function sanitizeProductImageUrl(raw) {
  const s = String(raw || "").trim();
  if (!s) return "";
  if (/^https:\/\//i.test(s)) return sanitizeHttpsUrl(s);
  if (/^data:image\//i.test(s)) {
    const compact = s
      .replace(/\s+/g, "")
      .replace(/%2B/gi, "+")
      .replace(/%2F/gi, "/")
      .replace(/%3D/gi, "=");
    if (compact.length > MAX_INLINE_IMAGE_CHARS) return "";
    const match = RASTER_DATA_IMAGE_RE.exec(compact);
    if (!match || !match[2]) return "";
    const mime = match[1].toLowerCase() === "jpg" ? "jpeg" : match[1].toLowerCase();
    const payload = normalizeBase64Payload(match[2]);
    return `data:image/${mime};base64,${payload}`;
  }
  const compact = s.replace(/\s+/g, "");
  if (compact.length <= MAX_INLINE_IMAGE_CHARS && RAW_BASE64_RE.test(compact)) {
    const payload = normalizeBase64Payload(compact);
    const inferredMime = payload.startsWith("/9j/")
      ? "jpeg"
      : payload.startsWith("iVBOR")
        ? "png"
        : payload.startsWith("UklGR")
          ? "webp"
          : "";
    if (inferredMime) return `data:image/${inferredMime};base64,${payload}`;
  }
  return "";
}

export function normalizeProductDoc(docSnap) {
  const d = docSnap.data() || {};
  const id = String(d.id || docSnap.id).trim();
  const baseUnit = String(d.unit || "piece").trim() || "piece";
  const minOrderQty = Math.max(0.001, roundClean(Number(d.minOrderQty) || 1));
  const availableQty = Math.max(0, roundClean(Number(d.availableQty) || 0));
  const packs = Array.isArray(d.packs)
    ? d.packs
        .map((p) => ({
          unit: String(p?.unit || "").trim(),
          qty: roundClean(Number(p?.qty) || 0),
          price: roundMoney(Number(p?.price) || 0)
        }))
        .filter((p) => p.unit && p.qty > 0 && p.price > 0)
    : [];
  return {
    id,
    nameEn: String(d.nameEn || "").trim(),
    nameBn: String(d.nameBn || "").trim(),
    category: String(d.category || "").trim(),
    unit: baseUnit,
    price: Math.max(0, roundMoney(Number(d.price) || 0)),
    mrp: Math.max(0, roundMoney(Number(d.mrp) || 0)),
    packs,
    imageUrl: sanitizeProductImageUrl(d.imageUrl || d.imageUri || d.photoUrl || d.photoUri || d.image),
    inStock: Boolean(d.inStock) && availableQty > 0,
    availableQty,
    minOrderQty,
    maxOrderQty: Math.max(minOrderQty, roundClean(Number(d.maxOrderQty) || 50)),
    visible: d.visible === true,
    sortKey: String(d.sortKey || "")
  };
}

export function withTimeout(promise, ms, label) {
  let timerId = null;
  const timeoutPromise = new Promise((_, reject) => {
    timerId = setTimeout(() => reject(new Error(`${label} timed out after ${Math.round(ms / 1000)}s`)), ms);
  });
  return Promise.race([promise, timeoutPromise]).finally(() => {
    if (timerId !== null) clearTimeout(timerId);
  });
}

export const SHOP_STRINGS = {
  cartBtnLabel: ["Cart", "কার্ট"],
  searchPlaceholder: ["Search products (EN / বাংলা)...", "পণ্য খুঁজুন (EN / বাংলা)..."],
  allCategories: ["All", "সব"],
  errorTitle: ["Could not load store catalog", "দোকানের ক্যাটালগ লোড করা যায়নি"],
  errorDesc: ["Please check your internet connection and try again.", "ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"],
  retryBtn: ["Retry", "আবার চেষ্টা করুন"],
  technicalDetails: ["Technical details", "প্রযুক্তিগত বিবরণ"],
  emptyCatalogTitle: ["No products found", "কোনো পণ্য পাওয়া যায়নি"],
  emptyCatalogDesc: ["No visible products match your current filter.", "বর্তমান ফিল্টার অনুযায়ী কোনো পণ্য নেই।"],
  resetFiltersBtn: ["Show all products", "সব পণ্য দেখুন"],
  loadMoreBtn: ["Load more", "আরও দেখুন"],
  loadingMoreBtn: ["Loading…", "লোড হচ্ছে…"],
  footerTagline: ["Online Store Catalog", "অনলাইন স্টোর ক্যাটালগ"],
  cartDrawerTitle: ["Your Cart", "আপনার কার্ট"],
  cartEmptyTitle: ["Your cart is empty", "আপনার কার্ট খালি"],
  cartEmptyDesc: ["Browse products and tap Add to build your list.", "পণ্য দেখে তালিকা তৈরি করতে যোগ করুন চাপুন।"],
  subtotalLabel: ["Subtotal", "মোট মূল্য"],
  checkoutBtn: ["Proceed to checkout", "চেকআউট করুন"],
  orderingPausedBanner: ["Online ordering is paused", "অনলাইন অর্ডার সাময়িকভাবে বন্ধ আছে"],
  orderingPausedNote: ["Ordering is temporarily paused by the store.", "দোকান থেকে অনলাইন অর্ডার সাময়িকভাবে বন্ধ রাখা হয়েছে।"],
  checkoutSignInHint: ["Pay when you receive or collect (cash or UPI).", "পণ্য নেওয়ার সময় নগদ বা UPI-তে পেমেন্ট করুন।"],
  addBtn: ["Add", "যোগ করুন"],
  outOfStock: ["Out of stock", "স্টক নেই"],
  savePrefix: ["Save", "সাশ্রয়"],
  removeBtn: ["Remove", "মুছুন"],
  loadingErrorMore: ["Could not load more products.", "আরও পণ্য লোড করা যায়নি।"],
  actionErrorGeneric: ["Something went wrong. Please try again.", "কিছু সমস্যা হয়েছে। অনুগ্রহ করে আবার চেষ্টা করুন।"],
  checkoutOpenError: ["Could not open checkout. Please try again.", "চেকআউট খোলা যায়নি। অনুগ্রহ করে আবার চেষ্টা করুন।"],
  cartItemsRemoved: ["{n} unavailable item(s) removed from cart.", "কার্ট থেকে {n}টি অপ্রাপ্য পণ্য সরানো হয়েছে।"],
  cartItemsAdjusted: ["Some cart quantities were adjusted to available stock.", "উপলব্ধ স্টক অনুযায়ী কিছু পরিমাণ সমন্বয় করা হয়েছে।"],
  showingCount: ["Showing {shown} of {loaded} loaded products", "লোড হওয়া {loaded}টির মধ্যে {shown}টি পণ্য দেখাচ্ছে"],
  cartLineCount: ["{n} item(s) in cart", "কার্টে {n}টি আইটেম"],
  onlyAvailable: ["Only {qty} {unit} available", "মাত্র {qty} {unit} উপলব্ধ"],
  maxLimit: ["Max order limit: {qty} {unit}", "সর্বোচ্চ অর্ডার সীমা: {qty} {unit}"],
  maxCartItems: ["Maximum {qty} items allowed per order", "প্রতি অর্ডারে সর্বোচ্চ {qty}টি আইটেম যোগ করা যায়"],
  minAdjusted: ["Minimum order is {qty} {unit}", "সর্বনিম্ন অর্ডার {qty} {unit}"],
  minRemoved: ["Minimum order is {qty} {unit} — item removed", "সর্বনিম্ন অর্ডার {qty} {unit} — সরানো হয়েছে"],
  viewPhotoLabel: ["View larger photo", "বড় ছবি দেখুন"],
  closePhotoLabel: ["Close photo preview", "ছবি বন্ধ করুন"]
};

export const ORDER_FILTER_KEYS = ["ALL", "PENDING", "IN_PROGRESS", "COMPLETED"];

export function classifyOrderStatusBucket(rawStatus) {
  const s = String(rawStatus || "").trim().toUpperCase();
  if (s === "CANCELLED" || s === "REJECTED") return "CANCELLED";
  if (s === "COMPLETED" || s === "DELIVERED") return "COMPLETED";
  if (
    s === "ACCEPTED" || s === "CONFIRMED" || s === "PREPARING" ||
    s === "PACKING" || s === "IN_PROGRESS" || s === "READY" ||
    s === "READY_FOR_PICKUP" || s === "OUT_FOR_DELIVERY"
  ) {
    return "IN_PROGRESS";
  }
  return "PENDING";
}

export function normalizeOrderFilterKey(filterKey) {
  const key = String(filterKey || "ALL").trim().toUpperCase();
  return ORDER_FILTER_KEYS.includes(key) ? key : "ALL";
}

export function countMyOrdersByFilter(orders) {
  const counts = { ALL: 0, PENDING: 0, IN_PROGRESS: 0, COMPLETED: 0 };
  if (!Array.isArray(orders)) return counts;
  for (const order of orders) {
    counts.ALL += 1;
    const bucket = classifyOrderStatusBucket(order?.status);
    if (bucket === "PENDING") counts.PENDING += 1;
    else if (bucket === "IN_PROGRESS") counts.IN_PROGRESS += 1;
    else if (bucket === "COMPLETED") counts.COMPLETED += 1;
  }
  return counts;
}

export function filterMyOrders(orders, filterKey = "ALL") {
  if (!Array.isArray(orders)) return [];
  const key = normalizeOrderFilterKey(filterKey);
  if (key === "ALL") return orders.slice();
  return orders.filter((order) => classifyOrderStatusBucket(order?.status) === key);
}

