/**
 * Lightweight IndexedDB cache for `public_catalog` so returning visitors see
 * the full catalog instantly with minimal Firestore reads (delta sync via `updatedAt`).
 * Strictly avoids async Promise executors — every IndexedDB request resolves via
 * onsuccess/onerror callbacks inside synchronous Promise executors.
 */

const DB_NAME = "kmvs_shop_catalog_cache_v1";
const DB_VERSION = 1;
const STORE_PRODUCTS = "products";
const STORE_META = "meta";
const META_KEY = "catalog_sync_meta";
const CACHE_SCHEMA_VERSION = 2;

let dbOpenPromise = null;

function isIndexedDbAvailable() {
  try {
    return typeof window !== "undefined" && "indexedDB" in window && Boolean(window.indexedDB);
  } catch {
    return false;
  }
}

function openCatalogDb() {
  if (!isIndexedDbAvailable()) return Promise.resolve(null);
  if (dbOpenPromise) return dbOpenPromise;

  dbOpenPromise = new Promise((resolve) => {
    try {
      const req = window.indexedDB.open(DB_NAME, DB_VERSION);
      req.onupgradeneeded = (event) => {
        const db = event.target.result;
        if (!db.objectStoreNames.contains(STORE_PRODUCTS)) {
          db.createObjectStore(STORE_PRODUCTS, { keyPath: "id" });
        }
        if (!db.objectStoreNames.contains(STORE_META)) {
          db.createObjectStore(STORE_META, { keyPath: "key" });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => {
        dbOpenPromise = null;
        resolve(null);
      };
      req.onblocked = () => {
        dbOpenPromise = null;
        resolve(null);
      };
    } catch {
      dbOpenPromise = null;
      resolve(null);
    }
  });
  return dbOpenPromise;
}

function readAllFromStore(db, storeName) {
  return new Promise((resolve) => {
    try {
      const tx = db.transaction(storeName, "readonly");
      const req = tx.objectStore(storeName).getAll();
      req.onsuccess = () => resolve(Array.isArray(req.result) ? req.result : []);
      req.onerror = () => resolve([]);
    } catch {
      resolve([]);
    }
  });
}

function readMetaRecord(db) {
  return new Promise((resolve) => {
    try {
      const tx = db.transaction(STORE_META, "readonly");
      const req = tx.objectStore(STORE_META).get(META_KEY);
      req.onsuccess = () => resolve(req.result || null);
      req.onerror = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
}

export async function loadCachedCatalog(namespaceKey) {
  const db = await openCatalogDb();
  if (!db) return null;
  const meta = await readMetaRecord(db);
  if (
    !meta ||
    meta.schemaVersion !== CACHE_SCHEMA_VERSION ||
    meta.namespaceKey !== namespaceKey ||
    !meta.fullSyncComplete ||
    !(Number(meta.lastSyncedMs) > 0)
  ) {
    return null;
  }
  const products = await readAllFromStore(db, STORE_PRODUCTS);
  if (!products.length) return null;
  return {
    products,
    lastSyncedMs: Number(meta.lastSyncedMs) || 0,
    totalCount: Number(meta.totalCount) || products.length
  };
}

export async function replaceCachedCatalog(namespaceKey, products, lastSyncedMs) {
  const db = await openCatalogDb();
  if (!db) return false;
  return new Promise((resolve) => {
    try {
      const tx = db.transaction([STORE_PRODUCTS, STORE_META], "readwrite");
      const prodStore = tx.objectStore(STORE_PRODUCTS);
      const metaStore = tx.objectStore(STORE_META);
      prodStore.clear();
      for (const item of products) {
        if (item && item.id) prodStore.put(item);
      }
      metaStore.put({
        key: META_KEY,
        schemaVersion: CACHE_SCHEMA_VERSION,
        namespaceKey,
        fullSyncComplete: true,
        lastSyncedMs: Number(lastSyncedMs) || Date.now(),
        totalCount: products.length,
        savedAtMs: Date.now()
      });
      tx.oncomplete = () => resolve(true);
      tx.onerror = () => resolve(false);
      tx.onabort = () => resolve(false);
    } catch {
      resolve(false);
    }
  });
}

export async function applyCatalogDeltaToCache(namespaceKey, upserts, removeIds, lastSyncedMs, totalCount) {
  const db = await openCatalogDb();
  if (!db) return false;
  return new Promise((resolve) => {
    try {
      const tx = db.transaction([STORE_PRODUCTS, STORE_META], "readwrite");
      const prodStore = tx.objectStore(STORE_PRODUCTS);
      const metaStore = tx.objectStore(STORE_META);
      for (const item of upserts) {
        if (item && item.id) prodStore.put(item);
      }
      for (const id of removeIds) {
        if (id) prodStore.delete(id);
      }
      metaStore.put({
        key: META_KEY,
        schemaVersion: CACHE_SCHEMA_VERSION,
        namespaceKey,
        fullSyncComplete: true,
        lastSyncedMs: Number(lastSyncedMs) || Date.now(),
        totalCount: Number(totalCount) || 0,
        savedAtMs: Date.now()
      });
      tx.oncomplete = () => resolve(true);
      tx.onerror = () => resolve(false);
      tx.onabort = () => resolve(false);
    } catch {
      resolve(false);
    }
  });
}
