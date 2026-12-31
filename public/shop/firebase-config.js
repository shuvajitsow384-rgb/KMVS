import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import { getAuth } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";
import { initializeFirestore } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";

export const firebaseConfig = {
  apiKey: "AIzaSyAuQmHOYA7HHSFvmSHpxCUZ3chylMr47-8",
  authDomain: "kmvs-49221.firebaseapp.com",
  projectId: "kmvs-49221",
  storageBucket: "kmvs-49221.firebasestorage.app",
  messagingSenderId: "710058333475",
  appId: "1:710058333475:android:775e96ff60c2eaae2c2896"
};

export const DATABASE_ID = "(default)";

export const restConfig = {
  projectId: firebaseConfig.projectId,
  databaseId: DATABASE_ID,
  apiKey: firebaseConfig.apiKey
};

export const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const db = initializeFirestore(app, {
  experimentalAutoDetectLongPolling: true
});
export const defaultDb = db;
