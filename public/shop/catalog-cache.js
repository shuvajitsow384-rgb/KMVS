/**
 * Hybrid IndexedDB + localStorage Stale-While-Revalidate (SWR) cache for `public_catalog`.
 * - IndexedDB stores the full 455+ product catalog (with thumbnails) off the main thread.
 * - `loadCatalogCacheAsync` returns cached products IMMEDIATELY (even if older than 10 min)
 *   along with `isFresh` so the UI renders in ~0ms and silently refreshes stale data in background.
 * - Preserves synchronous `localStorage` exports for backward compatibility and unit tests.
 */

export const CATALOG_CACHE_TTL_MS = 10 * 60 * 1000;
const CACHE_KEY_PREFIX = "kmvs_shop_catalog_cache_v3_";
const CACHE_SCHEMA_VERSION = 3;
const LEGACY_KEYS = ["kmvs_shop_catalog_cache_v2", "kmvs_shop_catalog_v1"];

const IDB_NAME = "kmvs_catalog_idb_v1";
const IDB_STORE = "catalog_entries";
const IDB_VERSION = 1;
const IDB_TIMEOUT_MS = 1200;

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

function validateParsedRecord(parsed, namespaceKey) {
  if (
    !parsed ||
    parsed.schemaVersion !== CACHE_SCHEMA_VERSION ||
    parsed.namespaceKey !== namespaceKey ||
    !Array.isArray(parsed.products) ||
    !Number.isFinite(Number(parsed.savedAtMs))
  ) {
    return null;
  }
  return {
    products: parsed.products,
    savedAtMs: Number(parsed.savedAtMs)
  };
}

function loadLocalCatalogRecordRaw(namespaceKey, customStorage = null) {
  const storage = resolveStorage(customStorage);
  if (!storage) return null;
  try {
    const raw = storage.getItem(getCatalogCacheKey(namespaceKey));
    if (!raw) return null;
    return validateParsedRecord(JSON.parse(raw), namespaceKey);
  } catch {
    return null;
  }
}

export function clearLocalCatalogCache(namespaceKey, customStorage = null) {
  const storage = resolveStorage(customStorage);
  if (!storage) return;
  try {
    storage.removeItem(getCatalogCacheKey(namespaceKey));
  } catch { /* ignore storage restrictions */ }
}

export function loadLocalCatalogCache(namespaceKey, nowMs = Date.now(), customStorage = null) {
  const rec = loadLocalCatalogRecordRaw(namespaceKey, customStorage);
  if (!rec) return null;
  const ageMs = nowMs - rec.savedAtMs;
  if (ageMs < 0 || ageMs >= CATALOG_CACHE_TTL_MS) {
    return null;
  }
  return rec;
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

/* ---------- IndexedDB Async SWR Layer ---------- */
let idbPromise = null;

function withTimeout(promise, ms) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error("IndexedDB timeout")), ms);
    promise.then(
      (v) => { clearTimeout(timer); resolve(v); },
      (e) => { clearTimeout(timer); reject(e); }
    );
  });
}

function openCatalogIdb() {
  if (typeof indexedDB === "undefined" || !indexedDB) return Promise.resolve(null);
  if (idbPromise) return idbPromise;
  idbPromise = withTimeout(
    new Promise((resolve, reject) => {
      try {
        const req = indexedDB.open(IDB_NAME, IDB_VERSION);
        req.onupgradeneeded = () => {
          const db = req.result;
          if (!db.objectStoreNames.contains(IDB_STORE)) {
            db.createObjectStore(IDB_STORE);
          }
        };
        req.onsuccess = () => resolve(req.result);
        req.onerror = () => reject(req.error || new Error("IDB open failed"));
        req.onblocked = () => reject(new Error("IDB blocked"));
      } catch (err) {
        reject(err);
      }
    }),
    IDB_TIMEOUT_MS
  ).catch(() => {
    idbPromise = null;
    return null;
  });
  return idbPromise;
}

async function idbGet(key) {
  const db = await openCatalogIdb();
  if (!db) return null;
  return await withTimeout(
    new Promise((resolve, reject) => {
      try {
        const tx = db.transaction(IDB_STORE, "readonly");
        const req = tx.objectStore(IDB_STORE).get(key);
        req.onsuccess = () => resolve(req.result || null);
        req.onerror = () => reject(req.error || new Error("IDB get failed"));
      } catch (err) {
        reject(err);
      }
    }),
    IDB_TIMEOUT_MS
  ).catch(() => null);
}

async function idbPut(key, value) {
  const db = await openCatalogIdb();
  if (!db) return false;
  return await withTimeout(
    new Promise((resolve, reject) => {
      try {
        const tx = db.transaction(IDB_STORE, "readwrite");
        tx.objectStore(IDB_STORE).put(value, key);
        tx.oncomplete = () => resolve(true);
        tx.onerror = () => reject(tx.error || new Error("IDB put failed"));
        tx.onabort = () => reject(tx.error || new Error("IDB put aborted"));
      } catch (err) {
        reject(err);
      }
    }),
    IDB_TIMEOUT_MS
  ).catch(() => false);
}

async function idbDelete(key) {
  const db = await openCatalogIdb();
  if (!db) return false;
  return await withTimeout(
    new Promise((resolve) => {
      try {
        const tx = db.transaction(IDB_STORE, "readwrite");
        tx.objectStore(IDB_STORE).delete(key);
        tx.oncomplete = () => resolve(true);
        tx.onerror = () => resolve(false);
      } catch {
        resolve(false);
      }
    }),
    IDB_TIMEOUT_MS
  ).catch(() => false);
}

/**
 * Stale-While-Revalidate loader: returns cached catalog immediately even if expired,
 * along with `isFresh` so callers can render at 0ms and refresh silently when stale.
 */
export async function loadCatalogCacheAsync(namespaceKey, nowMs = Date.now(), customStorage = null) {
  const key = getCatalogCacheKey(namespaceKey);
  let record = null;
  let source = "";

  if (!customStorage) {
    const idbRaw = await idbGet(key);
    const validIdb = validateParsedRecord(idbRaw, namespaceKey);
    if (validIdb && validIdb.products.length > 0) {
      record = validIdb;
      source = "idb";
    }
  }

  if (!record) {
    const localRec = loadLocalCatalogRecordRaw(namespaceKey, customStorage);
    if (localRec && localRec.products.length > 0) {
      record = localRec;
      source = "localStorage";
    }
  }

  if (!record) return null;
  const ageMs = nowMs - record.savedAtMs;
  const isFresh = ageMs >= 0 && ageMs < CATALOG_CACHE_TTL_MS;
  return {
    products: record.products,
    savedAtMs: record.savedAtMs,
    ageMs,
    isFresh,
    source
  };
}

export async function saveCatalogCacheAsync(namespaceKey, products, nowMs = Date.now(), customStorage = null) {
  if (!Array.isArray(products)) return false;
  const key = getCatalogCacheKey(namespaceKey);
  const cleanSavedAt = Number.isFinite(Number(nowMs)) ? Number(nowMs) : Date.now();
  const payload = {
    schemaVersion: CACHE_SCHEMA_VERSION,
    namespaceKey,
    savedAtMs: cleanSavedAt,
    products
  };

  let idbOk = false;
  if (!customStorage) {
    idbOk = await idbPut(key, payload);
  }
  const localOk = saveLocalCatalogCache(namespaceKey, products, cleanSavedAt, customStorage);
  return idbOk || localOk;
}

export async function clearCatalogCacheAsync(namespaceKey, customStorage = null) {
  clearLocalCatalogCache(namespaceKey, customStorage);
  if (!customStorage) {
    await idbDelete(getCatalogCacheKey(namespaceKey));
  }
}

export async function patchCatalogCacheAsync(namespaceKey, upserts = [], removeIds = [], nowMs = Date.now(), customStorage = null) {
  const existing = await loadCatalogCacheAsync(namespaceKey, nowMs, customStorage);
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
  return await saveCatalogCacheAsync(namespaceKey, [...byId.values()], existing.savedAtMs, customStorage);
}
