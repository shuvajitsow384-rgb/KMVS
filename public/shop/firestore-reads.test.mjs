import test from "node:test";
import assert from "node:assert/strict";
import { createFirestoreReadTracker } from "./firestore-read-tracker.js";
import {
  CATALOG_CACHE_TTL_MS,
  clearLocalCatalogCache,
  loadLocalCatalogCache,
  saveLocalCatalogCache
} from "./catalog-cache.js";

function createFakeDom(search = "") {
  const byId = new Map();
  const footerContainer = {
    children: [],
    appendChild(node) {
      this.children.push(node);
      if (node.id) byId.set(node.id, node);
    }
  };
  const body = {
    children: [],
    appendChild(node) {
      this.children.push(node);
      if (node.id) byId.set(node.id, node);
    }
  };
  const documentObj = {
    body,
    createElement(tag) {
      return {
        tagName: tag.toUpperCase(),
        id: "",
        textContent: "",
        attrs: {},
        style: { cssText: "" },
        setAttribute(k, v) { this.attrs[k] = String(v); }
      };
    },
    getElementById(id) { return byId.get(id) || null; },
    querySelector(sel) { return sel === ".page-footer" ? footerContainer : null; }
  };
  const logs = [];
  const consoleObj = { log: (msg) => logs.push(msg) };
  const windowObj = { location: { search } };
  return { windowObj, documentObj, consoleObj, footerContainer, logs };
}

function createMemoryStorage({ throwIfHuge = false } = {}) {
  const map = new Map();
  return {
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => {
      const str = String(v);
      if (throwIfHuge && str.length > 600) {
        throw new Error("QuotaExceededError");
      }
      map.set(k, str);
    },
    removeItem: (k) => { map.delete(k); }
  };
}

test("read tracker counts getDoc, getDocs, and onSnapshot reads and renders debug footer only with ?debug=1", async () => {
  const debugEnv = createFakeDom("?debug=1");
  const tracker = createFirestoreReadTracker({
    ...debugEnv,
    getDocFn: async () => ({ exists: () => true, data: () => ({ ok: true }) }),
    getDocsFn: async () => ({ docs: [{ id: "1" }, { id: "2" }, { id: "3" }], size: 3 }),
    onSnapshotFn: (_ref, next) => {
      next({ exists: () => true, data: () => ({ status: "PENDING" }) });
      next({ exists: () => true, data: () => ({ status: "CONFIRMED" }) });
      return () => {};
    }
  });

  tracker.initDebugFooter();
  assert.equal(debugEnv.footerContainer.children[0].textContent, "Reads this page: 0");

  await tracker.trackedGetDoc({ path: "store_settings/main_store_profile" });
  await tracker.trackedGetDocs({ path: "public_catalog" }, "public_catalog");
  tracker.trackedOnSnapshot({ path: "order_refs/KM-123" }, () => {}, () => {}, "order_refs");

  assert.equal(tracker.getPageReadCount(), 6);
  assert.equal(debugEnv.footerContainer.children[0].textContent, "Reads this page: 6");
  assert.equal(debugEnv.logs.length, 4);
  assert.match(debugEnv.logs[0], /collection=store_settings docs=1 total=1/);
  assert.match(debugEnv.logs[1], /collection=public_catalog docs=3 total=4/);
  assert.match(debugEnv.logs[2], /collection=order_refs docs=1 total=5/);
  assert.match(debugEnv.logs[3], /collection=order_refs docs=1 total=6/);
});

test("read tracker hides debug footer and skips console.log when ?debug=1 is absent", async () => {
  const normalEnv = createFakeDom("");
  const tracker = createFirestoreReadTracker({
    ...normalEnv,
    getDocFn: async () => ({ exists: () => true, data: () => ({}) }),
    getDocsFn: async () => ({ docs: [{ id: "a" }, { id: "b" }], size: 2 })
  });

  tracker.initDebugFooter();
  await tracker.trackedGetDoc({ path: "shareLinks/tok1" });
  await tracker.trackedGetDocs({ path: "customers/c1/public_ledger" });

  assert.equal(tracker.getPageReadCount(), 3);
  assert.equal(normalEnv.footerContainer.children.length, 0);
  assert.equal(normalEnv.logs.length, 0);
});

test("catalog cache reuses fresh localStorage data for 10 minutes, expires at 10m, and compacts large data URLs on quota error", () => {
  const ns = "kmvs-49221:ai-studio";
  const storage = createMemoryStorage();
  const t0 = 1_700_000_000_000;
  const products = [{ id: "p1", nameEn: "Rice", visible: true, imageUrl: "https://example.com/rice.jpg" }];

  assert.equal(saveLocalCatalogCache(ns, products, t0, storage), true);

  const warm = loadLocalCatalogCache(ns, t0 + 9 * 60 * 1000, storage);
  assert.ok(warm);
  assert.equal(warm.products.length, 1);
  assert.equal(warm.products[0].id, "p1");

  const expired = loadLocalCatalogCache(ns, t0 + CATALOG_CACHE_TTL_MS, storage);
  assert.equal(expired, null);

  clearLocalCatalogCache(ns, storage);
  assert.equal(loadLocalCatalogCache(ns, t0 + 1000, storage), null);

  const quotaStorage = createMemoryStorage({ throwIfHuge: true });
  const bigInline = `data:image/jpeg;base64,${"A".repeat(700)}`;
  assert.equal(saveLocalCatalogCache(ns, [{ id: "p2", visible: true, imageUrl: bigInline }], t0, quotaStorage), true);
  const compactLoaded = loadLocalCatalogCache(ns, t0 + 1000, quotaStorage);
  assert.ok(compactLoaded);
  assert.equal(compactLoaded.products[0].imageUrl, "");
});
