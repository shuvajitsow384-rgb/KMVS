import { getDoc, getDocs, onSnapshot } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { createFirestoreReadTracker } from "/shop/firestore-read-tracker.js";

const defaultTracker = createFirestoreReadTracker({
  getDocFn: getDoc,
  getDocsFn: getDocs,
  onSnapshotFn: onSnapshot
});

export { createFirestoreReadTracker };
export const initReadCounterDebugFooter = () => defaultTracker.initDebugFooter();
export const getPageReadCount = () => defaultTracker.getPageReadCount();
export const trackedGetDoc = (docRef, collectionLabel = "") => defaultTracker.trackedGetDoc(docRef, collectionLabel);
export const trackedGetDocs = (queryOrColRef, collectionLabel = "") => defaultTracker.trackedGetDocs(queryOrColRef, collectionLabel);
export const trackedOnSnapshot = (refOrQuery, ...rest) => defaultTracker.trackedOnSnapshot(refOrQuery, ...rest);
