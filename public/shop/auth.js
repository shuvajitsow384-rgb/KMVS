import {
  GoogleAuthProvider, browserLocalPersistence, getRedirectResult,
  onAuthStateChanged, setPersistence, signInWithPopup, signInWithRedirect, signOut
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";
import {
  collection, doc, limit, orderBy, query, where
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { auth, db } from "/shop/firebase-config.js";
import { trackedGetDoc, trackedGetDocs } from "/shop/firestore-reads.js";
import {
  classifyOrderStatusBucket,
  countMyOrdersByFilter,
  filterMyOrders,
  formatErrorDetail,
  normalizeOrderFilterKey,
  toBnDigits,
  withTimeout
} from "/shop/cart.js";

const LOAD_TIMEOUT_MS = 10000;

const AUTH_STRINGS = {
  signIn: ["Sign in", "সাইন ইন"],
  signingIn: ["Signing in…", "সাইন ইন হচ্ছে…"],
  myOrders: ["My orders", "আমার অর্ডার"],
  signOut: ["Sign out", "সাইন আউট"],
  signedOutMsg: ["Signed out", "সাইন আউট হয়েছে"],
  signInError: ["Could not sign in with Google. Please try again.", "গুগল দিয়ে সাইন ইন করা যায়নি। আবার চেষ্টা করুন।"],
  signOutError: ["Could not sign out right now. Please try again.", "এই মুহূর্তে সাইন আউট করা যায়নি। আবার চেষ্টা করুন।"],
  popupClosed: ["Sign-in was cancelled.", "সাইন ইন বাতিল করা হয়েছে।"],
  myOrdersTitle: ["My Orders", "আমার অর্ডারসমূহ"],
  myOrdersSub: ["Showing your last 20 orders", "আপনার সর্বশেষ ২০টি অর্ডার"],
  myOrdersLoading: ["Loading your orders…", "আপনার অর্ডার লোড হচ্ছে…"],
  myOrdersEmptyTitle: ["No orders yet", "এখনও কোনো অর্ডার নেই"],
  myOrdersEmptyDesc: ["Orders you place will appear here for easy tracking.", "আপনি অর্ডার করলে সহজে ট্র্যাক করার জন্য এখানে দেখাবে।"],
  myOrdersFilterEmptyPendingTitle: ["No pending orders", "কোনো অপেক্ষমাণ অর্ডার নেই"],
  myOrdersFilterEmptyPendingDesc: ["You have no pending orders waiting for confirmation.", "নিশ্চিতকরণের অপেক্ষায় কোনো অর্ডার নেই।"],
  myOrdersFilterEmptyProgressTitle: ["No orders in progress", "কোনো চলমান অর্ডার নেই"],
  myOrdersFilterEmptyProgressDesc: ["Orders being packed or delivered will appear here.", "প্যাকিং বা ডেলিভারির পথে থাকা অর্ডার এখানে দেখাবে।"],
  myOrdersFilterEmptyCompletedTitle: ["No completed orders", "কোনো সম্পন্ন অর্ডার নেই"],
  myOrdersFilterEmptyCompletedDesc: ["Your delivered or completed orders will appear here.", "সম্পন্ন বা ডেলিভারি হওয়া অর্ডার এখানে দেখাবে।"],
  myOrdersShowAll: ["Show all orders", "সব অর্ডার দেখুন"],
  filterAll: ["All", "সব"],
  filterPending: ["Pending", "অপেক্ষমাণ"],
  filterInProgress: ["In Progress", "চলমান"],
  filterCompleted: ["Completed", "সম্পন্ন"],
  myOrdersErr: ["Could not load your orders right now.", "এই মুহূর্তে আপনার অর্ডার লোড করা যায়নি।"],
  myOrdersSignInPrompt: ["Please sign in to view your orders.", "আপনার অর্ডার দেখতে অনুগ্রহ করে সাইন ইন করুন।"],
  retryBtn: ["Retry", "আবার চেষ্টা করুন"],
  trackBtn: ["Track", "ট্র্যাক"],
  technicalDetails: ["Technical details", "প্রযুক্তিগত বিবরণ"],
  statusPlaced: ["Placed", "অর্ডার হয়েছে"],
  statusConfirmed: ["Confirmed", "নিশ্চিত হয়েছে"],
  statusReady: ["Ready", "প্রস্তুত"],
  statusOutForDelivery: ["Out for delivery", "ডেলিভারির পথে"],
  statusCompleted: ["Completed", "সম্পন্ন"],
  statusCancelled: ["Cancelled", "বাতিল"]
};

const POPUP_FALLBACK_CODES = new Set([
  "auth/popup-blocked",
  "auth/operation-not-supported-in-this-browser"
]);

export function getCustomerFirstName(user) {
  if (!user) return "";
  const display = String(user.displayName || "").trim();
  if (display) return display.split(/\s+/)[0];
  const email = String(user.email || "").trim();
  if (email.includes("@")) return email.split("@")[0];
  return "Account";
}

export async function initAuthSession() {
  try {
    await setPersistence(auth, browserLocalPersistence);
  } catch { /* fallback default persistence */ }
  try {
    await getRedirectResult(auth);
  } catch (err) {
    return { redirectError: err };
  }
  return { redirectError: null };
}

export async function signInWithGoogle() {
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: "select_account" });
  try {
    const cred = await signInWithPopup(auth, provider);
    return { user: cred.user, redirected: false };
  } catch (err) {
    const code = String(err?.code || "");
    if (POPUP_FALLBACK_CODES.has(code)) {
      await signInWithRedirect(auth, provider);
      return { user: null, redirected: true };
    }
    throw err;
  }
}

export async function signOutCustomer() {
  await signOut(auth);
}

export function subscribeAuth(callback) {
  return onAuthStateChanged(auth, callback);
}

export async function fetchCustomerAccountProfile(uid) {
  if (!uid) return null;
  const snap = await withTimeout(trackedGetDoc(doc(db, "customer_accounts", uid), "customer_accounts"), LOAD_TIMEOUT_MS, "Customer profile");
  if (!snap.exists()) return null;
  const d = snap.data() || {};
  return {
    name: String(d.name || "").trim(),
    phone: String(d.phone || "").trim(),
    address: String(d.address || "").trim(),
    email: String(d.email || "").trim(),
    linkedCustomerId: String(d.linkedCustomerId || "").trim(),
    khataStatus: String(d.khataStatus || "").trim()
  };
}

function mapOrderStatusBadge(rawStatus, orderType, lang) {
  const s = String(rawStatus || "").trim().toUpperCase();
  const bucket = classifyOrderStatusBucket(s);
  const isBn = lang === "bn";
  const pick = (key) => AUTH_STRINGS[key][isBn ? 1 : 0];
  if (bucket === "CANCELLED") return { label: pick("statusCancelled"), cls: "badge-cancelled" };
  if (bucket === "COMPLETED") return { label: pick("statusCompleted"), cls: "badge-completed" };
  if (bucket === "IN_PROGRESS") {
    if (s === "OUT_FOR_DELIVERY") return { label: pick("statusOutForDelivery"), cls: "badge-progress" };
    if (s === "READY" || s === "READY_FOR_PICKUP") {
      const isDeliv = String(orderType || "").toUpperCase().includes("DELIV");
      return { label: pick(isDeliv ? "statusOutForDelivery" : "statusReady"), cls: "badge-progress" };
    }
    return { label: pick("statusConfirmed"), cls: "badge-progress" };
  }
  return { label: pick("statusPlaced"), cls: "badge-placed" };
}

function makeEl(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
}

export function createAuthUiController({ getLang, onAuthChanged, onBeforeRedirect, onOpenOrdersTab, onToast, onError }) {
  const $ = (id) => document.getElementById(id);
  const tr = (key) => (AUTH_STRINGS[key] ? AUTH_STRINGS[key][getLang() === "bn" ? 1 : 0] : key);
  const fmtDigits = (v) => (getLang() === "bn" ? toBnDigits(v) : String(v));

  let currentUser = auth.currentUser;
  let signingIn = false;
  let menuOpen = false;
  let cachedOrders = [];
  let activeOrderFilter = "ALL";
  let ordersLoaded = false;

  const FILTER_BUTTON_MAP = [
    { id: "myOrdersFilterAll", key: "ALL", labelKey: "filterAll" },
    { id: "myOrdersFilterPending", key: "PENDING", labelKey: "filterPending" },
    { id: "myOrdersFilterInProgress", key: "IN_PROGRESS", labelKey: "filterInProgress" },
    { id: "myOrdersFilterCompleted", key: "COMPLETED", labelKey: "filterCompleted" }
  ];

  function reportError(friendlyMsg, err) {
    if (typeof onError === "function") onError(friendlyMsg, err);
    else onToast(friendlyMsg);
  }

  function setMenuOpen(open) {
    menuOpen = Boolean(open && currentUser);
    $("accountMenu")?.classList.toggle("hidden", !menuOpen);
    $("accountBtn")?.setAttribute("aria-expanded", String(menuOpen));
  }

  function renderAuthHeader() {
    const signInBtn = $("headerSignInBtn");
    const menuWrap = $("accountMenuWrap");
    if (!signInBtn || !menuWrap) return;

    if (currentUser) {
      signInBtn.classList.add("hidden");
      menuWrap.classList.remove("hidden");
      $("accountNameLabel").textContent = getCustomerFirstName(currentUser);
      $("menuMyOrdersBtn").textContent = tr("myOrders");
      $("menuSignOutBtn").textContent = tr("signOut");
    } else {
      setMenuOpen(false);
      menuWrap.classList.add("hidden");
      signInBtn.classList.remove("hidden");
      signInBtn.disabled = signingIn;
      signInBtn.textContent = signingIn ? tr("signingIn") : tr("signIn");
    }
  }

  function renderMyOrdersFilterBar() {
    const filterBar = $("myOrdersFilterBar");
    if (!filterBar) return;
    const hasOrders = ordersLoaded && cachedOrders.length > 0;
    filterBar.classList.toggle("hidden", !hasOrders);
    if (!hasOrders) return;

    const counts = countMyOrdersByFilter(cachedOrders);
    for (const item of FILTER_BUTTON_MAP) {
      const btn = $(item.id);
      if (!btn) continue;
      const isSelected = activeOrderFilter === item.key;
      btn.classList.toggle("active", isSelected);
      btn.setAttribute("aria-selected", String(isSelected));
      const labelEl = btn.querySelector(".order-filter-label");
      const countEl = btn.querySelector(".order-filter-count");
      if (labelEl) labelEl.textContent = tr(item.labelKey);
      if (countEl) countEl.textContent = fmtDigits(counts[item.key] || 0);
    }
  }

  function updateEmptyOrdersCopy() {
    const showAllBtn = $("myOrdersShowAllBtn");
    if (cachedOrders.length === 0 || activeOrderFilter === "ALL") {
      $("myOrdersEmptyTitle").textContent = tr("myOrdersEmptyTitle");
      $("myOrdersEmptyDesc").textContent = tr("myOrdersEmptyDesc");
      showAllBtn?.classList.add("hidden");
    } else if (activeOrderFilter === "PENDING") {
      $("myOrdersEmptyTitle").textContent = tr("myOrdersFilterEmptyPendingTitle");
      $("myOrdersEmptyDesc").textContent = tr("myOrdersFilterEmptyPendingDesc");
      if (showAllBtn) {
        showAllBtn.textContent = tr("myOrdersShowAll");
        showAllBtn.classList.remove("hidden");
      }
    } else if (activeOrderFilter === "IN_PROGRESS") {
      $("myOrdersEmptyTitle").textContent = tr("myOrdersFilterEmptyProgressTitle");
      $("myOrdersEmptyDesc").textContent = tr("myOrdersFilterEmptyProgressDesc");
      if (showAllBtn) {
        showAllBtn.textContent = tr("myOrdersShowAll");
        showAllBtn.classList.remove("hidden");
      }
    } else {
      $("myOrdersEmptyTitle").textContent = tr("myOrdersFilterEmptyCompletedTitle");
      $("myOrdersEmptyDesc").textContent = tr("myOrdersFilterEmptyCompletedDesc");
      if (showAllBtn) {
        showAllBtn.textContent = tr("myOrdersShowAll");
        showAllBtn.classList.remove("hidden");
      }
    }
  }

  function renderMyOrdersList() {
    const listEl = $("myOrdersList");
    const emptyEl = $("myOrdersEmpty");
    if (!listEl || !emptyEl) return;

    renderMyOrdersFilterBar();

    if (!ordersLoaded) return;

    const filtered = filterMyOrders(cachedOrders, activeOrderFilter);
    if (filtered.length === 0) {
      listEl.classList.add("hidden");
      listEl.replaceChildren();
      updateEmptyOrdersCopy();
      emptyEl.classList.remove("hidden");
      return;
    }

    emptyEl.classList.add("hidden");
    const frag = document.createDocumentFragment();
    for (const item of filtered) {
      const badge = mapOrderStatusBadge(item.status, item.orderType, getLang());
      const li = makeEl("li", "my-order-card");
      const top = makeEl("div", "my-order-top");
      top.append(
        makeEl("strong", "my-order-num", `#${item.orderNumber}`),
        makeEl("span", `order-status-pill ${badge.cls}`, badge.label)
      );

      const dateStr = item.createdMs > 0
        ? fmtDigits(new Date(item.createdMs).toLocaleString("en-IN", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hour12: true }))
        : "—";
      const totalStr = `₹${fmtDigits(item.total.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 }))}`;

      const bottom = makeEl("div", "my-order-bottom");
      const metaCol = makeEl("div", "my-order-meta");
      metaCol.append(makeEl("div", "my-order-date", dateStr), makeEl("div", "my-order-total", totalStr));
      if (item.discountAmount > 0.005) {
        const discStr = `₹${fmtDigits(item.discountAmount.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 }))}`;
        const discLine = makeEl(
          "div",
          "my-order-discount",
          getLang() === "bn" ? `ছাড় -${discStr}` : `Discount -${discStr}`
        );
        discLine.style.fontSize = "11.5px";
        discLine.style.color = "#15803d";
        discLine.style.fontWeight = "600";
        metaCol.append(discLine);
      }

      const trackLink = makeEl("a", "m3-btn m3-btn-tonal my-order-track-btn", tr("trackBtn"));
      trackLink.href = `/shop/track.html?id=${encodeURIComponent(item.orderNumber)}`;

      bottom.append(metaCol, trackLink);
      li.append(top, bottom);
      frag.appendChild(li);
    }
    listEl.replaceChildren(frag);
    listEl.classList.remove("hidden");
  }

  function setOrdersFilter(filterKey) {
    activeOrderFilter = normalizeOrderFilterKey(filterKey);
    renderMyOrdersList();
  }

  function renderMyOrdersI18n() {
    if (!$("myOrdersModalBackdrop")) return;
    $("myOrdersTitle").textContent = tr("myOrdersTitle");
    $("myOrdersSub").textContent = tr("myOrdersSub");
    $("myOrdersLoadingText").textContent = tr("myOrdersLoading");
    $("myOrdersRetryBtn").textContent = tr("retryBtn");
    $("myOrdersTechSummary").textContent = tr("technicalDetails");
    renderMyOrdersFilterBar();
    updateEmptyOrdersCopy();
    if (ordersLoaded) renderMyOrdersList();
  }

  async function triggerSignIn(reasonIntent = "") {
    if (currentUser) return currentUser;
    if (signingIn) return null;
    signingIn = true;
    renderAuthHeader();
    try {
      if (typeof onBeforeRedirect === "function" && reasonIntent) {
        onBeforeRedirect(reasonIntent);
      }
      const res = await signInWithGoogle();
      if (res.redirected) return null;
      return res.user;
    } catch (err) {
      const code = String(err?.code || "");
      if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") {
        onToast(tr("popupClosed"));
      } else {
        reportError(tr("signInError"), err);
      }
      return null;
    } finally {
      signingIn = false;
      renderAuthHeader();
    }
  }

  async function handleSignOutClick() {
    setMenuOpen(false);
    try {
      await signOutCustomer();
      onToast(tr("signedOutMsg"));
    } catch (err) {
      reportError(tr("signOutError"), err);
    }
  }

  async function openMyOrdersModal() {
    setMenuOpen(false);
    if (!currentUser) {
      onToast(tr("myOrdersSignInPrompt"));
      return;
    }
    const backdrop = $("myOrdersModalBackdrop");
    const loadingEl = $("myOrdersLoading");
    const errEl = $("myOrdersErrorBox");
    const emptyEl = $("myOrdersEmpty");
    const listEl = $("myOrdersList");

    cachedOrders = [];
    ordersLoaded = false;
    activeOrderFilter = "ALL";
    renderMyOrdersI18n();
    backdrop.classList.remove("hidden");
    document.body.style.overflow = "hidden";
    loadingEl.classList.remove("hidden");
    errEl.classList.add("hidden");
    emptyEl.classList.add("hidden");
    listEl.classList.add("hidden");
    listEl.replaceChildren();

    try {
      let snap;
      try {
        const q = query(
          collection(db, "orders"),
          where("customerId", "==", currentUser.uid),
          orderBy("createdAt", "desc"),
          limit(20)
        );
        snap = await withTimeout(trackedGetDocs(q, "orders"), LOAD_TIMEOUT_MS, "My orders query");
      } catch (qErr) {
        const code = String(qErr?.code || "").toLowerCase();
        const msg = String(qErr?.message || "").toLowerCase();
        if (code.includes("failed-precondition") || msg.includes("index")) {
          const fallbackQ = query(
            collection(db, "orders"),
            where("customerId", "==", currentUser.uid),
            limit(50)
          );
          snap = await withTimeout(trackedGetDocs(fallbackQ, "orders"), LOAD_TIMEOUT_MS, "My orders fallback query");
        } else {
          throw qErr;
        }
      }
      loadingEl.classList.add("hidden");
      ordersLoaded = true;

      if (snap.empty) {
        renderMyOrdersList();
        return;
      }

      cachedOrders = snap.docs.map((docSnap) => {
        const d = docSnap.data() || {};
        const subtotal = Number.isFinite(Number(d.totalAmount)) ? Number(d.totalAmount) : 0;
        const discountAmount = Number.isFinite(Number(d.discountAmount)) ? Math.max(0, Number(d.discountAmount)) : 0;
        const finalTotal = Number.isFinite(Number(d.finalTotal)) && Number(d.finalTotal) > 0
          ? Number(d.finalTotal)
          : Math.max(0, subtotal - discountAmount);
        return {
          orderNumber: String(d.orderNumber || docSnap.id).trim(),
          createdMs: typeof d.createdAt === "number" ? d.createdAt : 0,
          total: finalTotal,
          subtotal,
          discountAmount,
          status: String(d.status || "PENDING"),
          orderType: String(d.orderType || "PICKUP")
        };
      }).sort((a, b) => (b.createdMs || 0) - (a.createdMs || 0)).slice(0, 20);
      renderMyOrdersList();
    } catch (err) {
      loadingEl.classList.add("hidden");
      ordersLoaded = false;
      renderMyOrdersFilterBar();
      const detail = formatErrorDetail(err);
      $("myOrdersErrorMsg").textContent = tr("myOrdersErr");
      $("myOrdersTechText").textContent = detail;
      $("myOrdersTechDetails").classList.toggle("hidden", !detail);
      errEl.classList.remove("hidden");
    }
  }

  function closeMyOrdersModal() {
    $("myOrdersModalBackdrop")?.classList.add("hidden");
    document.body.style.overflow = "";
  }

  function bindEvents() {
    $("headerSignInBtn")?.addEventListener("click", async () => {
      try {
        await triggerSignIn("");
      } catch (err) {
        reportError(tr("signInError"), err);
      }
    });
    $("accountBtn")?.addEventListener("click", (e) => {
      try {
        e.stopPropagation();
        setMenuOpen(!menuOpen);
      } catch (err) {
        reportError(tr("signInError"), err);
      }
    });
    $("menuMyOrdersBtn")?.addEventListener("click", async () => {
      try {
        setMenuOpen(false);
        if (typeof onOpenOrdersTab === "function") {
          onOpenOrdersTab();
          return;
        }
        await openMyOrdersModal();
      } catch (err) {
        reportError(tr("myOrdersErr"), err);
      }
    });
    $("myOrdersRetryBtn")?.addEventListener("click", async () => {
      try {
        await openMyOrdersModal();
      } catch (err) {
        reportError(tr("myOrdersErr"), err);
      }
    });
    for (const item of FILTER_BUTTON_MAP) {
      $(item.id)?.addEventListener("click", () => {
        setOrdersFilter(item.key);
      });
    }
    $("myOrdersShowAllBtn")?.addEventListener("click", () => {
      setOrdersFilter("ALL");
    });
    $("menuSignOutBtn")?.addEventListener("click", async () => {
      await handleSignOutClick();
    });
    $("closeMyOrdersBtn")?.addEventListener("click", () => {
      try {
        closeMyOrdersModal();
      } catch (err) {
        reportError(tr("myOrdersErr"), err);
      }
    });
    $("myOrdersModalBackdrop")?.addEventListener("click", (e) => {
      if (e.target === $("myOrdersModalBackdrop")) closeMyOrdersModal();
    });
    document.addEventListener("click", (e) => {
      if (menuOpen && !$("accountMenuWrap")?.contains(e.target)) setMenuOpen(false);
    });
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") {
        setMenuOpen(false);
        if (!$("myOrdersModalBackdrop")?.classList.contains("hidden")) closeMyOrdersModal();
      }
    });
  }

  bindEvents();
  const unsub = subscribeAuth((user) => {
    currentUser = user;
    renderAuthHeader();
    if (typeof onAuthChanged === "function") onAuthChanged(user);
  });

  return {
    getUser: () => currentUser,
    getSignInErrorLabel: () => tr("signInError"),
    triggerSignIn,
    openMyOrdersModal,
    refreshI18n: () => {
      renderAuthHeader();
      renderMyOrdersI18n();
    },
    destroy: unsub
  };
}
