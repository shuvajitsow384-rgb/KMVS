const CART_STORAGE_KEY = "kmvs_shop_cart_v1";
const LANG_STORAGE_KEY = "kmvs_shop_lang_v1";

export const MAX_CART_ITEMS = 60;
export const MAX_ORDER_TOTAL = 200000;

const KG_UNITS = new Set(["kg", "kgs", "kilogram", "kilograms"]);
const GRAM_UNITS = new Set(["g", "gm", "gms", "gram", "grams"]);
const LITRE_UNITS = new Set(["l", "lt", "ltr", "litre", "litres", "liter", "liters"]);
const ML_UNITS = new Set(["ml", "millilitre", "millilitres", "milliliter", "milliliters"]);

const DECIMAL_UNITS = new Set([...KG_UNITS, ...LITRE_UNITS]);
const VOLUME_UNITS = new Set([...LITRE_UNITS, ...ML_UNITS]);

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

export function getLooseUnitMeta(unit) {
  const norm = String(unit || "").trim().toLowerCase();
  if (KG_UNITS.has(norm)) {
    return {
      isLoose: true,
      kind: "weight",
      baseIsSmall: false,
      smallUnit: "g",
      largeUnit: "kg",
      smallLabelEn: "g",
      largeLabelEn: "kg",
      smallLabelBn: "গ্রাম",
      largeLabelBn: "কেজি",
      stepSmallInt: 250
    };
  }
  if (GRAM_UNITS.has(norm)) {
    return {
      isLoose: true,
      kind: "weight",
      baseIsSmall: true,
      smallUnit: "g",
      largeUnit: "kg",
      smallLabelEn: "g",
      largeLabelEn: "kg",
      smallLabelBn: "গ্রাম",
      largeLabelBn: "কেজি",
      stepSmallInt: 250
    };
  }
  if (LITRE_UNITS.has(norm)) {
    return {
      isLoose: true,
      kind: "volume",
      baseIsSmall: false,
      smallUnit: "ml",
      largeUnit: "litre",
      smallLabelEn: "ml",
      largeLabelEn: "L",
      smallLabelBn: "মিলি",
      largeLabelBn: "লিটার",
      stepSmallInt: 250
    };
  }
  if (ML_UNITS.has(norm)) {
    return {
      isLoose: true,
      kind: "volume",
      baseIsSmall: true,
      smallUnit: "ml",
      largeUnit: "litre",
      smallLabelEn: "ml",
      largeLabelEn: "L",
      smallLabelBn: "মিলি",
      largeLabelBn: "লিটার",
      stepSmallInt: 250
    };
  }
  return { isLoose: false, kind: "discrete", baseIsSmall: false, stepSmallInt: 1 };
}

export function isLooseUnit(unit) {
  return getLooseUnitMeta(unit).isLoose;
}

export function isDecimalUnit(unit) {
  return DECIMAL_UNITS.has(String(unit || "").trim().toLowerCase());
}

export function isVolumeUnit(unit) {
  return VOLUME_UNITS.has(String(unit || "").trim().toLowerCase());
}

/**
 * Converts a base-unit quantity to exact integer grams (weight) or millilitres (volume)
 * to eliminate IEEE 754 floating-point drift (e.g., 0.1 + 0.2 !== 0.3).
 */
export function toSmallIntUnits(qtyInBase, unit) {
  const meta = getLooseUnitMeta(unit);
  const num = Number(qtyInBase);
  if (!Number.isFinite(num) || num <= 0) return 0;
  if (!meta.isLoose) return Math.round(num);
  return meta.baseIsSmall ? Math.round(num) : Math.round(num * 1000);
}

/**
 * Converts integer grams/millilitres back to the product's base unit (kg, g, litre, ml).
 */
export function fromSmallIntUnits(smallInt, unit) {
  const meta = getLooseUnitMeta(unit);
  const cleanInt = Math.max(0, Math.round(Number(smallInt) || 0));
  if (!meta.isLoose) return cleanInt;
  return meta.baseIsSmall ? cleanInt : cleanInt / 1000;
}

/**
 * Exact 2-decimal rupee calculation using integer paise and integer grams/ml.
 */
export function computeLoosePriceFromSmallInt(smallInt, unit, pricePerBase) {
  const meta = getLooseUnitMeta(unit);
  const cleanInt = Math.max(0, Math.round(Number(smallInt) || 0));
  const ratePaise = Math.max(0, Math.round((Number(pricePerBase) || 0) * 100));
  if (cleanInt <= 0 || ratePaise <= 0) return 0;
  if (meta.isLoose && !meta.baseIsSmall) {
    return Math.round((cleanInt * ratePaise) / 1000) / 100;
  }
  return Math.round(cleanInt * ratePaise) / 100;
}

/**
 * Computes exact integer grams/ml from a target rupee amount.
 * E.g. ₹50 of Potato at ₹16/kg -> 3125 g (= 3.125 kg).
 */
export function computeSmallIntFromRupees(targetRupees, unit, pricePerBase) {
  const meta = getLooseUnitMeta(unit);
  const rupees = Number(targetRupees);
  const rate = Number(pricePerBase);
  if (!Number.isFinite(rupees) || !Number.isFinite(rate) || rupees <= 0 || rate <= 0) return 0;
  if (meta.isLoose && !meta.baseIsSmall) {
    return Math.max(1, Math.round((rupees * 1000) / rate));
  }
  return Math.max(1, Math.round(rupees / rate));
}

export function formatLooseQtyFromSmallInt(smallInt, unit, lang = "en") {
  const meta = getLooseUnitMeta(unit);
  const cleanInt = Math.max(0, Math.round(Number(smallInt) || 0));
  const fmtNum = (s) => (lang === "bn" ? toBnDigits(s) : String(s));
  if (!meta.isLoose) {
    return `${fmtNum(cleanInt)} ${unit}`;
  }
  const smallLabel = lang === "bn" ? meta.smallLabelBn : meta.smallLabelEn;
  const largeLabel = lang === "bn" ? meta.largeLabelBn : meta.largeLabelEn;
  if (cleanInt < 1000) {
    return `${fmtNum(cleanInt)} ${smallLabel}`;
  }
  const wholeLarge = Math.floor(cleanInt / 1000);
  const remSmall = cleanInt % 1000;
  if (remSmall === 0) {
    return `${fmtNum(wholeLarge)} ${largeLabel}`;
  }
  const decStr = String(remSmall).padStart(3, "0").replace(/0+$/, "");
  return `${fmtNum(`${wholeLarge}.${decStr}`)} ${largeLabel}`;
}

export function formatLooseQtyLabel(qtyInBase, unit, lang = "en") {
  const meta = getLooseUnitMeta(unit);
  if (!meta.isLoose) {
    const clean = roundClean(qtyInBase, 3);
    return `${lang === "bn" ? toBnDigits(clean) : String(clean)} ${unit}`;
  }
  return formatLooseQtyFromSmallInt(toSmallIntUnits(qtyInBase, unit), unit, lang);
}

export function getQuickPresets(unit) {
  const meta = getLooseUnitMeta(unit);
  if (!meta.isLoose) return [];
  const baseDiv = meta.baseIsSmall ? 1 : 1000;
  if (meta.kind === "volume") {
    return [
      { intSmall: 250, qty: 250 / baseDiv, labelEn: "250 ml", labelBn: "২৫০ মিলি" },
      { intSmall: 500, qty: 500 / baseDiv, labelEn: "500 ml", labelBn: "৫০০ মিলি" },
      { intSmall: 1000, qty: 1000 / baseDiv, labelEn: "1 L", labelBn: "১ লিটার" }
    ];
  }
  return [
    { intSmall: 250, qty: 250 / baseDiv, labelEn: "250 g", labelBn: "২৫০ গ্রাম" },
    { intSmall: 500, qty: 500 / baseDiv, labelEn: "500 g", labelBn: "৫০০ গ্রাম" },
    { intSmall: 1000, qty: 1000 / baseDiv, labelEn: "1 kg", labelBn: "১ কেজি" }
  ];
}

export function getDialogLoosePresets(unit) {
  const meta = getLooseUnitMeta(unit);
  if (!meta.isLoose) return [];
  const baseDiv = meta.baseIsSmall ? 1 : 1000;
  const weights = [100, 250, 500, 1000, 2000, 5000];
  return weights.map((smallInt) => ({
    intSmall: smallInt,
    qty: smallInt / baseDiv,
    labelEn: formatLooseQtyFromSmallInt(smallInt, unit, "en"),
    labelBn: formatLooseQtyFromSmallInt(smallInt, unit, "bn")
  }));
}

export function shouldUseAddDialog(product) {
  if (!product) return false;
  if (isLooseUnit(product.unit)) return true;
  return getPurchaseOptions(product).length > 1;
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
  const looseMeta = multiplier === 1 ? getLooseUnitMeta(unit) : { isLoose: false, baseIsSmall: false, stepSmallInt: 1 };
  const decimalAllowed = multiplier === 1 && isDecimalUnit(unit);
  const lineKey = makeLineKey(product.id, unit);
  const otherBaseQty = getUsedBaseQtyForProduct(lines, product.id, lineKey);

  const remainingStockBase = Math.max(0, roundClean((Number(product.availableQty) || 0) - otherBaseQty));
  const rawMaxBase = Math.max(0, roundClean((Number(product.maxOrderQty) || 50) - otherBaseQty));
  const rawMinBase = Math.max(0.001, roundClean(Number(product.minOrderQty) || 1));
  const minBase = looseMeta.isLoose
    ? (looseMeta.baseIsSmall ? Math.min(rawMinBase, 1) : (rawMinBase <= 1 ? 0.001 : rawMinBase))
    : rawMinBase;

  const maxStockUnits = decimalAllowed
    ? fromSmallIntUnits(toSmallIntUnits(remainingStockBase / multiplier, unit), unit)
    : Math.floor((remainingStockBase + 1e-9) / multiplier);

  const maxOrderUnits = decimalAllowed
    ? fromSmallIntUnits(toSmallIntUnits(rawMaxBase / multiplier, unit), unit)
    : Math.floor((rawMaxBase + 1e-9) / multiplier);

  const minUnits = decimalAllowed
    ? roundClean(minBase / multiplier)
    : Math.max(1, Math.ceil((minBase - 1e-9) / multiplier));

  const maxAllowedUnits = decimalAllowed
    ? fromSmallIntUnits(Math.min(toSmallIntUnits(maxStockUnits, unit), toSmallIntUnits(maxOrderUnits, unit)), unit)
    : Math.min(maxStockUnits, maxOrderUnits);

  const step = looseMeta.isLoose
    ? (looseMeta.baseIsSmall ? looseMeta.stepSmallInt : looseMeta.stepSmallInt / 1000)
    : 1;

  return {
    lineKey,
    unit,
    multiplier,
    decimalAllowed,
    isLoose: looseMeta.isLoose,
    step,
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

  target = limits.decimalAllowed
    ? fromSmallIntUnits(toSmallIntUnits(target, limits.unit), limits.unit)
    : Math.round(target);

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

export function computeLineSubtotal(line) {
  if (!line) return 0;
  const looseMeta = line.unitQtyInBase === 1 ? getLooseUnitMeta(line.unit) : { isLoose: false };
  if (looseMeta.isLoose) {
    return computeLoosePriceFromSmallInt(toSmallIntUnits(line.qty, line.unit), line.unit, line.unitPrice);
  }
  return roundMoney((Number(line.qty) || 0) * (Number(line.unitPrice) || 0));
}

export function computeCartSummary(lines) {
  let subtotalPaise = 0;
  for (const line of lines) {
    subtotalPaise += Math.round(computeLineSubtotal(line) * 100);
  }
  return {
    lineCount: lines.length,
    subtotal: subtotalPaise / 100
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

export function extractUpdatedAtMs(rawUpdatedAt) {
  if (!rawUpdatedAt) return 0;
  if (typeof rawUpdatedAt === "number" && Number.isFinite(rawUpdatedAt)) {
    return rawUpdatedAt > 1e12 ? rawUpdatedAt : Math.round(rawUpdatedAt * 1000);
  }
  if (typeof rawUpdatedAt?.toMillis === "function") {
    const ms = rawUpdatedAt.toMillis();
    return Number.isFinite(ms) ? ms : 0;
  }
  if (typeof rawUpdatedAt?.seconds === "number") {
    const nanos = Number(rawUpdatedAt.nanoseconds || 0);
    return Math.round(rawUpdatedAt.seconds * 1000 + nanos / 1e6);
  }
  if (typeof rawUpdatedAt === "string") {
    const parsed = Date.parse(rawUpdatedAt);
    return Number.isFinite(parsed) ? parsed : 0;
  }
  return 0;
}

export function normalizeProductDoc(docSnap) {
  const d = typeof docSnap?.data === "function" ? (docSnap.data() || {}) : (docSnap || {});
  const id = String(d.id || docSnap?.id || "").trim();
  const baseUnit = String(d.unit || "piece").trim() || "piece";
  const looseMeta = getLooseUnitMeta(baseUnit);
  const rawMin = Math.max(0.001, roundClean(Number(d.minOrderQty) || 1));
  const minOrderQty = looseMeta.isLoose
    ? (looseMeta.baseIsSmall ? Math.min(rawMin, 1) : (rawMin <= 1 ? 0.001 : rawMin))
    : rawMin;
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
    sortKey: String(d.sortKey || ""),
    updatedAtMs: extractUpdatedAtMs(d.updatedAtMs ?? d.updatedAt)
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
  showingCount: ["Showing {shown} of {total} products", "মোট {total}টির মধ্যে {shown}টি পণ্য দেখাচ্ছে"],
  loadingAllProgress: ["Loading all products… {loaded}/{total}", "সব পণ্য লোড হচ্ছে… {loaded}/{total}"],
  loadingAllProgressUnknown: ["Loading all products… {loaded}", "সব পণ্য লোড হচ্ছে… {loaded}"],
  syncingUpdates: ["Checking latest prices & stock…", "সর্বশেষ দাম ও স্টক যাচাই হচ্ছে…"],
  cartLineCount: ["{n} item(s) in cart", "কার্টে {n}টি আইটেম"],
  onlyAvailable: ["Only {qty} {unit} available", "মাত্র {qty} {unit} উপলব্ধ"],
  onlyAvailableExact: ["Only {qty} available in stock", "স্টকে মাত্র {qty} উপলব্ধ আছে"],
  maxLimit: ["Max order limit: {qty} {unit}", "সর্বোচ্চ অর্ডার সীমা: {qty} {unit}"],
  maxLimitExact: ["Max order limit: {qty}", "সর্বোচ্চ অর্ডার সীমা: {qty}"],
  maxCartItems: ["Maximum {qty} items allowed per order", "প্রতি অর্ডারে সর্বোচ্চ {qty}টি আইটেম যোগ করা যায়"],
  minAdjusted: ["Minimum order is {qty} {unit}", "সর্বনিম্ন অর্ডার {qty} {unit}"],
  minRemoved: ["Minimum order is {qty} {unit} — item removed", "সর্বনিম্ন অর্ডার {qty} {unit} — সরানো হয়েছে"],
  viewPhotoLabel: ["View details & photo", "বিস্তারিত ও ছবি দেখুন"],
  closePhotoLabel: ["Close product details", "পণ্য বিবরণ বন্ধ করুন"],
  installAppBtn: ["Install", "ইনস্টল"],
  installReadyToast: ["App installed on your home screen!", "অ্যাপটি আপনার হোম স্ক্রিনে ইনস্টল হয়েছে!"],
  heroOpenStatus: ["Open for online orders", "অনলাইন অর্ডার চালু আছে"],
  heroPausedStatus: ["Ordering paused", "অর্ডার সাময়িকভাবে বন্ধ"],
  heroPickupOnlyBadge: ["Store Pickup Ready", "স্টোর পিকআপ চালু"],
  heroDeliveryBadge: ["Pickup & Home Delivery", "পিকআপ ও হোম ডেলিভারি"],
  heroHeadline: ["Fresh daily groceries at direct store prices", "দোকানের ন্যায্য দামে তাজা দৈনন্দিন মুদি সামগ্রী"],
  heroSubtext: ["Order online in seconds — pay by Cash or UPI when you collect or receive.", "কয়েক সেকেন্ডেই অনলাইনে অর্ডার করুন — পণ্য নেওয়ার সময় নগদ বা UPI-তে পেমেন্ট করুন।"],
  heroOffersCta: ["Today's Offers", "আজকের অফার"],
  heroTrackCta: ["Track Order", "অর্ডার ট্র্যাক"],
  heroPerkFresh: ["Fresh Daily Stock", "তাজা দৈনিক স্টক"],
  heroPerkFast: ["Quick Packing", "দ্রুত প্যাকিং"],
  heroPerkPay: ["Cash / UPI on Handover", "নগদ / UPI পেমেন্ট"],
  whatsappBtn: ["WhatsApp", "হোয়াটসঅ্যাপ"],
  whatsappOrderBtn: ["WhatsApp Store", "হোয়াটসঅ্যাপে মেসেজ"],
  callStoreBtn: ["Call Store", "দোকানে কল করুন"],
  supportTitle: ["Need help or looking for a bulk item?", "সাহায্য চাই বা পাইকারি/বাল্ক পণ্য খুঁজছেন?"],
  supportDesc: ["Message us on WhatsApp or call the store directly.", "হোয়াটসঅ্যাপে মেসেজ করুন অথবা সরাসরি দোকানে কল করুন।"],
  whatsappGreeting: ["Hello, I have a question about an item on the KMVS Online Store.", "নমস্কার, KMVS অনলাইন স্টোরের একটি পণ্য সম্পর্কে জানতে চাই।"],
  offersOnlyLabel: ["Offers", "অফার"],
  inStockOnlyLabel: ["In stock", "স্টকে আছে"],
  sortLabel: ["Sort:", "সাজান:"],
  sortRecommended: ["Recommended", "প্রস্তাবিত"],
  sortDiscount: ["Biggest Savings", "সর্বোচ্চ সাশ্রয়"],
  sortPriceLow: ["Price: Low to High", "দাম: কম থেকে বেশি"],
  sortPriceHigh: ["Price: High to Low", "দাম: বেশি থেকে কম"],
  sortNameAsc: ["Name: A–Z", "নাম: A–Z"],
  clearFiltersBtn: ["Clear filters", "ফিল্টার মুছুন"],
  lowStockTag: ["Few left", "অল্প বাকি"],
  inStockTag: ["In Stock", "স্টকে আছে"],
  viewCartCta: ["View Cart", "কার্ট দেখুন"],
  stickyItemsCount: ["{n} item(s)", "{n}টি আইটেম"],
  youSaveBanner: ["You save {amt} on this order!", "এই অর্ডারে আপনার {amt} সাশ্রয় হচ্ছে!"],
  saveShortBadge: ["Save {amt}", "{amt} সাশ্রয়"],
  offSuffix: ["% OFF", "% ছাড়"],
  zoomInBtn: ["2× Zoom", "২× জুম"],
  zoomOutBtn: ["Reset Zoom", "জুম রিসেট"],
  noOffersToast: ["No discounted items in catalog right now.", "এই মুহূর্তে ক্যাটালগে কোনো অফার নেই।"],
  // POS-style Add-Item Dialog strings
  qtyDialogRatePrefix: ["Rate:", "দর:"],
  qtyDialogStockPrefix: ["Stock:", "স্টক:"],
  qtyDialogUnitLabel: ["Choose Unit", "একক বেছে নিন"],
  qtyDialogTabPresets: ["Quick Presets", "দ্রুত প্রিসেট"],
  qtyDialogTabExact: ["Exact Qty / Weight", "সঠিক পরিমাণ / ওজন"],
  qtyDialogTabAmount: ["Buy by Amount (₹)", "টাকা দিয়ে ক্রয় (₹)"],
  qtyDialogExactWeightHint: ["Enter exact weight", "সঠিক ওজন লিখুন"],
  qtyDialogExactVolumeHint: ["Enter exact volume", "সঠিক পরিমাণ লিখুন"],
  qtyDialogAmountHint: ["Enter amount in Rupees (₹)", "টাকার পরিমাণ লিখুন (₹)"],
  qtyDialogAmountComputed: ["You get ≈ {qty}", "আপনি পাবেন ≈ {qty}"],
  qtyDialogQuantityLabel: ["Select Quantity", "পরিমাণ নির্বাচন করুন"],
  qtyDialogSelectedLabel: ["SELECTED QUANTITY", "নির্বাচিত পরিমাণ"],
  qtyDialogPriceLabel: ["CALCULATED PRICE", "গণনাকৃত মূল্য"],
  qtyDialogCancel: ["Cancel", "বাতিল"],
  qtyDialogAdd: ["Add to Cart", "কার্টে যোগ করুন"],
  qtyDialogUpdate: ["Update Cart", "কার্ট আপডেট করুন"],
  qtyDialogOverStock: ["Requested quantity exceeds available stock ({stock}).", "নির্বাচিত পরিমাণ উপলব্ধ স্টকের ({stock}) চেয়ে বেশি।"],
  qtyDialogOverMax: ["Maximum order limit is {max}.", "সর্বোচ্চ অর্ডার সীমা {max}।"],
  qtyDialogInvalidQty: ["Enter a quantity greater than 0.", "০-এর বেশি পরিমাণ লিখুন।"],
  qtyDialogEditHint: ["Tap quantity to edit exact weight", "সঠিক ওজন বদলাতে পরিমাণে ট্যাপ করুন"],
  favoritesOnlyLabel: ["Saved", "পছন্দ"],
  favAddAria: ["Save to favorites", "পছন্দের তালিকায় যোগ করুন"],
  favRemoveAria: ["Remove from favorites", "পছন্দের তালিকা থেকে সরান"],
  favAddedToast: ["Added to saved items", "পছন্দের তালিকায় যোগ হয়েছে"],
  favRemovedToast: ["Removed from saved items", "পছন্দের তালিকা থেকে সরানো হয়েছে"],
  emptyFavTitle: ["No saved items yet", "কোনো পছন্দের পণ্য নেই"],
  emptyFavDesc: ["Tap the heart icon on any product to save it here for quick shopping.", "দ্রুত কেনাকাটার জন্য যেকোনো পণ্যের হার্ট আইকনে ট্যাপ করে এখানে সংরক্ষণ করুন।"],
  voiceSearchAria: ["Voice search", "ভয়েস সার্চ"],
  voiceListening: ["Listening… speak product name", "শুনছি… পণ্যের নাম বলুন"],
  voiceDenied: ["Microphone permission denied. Please allow mic access or type to search.", "মাইক্রোফোন অনুমতি দেওয়া হয়নি। অনুগ্রহ করে টাইপ করে খুঁজুন।"],
  voiceNoSpeech: ["Didn't catch that. Tap the mic and try again.", "শোনা যায়নি। আবার মাইক ট্যাপ করে বলুন।"],
  recentSearchesLabel: ["Recent:", "সাম্প্রতিক:"],
  clearRecentBtn: ["Clear", "মুছুন"],
  freeDeliveryAbovePill: ["Free delivery above ₹{amt}", "₹{amt}-এর উপরে ফ্রি ডেলিভারি"],
  reorderAddedToast: ["Added {n} item(s) to cart", "কার্টে {n}টি পণ্য যোগ হয়েছে"],
  reorderPartialToast: ["Added {n} item(s) to cart ({skipped} unavailable)", "কার্টে {n}টি পণ্য যোগ হয়েছে ({skipped}টি স্টকে নেই)"],
  reorderAdjustedToast: ["Added {n} item(s) to cart (some quantities adjusted to stock)", "কার্টে {n}টি পণ্য যোগ হয়েছে (স্টক অনুযায়ী কিছু পরিমাণ সমন্বিত)"],
  reorderEmptyToast: ["Items from this order are currently out of stock.", "এই অর্ডারের পণ্যগুলো বর্তমানে স্টকে নেই।"],
  refreshCatalogBtn: ["Refresh", "রিফ্রেশ"],
  refreshingCatalogBtn: ["Refreshing…", "রিফ্রেশ হচ্ছে…"],
  catalogRefreshedToast: ["Catalog refreshed", "ক্যাটালগ রিফ্রেশ হয়েছে"]
};

export function computeOptionDiscount(product, option) {
  const effectiveMrp = option.isBase
    ? roundMoney(Number(product?.mrp) || 0)
    : roundMoney((Number(product?.mrp) || 0) * (Number(option?.qty) || 1));
  const price = roundMoney(Number(option?.price) || 0);
  const savings = effectiveMrp > price ? roundMoney(effectiveMrp - price) : 0;
  const discountPct = effectiveMrp > 0 && savings > 0
    ? Math.max(1, Math.round((savings / effectiveMrp) * 100))
    : 0;
  return { effectiveMrp, savings, discountPct };
}

export function computeCartSavings(lines, productsById) {
  let totalSavings = 0;
  for (const line of lines || []) {
    const product = productsById instanceof Map ? productsById.get(line.productId) : null;
    if (!product || !(product.mrp > 0)) continue;
    const effectiveMrp = roundMoney(product.mrp * (Number(line.unitQtyInBase) || 1));
    if (effectiveMrp > line.unitPrice) {
      totalSavings = roundMoney(totalSavings + roundMoney((effectiveMrp - line.unitPrice) * line.qty));
    }
  }
  return roundMoney(totalSavings);
}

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

