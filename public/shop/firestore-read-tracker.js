export function inferCollectionName(refOrQuery, fallback = "firestore") {
  if (typeof fallback === "string" && fallback.trim() && fallback !== "firestore") {
    return fallback.trim();
  }
  const rawPath = String(refOrQuery?.path || refOrQuery?._query?.path?.segments?.join("/") || "").trim();
  if (!rawPath) return "firestore";
  const parts = rawPath.split("/").filter(Boolean);
  if (parts.length % 2 === 0 && parts.length >= 2) {
    return parts.slice(0, -1).join("/");
  }
  return parts.join("/");
}

export function createFirestoreReadTracker({
  windowObj = typeof window !== "undefined" ? window : null,
  documentObj = typeof document !== "undefined" ? document : null,
  consoleObj = typeof console !== "undefined" ? console : null,
  getDocFn = null,
  getDocsFn = null,
  onSnapshotFn = null
} = {}) {
  let totalReads = 0;

  function isDebugEnabled() {
    try {
      const search = windowObj?.location?.search || "";
      if (!search) return false;
      return new URLSearchParams(search).get("debug") === "1";
    } catch {
      return false;
    }
  }

  function ensureDebugFooter() {
    if (!isDebugEnabled() || !documentObj?.body) return null;
    let footerEl = documentObj.getElementById("firestoreDebugReadFooter");
    if (!footerEl) {
      footerEl = documentObj.createElement("div");
      footerEl.id = "firestoreDebugReadFooter";
      footerEl.setAttribute("role", "status");
      footerEl.setAttribute("aria-live", "polite");
      footerEl.style.cssText = [
        "margin:6px auto 0",
        "font-size:11px",
        "font-weight:700",
        "color:#4b5563",
        "text-align:center",
        "font-variant-numeric:tabular-nums",
        "letter-spacing:0.01em"
      ].join(";");
      const pageFooter = documentObj.querySelector(".page-footer");
      if (pageFooter) {
        pageFooter.appendChild(footerEl);
      } else {
        documentObj.body.appendChild(footerEl);
      }
    }
    footerEl.textContent = `Reads this page: ${totalReads}`;
    return footerEl;
  }

  function recordReads(collectionName, docCount, operation = "read") {
    const cleanCount = Math.max(0, Math.round(Number(docCount) || 0));
    totalReads += cleanCount;
    if (isDebugEnabled()) {
      ensureDebugFooter();
      consoleObj?.log?.(`[Firestore Read] collection=${collectionName} docs=${cleanCount} total=${totalReads} op=${operation}`);
    }
    return totalReads;
  }

  async function trackedGetDoc(docRef, collectionLabel = "") {
    if (typeof getDocFn !== "function") throw new Error("getDoc function not configured");
    const snap = await getDocFn(docRef);
    const col = inferCollectionName(docRef, collectionLabel);
    recordReads(col, 1, "getDoc");
    return snap;
  }

  async function trackedGetDocs(queryOrColRef, collectionLabel = "") {
    if (typeof getDocsFn !== "function") throw new Error("getDocs function not configured");
    const snap = await getDocsFn(queryOrColRef);
    const docsCount = Array.isArray(snap?.docs)
      ? snap.docs.length
      : Math.max(0, Number(snap?.size) || 0);
    const col = inferCollectionName(queryOrColRef, collectionLabel);
    recordReads(col, docsCount, "getDocs");
    return snap;
  }

  function trackedOnSnapshot(refOrQuery, ...rest) {
    if (typeof onSnapshotFn !== "function") throw new Error("onSnapshot function not configured");
    let options = null;
    let onNext = null;
    let onError = null;
    let collectionLabel = "";

    const args = [...rest];
    if (args.length > 0 && typeof args[args.length - 1] === "string") {
      collectionLabel = args.pop();
    }
    if (args.length > 0 && args[0] && typeof args[0] === "object" && typeof args[0] !== "function") {
      options = args.shift();
    }
    if (args.length > 0 && typeof args[0] === "function") {
      onNext = args.shift();
    }
    if (args.length > 0 && typeof args[0] === "function") {
      onError = args.shift();
    }

    const col = inferCollectionName(refOrQuery, collectionLabel);
    let isFirst = true;

    const wrappedNext = (snap) => {
      let readCount = 0;
      if (snap && typeof snap.exists === "function") {
        readCount = 1;
      } else if (snap) {
        if (isFirst) {
          readCount = Array.isArray(snap.docs) ? snap.docs.length : (Number(snap.size) || 0);
        } else if (typeof snap.docChanges === "function") {
          readCount = snap.docChanges().length;
        } else {
          readCount = Array.isArray(snap.docs) ? snap.docs.length : (Number(snap.size) || 0);
        }
      }
      isFirst = false;
      recordReads(col, readCount, "onSnapshot");
      if (onNext) onNext(snap);
    };

    if (options) {
      return onSnapshotFn(refOrQuery, options, wrappedNext, onError);
    }
    return onSnapshotFn(refOrQuery, wrappedNext, onError);
  }

  return {
    isDebugEnabled,
    initDebugFooter: ensureDebugFooter,
    recordReads,
    trackedGetDoc,
    trackedGetDocs,
    trackedOnSnapshot,
    getPageReadCount: () => totalReads
  };
}
