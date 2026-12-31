import test from "node:test";
import assert from "node:assert/strict";
import {
  buildRestDocumentUrl,
  decodeFirestoreDoc,
  decodeFirestoreValue,
  fetchCollectionWithRestFallback,
  fetchDocWithRestFallback,
  fetchVisibleCatalogWithRestFallback,
  isRetryableFirestoreError
} from "./firestore-rest.js";

const TEST_REST_CONFIG = {
  projectId: "kmvs-49221",
  databaseId: "(default)",
  apiKey: "test-key"
};

test("decodeFirestoreValue converts all Firestore REST v1 types to plain JS values", () => {
  assert.equal(decodeFirestoreValue({ nullValue: null }), null);
  assert.equal(decodeFirestoreValue({ booleanValue: true }), true);
  assert.equal(decodeFirestoreValue({ integerValue: "42" }), 42);
  assert.equal(decodeFirestoreValue({ doubleValue: 19.75 }), 19.75);
  assert.equal(decodeFirestoreValue({ stringValue: "Rice" }), "Rice");
  const ts = decodeFirestoreValue({ timestampValue: "2026-12-31T04:00:00Z" });
  assert.equal(ts, Date.parse("2026-12-31T04:00:00Z"));
  assert.deepEqual(
    decodeFirestoreValue({ geoPointValue: { latitude: 22.5, longitude: 88.3 } }),
    { latitude: 22.5, longitude: 88.3 }
  );
  assert.deepEqual(
    decodeFirestoreValue({
      arrayValue: {
        values: [
          { mapValue: { fields: { unit: { stringValue: "kg" }, price: { doubleValue: 62.5 } } } },
          { integerValue: "2" }
        ]
      }
    }),
    [{ unit: "kg", price: 62.5 }, 2]
  );
});

test("decodeFirestoreDoc extracts URL-decoded document ID and data snapshot methods", () => {
  const doc = decodeFirestoreDoc({
    name: "projects/kmvs-49221/databases/(default)/documents/shareLinks/tok%20123",
    fields: {
      customerId: { stringValue: "cust_1" },
      revoked: { booleanValue: false }
    }
  });
  assert.equal(doc.id, "tok 123");
  assert.equal(doc.exists(), true);
  assert.deepEqual(doc.data(), { customerId: "cust_1", revoked: false });
});

test("isRetryableFirestoreError retries offline/timeout errors and skips permission-denied/not-found", () => {
  assert.equal(isRetryableFirestoreError(Object.assign(new Error("Failed to get document because the client is offline."), { code: "unavailable" })), true);
  assert.equal(isRetryableFirestoreError(new Error("Catalog query timed out after 10s")), true);
  assert.equal(isRetryableFirestoreError(new TypeError("Failed to fetch")), true);
  assert.equal(isRetryableFirestoreError(Object.assign(new Error("Missing or insufficient permissions."), { code: "permission-denied" })), false);
  assert.equal(isRetryableFirestoreError(Object.assign(new Error("Not found"), { code: "not-found" })), false);
});

test("buildRestDocumentUrl targets (default) database cleanly", () => {
  const url = buildRestDocumentUrl({
    ...TEST_REST_CONFIG,
    pathSegments: ["store_settings", "main_store_profile"]
  });
  assert.equal(
    url,
    "https://firestore.googleapis.com/v1/projects/kmvs-49221/databases/(default)/documents/store_settings/main_store_profile?key=test-key"
  );
});

test("fetchDocWithRestFallback falls back to REST when SDK is offline and handles 404 as non-existent doc", async () => {
  let sdkCalls = 0;
  let fetchCalls = 0;
  const offlineErr = Object.assign(
    new Error("Failed to get document because the client is offline."),
    { code: "unavailable" }
  );

  const found = await fetchDocWithRestFallback({
    sdkFetch: async () => {
      sdkCalls += 1;
      throw offlineErr;
    },
    restConfig: TEST_REST_CONFIG,
    pathSegments: ["shareLinks", "abc123"],
    retryDelayMs: 0,
    fetchImpl: async () => {
      fetchCalls += 1;
      return {
        ok: true,
        status: 200,
        json: async () => ({
          name: "projects/kmvs-49221/databases/(default)/documents/shareLinks/abc123",
          fields: { customerId: { stringValue: "c_42" }, customerName: { stringValue: "Aakash" } }
        })
      };
    }
  });
  assert.equal(sdkCalls, 2); // initial + 1 quick retry
  assert.equal(fetchCalls, 1);
  assert.equal(found.exists(), true);
  assert.equal(found.data().customerId, "c_42");
  assert.equal(found.source, "rest");

  const missing = await fetchDocWithRestFallback({
    sdkFetch: async () => { throw offlineErr; },
    restConfig: TEST_REST_CONFIG,
    pathSegments: ["shareLinks", "bad_tok"],
    retryDelayMs: 0,
    fetchImpl: async () => ({ ok: false, status: 404, json: async () => ({}) })
  });
  assert.equal(missing.exists(), false);
  assert.equal(missing.id, "bad_tok");

  await assert.rejects(
    () => fetchDocWithRestFallback({
      sdkFetch: async () => {
        throw Object.assign(new Error("Missing or insufficient permissions."), { code: "permission-denied" });
      },
      restConfig: TEST_REST_CONFIG,
      pathSegments: ["private_ai_config", "gemini"],
      retryDelayMs: 0,
      fetchImpl: async () => { throw new Error("REST must not be called on permission-denied"); }
    }),
    /permissions/i
  );
});

test("fetchCollectionWithRestFallback paginates nextPageToken across multiple pages", async () => {
  const seenUrls = [];
  const res = await fetchCollectionWithRestFallback({
    sdkFetch: async () => {
      throw Object.assign(new Error("client is offline"), { code: "unavailable" });
    },
    restConfig: TEST_REST_CONFIG,
    collectionPathSegments: ["customers", "c1", "public_ledger"],
    pageSize: 2,
    retryDelayMs: 0,
    fetchImpl: async (url) => {
      seenUrls.push(String(url));
      if (!String(url).includes("pageToken=")) {
        return {
          ok: true,
          status: 200,
          json: async () => ({
            documents: [
              { name: "projects/kmvs-49221/databases/(default)/documents/customers/c1/public_ledger/e1", fields: { amount: { doubleValue: 100 } } },
              { name: "projects/kmvs-49221/databases/(default)/documents/customers/c1/public_ledger/e2", fields: { amount: { doubleValue: 200 } } }
            ],
            nextPageToken: "tok_page_2"
          })
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => ({
          documents: [
            { name: "projects/kmvs-49221/databases/(default)/documents/customers/c1/public_ledger/e3", fields: { amount: { doubleValue: 50 } } }
          ]
        })
      };
    }
  });

  assert.equal(seenUrls.length, 2);
  assert.match(seenUrls[1], /pageToken=tok_page_2/);
  assert.equal(res.size, 3);
  assert.deepEqual(res.docs.map((d) => d.id), ["e1", "e2", "e3"]);
});

test("fetchVisibleCatalogWithRestFallback runs structured query and paginates offsets", async () => {
  const seenOffsets = [];
  const res = await fetchVisibleCatalogWithRestFallback({
    sdkFetch: async () => {
      throw new Error("Catalog query timed out after 10s");
    },
    restConfig: TEST_REST_CONFIG,
    pageSize: 2,
    retryDelayMs: 0,
    fetchImpl: async (url, init) => {
      assert.match(String(url), /:runQuery\?key=test-key$/);
      const parsed = JSON.parse(init.body);
      seenOffsets.push(parsed.structuredQuery.offset);
      if (parsed.structuredQuery.offset === 0) {
        return {
          ok: true,
          status: 200,
          json: async () => ([
            { document: { name: "projects/kmvs-49221/databases/(default)/documents/public_catalog/p1", fields: { nameEn: { stringValue: "Oil" }, visible: { booleanValue: true } } } },
            { document: { name: "projects/kmvs-49221/databases/(default)/documents/public_catalog/p2", fields: { nameEn: { stringValue: "Dal" }, visible: { booleanValue: true } } } }
          ])
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => ([
          { document: { name: "projects/kmvs-49221/databases/(default)/documents/public_catalog/p3", fields: { nameEn: { stringValue: "Salt" }, visible: { booleanValue: true } } } },
          { readTime: "2026-12-31T04:00:00Z" }
        ])
      };
    }
  });

  assert.deepEqual(seenOffsets, [0, 2]);
  assert.equal(res.size, 3);
  assert.deepEqual(res.docs.map((d) => d.id), ["p1", "p2", "p3"]);
});
