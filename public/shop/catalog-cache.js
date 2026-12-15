/**
 * 10-minute localStorage cache for `public_catalog`.
 * Reused across page navigations and reloads while fresh; refreshed on demand via the Refresh button.
 */

export const CATALOG_CACHE_TTL_MS = 10 * 60 * 1000;
const CACHE_KEY_PREFIX = "kmvs_shop_catalog_cache_v3_";
const CACHE_SCHEMA_VERSION = 3;
const LEGACY_KEYS = ["kmvs_shop_catalog_cache_v2", "kmvs_shop_catalog_v1"];

function resolveStorage(customStorage) {
  if (customStorage) return customStorage;
  try {
    return typeof window !== "undefined" ? window.localStorage : null;
  } catch {
    return null;
  }
}

export function getCatalogCacheKey(namespaceKey) {
  return `${CACHE_KEY_PREFIX}${String(namespaceKey || "default")}`;
}

export function clearLocalCatalogCache(namespaceKey, customStorage = null) {
  const storage = resolveStorage(customStorage);
  if (!storage) return;
  try {
    storage.removeItem(getCatalogCacheKey(namespaceKey));
  } catch { /* ignore storage restrictions */ }
}

export function loadLocalCatalogCache(namespaceKey, nowMs = Date.now(), customStorage = null) {
  const storage = resolveStorage(customStorage);
  if (!storage) return null;
  try {
    const raw = storage.getItem(getCatalogCacheKey(namespaceKey));
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    if (
      !parsed ||
      parsed.schemaVersion !== CACHE_SCHEMA_VERSION ||
      parsed.namespaceKey !== namespaceKey ||
      !Array.isArray(parsed.products) ||
      !Number.isFinite(Number(parsed.savedAtMs))
    ) {
      return null;
    }
    const ageMs = nowMs - Number(parsed.savedAtMs);
    if (ageMs < 0 || ageMs >= CATALOG_CACHE_TTL_MS) {
      return null;
    }
    return {
      products: parsed.products,
      savedAtMs: Number(parsed.savedAtMs)
    };
  } catch {
    return null;
  }
}

function buildCompactProductsFallback(products) {
  return (Array.isArray(products) ? products : []).map((p) => {
    if (!p || typeof p !== "object") return p;
    const img = String(p.imageUrl || "");
    if (img.startsWith("data:") && img.length > 512) {
      return { ...p, imageUrl: "" };
    }
    return p;
  });
}

export function saveLocalCatalogCache(namespaceKey, products, nowMs = Date.now(), customStorage = null) {
  const storage = resolveStorage(customStorage);
  if (!storage || !Array.isArray(products)) return false;
  const key = getCatalogCacheKey(namespaceKey);
  const cleanSavedAt = Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now();

  for (const k of LEGACY_KEYS) {
    try { storage.removeItem(k); } catch { /* ignore */ }
  }

  try {
    storage.setItem(
      key,
      JSON.stringify({
        schemaVersion: CACHE_SCHEMA_VERSION,
        namespaceKey,
        savedAtMs: cleanSavedAt,
        products
      })
    );
    return true;
  } catch {
    try {
      storage.setItem(
        key,
        JSON.stringify({
          schemaVersion: CACHE_SCHEMA_VERSION,
          namespaceKey,
          savedAtMs: cleanSavedAt,
          products: buildCompactProductsFallback(products)
        })
      );
      return true;
    } catch {
      return false;
    }
  }
}

export function patchLocalCatalogCache(namespaceKey, upserts = [], removeIds = [], nowMs = Date.now(), customStorage = null) {
  const existing = loadLocalCatalogCache(namespaceKey, nowMs, customStorage);
  if (!existing) return false;
  const byId = new Map();
  for (const item of existing.products) {
    if (item && item.id) byId.set(item.id, item);
  }
  for (const id of Array.isArray(removeIds) ? removeIds : []) {
    if (id) byId.delete(id);
  }
  for (const item of Array.isArray(upserts) ? upserts : []) {
    if (item && item.id && item.visible === true) byId.set(item.id, item);
    else if (item && item.id) byId.delete(item.id);
  }
  return saveLocalCatalogCache(namespaceKey, [...byId.values()], existing.savedAtMs, customStorage);
}
