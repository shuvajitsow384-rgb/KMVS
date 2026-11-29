import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import { getAuth } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";
import { getFirestore } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";

export const firebaseConfig = {
  apiKey: "AIzaSyBAosds2TEP2-aHifp7t2E4YWq8roYWzTQ",
  authDomain: "amar-dukan-test.firebaseapp.com",
  projectId: "amar-dukan-test",
  storageBucket: "amar-dukan-test.firebasestorage.app",
  messagingSenderId: "483129391335",
  appId: "1:483129391335:web:d52384dfced7ac346dca42"
};

export const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const db = getFirestore(app);

