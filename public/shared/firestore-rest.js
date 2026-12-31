/**
 * Shared Firestore SDK + HTTPS REST v1 resilience layer for KMVS public web pages
 * (/shop/, /khata/, /shop/track.html).
 *
 * - Tries the Firebase JS SDK first (with explicit timeout).
 * - On instant offline/unavailable errors, retries SDK once briefly.
 * - On WebChannel timeouts or repeated offline/unavailable errors, transparently
 *   falls back to official Firestore HTTPS REST v1 endpoints so public reads keep
 *   working on mobile networks that stall WebChannel streams.
 * - Pure ES module with zero external imports so it runs in browsers and Node tests.
 */

const RETRYABLE_PATTERNS = [
  "unavailable",
  "client is offline",
  "offline",
  "timed out",
  "timeout",
  "deadline-exceeded",
  "failed to fetch",
  "network",
  "internal",
  "aborted",
  "econnreset",
  "etimedout"
];

export function isRetryableFirestoreError(err) {
  if (!err) return false;
  const code = String(err.code || "").toLowerCase();
  if (code === "permission-denied" || code === "not-found" || code === "invalid-argument" || code === "unauthenticated") {
    return false;
  }
  if (code === "unavailable" || code === "deadline-exceeded" || code === "internal" || code === "cancelled") {
    return true;
  }
  const msg = String(err.message || err).toLowerCase();
  if (msg.includes("permission-denied") || msg.includes("insufficient permissions")) {
    return false;
  }
  return RETRYABLE_PATTERNS.some((p) => msg.includes(p));
}

export function withTimeoutRace(promise, ms, label = "Request") {
  let timerId = null;
  const timeoutPromise = new Promise((_, reject) => {
    timerId = setTimeout(() => {
      const err = new Error(`${label} timed out after ${Math.round(ms / 1000)}s`);
      err.code = "deadline-exceeded";
      reject(err);
    }, ms);
  });
  return Promise.race([promise, timeoutPromise]).finally(() => {
    if (timerId !== null) clearTimeout(timerId);
  });
}

export function decodeFirestoreValue(val) {
  if (!val || typeof val !== "object") return null;
  if ("nullValue" in val) return null;
  if ("booleanValue" in val) return Boolean(val.booleanValue);
  if ("integerValue" in val) {
    const n = Number(val.integerValue);
    return Number.isFinite(n) ? n : 0;
  }
  if ("doubleValue" in val) {
    const n = Number(val.doubleValue);
    return Number.isFinite(n) ? n : 0;
  }
  if ("timestampValue" in val) {
    const parsed = Date.parse(String(val.timestampValue));
    return Number.isFinite(parsed) ? parsed : String(val.timestampValue);
  }
  if ("stringValue" in val) return String(val.stringValue);
  if ("bytesValue" in val) return String(val.bytesValue);
  if ("referenceValue" in val) return String(val.referenceValue);
  if ("geoPointValue" in val && val.geoPointValue) {
    return {
      latitude: Number(val.geoPointValue.latitude) || 0,
      longitude: Number(val.geoPointValue.longitude) || 0
    };
  }
  if ("arrayValue" in val) {
    const list = val.arrayValue && Array.isArray(val.arrayValue.values) ? val.arrayValue.values : [];
    return list.map(decodeFirestoreValue);
  }
  if ("mapValue" in val) {
    const fields = (val.mapValue && val.mapValue.fields) || {};
    const out = {};
    for (const [k, v] of Object.entries(fields)) {
      out[k] = decodeFirestoreValue(v);
    }
    return out;
  }
  return null;
}

export function decodeFirestoreDoc(docJson, fallbackId = "") {
  const fullName = String(docJson?.name || "");
  const segments = fullName.split("/").filter(Boolean);
  let id = fallbackId;
  if (segments.length > 0) {
    try {
      id = decodeURIComponent(segments[segments.length - 1]);
    } catch {
      id = segments[segments.length - 1];
    }
  }
  const fields = docJson?.fields || {};
  const decoded = {};
  for (const [k, v] of Object.entries(fields)) {
    decoded[k] = decodeFirestoreValue(v);
  }
  return {
    id,
    exists: () => true,
    data: () => decoded
  };
}

export function normalizeRestHttpError(httpStatus, errorJson) {
  const statusStr = String(errorJson?.error?.status || "").toLowerCase();
  const message = String(errorJson?.error?.message || `HTTP ${httpStatus}`);
  const codeMap = {
    permission_denied: "permission-denied",
    not_found: "not-found",
    resource_exhausted: "resource-exhausted",
    unavailable: "unavailable",
    deadline_exceeded: "deadline-exceeded",
    unauthenticated: "unauthenticated",
    invalid_argument: "invalid-argument"
  };
  const err = new Error(message);
  err.code = codeMap[statusStr] || (httpStatus === 429 ? "resource-exhausted" : httpStatus === 403 ? "permission-denied" : httpStatus >= 500 ? "unavailable" : `http-${httpStatus}`);
  err.httpStatus = httpStatus;
  return err;
}

function normalizeDatabasePath(databaseId) {
  const dbId = String(databaseId || "(default)").trim() || "(default)";
  return dbId === "(default)" ? "(default)" : encodeURIComponent(dbId);
}

export function buildRestBaseUrl({ projectId, databaseId = "(default)" }) {
  return `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/databases/${normalizeDatabasePath(databaseId)}/documents`;
}

export function buildRestDocumentUrl({ projectId, databaseId = "(default)", pathSegments, apiKey }) {
  const base = buildRestBaseUrl({ projectId, databaseId });
  const encodedPath = pathSegments.map((s) => encodeURIComponent(String(s))).join("/");
  const keyParam = apiKey ? `?key=${encodeURIComponent(apiKey)}` : "";
  return `${base}/${encodedPath}${keyParam}`;
}

export async function fetchRestDocument({ projectId, databaseId = "(default)", apiKey, pathSegments, timeoutMs = 9000, fetchImpl = fetch }) {
  const url = buildRestDocumentUrl({ projectId, databaseId, pathSegments, apiKey });
  const controller = typeof AbortController === "function" ? new AbortController() : null;
  const fetchPromise = fetchImpl(url, {
    method: "GET",
    headers: { Accept: "application/json" },
    ...(controller ? { signal: controller.signal } : {})
  });
  let res;
  try {
    res = await withTimeoutRace(fetchPromise, timeoutMs, "REST document fetch");
  } catch (err) {
    controller?.abort?.();
    throw err;
  }
  const fallbackId = pathSegments[pathSegments.length - 1] || "";
  if (res.status === 404) {
    return { id: fallbackId, exists: () => false, data: () => undefined, source: "rest" };
  }
  const json = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw normalizeRestHttpError(res.status, json);
  }
  return { ...decodeFirestoreDoc(json, fallbackId), source: "rest" };
}

export async function fetchRestCollection({
  projectId,
  databaseId = "(default)",
  apiKey,
  collectionPathSegments,
  pageSize = 300,
  maxPages = 20,
  timeoutMs = 10000,
  fetchImpl = fetch
}) {
  const base = buildRestBaseUrl({ projectId, databaseId });
  const colPath = collectionPathSegments.map((s) => encodeURIComponent(String(s))).join("/");
  const docs = [];
  let pageToken = "";

  for (let page = 0; page < maxPages; page += 1) {
    const params = new URLSearchParams();
    params.set("pageSize", String(pageSize));
    if (pageToken) params.set("pageToken", pageToken);
    if (apiKey) params.set("key", apiKey);

    const url = `${base}/${colPath}?${params.toString()}`;
    const controller = typeof AbortController === "function" ? new AbortController() : null;
    let res;
    try {
      res = await withTimeoutRace(
        fetchImpl(url, {
          method: "GET",
          headers: { Accept: "application/json" },
          ...(controller ? { signal: controller.signal } : {})
        }),
        timeoutMs,
        "REST collection fetch"
      );
    } catch (err) {
      controller?.abort?.();
      throw err;
    }
    const json = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw normalizeRestHttpError(res.status, json);
    }
    const pageDocs = Array.isArray(json.documents) ? json.documents : [];
    for (const d of pageDocs) {
      docs.push(decodeFirestoreDoc(d));
    }
    pageToken = String(json.nextPageToken || "").trim();
    if (!pageToken) break;
  }

  return { docs, size: docs.length, empty: docs.length === 0, source: "rest" };
}

export async function fetchRestVisibleCatalog({
  projectId,
  databaseId = "(default)",
  apiKey,
  collectionId = "public_catalog",
  pageSize = 300,
  maxPages = 10,
  timeoutMs = 10000,
  fetchImpl = fetch
}) {
  const base = buildRestBaseUrl({ projectId, databaseId });
  const keyParam = apiKey ? `?key=${encodeURIComponent(apiKey)}` : "";
  const url = `${base}:runQuery${keyParam}`;
  const docs = [];

  for (let page = 0; page < maxPages; page += 1) {
    const body = {
      structuredQuery: {
        from: [{ collectionId }],
        where: {
          fieldFilter: {
            field: { fieldPath: "visible" },
            op: "EQUAL",
            value: { booleanValue: true }
          }
        },
        limit: pageSize,
        offset: page * pageSize
      }
    };
    const controller = typeof AbortController === "function" ? new AbortController() : null;
    let res;
    try {
      res = await withTimeoutRace(
        fetchImpl(url, {
          method: "POST",
          headers: { "Content-Type": "application/json", Accept: "application/json" },
          body: JSON.stringify(body),
          ...(controller ? { signal: controller.signal } : {})
        }),
        timeoutMs,
        "REST catalog query"
      );
    } catch (err) {
      controller?.abort?.();
      throw err;
    }
    const rows = await res.json().catch(() => []);
    if (!res.ok) {
      const errPayload = Array.isArray(rows) ? rows[0] : rows;
      throw normalizeRestHttpError(res.status, errPayload);
    }
    const list = Array.isArray(rows) ? rows : [];
    let pageCount = 0;
    for (const row of list) {
      if (row && row.document) {
        docs.push(decodeFirestoreDoc(row.document));
        pageCount += 1;
      }
    }
    if (pageCount < pageSize) break;
  }

  return { docs, size: docs.length, empty: docs.length === 0, source: "rest" };
}

function delay(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

export async function fetchDocWithRestFallback({
  sdkFetch,
  restConfig,
  pathSegments,
  label = "Document query",
  sdkTimeoutMs = 7000,
  restTimeoutMs = 9000,
  retryDelayMs = 350,
  fetchImpl = fetch
}) {
  const startedAt = Date.now();
  let lastErr = null;
  try {
    return await withTimeoutRace(sdkFetch(), sdkTimeoutMs, label);
  } catch (err) {
    lastErr = err;
    if (!isRetryableFirestoreError(err)) throw err;
    // If SDK failed quickly (<1.5s, e.g. transient offline blip), try one quick SDK retry
    if (Date.now() - startedAt < 1500) {
      try {
        await delay(retryDelayMs);
        return await withTimeoutRace(sdkFetch(), Math.min(sdkTimeoutMs, 5000), label);
      } catch (retryErr) {
        lastErr = retryErr;
        if (!isRetryableFirestoreError(retryErr)) throw retryErr;
      }
    }
  }
  try {
    return await fetchRestDocument({
      ...restConfig,
      pathSegments,
      timeoutMs: restTimeoutMs,
      fetchImpl
    });
  } catch (restErr) {
    if (lastErr && restErr && !restErr.cause) {
      const combined = new Error(`${lastErr.message || lastErr} | REST fallback: ${restErr.message || restErr}`);
      combined.code = restErr.code || lastErr.code || "unavailable";
      throw combined;
    }
    throw restErr || lastErr;
  }
}

export async function fetchCollectionWithRestFallback({
  sdkFetch,
  restConfig,
  collectionPathSegments,
  label = "Collection query",
  sdkTimeoutMs = 8000,
  restTimeoutMs = 10000,
  pageSize = 300,
  maxPages = 20,
  retryDelayMs = 350,
  fetchImpl = fetch
}) {
  const startedAt = Date.now();
  let lastErr = null;
  try {
    return await withTimeoutRace(sdkFetch(), sdkTimeoutMs, label);
  } catch (err) {
    lastErr = err;
    if (!isRetryableFirestoreError(err)) throw err;
    if (Date.now() - startedAt < 1500) {
      try {
        await delay(retryDelayMs);
        return await withTimeoutRace(sdkFetch(), Math.min(sdkTimeoutMs, 5000), label);
      } catch (retryErr) {
        lastErr = retryErr;
        if (!isRetryableFirestoreError(retryErr)) throw retryErr;
      }
    }
  }
  try {
    return await fetchRestCollection({
      ...restConfig,
      collectionPathSegments,
      pageSize,
      maxPages,
      timeoutMs: restTimeoutMs,
      fetchImpl
    });
  } catch (restErr) {
    if (lastErr && restErr) {
      const combined = new Error(`${lastErr.message || lastErr} | REST fallback: ${restErr.message || restErr}`);
      combined.code = restErr.code || lastErr.code || "unavailable";
      throw combined;
    }
    throw restErr || lastErr;
  }
}

export async function fetchVisibleCatalogWithRestFallback({
  sdkFetch,
  restConfig,
  label = "Catalog query",
  sdkTimeoutMs = 8000,
  restTimeoutMs = 10000,
  pageSize = 300,
  maxPages = 10,
  retryDelayMs = 350,
  fetchImpl = fetch
}) {
  const startedAt = Date.now();
  let lastErr = null;
  try {
    return await withTimeoutRace(sdkFetch(), sdkTimeoutMs, label);
  } catch (err) {
    lastErr = err;
    if (!isRetryableFirestoreError(err)) throw err;
    if (Date.now() - startedAt < 1500) {
      try {
        await delay(retryDelayMs);
        return await withTimeoutRace(sdkFetch(), Math.min(sdkTimeoutMs, 5000), label);
      } catch (retryErr) {
        lastErr = retryErr;
        if (!isRetryableFirestoreError(retryErr)) throw retryErr;
      }
    }
  }
  try {
    return await fetchRestVisibleCatalog({
      ...restConfig,
      pageSize,
      maxPages,
      timeoutMs: restTimeoutMs,
      fetchImpl
    });
  } catch (restErr) {
    if (lastErr && restErr) {
      const combined = new Error(`${lastErr.message || lastErr} | REST fallback: ${restErr.message || restErr}`);
      combined.code = restErr.code || lastErr.code || "unavailable";
      throw combined;
    }
    throw restErr || lastErr;
  }
}
