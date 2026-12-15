import {
  collection, doc, orderBy, query, serverTimestamp, setDoc
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { db } from "/shop/firebase-config.js";
import { trackedGetDoc, trackedGetDocs } from "/shop/firestore-reads.js";
import { formatErrorDetail, roundMoney, toBnDigits, withTimeout } from "/shop/cart.js";
import {
  buildKhataWhatsAppSummary,
  deleteSavedAddress,
  filterKhataLedgerEntries,
  getDefaultAddressText,
  loadSavedAddresses,
  saveSavedAddresses,
  setDefaultSavedAddress,
  upsertSavedAddress
} from "/shop/shop-features.js";

const VPA_REGEX = /^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$/;
const PLACEHOLDER_VPAS = new Set([
  "kalimatastore@upi", "store@upi", "example@upi", "test@upi", "yourupi@upi"
]);
const KHATA_LOAD_TIMEOUT_MS = 10000;

const KSTR = {
  tabShop: ["Shop", "দোকান"],
  tabKhata: ["Khata", "খাতা"],
  menuMyKhata: ["My Khata", "আমার খাতা"],
  menuProfile: ["Profile", "প্রোফাইল"],
  phoneReqTitle: ["Enter your mobile number", "আপনার মোবাইল নম্বর দিন"],
  phoneReqDesc: [
    "Save your 10-digit Indian mobile number once to speed up orders and request private Khata access.",
    "দ্রুত অর্ডার এবং ব্যক্তিগত খাতা অ্যাক্সেসের জন্য আপনার ১০ সংখ্যার মোবাইল নম্বর সংরক্ষণ করুন।"
  ],
  phoneLabel: ["10-Digit Mobile Number", "১০ সংখ্যার মোবাইল নম্বর"],
  phonePh: ["e.g. 9876543210 (+91 not needed)", "যেমন 9876543210 (+91 লাগবে না)"],
  phoneSaveBtn: ["Save & Continue", "সংরক্ষণ করে এগিয়ে যান"],
  phoneSaving: ["Saving…", "সংরক্ষণ হচ্ছে…"],
  phoneErrInvalid: ["Enter a valid 10-digit Indian mobile number starting with 6–9.", "৬–৯ দিয়ে শুরু ১০ সংখ্যার সঠিক মোবাইল নম্বর দিন।"],
  phoneSavedToast: ["Mobile number saved", "মোবাইল নম্বর সংরক্ষিত হয়েছে"],
  profileTitle: ["My Profile", "আমার প্রোফাইল"],
  profileSub: ["Update your saved contact details", "আপনার সংরক্ষিত যোগাযোগের তথ্য পরিবর্তন করুন"],
  profileEmailLabel: ["Google Account", "গুগল অ্যাকাউন্ট"],
  profileNameLabel: ["Full Name", "পুরো নাম"],
  profileAddrLabel: ["Saved Address (optional)", "সংরক্ষিত ঠিকানা (ঐচ্ছিক)"],
  profileSaveBtn: ["Save Profile", "প্রোফাইল সংরক্ষণ করুন"],
  profileSavedToast: ["Profile updated", "প্রোফাইল আপডেট হয়েছে"],
  khataSignInTitle: ["Private Customer Khata", "ব্যক্তিগত গ্রাহক খাতা"],
  khataSignInDesc: [
    "Sign in with Google to check your private credit due, credit limit, and payment history approved by the store.",
    "আপনার ব্যক্তিগত বাকি, ক্রেডিট সীমা এবং পেমেন্ট ইতিহাস দেখতে গুগল দিয়ে সাইন ইন করুন।"
  ],
  khataSignInBtn: ["Sign in with Google", "গুগল দিয়ে সাইন ইন করুন"],
  reqTitle: ["Request Khata access", "খাতা অ্যাক্সেস অনুরোধ করুন"],
  reqDesc: [
    "Your credit history is private. Send a one-time request so the store can verify your mobile number and link your Khata account.",
    "আপনার বাকি হিসাব সম্পূর্ণ ব্যক্তিগত। দোকান আপনার মোবাইল নম্বর যাচাই করে খাতা লিঙ্ক করার জন্য একটি অনুরোধ পাঠান।"
  ],
  reqPhoneNote: ["Mobile number to verify:", "যাচাইয়ের জন্য মোবাইল নম্বর:"],
  reqEditPhone: ["Change", "পরিবর্তন"],
  reqBtn: ["Request Khata access", "খাতা অ্যাক্সেস চান"],
  reqSending: ["Sending request…", "অনুরোধ পাঠানো হচ্ছে…"],
  reqSentToast: ["Khata access request sent!", "খাতা অ্যাক্সেস অনুরোধ পাঠানো হয়েছে!"],
  statusPendingTitle: ["Waiting for the store to confirm", "দোকানের অনুমোদনের অপেক্ষায় আছে"],
  statusPendingDesc: [
    "We sent your request to the store. Once staff verifies your mobile number and approves, your private Khata will appear here automatically.",
    "আপনার অনুরোধ দোকানে পাঠানো হয়েছে। দোকানদার আপনার নম্বর যাচাই করে অনুমোদন করলেই এখানে আপনার খাতা দেখা যাবে।"
  ],
  statusRejectedTitle: ["Request not approved", "অনুরোধ অনুমোদিত হয়নি"],
  statusRejectedDesc: [
    "Please contact the store directly so we can verify your account.",
    "অনুগ্রহ করে দোকানে সরাসরি যোগাযোগ করুন যাতে আমরা আপনার অ্যাকাউন্ট যাচাই করতে পারি।"
  ],
  statusRevokedTitle: ["Khata access revoked", "খাতা অ্যাক্সেস বাতিল করা হয়েছে"],
  statusRevokedDesc: [
    "Online Khata access for this account has been turned off by the store. Please contact the store for help.",
    "এই অ্যাকাউন্টের অনলাইন খাতা অ্যাক্সেস দোকান থেকে বন্ধ করা হয়েছে। সহায়তার জন্য দোকানে যোগাযোগ করুন।"
  ],
  callStore: ["Call Store", "দোকানে কল করুন"],
  waStore: ["WhatsApp Store", "WhatsApp করুন"],
  summaryDue: ["Total Due", "মোট বাকি"],
  summaryAdvance: ["Advance Balance", "অগ্রিম জমা"],
  summarySettled: ["All Settled", "কোনো বাকি নেই"],
  summaryLimit: ["Credit Limit", "ক্রেডিট সীমা"],
  summaryAvail: ["Available Credit", "উপলব্ধ ক্রেডিট"],
  payNowTitle: ["Pay Due via UPI", "UPI দিয়ে বাকি পরিশোধ করুন"],
  payNowSub: ["Scan with GPay, PhonePe, or Paytm, then tap \"I've Paid\"", "GPay, PhonePe বা Paytm দিয়ে স্ক্যান করে \"পেমেন্ট করেছি\" ট্যাপ করুন"],
  copyUpiBtn: ["Copy UPI ID", "UPI আইডি কপি"],
  copiedUpiToast: ["UPI ID copied", "UPI আইডি কপি হয়েছে"],
  downloadQrBtn: ["Save QR", "QR সেভ করুন"],
  ivePaidBtn: ["I've Paid", "পেমেন্ট করেছি"],
  ledgerTitle: ["Ledger History", "লেনদেনের ইতিহাস"],
  filterAll: ["All time", "সবসময়"],
  filterMonth: ["This month", "এই মাস"],
  filter7d: ["Last 7 days", "গত ৭ দিন"],
  ledgerEmpty: ["No transactions in this period.", "এই সময়ে কোনো লেনদেন নেই।"],
  typeCredit: ["Credit Added", "বাকি যোগ"],
  typePayment: ["Payment Received", "পেমেন্ট জমা"],
  runningBal: ["Bal:", "ব্যালেন্স:"],
  billRef: ["Bill/Order:", "বিল/অর্ডার:"],
  claimTitle: ["Report UPI Payment", "UPI পেমেন্ট জানান"],
  claimSub: ["Staff will verify and update your Khata balance.", "দোকানদার যাচাই করে আপনার খাতা আপডেট করবেন।"],
  claimAmtLabel: ["Amount Paid (₹)", "পরিশোধিত টাকা (₹)"],
  claimNoteLabel: ["UPI Ref / Note (optional)", "UPI রেফারেন্স / নোট (ঐচ্ছিক)"],
  claimShotLabel: ["Payment Screenshot (optional)", "পেমেন্ট স্ক্রিনশট (ঐচ্ছিক)"],
  claimSubmitBtn: ["Submit Payment Proof", "পেমেন্ট প্রমাণ পাঠান"],
  claimSubmitting: ["Submitting…", "পাঠানো হচ্ছে…"],
  claimSuccessToast: ["Payment submitted! Store will verify shortly.", "পেমেন্ট পাঠানো হয়েছে! দোকান শীঘ্রই যাচাই করবে।"],
  claimErrAmt: ["Enter a valid payment amount greater than ₹0.", "₹০-এর বেশি সঠিক টাকা লিখুন।"],
  genericErr: ["Something went wrong. Please try again.", "কিছু সমস্যা হয়েছে। আবার চেষ্টা করুন।"],
  searchPh: ["Search items or bill number…", "পণ্য বা বিল নম্বর খুঁজুন…"],
  searchEmpty: ["No transactions match your search.", "আপনার খোঁজার সাথে কোনো লেনদেন মেলেনি।"],
  detailsShow: ["Details ▾", "বিবরণ ▾"],
  detailsHide: ["Hide details ▴", "বিবরণ লুকান ▴"],
  detailsUnavailable: ["Details not available for this entry", "এই এন্ট্রির বিস্তারিত বিবরণ উপলব্ধ নয়"],
  subtotalLbl: ["Subtotal", "মোট (ডিসকাউন্ট আগে)"],
  discountLbl: ["Discount", "ডিসকাউন্ট"],
  totalLbl: ["Total", "সর্বমোট"],
  paidNowLbl: ["Paid now", "নগদ/জমা দেওয়া হয়েছে"],
  dueAddedLbl: ["Added to due", "বাকিতে যোগ"],
  payModeLbl: ["Payment mode", "পেমেন্ট মাধ্যম"],
  noteLbl: ["Note", "নোট"],
  balFlowLbl: ["Balance", "ব্যালেন্স"],
  billPrefix: ["Bill", "বিল"],
  printStmtBtn: ["Print", "প্রিন্ট"],
  shareWaStmtBtn: ["WhatsApp", "শেয়ার"],
  stmtWindowTitle: ["Khata Statement", "খাতা স্টেটমেন্ট"],
  stmtDateCol: ["Date", "তারিখ"],
  stmtDescCol: ["Particulars", "বিবরণ"],
  stmtAmtCol: ["Amount", "টাকা"],
  stmtBalCol: ["Balance", "ব্যালেন্স"],
  stmtGeneratedOn: ["Generated on", "তৈরির সময়"],
  stmtNoPopupToast: ["Could not open print window. Please allow popups.", "প্রিন্ট উইন্ডো খোলা যায়নি। অনুগ্রহ করে পপআপ অনুমতি দিন।"],
  creditUsedLabel: ["Credit used", "ব্যবহৃত ক্রেডিট"],
  savedAddrHeading: ["Saved Addresses", "সংরক্ষিত ঠিকানা"],
  addAddrBtn: ["+ Add New", "+ নতুন যোগ"],
  addrEmptyHint: ["No saved addresses yet. Add Home or Work for 1-tap checkout.", "এখনও কোনো ঠিকানা সংরক্ষিত নেই। ১-ট্যাপ চেকআউটের জন্য ঠিকানা যোগ করুন।"],
  addrDefaultBadge: ["Default", "ডিফল্ট"],
  addrSetDefault: ["Set default", "ডিফল্ট করুন"],
  addrEdit: ["Edit", "সম্পাদনা"],
  addrDelete: ["Delete", "মুছুন"],
  addrHome: ["Home", "বাড়ি"],
  addrWork: ["Work", "অফিস"],
  addrOther: ["Other", "অন্যান্য"],
  addrDefaultCheck: ["Set as default delivery address", "ডিফল্ট ডেলিভারি ঠিকানা হিসেবে সেট করুন"],
  addrSaveBtn: ["Save Address", "ঠিকানা সংরক্ষণ"],
  addrCancelBtn: ["Cancel", "বাতিল"],
  addrMinErr: ["Please enter an address (at least 6 characters).", "অনুগ্রহ করে সঠিক ঠিকানা লিখুন (কমপক্ষে ৬ অক্ষর)।"],
  loadingLabel: ["Loading Khata…", "খাতা লোড হচ্ছে…"],
  loadErr: ["Could not load your Khata right now.", "এই মুহূর্তে আপনার খাতা লোড করা যায়নি।"],
  retryBtn: ["Retry", "আবার চেষ্টা করুন"],
  refreshBtn: ["Refresh", "রিফ্রেশ"]
};

export function normalizeIndianMobile(raw) {
  let digits = String(raw || "").replace(/\D+/g, "");
  if (digits.length === 12 && digits.startsWith("91")) digits = digits.slice(2);
  else if (digits.length === 11 && digits.startsWith("0")) digits = digits.slice(1);
  return /^[6-9]\d{9}$/.test(digits) ? digits : "";
}

function isPaymentType(typeRaw) {
  const t = String(typeRaw || "").trim().toUpperCase();
  return t.includes("PAYMENT") || t.includes("PAID") || t.includes("SETTLE") || t.includes("RECEIVED");
}

function isValidStoreVpa(vpa) {
  const clean = String(vpa || "").trim();
  return VPA_REGEX.test(clean) && !PLACEHOLDER_VPAS.has(clean.toLowerCase());
}

function compressScreenshotFile(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Could not read screenshot file"));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error("Invalid image file"));
      img.onload = () => {
        const maxSide = 720;
        let { width, height } = img;
        if (width > maxSide || height > maxSide) {
          const scale = maxSide / Math.max(width, height);
          width = Math.max(1, Math.round(width * scale));
          height = Math.max(1, Math.round(height * scale));
        }
        const canvas = document.createElement("canvas");
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext("2d");
        if (!ctx) { reject(new Error("Canvas unavailable")); return; }
        ctx.drawImage(img, 0, 0, width, height);
        resolve(canvas.toDataURL("image/jpeg", 0.72));
      };
      img.src = String(reader.result || "");
    };
    reader.readAsDataURL(file);
  });
}

function renderUpiQrToCanvas(canvas, upiUrl) {
  if (!canvas || typeof window.qrcode !== "function") return false;
  const qr = window.qrcode(0, "M");
  qr.addData(upiUrl);
  qr.make();
  const count = qr.getModuleCount();
  const border = 12;
  const cell = Math.max(4, Math.floor(192 / count));
  const total = count * cell + border * 2;
  canvas.width = total;
  canvas.height = total;
  const ctx = canvas.getContext("2d");
  if (!ctx) return false;
  ctx.fillStyle = "#FFFFFF";
  ctx.fillRect(0, 0, total, total);
  ctx.fillStyle = "#0F172A";
  for (let r = 0; r < count; r += 1) {
    for (let c = 0; c < count; c += 1) {
      if (qr.isDark(r, c)) ctx.fillRect(border + c * cell, border + r * cell, cell, cell);
    }
  }
  return true;
}

function makeEl(tag, className, text) {
  const el = document.createElement(tag);
  if (className) el.className = className;
  if (text !== undefined && text !== null) el.textContent = String(text);
  return el;
}

export function createKhataTabController({
  getLang,
  getStore,
  getUser,
  onRequestSignIn,
  onToast,
  onKhataStateChanged,
  onViewChange
}) {
  const $ = (id) => document.getElementById(id);
  const tr = (key) => (KSTR[key] ? KSTR[key][getLang() === "bn" ? 1 : 0] : key);
  const fmtDigits = (v) => (getLang() === "bn" ? toBnDigits(v) : String(v));
  const fmtMoney = (n) => {
    const val = Number.isFinite(Number(n)) ? Number(n) : 0;
    const absStr = Math.abs(val).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    return `${val < -0.005 ? "-" : ""}₹${fmtDigits(absStr)}`;
  };

  let activeView = "SHOP"; // "SHOP" | "ORDERS" | "KHATA"
  let currentUser = null;
  let accountDoc = null;
  let accountLoaded = false;
  let requestDoc = null;
  let khataSummary = null;
  let khataSummaryLoaded = false;
  let khataEntries = [];
  let khataEntriesLoaded = false;
  let loading = false;
  let loadError = null;
  let periodFilter = "ALL"; // "ALL" | "MONTH" | "7D"
  let searchQuery = "";
  const expandedEntryIds = new Set();
  let claimScreenshotDataUrl = "";
  let savingPhone = false;
  let savingProfile = false;
  let sendingRequest = false;
  let submittingClaim = false;
  let profileAddresses = [];
  let editingAddressId = "";
  let editingAddressLabel = "Home";

  function clearKhataMirrorData() {
    khataSummary = null;
    khataSummaryLoaded = false;
    khataEntries = [];
    khataEntriesLoaded = false;
  }

  function resetAccountState() {
    clearKhataMirrorData();
    accountDoc = null;
    accountLoaded = false;
    requestDoc = null;
    loading = false;
    loadError = null;
  }

  function computeEffectiveStatus() {
    const acctStatus = String(accountDoc?.khataStatus || "").trim().toUpperCase();
    const reqStatus = String(requestDoc?.status || "").trim().toUpperCase();
    if (acctStatus === "APPROVED" && String(accountDoc?.linkedCustomerId || "").trim()) return "APPROVED";
    if (acctStatus === "REVOKED" || reqStatus === "REVOKED") return "REVOKED";
    if (acctStatus === "REJECTED" || reqStatus === "REJECTED") return "REJECTED";
    if (reqStatus === "PENDING") return "PENDING";
    return "NONE";
  }

  function getKhataCreditState() {
    const status = computeEffectiveStatus();
    const isApproved = Boolean(currentUser && status === "APPROVED");
    const balance = roundMoney(Number(khataSummary?.balance) || 0);
    const creditLimit = roundMoney(Math.max(0, Number(khataSummary?.creditLimit) || 0));
    const availableCredit = khataSummary && Number.isFinite(Number(khataSummary.availableCredit))
      ? roundMoney(Math.max(0, Number(khataSummary.availableCredit)))
      : roundMoney(Math.max(0, creditLimit - balance));
    return {
      isApproved,
      status,
      balance,
      creditLimit,
      availableCredit,
      linkedCustomerId: String(khataSummary?.customerId || accountDoc?.linkedCustomerId || "").trim(),
      phone: normalizeIndianMobile(accountDoc?.phone)
    };
  }

  function notifyKhataState() {
    if (typeof onKhataStateChanged === "function") {
      onKhataStateChanged(getKhataCreditState());
    }
  }

  async function ensureAccountLoaded(force = false) {
    const user = currentUser;
    if (!user) return null;
    if (accountLoaded && !force) return accountDoc;

    const uid = user.uid;
    const [acctSnap, reqSnap] = await Promise.all([
      withTimeout(trackedGetDoc(doc(db, "customer_accounts", uid), "customer_accounts"), KHATA_LOAD_TIMEOUT_MS, "Customer account"),
      withTimeout(trackedGetDoc(doc(db, "khata_requests", uid), "khata_requests"), KHATA_LOAD_TIMEOUT_MS, "Khata request")
    ]);
    if (!currentUser || currentUser.uid !== uid) return null;

    accountDoc = acctSnap.exists() ? (acctSnap.data() || {}) : {};
    requestDoc = reqSnap.exists() ? (reqSnap.data() || null) : null;
    accountLoaded = true;
    notifyKhataState();
    return accountDoc;
  }

  async function loadKhataTabData(force = false) {
    const user = currentUser;
    if (!user) return;
    if (loading && !force) return;
    const uid = user.uid;
    const alreadyReady = accountLoaded
      && !force
      && (computeEffectiveStatus() !== "APPROVED" || (khataSummaryLoaded && khataEntriesLoaded));
    if (alreadyReady) return;

    loading = true;
    loadError = null;
    renderKhataView();

    try {
      await ensureAccountLoaded(force);
      if (!currentUser || currentUser.uid !== uid) return;

      const validPhone = normalizeIndianMobile(accountDoc?.phone);
      if (!validPhone) {
        openPhoneRequiredModal();
      } else if (!$("phoneReqBackdrop")?.classList.contains("hidden")) {
        closePhoneRequiredModal();
      }

      if (computeEffectiveStatus() === "APPROVED") {
        const entriesQ = query(
          collection(db, "khata_accounts", uid, "entries"),
          orderBy("datetime", "desc")
        );
        const [summarySnap, entriesSnap] = await Promise.all([
          withTimeout(trackedGetDoc(doc(db, "khata_accounts", uid), "khata_accounts"), KHATA_LOAD_TIMEOUT_MS, "Khata account"),
          withTimeout(trackedGetDocs(entriesQ, "khata_accounts/entries"), KHATA_LOAD_TIMEOUT_MS, "Khata entries")
        ]);
        if (!currentUser || currentUser.uid !== uid) return;
        khataSummary = summarySnap.exists() ? (summarySnap.data() || null) : null;
        khataSummaryLoaded = true;
        khataEntries = entriesSnap.docs.map((d) => ({ id: d.id, ...(d.data() || {}) }));
        khataEntriesLoaded = true;
      } else {
        clearKhataMirrorData();
      }

      loadError = null;
      notifyKhataState();
    } catch (err) {
      if (!currentUser || currentUser.uid !== uid) return;
      loadError = err;
    } finally {
      if (currentUser && currentUser.uid === uid) {
        loading = false;
        renderKhataView();
        notifyKhataState();
      }
    }
  }

  async function syncStatusForCheckout(uid) {
    if (!uid || !currentUser || currentUser.uid !== uid) return null;
    try {
      await ensureAccountLoaded(false);
      if (computeEffectiveStatus() === "APPROVED" && !khataSummaryLoaded) {
        const summarySnap = await withTimeout(
          trackedGetDoc(doc(db, "khata_accounts", uid), "khata_accounts"),
          KHATA_LOAD_TIMEOUT_MS,
          "Khata credit summary"
        );
        if (currentUser && currentUser.uid === uid) {
          khataSummary = summarySnap.exists() ? (summarySnap.data() || null) : null;
          khataSummaryLoaded = true;
          notifyKhataState();
        }
      }
      return accountDoc;
    } catch {
      return accountDoc;
    }
  }

  function setActiveView(view) {
    const normalized = view === "KHATA" ? "KHATA" : view === "ORDERS" ? "ORDERS" : "SHOP";
    activeView = normalized;
    const isShop = activeView === "SHOP";
    const isOrders = activeView === "ORDERS";
    const isKhata = activeView === "KHATA";

    $("navTabShopBtn")?.classList.toggle("active", isShop);
    $("navTabShopBtn")?.setAttribute("aria-selected", String(isShop));
    $("navTabOrdersBtn")?.classList.toggle("active", isOrders);
    $("navTabOrdersBtn")?.setAttribute("aria-selected", String(isOrders));
    $("navTabKhataBtn")?.classList.toggle("active", isKhata);
    $("navTabKhataBtn")?.setAttribute("aria-selected", String(isKhata));

    $("mobNavShopBtn")?.classList.toggle("active", isShop);
    $("mobNavShopBtn")?.setAttribute("aria-current", isShop ? "page" : "false");
    $("mobNavOrdersBtn")?.classList.toggle("active", isOrders);
    $("mobNavOrdersBtn")?.setAttribute("aria-current", isOrders ? "page" : "false");
    $("mobNavKhataBtn")?.classList.toggle("active", isKhata);
    $("mobNavKhataBtn")?.setAttribute("aria-current", isKhata ? "page" : "false");

    $("liveOrderBannerWrap")?.classList.toggle("view-hidden", !isShop);
    $("storeHeroBanner")?.classList.toggle("hidden", !isShop);
    document.querySelector(".controls-bar")?.classList.toggle("hidden", !isShop);
    document.querySelector(".main-content")?.classList.toggle("hidden", !isShop);
    $("ordersTabView")?.classList.toggle("hidden", !isOrders);
    $("khataTabView")?.classList.toggle("hidden", !isKhata);

    if (typeof onViewChange === "function") onViewChange(activeView);

    if (isKhata) {
      $("stickyCartBar")?.classList.add("hidden");
      renderKhataView();
      if (currentUser && !loading && !loadError) {
        const needsFetch = !accountLoaded
          || (computeEffectiveStatus() === "APPROVED" && (!khataSummaryLoaded || !khataEntriesLoaded));
        if (needsFetch) {
          void loadKhataTabData(false);
        }
      }
      window.scrollTo({ top: 0, behavior: "smooth" });
    } else if (isOrders) {
      window.dispatchEvent(new CustomEvent("kmvs:view-shop-restored"));
      window.scrollTo({ top: 0, behavior: "smooth" });
    } else {
      window.dispatchEvent(new CustomEvent("kmvs:view-shop-restored"));
    }
  }

  function openPhoneRequiredModal() {
    if (!currentUser) return;
    $("phoneReqTitle").textContent = tr("phoneReqTitle");
    $("phoneReqDesc").textContent = tr("phoneReqDesc");
    $("phoneReqLabel").textContent = tr("phoneLabel");
    $("phoneReqInput").placeholder = tr("phonePh");
    $("phoneReqSaveBtn").textContent = savingPhone ? tr("phoneSaving") : tr("phoneSaveBtn");
    $("phoneReqError").classList.add("hidden");
    $("phoneReqBackdrop")?.classList.remove("hidden");
    document.body.style.overflow = "hidden";
    setTimeout(() => $("phoneReqInput")?.focus(), 40);
  }

  function closePhoneRequiredModal() {
    $("phoneReqBackdrop")?.classList.add("hidden");
    document.body.style.overflow = "";
  }

  function translateAddrLabel(label) {
    if (label === "Work") return tr("addrWork");
    if (label === "Other") return tr("addrOther");
    return tr("addrHome");
  }

  function syncProfileAddressEditorChips() {
    const chips = $("profileAddrLabelChips")?.querySelectorAll(".addr-label-chip") || [];
    chips.forEach((btn) => {
      const lbl = btn.getAttribute("data-addr-label") || "Home";
      btn.textContent = translateAddrLabel(lbl);
      btn.classList.toggle("active", lbl === editingAddressLabel);
    });
  }

  function openAddressEditor(addr = null) {
    editingAddressId = addr?.id || "";
    editingAddressLabel = addr?.label || "Home";
    syncProfileAddressEditorChips();
    $("profileAddrDraftInput").value = addr?.text || "";
    $("profileAddrDefaultChk").checked = addr ? Boolean(addr.isDefault) : profileAddresses.length === 0;
    $("profileAddrDefaultLabel").textContent = tr("addrDefaultCheck");
    $("profileAddrApplyBtn").textContent = tr("addrSaveBtn");
    $("profileAddrCancelBtn").textContent = tr("addrCancelBtn");
    $("profileAddrEditor")?.classList.remove("hidden");
    $("profileError")?.classList.add("hidden");
    setTimeout(() => $("profileAddrDraftInput")?.focus(), 20);
  }

  function closeAddressEditor() {
    editingAddressId = "";
    $("profileAddrEditor")?.classList.add("hidden");
  }

  function renderProfileAddressesList() {
    const host = $("profileAddressesList");
    if (!host) return;
    host.replaceChildren();
    $("profileAddrInput").value = getDefaultAddressText(profileAddresses);

    if (profileAddresses.length === 0) {
      host.appendChild(makeEl("p", "addr-empty-hint", tr("addrEmptyHint")));
      return;
    }

    for (const addr of profileAddresses) {
      const card = makeEl("div", `profile-addr-card${addr.isDefault ? " is-default" : ""}`);
      const top = makeEl("div", "profile-addr-top");
      const icon = addr.label === "Work" ? "💼" : addr.label === "Other" ? "📍" : "🏠";
      const tagWrap = makeEl("div", "profile-addr-tags");
      tagWrap.appendChild(makeEl("span", "profile-addr-type", `${icon} ${translateAddrLabel(addr.label)}`));
      if (addr.isDefault) tagWrap.appendChild(makeEl("span", "profile-addr-def-badge", tr("addrDefaultBadge")));

      const btns = makeEl("div", "profile-addr-actions");
      if (!addr.isDefault) {
        const defBtn = makeEl("button", "text-link-btn", tr("addrSetDefault"));
        defBtn.type = "button";
        defBtn.addEventListener("click", () => {
          profileAddresses = setDefaultSavedAddress(profileAddresses, addr.id);
          if (currentUser) saveSavedAddresses(currentUser.uid, profileAddresses);
          renderProfileAddressesList();
        });
        btns.appendChild(defBtn);
      }
      const editBtn = makeEl("button", "text-link-btn", tr("addrEdit"));
      editBtn.type = "button";
      editBtn.addEventListener("click", () => openAddressEditor(addr));
      const delBtn = makeEl("button", "text-link-btn is-danger", tr("addrDelete"));
      delBtn.type = "button";
      delBtn.addEventListener("click", () => {
        profileAddresses = deleteSavedAddress(profileAddresses, addr.id);
        if (currentUser) saveSavedAddresses(currentUser.uid, profileAddresses);
        renderProfileAddressesList();
      });
      btns.append(editBtn, delBtn);

      top.append(tagWrap, btns);
      card.append(top, makeEl("p", "profile-addr-text", addr.text));
      host.appendChild(card);
    }
  }

  function applyProfileAddressDraft() {
    const text = String($("profileAddrDraftInput")?.value || "").trim().slice(0, 300);
    if (text.length < 6) {
      $("profileError").textContent = tr("addrMinErr");
      $("profileError").classList.remove("hidden");
      return;
    }
    $("profileError").classList.add("hidden");
    profileAddresses = upsertSavedAddress(profileAddresses, {
      id: editingAddressId,
      label: editingAddressLabel,
      text,
      isDefault: Boolean($("profileAddrDefaultChk")?.checked)
    });
    if (currentUser) saveSavedAddresses(currentUser.uid, profileAddresses);
    closeAddressEditor();
    renderProfileAddressesList();
  }

  async function openProfileModal() {
    if (!currentUser) return;
    if (!accountLoaded) {
      try {
        await ensureAccountLoaded(false);
      } catch {
        /* show modal with auth profile defaults if offline */
      }
    }
    if (!currentUser) return;
    $("profileTitle").textContent = tr("profileTitle");
    $("profileSub").textContent = tr("profileSub");
    $("profileEmailLabel").textContent = tr("profileEmailLabel");
    $("profileNameLabel").textContent = tr("profileNameLabel");
    $("profilePhoneLabel").textContent = tr("phoneLabel");
    $("profileAddrLabel").textContent = tr("savedAddrHeading");
    if ($("profileAddAddrBtn")) $("profileAddAddrBtn").textContent = tr("addAddrBtn");
    $("profilePhoneInput").placeholder = tr("phonePh");
    $("profileSaveBtn").textContent = tr("profileSaveBtn");
    $("profileError").classList.add("hidden");

    $("profileEmailValue").textContent = String(currentUser.email || "");
    $("profileNameInput").value = String(accountDoc?.name || currentUser.displayName || "").trim();
    $("profilePhoneInput").value = normalizeIndianMobile(accountDoc?.phone) || String(accountDoc?.phone || "");

    profileAddresses = loadSavedAddresses(currentUser.uid, String(accountDoc?.address || "").trim());
    closeAddressEditor();
    renderProfileAddressesList();

    $("profileModalBackdrop")?.classList.remove("hidden");
    document.body.style.overflow = "hidden";
  }

  function closeProfileModal() {
    if (savingProfile) return;
    closeAddressEditor();
    $("profileModalBackdrop")?.classList.add("hidden");
    document.body.style.overflow = "";
  }

  async function handleSaveRequiredPhone(e) {
    e.preventDefault();
    if (savingPhone || !currentUser) return;
    const normalized = normalizeIndianMobile($("phoneReqInput").value);
    if (!normalized) {
      $("phoneReqError").textContent = tr("phoneErrInvalid");
      $("phoneReqError").classList.remove("hidden");
      return;
    }
    savingPhone = true;
    $("phoneReqError").classList.add("hidden");
    $("phoneReqSaveBtn").disabled = true;
    $("phoneReqSaveBtn").textContent = tr("phoneSaving");
    try {
      const nextFields = {
        name: String(accountDoc?.name || currentUser.displayName || "").trim().slice(0, 80),
        phone: normalized,
        email: String(currentUser.email || "").trim(),
        updatedAt: Date.now()
      };
      await setDoc(doc(db, "customer_accounts", currentUser.uid), nextFields, { merge: true });
      accountDoc = { ...(accountDoc || {}), ...nextFields };
      accountLoaded = true;
      closePhoneRequiredModal();
      notifyKhataState();
      renderKhataView();
      onToast(tr("phoneSavedToast"));
    } catch (err) {
      $("phoneReqError").textContent = `${tr("genericErr")} ${formatErrorDetail(err)}`.trim();
      $("phoneReqError").classList.remove("hidden");
    } finally {
      savingPhone = false;
      $("phoneReqSaveBtn").disabled = false;
      $("phoneReqSaveBtn").textContent = tr("phoneSaveBtn");
    }
  }

  async function handleSaveProfile(e) {
    e.preventDefault();
    if (savingProfile || !currentUser) return;
    // If address editor is open with text, fold it in automatically before saving
    if (!$("profileAddrEditor")?.classList.contains("hidden") && String($("profileAddrDraftInput")?.value || "").trim().length >= 6) {
      applyProfileAddressDraft();
    }
    const name = String($("profileNameInput").value || "").trim().slice(0, 80);
    const normalized = normalizeIndianMobile($("profilePhoneInput").value);
    const savedList = saveSavedAddresses(currentUser.uid, profileAddresses);
    const address = getDefaultAddressText(savedList).slice(0, 300);
    if (!normalized) {
      $("profileError").textContent = tr("phoneErrInvalid");
      $("profileError").classList.remove("hidden");
      return;
    }
    savingProfile = true;
    $("profileError").classList.add("hidden");
    $("profileSaveBtn").disabled = true;
    try {
      const nextFields = {
        name: name || String(currentUser.displayName || "").trim().slice(0, 80),
        phone: normalized,
        address,
        email: String(currentUser.email || "").trim(),
        updatedAt: Date.now()
      };
      await setDoc(doc(db, "customer_accounts", currentUser.uid), nextFields, { merge: true });
      accountDoc = { ...(accountDoc || {}), ...nextFields };
      accountLoaded = true;
      closeProfileModal();
      notifyKhataState();
      renderKhataView();
      onToast(tr("profileSavedToast"));
    } catch (err) {
      $("profileError").textContent = `${tr("genericErr")} ${formatErrorDetail(err)}`.trim();
      $("profileError").classList.remove("hidden");
    } finally {
      savingProfile = false;
      $("profileSaveBtn").disabled = false;
    }
  }

  async function handleRequestKhataAccess() {
    if (sendingRequest || !currentUser) return;
    const phone = normalizeIndianMobile(accountDoc?.phone);
    if (!phone) {
      openPhoneRequiredModal();
      return;
    }
    if (requestDoc) return; // one request per uid, no duplicates
    sendingRequest = true;
    renderKhataView();
    try {
      const reqPayload = {
        uid: currentUser.uid,
        name: String(accountDoc?.name || currentUser.displayName || "Customer").trim().slice(0, 80),
        phone,
        email: String(currentUser.email || "").trim(),
        status: "PENDING",
        requestedAt: serverTimestamp()
      };
      await setDoc(doc(db, "khata_requests", currentUser.uid), reqPayload);
      requestDoc = { ...reqPayload, requestedAt: Date.now() };
      notifyKhataState();
      onToast(tr("reqSentToast"));
    } catch (err) {
      onToast(`${tr("genericErr")} (${err?.code || "error"})`);
    } finally {
      sendingRequest = false;
      renderKhataView();
    }
  }

  function buildStoreContactButtons() {
    const store = getStore() || {};
    const digits = String(store.phone || "").replace(/\D+/g, "");
    const clean10 = digits.length >= 10 ? digits.slice(-10) : "";
    const row = makeEl("div", "khata-contact-row");
    if (clean10) {
      const callA = makeEl("a", "m3-btn m3-btn-outlined btn-compact", `📞 ${tr("callStore")}`);
      callA.href = `tel:+91${clean10}`;
      const waA = makeEl("a", "m3-btn support-wa-btn btn-compact", `💬 ${tr("waStore")}`);
      waA.href = `https://wa.me/91${clean10}`;
      waA.target = "_blank";
      waA.rel = "noopener noreferrer";
      row.append(callA, waA);
    }
    return row;
  }

  function openClaimModal() {
    const kState = getKhataCreditState();
    if (!kState.isApproved || !kState.linkedCustomerId) return;
    claimScreenshotDataUrl = "";
    $("khataClaimTitle").textContent = tr("claimTitle");
    $("khataClaimSub").textContent = tr("claimSub");
    $("khataClaimAmtLabel").textContent = tr("claimAmtLabel");
    $("khataClaimNoteLabel").textContent = tr("claimNoteLabel");
    $("khataClaimShotLabel").textContent = tr("claimShotLabel");
    $("khataClaimSubmitBtn").textContent = tr("claimSubmitBtn");
    $("khataClaimAmtInput").value = kState.balance > 0 ? kState.balance.toFixed(2) : "";
    $("khataClaimNoteInput").value = "";
    $("khataClaimShotInput").value = "";
    $("khataClaimShotPreview").classList.add("hidden");
    $("khataClaimError").classList.add("hidden");
    $("khataClaimModalBackdrop")?.classList.remove("hidden");
    document.body.style.overflow = "hidden";
  }

  function closeClaimModal() {
    if (submittingClaim) return;
    $("khataClaimModalBackdrop")?.classList.add("hidden");
    document.body.style.overflow = "";
  }

  async function handleSubmitPaymentClaim(e) {
    e.preventDefault();
    if (submittingClaim || !currentUser) return;
    const kState = getKhataCreditState();
    if (!kState.isApproved || !kState.linkedCustomerId) return;

    const amt = roundMoney(Number($("khataClaimAmtInput").value));
    if (!(amt > 0)) {
      $("khataClaimError").textContent = tr("claimErrAmt");
      $("khataClaimError").classList.remove("hidden");
      return;
    }
    submittingClaim = true;
    $("khataClaimError").classList.add("hidden");
    $("khataClaimSubmitBtn").disabled = true;
    $("khataClaimSubmitBtn").textContent = tr("claimSubmitting");
    try {
      const claimRef = doc(collection(db, "customers", kState.linkedCustomerId, "payment_claims"));
      const now = Date.now();
      await setDoc(claimRef, {
        id: claimRef.id,
        customerId: kState.linkedCustomerId,
        customerName: String(khataSummary?.displayName || accountDoc?.name || currentUser.displayName || "Customer").trim(),
        customerPhone: kState.phone || "",
        claimedAmount: amt,
        amount: amt,
        dueBalanceAtClaim: kState.balance,
        note: String($("khataClaimNoteInput").value || "").trim().slice(0, 500),
        screenshot: claimScreenshotDataUrl || "",
        status: "pending",
        timestamp: now,
        source: "web_shop_khata"
      });
      closeClaimModal();
      onToast(tr("claimSuccessToast"));
    } catch (err) {
      $("khataClaimError").textContent = `${tr("genericErr")} ${formatErrorDetail(err)}`.trim();
      $("khataClaimError").classList.remove("hidden");
    } finally {
      submittingClaim = false;
      $("khataClaimSubmitBtn").disabled = false;
      $("khataClaimSubmitBtn").textContent = tr("claimSubmitBtn");
    }
  }

  function renderApprovedDashboard(container) {
    const kState = getKhataCreditState();
    const store = getStore() || {};
    const storeName = (getLang() === "bn" ? store.nameBn || store.nameEn : store.nameEn || store.nameBn) || "KMVS Store";

    // 1. Summary Hero Card
    const hero = makeEl("section", "khata-hero-card");
    const heroHead = makeEl("div", "khata-hero-head");
    const dueLabel = kState.balance > 0.005 ? tr("summaryDue") : (kState.balance < -0.005 ? tr("summaryAdvance") : tr("summarySettled"));
    const dueClass = kState.balance > 0.005 ? "is-due" : (kState.balance < -0.005 ? "is-advance" : "is-settled");
    heroHead.append(
      makeEl("div", "khata-hero-eyebrow", `${khataSummary?.displayName || accountDoc?.name || ""} • ${dueLabel}`),
      makeEl("div", `khata-hero-balance ${dueClass}`, fmtMoney(Math.abs(kState.balance)))
    );

    const metrics = makeEl("div", "khata-metrics-grid");
    const limitBox = makeEl("div", "khata-metric-box");
    limitBox.append(makeEl("span", "khata-metric-label", tr("summaryLimit")), makeEl("strong", "khata-metric-val", fmtMoney(kState.creditLimit)));
    const availBox = makeEl("div", "khata-metric-box");
    availBox.append(makeEl("span", "khata-metric-label", tr("summaryAvail")), makeEl("strong", "khata-metric-val is-green", fmtMoney(kState.availableCredit)));
    metrics.append(limitBox, availBox);
    hero.append(heroHead, metrics);

    if (kState.creditLimit > 0) {
      const usedPct = Math.max(0, Math.min(100, Math.round((Math.max(0, kState.balance) / kState.creditLimit) * 100)));
      const meterWrap = makeEl("div", "khata-credit-meter");
      const meterTop = makeEl("div", "khata-meter-row");
      meterTop.append(
        makeEl("span", "khata-meter-lbl", tr("creditUsedLabel")),
        makeEl("strong", "khata-meter-pct", `${fmtDigits(usedPct)}%`)
      );
      const track = makeEl("div", "khata-meter-track");
      const fill = makeEl("div", `khata-meter-fill${usedPct >= 85 ? " is-high" : ""}`);
      fill.style.width = `${usedPct}%`;
      track.appendChild(fill);
      meterWrap.append(meterTop, track);
      hero.appendChild(meterWrap);
    }

    container.appendChild(hero);

    // 2. Pay Now UPI QR & I've Paid Card
    const upiVpa = String(store.upiId || "").trim();
    if (isValidStoreVpa(upiVpa)) {
      const payCard = makeEl("section", "khata-pay-card");
      const payLeft = makeEl("div", "khata-pay-info");
      payLeft.append(
        makeEl("h3", "khata-section-title", tr("payNowTitle")),
        makeEl("p", "khata-section-sub", tr("payNowSub")),
        makeEl("div", "khata-upi-pill", upiVpa)
      );

      const payActions = makeEl("div", "khata-pay-actions");
      const copyBtn = makeEl("button", "m3-btn m3-btn-outlined btn-compact", tr("copyUpiBtn"));
      copyBtn.type = "button";
      copyBtn.addEventListener("click", async () => {
        try {
          await navigator.clipboard.writeText(upiVpa);
          onToast(tr("copiedUpiToast"));
        } catch {
          onToast(upiVpa);
        }
      });

      const qrCanvas = document.createElement("canvas");
      qrCanvas.className = "khata-upi-qr-canvas";
      qrCanvas.setAttribute("aria-label", "Store UPI QR code");
      const params = new URLSearchParams({
        pa: upiVpa,
        pn: storeName.slice(0, 40),
        cu: "INR",
        tn: `Khata ${String(khataSummary?.displayName || "").slice(0, 20)}`.trim()
      });
      if (kState.balance > 0.005) params.set("am", kState.balance.toFixed(2));
      const upiUrl = `upi://pay?${params.toString()}`;
      const qrOk = renderUpiQrToCanvas(qrCanvas, upiUrl);

      const dlBtn = makeEl("button", "m3-btn m3-btn-tonal btn-compact", tr("downloadQrBtn"));
      dlBtn.type = "button";
      dlBtn.addEventListener("click", () => {
        try {
          const a = document.createElement("a");
          a.href = qrCanvas.toDataURL("image/png");
          a.download = "kmvs-khata-upi-qr.png";
          a.click();
        } catch { /* ignore */ }
      });

      const paidBtn = makeEl("button", "m3-btn m3-btn-filled btn-compact", tr("ivePaidBtn"));
      paidBtn.type = "button";
      paidBtn.addEventListener("click", openClaimModal);

      payActions.append(paidBtn, copyBtn);
      if (qrOk) payActions.append(dlBtn);
      payLeft.appendChild(payActions);

      const payGrid = makeEl("div", "khata-pay-layout");
      payGrid.appendChild(payLeft);
      if (qrOk) {
        const qrFrame = makeEl("div", "khata-qr-box");
        qrFrame.appendChild(qrCanvas);
        payGrid.appendChild(qrFrame);
      }
      payCard.appendChild(payGrid);
      container.appendChild(payCard);
    } else {
      // Even without UPI ID configured, let customer report payment
      const claimOnly = makeEl("section", "khata-pay-card");
      const paidBtn = makeEl("button", "m3-btn m3-btn-filled", tr("ivePaidBtn"));
      paidBtn.type = "button";
      paidBtn.addEventListener("click", openClaimModal);
      claimOnly.append(makeEl("h3", "khata-section-title", tr("claimTitle")), paidBtn);
      container.appendChild(claimOnly);
    }

    // 3. Ledger List with Period Filters, Statement Print/Share, Search & Expandable Details
    const ledgerCard = makeEl("section", "khata-ledger-card");
    const ledgerTop = makeEl("div", "khata-ledger-header");
    const ledgerTitleRow = makeEl("div", "khata-ledger-title-row");
    ledgerTitleRow.appendChild(makeEl("h3", "khata-section-title", tr("ledgerTitle")));

    const stmtActions = makeEl("div", "khata-stmt-actions");
    const printStmtBtn = makeEl("button", "khata-stmt-btn", `🖨 ${tr("printStmtBtn")}`);
    printStmtBtn.type = "button";
    const waStmtBtn = makeEl("button", "khata-stmt-btn is-wa", `💬 ${tr("shareWaStmtBtn")}`);
    waStmtBtn.type = "button";
    stmtActions.append(printStmtBtn, waStmtBtn);
    ledgerTitleRow.appendChild(stmtActions);
    ledgerTop.appendChild(ledgerTitleRow);

    const filters = makeEl("div", "khata-period-filters");
    for (const [key, labelKey] of [["ALL", "filterAll"], ["MONTH", "filterMonth"], ["7D", "filter7d"]]) {
      const chip = makeEl("button", `khata-period-chip ${periodFilter === key ? "active" : ""}`, tr(labelKey));
      chip.type = "button";
      chip.addEventListener("click", () => {
        periodFilter = key;
        renderKhataView();
      });
      filters.appendChild(chip);
    }
    ledgerTop.appendChild(filters);
    ledgerCard.appendChild(ledgerTop);

    const searchWrap = makeEl("div", "khata-search-wrap");
    const searchInput = document.createElement("input");
    searchInput.type = "search";
    searchInput.className = "khata-search-input";
    searchInput.autocomplete = "off";
    searchInput.placeholder = tr("searchPh");
    searchInput.value = searchQuery;
    searchInput.setAttribute("aria-label", tr("searchPh"));
    searchWrap.appendChild(searchInput);
    ledgerCard.appendChild(searchWrap);

    const listHost = makeEl("div", "khata-ledger-host");
    ledgerCard.appendChild(listHost);

    // Compute chronological running balance across all entries first (balance math unchanged)
    const asc = [...khataEntries].sort((a, b) => (Number(a.datetime) || 0) - (Number(b.datetime) || 0));
    let running = 0;
    const withBal = asc.map((entry) => {
      const amt = roundMoney(Number(entry.amount) || 0);
      const isPay = isPaymentType(entry.type);
      const balBefore = running;
      running = roundMoney(running + (isPay ? -amt : amt));
      const rawItems = Array.isArray(entry.items)
        ? entry.items.slice(0, 60).map((it) => {
            if (!it || typeof it !== "object") return null;
            const n = String(it.n || "").trim();
            const nb = String(it.nb || "").trim();
            const q = String(it.q || "").trim();
            const r = Number(it.r);
            const a = Number(it.a);
            if (!n && !nb) return null;
            return {
              n: n || nb,
              nb,
              q,
              r: Number.isFinite(r) ? r : 0,
              a: Number.isFinite(a) ? a : 0
            };
          }).filter(Boolean)
        : [];
      const optNum = (v) => (v !== null && v !== undefined && v !== "" && Number.isFinite(Number(v)) ? Number(v) : null);
      return {
        ...entry,
        _amt: amt,
        _isPay: isPay,
        _balBefore: balBefore,
        _runningBal: running,
        _items: rawItems,
        _subtotal: optNum(entry.subtotal),
        _discount: optNum(entry.discount),
        _total: optNum(entry.total),
        _paidNow: optNum(entry.paidNow),
        _dueAdded: optNum(entry.dueAdded),
        _paymentMode: String(entry.paymentMode || "").trim(),
        _billNo: String(entry.billNo || "").trim()
      };
    }).reverse(); // newest first

    const isBn = getLang() === "bn";
    const fmtCleanQty = (raw) => {
      const clean = String(raw || "").trim().replace(/^(\d+)\.0+(?=\s|$)/, "$1");
      return fmtDigits(clean);
    };
    const buildSummaryRow = (label, value, extraClass = "") => {
      const row = makeEl("div", `khata-detail-summary-row ${extraClass}`.trim());
      row.append(makeEl("span", "", label), makeEl("strong", "", value));
      return row;
    };

    const getPeriodLabel = () => (periodFilter === "MONTH" ? tr("filterMonth") : periodFilter === "7D" ? tr("filter7d") : tr("filterAll"));
    const getFilteredEntries = () => filterKhataLedgerEntries(withBal, periodFilter, searchQuery, Date.now());

    printStmtBtn.addEventListener("click", () => {
      const filtered = getFilteredEntries();
      const win = window.open("", "_blank", "width=760,height=860");
      if (!win) {
        onToast(tr("stmtNoPopupToast"));
        return;
      }
      const pdoc = win.document;
      pdoc.open();
      pdoc.write("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title></title><style></style></head><body></body></html>");
      pdoc.close();
      pdoc.title = `${storeName} - ${tr("stmtWindowTitle")}`;
      pdoc.querySelector("style").textContent = [
        "body{font-family:system-ui,-apple-system,sans-serif;color:#111827;margin:24px;line-height:1.45;}",
        "h1{margin:0 0 2px;font-size:20px;} .sub{margin:0 0 12px;color:#4b5563;font-size:12px;}",
        ".grid{display:grid;grid-template-columns:repeat(3,1fr);gap:10px;border:1px solid #e5e7eb;border-radius:10px;padding:12px;margin:14px 0;background:#f9fafb;}",
        ".grid span{display:block;font-size:11px;color:#6b7280;text-transform:uppercase;} .grid strong{font-size:16px;font-variant-numeric:tabular-nums;}",
        "table{width:100%;border-collapse:collapse;font-size:12.5px;margin-top:12px;}",
        "th,td{text-align:left;padding:7px 6px;border-bottom:1px solid #e5e7eb;}",
        "th{background:#f3f4f6;font-weight:700;} th:nth-child(3),td:nth-child(3),th:nth-child(4),td:nth-child(4){text-align:right;font-variant-numeric:tabular-nums;}",
        ".credit{color:#b91c1c;font-weight:700;} .pay{color:#0c831f;font-weight:700;}",
        "@media print{body{margin:12px;}}"
      ].join("");

      const mk = (tag, cls, txt) => {
        const n = pdoc.createElement(tag);
        if (cls) n.className = cls;
        if (txt !== undefined) n.textContent = String(txt);
        return n;
      };
      pdoc.body.appendChild(mk("h1", "", `${storeName} — ${tr("stmtWindowTitle")}`));
      const custName = String(khataSummary?.displayName || accountDoc?.name || currentUser?.displayName || "").trim();
      const generatedStr = fmtDigits(new Date().toLocaleString("en-IN", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hour12: true }));
      pdoc.body.appendChild(mk("p", "sub", [custName, getPeriodLabel(), `${tr("stmtGeneratedOn")}: ${generatedStr}`].filter(Boolean).join(" • ")));

      const grid = mk("div", "grid");
      const addMetric = (l, v) => { const d = mk("div"); d.append(mk("span", "", l), mk("strong", "", v)); grid.appendChild(d); };
      addMetric(dueLabel, fmtMoney(Math.abs(kState.balance)));
      addMetric(tr("summaryLimit"), fmtMoney(kState.creditLimit));
      addMetric(tr("summaryAvail"), fmtMoney(kState.availableCredit));
      pdoc.body.appendChild(grid);

      const tbl = mk("table");
      const thead = mk("thead");
      const hr = mk("tr");
      hr.append(mk("th", "", tr("stmtDateCol")), mk("th", "", tr("stmtDescCol")), mk("th", "", tr("stmtAmtCol")), mk("th", "", tr("stmtBalCol")));
      thead.appendChild(hr);
      tbl.appendChild(thead);
      const tbody = mk("tbody");
      if (filtered.length === 0) {
        const er = mk("tr");
        const td = mk("td", "", tr("ledgerEmpty"));
        td.colSpan = 4;
        er.appendChild(td);
        tbody.appendChild(er);
      } else {
        for (const e of filtered) {
          const row = mk("tr");
          const ds = e.datetime ? fmtDigits(new Date(Number(e.datetime)).toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" })) : "—";
          const desc = String(e.note || "").trim() || (e._isPay ? tr("typePayment") : tr("typeCredit"));
          row.append(
            mk("td", "", ds),
            mk("td", "", desc),
            mk("td", e._isPay ? "pay" : "credit", `${e._isPay ? "−" : "+"}${fmtMoney(e._amt)}`),
            mk("td", "", fmtMoney(e._runningBal))
          );
          tbody.appendChild(row);
        }
      }
      tbl.appendChild(tbody);
      pdoc.body.appendChild(tbl);
      win.focus();
      setTimeout(() => { try { win.print(); } catch { /* ignore */ } }, 180);
    });

    waStmtBtn.addEventListener("click", () => {
      const filtered = getFilteredEntries();
      const custName = String(khataSummary?.displayName || accountDoc?.name || currentUser?.displayName || "").trim();
      const msg = buildKhataWhatsAppSummary({
        storeName,
        customerName: custName,
        periodLabel: getPeriodLabel(),
        balance: kState.balance,
        creditLimit: kState.creditLimit,
        availableCredit: kState.availableCredit,
        entries: filtered,
        lang: getLang(),
        fmtDigitsFn: fmtDigits
      });
      const waUrl = `https://wa.me/?text=${encodeURIComponent(msg)}`;
      const opened = window.open(waUrl, "_blank", "noopener,noreferrer");
      if (!opened && navigator.clipboard?.writeText) {
        navigator.clipboard.writeText(msg).then(() => onToast(tr("copiedUpiToast"))).catch(() => {});
      }
    });

    function renderLedgerListItems() {
      listHost.replaceChildren();
      const qLower = searchQuery.trim().toLowerCase();
      const filtered = getFilteredEntries();

      if (filtered.length === 0) {
        listHost.appendChild(makeEl("p", "khata-empty-msg", qLower ? tr("searchEmpty") : tr("ledgerEmpty")));
        return;
      }

      const list = makeEl("ul", "khata-ledger-list");
      for (const entry of filtered) {
        const li = makeEl("li", "khata-ledger-row");
        const mainRow = makeEl("div", "khata-ledger-main");
        const left = makeEl("div", "khata-ledger-left");
        const dateStr = entry.datetime
          ? fmtDigits(new Date(Number(entry.datetime)).toLocaleString("en-IN", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hour12: true }))
          : "—";
        const noteText = String(entry.note || "").trim() || (entry._isPay ? tr("typePayment") : tr("typeCredit"));
        left.append(
          makeEl("div", "khata-entry-note", noteText),
          makeEl("div", "khata-entry-meta", dateStr)
        );
        const ref = String(entry.referenceId || "").trim();
        const billLabel = entry._billNo || (ref ? `#${ref.slice(-6).toUpperCase()}` : "");
        if (billLabel && !noteText.includes(billLabel)) {
          left.appendChild(makeEl("div", "khata-entry-ref", `${tr("billRef")} ${billLabel}`));
        }
        if (entry._isPay && entry._paymentMode && !noteText.toLowerCase().includes(entry._paymentMode.toLowerCase())) {
          left.appendChild(makeEl("div", "khata-entry-ref", `${tr("payModeLbl")}: ${entry._paymentMode}`));
        }

        const right = makeEl("div", "khata-ledger-right");
        right.append(
          makeEl("strong", `khata-entry-amt ${entry._isPay ? "is-pay" : "is-credit"}`, `${entry._isPay ? "−" : "+"}${fmtMoney(entry._amt)}`),
          makeEl("span", "khata-entry-bal", `${tr("runningBal")} ${fmtMoney(entry._runningBal)}`)
        );

        mainRow.append(left, right);
        li.appendChild(mainRow);

        const isExpanded = expandedEntryIds.has(entry.id);
        const toggleBtn = makeEl("button", "khata-details-toggle", isExpanded ? tr("detailsHide") : tr("detailsShow"));
        toggleBtn.type = "button";
        toggleBtn.setAttribute("aria-expanded", String(isExpanded));
        toggleBtn.addEventListener("click", () => {
          if (expandedEntryIds.has(entry.id)) expandedEntryIds.delete(entry.id);
          else expandedEntryIds.add(entry.id);
          renderLedgerListItems();
        });
        li.appendChild(toggleBtn);

        if (isExpanded) {
          const panel = makeEl("div", "khata-details-panel");
          const head = makeEl("div", "khata-detail-head");
          if (billLabel) head.append(makeEl("span", "khata-detail-bill", `${tr("billPrefix")} ${billLabel}`));
          head.append(makeEl("span", "", dateStr));
          panel.appendChild(head);

          const hasItems = entry._items.length > 0;
          const hasTotals = entry._subtotal !== null || entry._total !== null || entry._dueAdded !== null;
          const hasPayMeta = entry._isPay && (entry._paymentMode || entry._billNo || String(entry.note || "").trim());

          if (hasItems) {
            const itemsUl = makeEl("ul", "khata-items-list");
            for (const item of entry._items) {
              const nm = isBn && item.nb ? item.nb : item.n;
              const qty = fmtCleanQty(item.q);
              const line = qty
                ? `${nm} — ${qty} × ${fmtMoney(item.r)} = ${fmtMoney(item.a)}`
                : `${nm} — ${fmtMoney(item.a)}`;
              itemsUl.appendChild(makeEl("li", "khata-item-line", line));
            }
            panel.appendChild(itemsUl);

            const sumBox = makeEl("div", "khata-detail-summary");
            const itemsSum = entry._items.reduce((acc, it) => acc + (Number(it.a) || 0), 0);
            const subVal = entry._subtotal !== null ? entry._subtotal : itemsSum;
            const discVal = entry._discount !== null ? entry._discount : 0;
            const totalVal = entry._total !== null ? entry._total : Math.max(0, subVal - discVal);
            sumBox.appendChild(buildSummaryRow(tr("subtotalLbl"), fmtMoney(subVal)));
            if (discVal > 0.005) {
              sumBox.appendChild(buildSummaryRow(tr("discountLbl"), `−${fmtMoney(discVal)}`, "is-discount"));
            }
            sumBox.appendChild(buildSummaryRow(tr("totalLbl"), fmtMoney(totalVal), "is-total"));
            if (entry._paidNow !== null) {
              sumBox.appendChild(buildSummaryRow(tr("paidNowLbl"), fmtMoney(entry._paidNow)));
            }
            if (entry._dueAdded !== null) {
              sumBox.appendChild(buildSummaryRow(tr("dueAddedLbl"), fmtMoney(entry._dueAdded), "is-due"));
            }
            if (entry._paymentMode) {
              sumBox.appendChild(buildSummaryRow(tr("payModeLbl"), entry._paymentMode));
            }
            sumBox.appendChild(buildSummaryRow(tr("balFlowLbl"), `${fmtMoney(entry._balBefore)} → ${fmtMoney(entry._runningBal)}`));
            panel.appendChild(sumBox);
          } else if (hasTotals || hasPayMeta) {
            const sumBox = makeEl("div", "khata-detail-summary");
            if (entry._paymentMode) sumBox.appendChild(buildSummaryRow(tr("payModeLbl"), entry._paymentMode));
            if (entry._subtotal !== null) sumBox.appendChild(buildSummaryRow(tr("subtotalLbl"), fmtMoney(entry._subtotal)));
            if (entry._discount !== null && entry._discount > 0.005) {
              sumBox.appendChild(buildSummaryRow(tr("discountLbl"), `−${fmtMoney(entry._discount)}`, "is-discount"));
            }
            if (entry._total !== null) sumBox.appendChild(buildSummaryRow(tr("totalLbl"), fmtMoney(entry._total), "is-total"));
            if (entry._paidNow !== null) sumBox.appendChild(buildSummaryRow(tr("paidNowLbl"), fmtMoney(entry._paidNow)));
            if (entry._dueAdded !== null) sumBox.appendChild(buildSummaryRow(tr("dueAddedLbl"), fmtMoney(entry._dueAdded), "is-due"));
            if (String(entry.note || "").trim()) sumBox.appendChild(buildSummaryRow(tr("noteLbl"), String(entry.note).trim()));
            sumBox.appendChild(buildSummaryRow(tr("balFlowLbl"), `${fmtMoney(entry._balBefore)} → ${fmtMoney(entry._runningBal)}`));
            panel.appendChild(sumBox);
          } else {
            panel.appendChild(makeEl("p", "khata-detail-empty", tr("detailsUnavailable")));
            const sumBox = makeEl("div", "khata-detail-summary");
            if (String(entry.note || "").trim()) sumBox.appendChild(buildSummaryRow(tr("noteLbl"), String(entry.note).trim()));
            sumBox.appendChild(buildSummaryRow(tr("balFlowLbl"), `${fmtMoney(entry._balBefore)} → ${fmtMoney(entry._runningBal)}`));
            panel.appendChild(sumBox);
          }
          li.appendChild(panel);
        }

        list.appendChild(li);
      }
      listHost.appendChild(list);
    }

    searchInput.addEventListener("input", () => {
      searchQuery = searchInput.value || "";
      renderLedgerListItems();
    });

    renderLedgerListItems();
    container.appendChild(ledgerCard);
  }

  function renderKhataView() {
    const root = $("khataTabContent");
    if (!root) return;
    root.replaceChildren();

    // Update nav tab, mobile bottom nav & menu labels
    const shopLbl = $("navTabShopLabel");
    const khataLbl = $("navTabKhataLabel");
    if (shopLbl) shopLbl.textContent = tr("tabShop");
    if (khataLbl) khataLbl.textContent = tr("tabKhata");
    if ($("mobNavShopLabel")) $("mobNavShopLabel").textContent = tr("tabShop");
    if ($("mobNavKhataLabel")) $("mobNavKhataLabel").textContent = tr("tabKhata");
    if ($("menuMyKhataBtn")) $("menuMyKhataBtn").textContent = tr("menuMyKhata");
    if ($("menuProfileBtn")) $("menuProfileBtn").textContent = tr("menuProfile");

    const status = computeEffectiveStatus();
    const showDot = Boolean(currentUser && (status === "APPROVED" || status === "PENDING"));
    for (const dotId of ["navTabKhataDot", "mobNavKhataDot"]) {
      const badgeDot = $(dotId);
      if (!badgeDot) continue;
      badgeDot.classList.toggle("hidden", !showDot);
      badgeDot.classList.toggle("is-pending", status === "PENDING");
      badgeDot.classList.toggle("is-approved", status === "APPROVED");
    }

    if (activeView !== "KHATA") return;

    if (!currentUser) {
      const card = makeEl("section", "khata-status-card");
      card.append(
        makeEl("div", "khata-status-icon", "📒"),
        makeEl("h2", "khata-status-title", tr("khataSignInTitle")),
        makeEl("p", "khata-status-desc", tr("khataSignInDesc"))
      );
      const btn = makeEl("button", "m3-btn m3-btn-filled", tr("khataSignInBtn"));
      btn.type = "button";
      btn.addEventListener("click", () => { if (typeof onRequestSignIn === "function") onRequestSignIn(); });
      card.appendChild(btn);
      root.appendChild(card);
      return;
    }

    if (loading && !accountLoaded) {
      const card = makeEl("section", "khata-status-card");
      const spinner = makeEl("div", "mini-spinner");
      spinner.style.margin = "0 auto 10px";
      spinner.setAttribute("aria-hidden", "true");
      card.append(spinner, makeEl("h2", "khata-status-title", tr("loadingLabel")));
      root.appendChild(card);
      return;
    }

    if (loadError) {
      const errCard = makeEl("section", "khata-status-card");
      errCard.append(
        makeEl("div", "khata-status-icon", "!"),
        makeEl("h2", "khata-status-title", tr("loadErr")),
        makeEl("p", "khata-status-desc", formatErrorDetail(loadError))
      );
      const retryBtn = makeEl("button", "m3-btn m3-btn-filled", tr("retryBtn"));
      retryBtn.type = "button";
      retryBtn.addEventListener("click", () => { void loadKhataTabData(true); });
      errCard.appendChild(retryBtn);
      root.appendChild(errCard);
      return;
    }

    if (status === "APPROVED") {
      if (loading && !khataSummaryLoaded) {
        const card = makeEl("section", "khata-status-card");
        const spinner = makeEl("div", "mini-spinner");
        spinner.style.margin = "0 auto 10px";
        spinner.setAttribute("aria-hidden", "true");
        card.append(spinner, makeEl("h2", "khata-status-title", tr("loadingLabel")));
        root.appendChild(card);
        return;
      }
      const refreshBar = makeEl("div", "orders-tab-header");
      refreshBar.style.marginBottom = "10px";
      refreshBar.appendChild(makeEl("div"));
      const refreshBtn = makeEl("button", "results-refresh-btn", `↻ ${tr("refreshBtn")}`);
      refreshBtn.type = "button";
      refreshBtn.disabled = loading;
      refreshBtn.addEventListener("click", () => { void loadKhataTabData(true); });
      refreshBar.appendChild(refreshBtn);
      root.appendChild(refreshBar);
      renderApprovedDashboard(root);
      return;
    }

    if (status === "PENDING") {
      const card = makeEl("section", "khata-status-card is-pending");
      card.append(
        makeEl("div", "khata-status-icon", "⏳"),
        makeEl("h2", "khata-status-title", tr("statusPendingTitle")),
        makeEl("p", "khata-status-desc", tr("statusPendingDesc"))
      );
      const phoneVal = normalizeIndianMobile(requestDoc?.phone || accountDoc?.phone);
      if (phoneVal) {
        card.appendChild(makeEl("div", "khata-phone-chip", `${tr("reqPhoneNote")} +91 ${fmtDigits(phoneVal)}`));
      }
      card.appendChild(buildStoreContactButtons());
      const refreshBtn = makeEl("button", "m3-btn m3-btn-outlined btn-compact", `↻ ${tr("refreshBtn")}`);
      refreshBtn.type = "button";
      refreshBtn.style.marginTop = "10px";
      refreshBtn.addEventListener("click", () => { void loadKhataTabData(true); });
      card.appendChild(refreshBtn);
      root.appendChild(card);
      return;
    }

    if (status === "REJECTED" || status === "REVOKED") {
      const isRev = status === "REVOKED";
      const card = makeEl("section", "khata-status-card is-rejected");
      card.append(
        makeEl("div", "khata-status-icon", "🔒"),
        makeEl("h2", "khata-status-title", tr(isRev ? "statusRevokedTitle" : "statusRejectedTitle")),
        makeEl("p", "khata-status-desc", tr(isRev ? "statusRevokedDesc" : "statusRejectedDesc")),
        buildStoreContactButtons()
      );
      root.appendChild(card);
      return;
    }

    // NONE: show Request Khata access card
    const card = makeEl("section", "khata-status-card");
    card.append(
      makeEl("div", "khata-status-icon", "📒"),
      makeEl("h2", "khata-status-title", tr("reqTitle")),
      makeEl("p", "khata-status-desc", tr("reqDesc"))
    );

    const savedPhone = normalizeIndianMobile(accountDoc?.phone);
    if (savedPhone) {
      const phoneRow = makeEl("div", "khata-phone-chip");
      phoneRow.append(makeEl("span", "", `${tr("reqPhoneNote")} +91 ${fmtDigits(savedPhone)}`));
      const editBtn = makeEl("button", "text-link-btn", tr("reqEditPhone"));
      editBtn.type = "button";
      editBtn.addEventListener("click", () => { void openProfileModal(); });
      phoneRow.appendChild(editBtn);
      card.appendChild(phoneRow);
    }

    const reqBtn = makeEl("button", "m3-btn m3-btn-filled", sendingRequest ? tr("reqSending") : tr("reqBtn"));
    reqBtn.type = "button";
    reqBtn.disabled = sendingRequest;
    reqBtn.addEventListener("click", () => { void handleRequestKhataAccess(); });
    card.appendChild(reqBtn);
    root.appendChild(card);
  }

  function handleAuthChanged(user) {
    const prevUid = currentUser?.uid || "";
    const nextUid = user?.uid || "";
    currentUser = user || null;
    if (prevUid !== nextUid) {
      resetAccountState();
      closePhoneRequiredModal();
      closeProfileModal();
      closeClaimModal();
    }
    notifyKhataState();
    renderKhataView();
  }

  // Bind static DOM events once
  $("navTabShopBtn")?.addEventListener("click", () => setActiveView("SHOP"));
  $("navTabOrdersBtn")?.addEventListener("click", () => setActiveView("ORDERS"));
  $("navTabKhataBtn")?.addEventListener("click", () => setActiveView("KHATA"));
  $("menuMyKhataBtn")?.addEventListener("click", () => {
    $("accountMenu")?.classList.add("hidden");
    setActiveView("KHATA");
  });
  $("menuProfileBtn")?.addEventListener("click", () => {
    $("accountMenu")?.classList.add("hidden");
    void openProfileModal();
  });
  $("profileAddAddrBtn")?.addEventListener("click", () => openAddressEditor(null));
  $("profileAddrCancelBtn")?.addEventListener("click", closeAddressEditor);
  $("profileAddrApplyBtn")?.addEventListener("click", applyProfileAddressDraft);
  $("profileAddrLabelChips")?.querySelectorAll(".addr-label-chip").forEach((btn) => {
    btn.addEventListener("click", () => {
      editingAddressLabel = btn.getAttribute("data-addr-label") || "Home";
      syncProfileAddressEditorChips();
    });
  });
  $("phoneReqForm")?.addEventListener("submit", (e) => { void handleSaveRequiredPhone(e); });
  $("profileForm")?.addEventListener("submit", (e) => { void handleSaveProfile(e); });
  $("closeProfileBtn")?.addEventListener("click", closeProfileModal);
  $("cancelProfileBtn")?.addEventListener("click", closeProfileModal);
  $("profileModalBackdrop")?.addEventListener("click", (e) => {
    if (e.target === $("profileModalBackdrop")) closeProfileModal();
  });

  $("khataClaimForm")?.addEventListener("submit", (e) => { void handleSubmitPaymentClaim(e); });
  $("closeKhataClaimBtn")?.addEventListener("click", closeClaimModal);
  $("cancelKhataClaimBtn")?.addEventListener("click", closeClaimModal);
  $("khataClaimModalBackdrop")?.addEventListener("click", (e) => {
    if (e.target === $("khataClaimModalBackdrop")) closeClaimModal();
  });
  $("khataClaimShotInput")?.addEventListener("change", async (e) => {
    const file = e.target?.files?.[0];
    if (!file) {
      claimScreenshotDataUrl = "";
      $("khataClaimShotPreview").classList.add("hidden");
      return;
    }
    try {
      claimScreenshotDataUrl = await compressScreenshotFile(file);
      $("khataClaimShotPreview").src = claimScreenshotDataUrl;
      $("khataClaimShotPreview").classList.remove("hidden");
    } catch {
      claimScreenshotDataUrl = "";
      $("khataClaimShotPreview").classList.add("hidden");
    }
  });

  renderKhataView();

  return {
    handleAuthChanged,
    getKhataCreditState,
    getActiveView: () => activeView,
    setActiveView,
    openProfileModal,
    syncStatusForCheckout,
    refreshI18n: () => renderKhataView(),
    destroy: resetAccountState
  };
}
