import { collection, doc, serverTimestamp, setDoc } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { db, restConfig } from "/khata/firebase-config.js";
import { initReadCounterDebugFooter, trackedGetDoc, trackedGetDocs, trackedOnSnapshot } from "/shop/firestore-reads.js";
import { fetchCollectionWithRestFallback, fetchDocWithRestFallback } from "/shared/firestore-rest.js";
import { bindThemeToggleButton, initSharedTheme, loadSharedLang, saveSharedLang } from "/shared/theme.js";
import {
  buildSafeUpiUrl, buildSingleBillWhatsAppText, buildStandaloneKhataWhatsAppText,
  buildWhatsAppShareUrl, computeDueReminderInfo, computeKhataHealthMetrics,
  computeKhataMonthlySummary, extractAvailableMonths, filterStandaloneKhataEntries,
  formatMonthChipLabel, getMonthKeyFromMs, isShareLinkRevokedOrExpired,
  normalizePublicLedgerDocs, parseTimestampMsValue, reconcileLocalClaims
} from "/shared/web-helpers.js";

const VPA_REGEX = /^[A-Za-z0-9._-]{2,}@[A-Za-z0-9.-]{2,}$/;
const PLACEHOLDER_VPAS = new Set(["kalimata.store@upi", "kalimata@upi", "yourupi@upi", "yourname@upi", "yourname@bank", "example@upi", "test@upi", "demo@upi", "placeholder@upi", "store@upi", "name@handle"]);
const DEBIT_TYPES = new Set(["SALE_CREDIT", "CREDIT_GIVEN", "CREDIT", "DEBIT", "REPLACEMENT_DUE", "DUE", "OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT", "INTEREST", "INTEREST_ACCRUED", "INTEREST_CHARGED"]);
const PAYMENT_TYPES = new Set(["PAYMENT_RECEIVED", "PAYMENT", "RETURN_REFUND", "CREDIT_REDUCED", "REFUND"]);
const ALLOWED_MIME_TYPES = new Set(["image/jpeg", "image/jpg", "image/png", "image/webp"]);
const MIN_FILE_BYTES = 5 * 1024;
const MAX_SCREENSHOT_CHARS = 450000;
const CLAIM_TIMEOUT_NO_IMG_MS = 15000;
const CLAIM_TIMEOUT_WITH_IMG_MS = 40000;
const CLAIM_COOLDOWN_MS = 30000;
const PIPELINE_STEPS = ["read", "compress", "encode", "check", "upload"];

const STRINGS = {
  statementSubtitle: ["Digital Khata Statement", "ডিজিটাল খাতা বিবরণী"],
  customerLabel: ["Customer", "গ্রাহক"],
  lastUpdatedLabel: ["Last updated", "সর্বশেষ আপডেট"],
  loadingTitle: ["Loading your Khata…", "আপনার খাতা লোড হচ্ছে…"],
  loadingDesc: ["Fetching latest transactions and balance.", "সর্বশেষ লেনদেন এবং বকেয়া হিসাব আনা হচ্ছে।"],
  invalidLinkTitle: ["Link not valid", "লিঙ্কটি বৈধ নয়"],
  invalidLinkDesc: ["This Khata link is invalid, expired, or has been revoked. Please ask the store for a fresh link.", "এই খাতা লিঙ্কটি সঠিক নয়, মেয়াদ শেষ হয়েছে বা বাতিল করা হয়েছে। অনুগ্রহ করে দোকান থেকে নতুন লিঙ্ক নিন।"],
  loadErrTitle: ["Could not load your Khata", "আপনার খাতা লোড করা যায়নি"],
  loadErrDesc: ["Please check your internet connection and try again.", "অনুগ্রহ করে ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"],
  technicalDetails: ["Technical details", "প্রযুক্তিগত বিবরণ"],
  totalDue: ["Total due", "মোট বকেয়া"],
  liveLabel: ["Live", "লাইভ"],
  noDues: ["No dues", "কোনো বকেয়া নেই"],
  dueRemaining: ["Outstanding balance to pay", "পরিশোধযোগ্য বকেয়া টাকা"],
  advanceCredit: ["Advance credit balance", "অগ্রিম জমা আছে"],
  totalBaki: ["Total credit", "মোট বাকি"],
  totalPaid: ["Total paid", "মোট জমা"],
  claimSubmittedTitle: ["Payment reported", "পেমেন্ট রিপোর্ট পাঠানো হয়েছে"],
  claimSubmittedBody: ["Payment reported: ₹{amount}. The shop will confirm it soon.", "পেমেন্ট জানানো হয়েছে: ₹{amount}। দোকানদার শীঘ্রই নিশ্চিত করবেন।"],
  lastClaimNote: ["You reported ₹{amount} at {time} - waiting for confirmation", "আপনি {time}-এ ₹{amount} জানিয়েছেন - নিশ্চিতকরণের অপেক্ষায়"],
  payNowTitle: ["Pay Now", "এখনই পেমেন্ট করুন"],
  payNowSub: ["Save QR to scan from Gallery in GPay, PhonePe, or Paytm — or copy UPI ID, then tap \"I've Paid\".", "QR সেভ করে GPay, PhonePe বা Paytm-এ গ্যালারি থেকে স্ক্যান করুন অথবা UPI আইডি কপি করে পেমেন্ট করুন, তারপর \"আমি পেমেন্ট করেছি\" ট্যাপ করুন।"],
  upiGalleryHint: ["Save the QR and upload it from Gallery in GPay, PhonePe, or Paytm — or copy the UPI ID below.", "QR সেভ করে GPay, PhonePe বা Paytm অ্যাপে গ্যালারি থেকে স্ক্যান করুন অথবা নিচের UPI আইডি কপি করুন।"],
  upiIdLabel: ["UPI ID", "UPI আইডি"],
  copyUpiId: ["Copy UPI ID", "UPI আইডি কপি করুন"],
  downloadQr: ["Save QR", "QR সেভ করুন"],
  upiNotConfigured: ["Store UPI ID is not configured yet. Please pay at the store or ask the shopkeeper for UPI details.", "দোকানের UPI আইডি এখনও সেট করা হয়নি। অনুগ্রহ করে দোকানে পেমেন্ট করুন বা দোকানদারের থেকে UPI জেনে নিন।"],
  ivePaidBtn: ["I've Paid", "আমি পেমেন্ট করেছি"],
  alreadyPaidHint: ["Already made a payment? Report it to the store for confirmation.", "আগেই পেমেন্ট করে থাকলে যাচাইয়ের জন্য দোকানকে জানান।"],
  transactionsTitle: ["Transactions", "লেনদেনের তালিকা"],
  noTransactions: ["No transactions recorded yet.", "এখনও কোনো লেনদেন নথিভুক্ত হয়নি।"],
  footerNote: ["Read-only customer statement", "শুধুমাত্র দেখার জন্য গ্রাহক খাতা"],
  claimModalTitle: ["Report Payment", "পেমেন্ট জানান"],
  amountLabel: ["Amount Paid (₹)", "প্রদত্ত টাকার পরিমাণ (₹)"],
  noteLabel: ["Note / UTR Reference (optional)", "নোট / UTR নম্বর (ঐচ্ছিক)"],
  notePlaceholder: ["e.g. GPay UTR 4123...", "যেমন GPay UTR 4123..."],
  screenshotLabel: ["Payment Screenshot (optional)", "পেমেন্টের স্ক্রিনশট (ঐচ্ছিক)"],
  removeFile: ["Remove", "মুছুন"],
  screenshotHint: ["Auto-compressed to under 450 KB before upload.", "আপলোডের আগে স্বয়ংক্রিয়ভাবে ৪৫০ KB-এর নিচে কম্প্রেস হবে।"],
  stepRead: ["Read", "পড়া"], stepCompress: ["Compress", "কম্প্রেস"], stepEncode: ["Encode", "এনকোড"],
  stepCheck: ["Check", "যাচাই"], stepUpload: ["Upload", "আপলোড"],
  cancelBtn: ["Cancel", "বাতিল"], submitClaimBtn: ["Submit Payment", "পেমেন্ট জমা দিন"],
  tryAgainBtn: ["Try again", "আবার চেষ্টা করুন"],
  debitTag: ["Due", "বাকি"], creditTag: ["Paid", "জমা"], balPrefix: ["Bal:", "বাকি:"], billPrefix: ["Bill", "বিল"],
  defaultDebitDesc: ["Credit entry", "বাকি এন্ট্রি"], defaultCreditDesc: ["Payment received", "টাকা জমা"],
  copiedUpi: ["UPI ID copied", "UPI আইডি কপি হয়েছে"], copyFailed: ["Could not copy UPI ID", "UPI আইডি কপি করা যায়নি"],
  qrDownloaded: ["QR downloaded", "QR ডাউনলোড হয়েছে"], qrUnavailable: ["QR could not be generated", "QR তৈরি করা যায়নি"],
  statusRead: ["Reading screenshot…", "স্ক্রিনশট পড়া হচ্ছে…"],
  statusReadRetry: ["Retrying image read…", "আবার স্ক্রিনশট পড়ার চেষ্টা হচ্ছে…"],
  statusCompress: ["Compressing screenshot…", "ছবি কম্প্রেস করা হচ্ছে…"],
  statusCheck: ["Checking payment details…", "পেমেন্ট তথ্য যাচাই হচ্ছে…"],
  statusUpload: ["Uploading payment report…", "পেমেন্ট রিপোর্ট আপলোড হচ্ছে…"],
  statusStillSending: ["Still sending - please wait. Do NOT tap Submit again.", "এখনও পাঠানো হচ্ছে - অনুগ্রহ করে অপেক্ষা করুন। আবার Submit ট্যাপ করবেন না।"],
  errInvalidAmount: ["Please enter a valid payment amount greater than ₹0.", "অনুগ্রহ করে ₹০-এর বেশি সঠিক পরিমাণ লিখুন।"],
  errSmallFile: ["Selected file is under 5 KB and looks like an incomplete cloud file. Choose it again from Files or Gallery, or submit without a screenshot.", "ফাইলটির আকার ৫ KB-এর কম এবং অসম্পূর্ণ মনে হচ্ছে। Files বা Gallery থেকে আবার দিন, অথবা স্ক্রিনশট ছাড়াই জমা দিন।"],
  errNotImage: ["Please choose a JPG, PNG, or WebP screenshot, or submit without a screenshot.", "অনুগ্রহ করে একটি JPG, PNG বা WebP ছবি নির্বাচন করুন, অথবা স্ক্রিনশট ছাড়াই জমা দিন।"],
  errReadPhoto: ["Could not read this photo. Choose it again from Files or Gallery, or submit without a screenshot.", "এই ছবিটি পড়া যায়নি। Files বা Gallery থেকে আবার নির্বাচন করুন, অথবা স্ক্রিনশট ছাড়াই জমা দিন।"],
  errTooLarge: ["Screenshot could not be compressed under 450 KB. Please choose a smaller image or submit without a screenshot.", "স্ক্রিনশটটি ৪৫০ KB-এর নিচে কম্প্রেস করা যায়নি। ছোট ছবি দিন অথবা স্ক্রিনশট ছাড়াই জমা দিন।"],
  errGenericClaim: ["Could not submit your payment report right now. Please try again.", "এই মুহূর্তে পেমেন্ট রিপোর্ট পাঠানো যায়নি। অনুগ্রহ করে আবার চেষ্টা করুন।"],
  visitShopBtn: ["Shop", "দোকান"],
  browseStoreCta: ["Browse Online Store", "অনলাইন স্টোর দেখুন"],
  printBtn: ["Print / PDF", "প্রিন্ট / PDF"],
  filterAll: ["All", "সব"],
  filterCredits: ["Due Added", "বাকি যোগ"],
  filterPayments: ["Payments", "পেমেন্ট"],
  noFilteredTransactions: ["No matching transactions in this category.", "এই বিভাগে কোনো লেনদেন নেই।"],
  khataShopTitle: ["Order Groceries Online", "অনলাইনে মুদি সামগ্রী অর্ডার করুন"],
  khataShopSub: ["Browse daily essentials, offers & quick pickup from our online store.", "দৈনন্দিন পণ্য, অফার ও দ্রুত পিকআপের জন্য আমাদের অনলাইন স্টোর দেখুন।"],
  whatsappBtn: ["WhatsApp", "হোয়াটসঅ্যাপ"],
  callStoreBtn: ["Call Store", "দোকানে কল"],
  khataWaGreeting: ["Hello, I have a question regarding my KMVS Khata statement.", "নমস্কার, আমার KMVS খাতা হিসাব সম্পর্কে একটি প্রশ্ন আছে।"],
  searchPlaceholder: ["Search items or bill number…", "পণ্য বা বিল নম্বর খুঁজুন…"],
  detailsShow: ["Details ▾", "বিবরণ ▾"],
  detailsHide: ["Hide details ▴", "বিবরণ লুকান ▴"],
  detailsUnavailable: ["Details not available for this entry", "এই এন্ট্রির বিস্তারিত বিবরণ উপলব্ধ নয়"],
  subtotalLabel: ["Subtotal", "মোট (ডিসকাউন্ট আগে)"],
  discountLabel: ["Discount", "ডিসকাউন্ট"],
  totalLabel: ["Total", "সর্বমোট"],
  paidNowLabel: ["Paid now", "নগদ/জমা দেওয়া হয়েছে"],
  dueAddedLabel: ["Added to due", "বাকিতে যোগ"],
  paymentModeLabel: ["Payment mode", "পেমেন্ট মাধ্যম"],
  noteFieldLabel: ["Note", "নোট"],
  balanceFlowLabel: ["Balance", "ব্যালেন্স"],
  noSearchMatches: ["No transactions match your search.", "আপনার খোঁজার সাথে কোনো লেনদেন মেলেনি।"],
  paidProgressLabel: ["Repayment progress", "পরিশোধের অগ্রগতি"],
  payNowShort: ["Pay Now", "পেমেন্ট করুন"],
  shareSummaryBtn: ["WhatsApp", "শেয়ার"],
  claimTrackerTitle: ["Your Payment Reports", "আপনার পেমেন্ট রিপোর্ট"],
  claimStatusPending: ["Pending Review", "যাচাইয়ের অপেক্ষায়"],
  claimStatusConfirmed: ["Confirmed", "নিশ্চিত হয়েছে"],
  payChipFull: ["Full Due", "সম্পূর্ণ বাকি"],
  payChipCustom: ["Custom", "নিজের মতো"],
  customAmtLabel: ["Enter amount (₹)", "টাকা লিখুন (₹)"],
  monthlySummaryTitle: ["This Month Summary", "এই মাসের হিসাব"],
  monthAddedLabel: ["Billed", "এই মাসে বাকি"],
  monthPaidLabel: ["Paid", "এই মাসে জমা"],
  monthNetLabel: ["Net", "নিট পরিবর্তন"],
  dueReminderText: ["Due pending for {days} days", "{days} দিন ধরে বকেয়া আছে"],
  monthAll: ["All Time", "সব সময়"],
  monthThis: ["This Month", "এই মাস"],
  monthLast: ["Last Month", "গত মাস"],
  month7d: ["Last 7 Days", "গত ৭ দিন"],
  billDrawerTitle: ["Bill Details", "বিলের বিবরণ"],
  viewBillBtn: ["View Bill ↗", "বিল দেখুন ↗"],
  shareBillWaBtn: ["Share Bill", "বিল শেয়ার"],
  printBillBtn: ["Print Bill", "বিল প্রিন্ট"]
};

const state = {
  lang: loadSharedLang(), token: "", customerId: "", customerName: "", storeName: "KMVS", storePhone: "",
  upiVpa: "", entries: [], txFilter: "ALL", monthFilter: "ALL", searchQuery: "", expandedIds: new Set(),
  currentDue: 0, totalDebit: 0, totalCredit: 0,
  payChipMode: "FULL", selectedPayAmount: 0, activeDrawerRow: null,
  lastUpdated: null, lastQrUrl: "", submitting: false, readingFile: false,
  filePickSeq: 0, screenshotDataUrl: "", screenshotRawBytes: 0,
  activeClaimId: "", claimSentOnce: false, lastReportedClaim: null, localClaims: [],
  lastSuccessAmount: null, claimCooldownUntil: 0, cooldownTimerId: null
};

const $ = (id) => document.getElementById(id);
const t = (key) => (STRINGS[key] ? STRINGS[key][state.lang === "bn" ? 1 : 0] : key);
const toBnDigits = (s) => String(s).replace(/\d/g, (d) => "০১২৩৪৫৬৭৮৯"[Number(d)]);
const makeErr = (msg, key) => Object.assign(new Error(msg), key ? { userMessageKey: key } : {});

function makeEl(tag, className, text) {
  const el = document.createElement(tag);
  if (className) el.className = className;
  if (text !== undefined) el.textContent = text;
  return el;
}

function formatMoney(val) {
  const f = (Number.isFinite(val) ? Math.abs(val) : 0).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return state.lang === "bn" ? `₹${toBnDigits(f)}` : `₹${f}`;
}

function formatDateTime(ms) {
  if (!ms) return "—";
  const s = new Date(ms).toLocaleString("en-IN", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hour12: true });
  return state.lang === "bn" ? toBnDigits(s) : s;
}

function formatTimeHHMM(ms) {
  const d = new Date(ms);
  const hh = String(d.getHours()).padStart(2, "0");
  const mm = String(d.getMinutes()).padStart(2, "0");
  const s = `${hh}:${mm}`;
  return state.lang === "bn" ? toBnDigits(s) : s;
}

function sanitizeVpa(raw) {
  const trimmed = String(raw || "").trim();
  return trimmed && !PLACEHOLDER_VPAS.has(trimmed.toLowerCase()) && VPA_REGEX.test(trimmed) ? trimmed : "";
}

function extractShareToken() {
  const params = new URLSearchParams(window.location.search);
  let candidate = (params.get("t") || params.get("token") || "").trim();
  if (!candidate) {
    const parts = window.location.pathname.split("/").filter(Boolean);
    const idx = parts.findIndex((p) => p.toLowerCase() === "khata");
    if (idx >= 0 && parts[idx + 1] && parts[idx + 1] !== "index.html") {
      try { candidate = decodeURIComponent(parts[idx + 1]).trim(); } catch { candidate = ""; }
    }
  }
  return /^[A-Za-z0-9_-]{4,128}$/.test(candidate) ? candidate : "";
}

function parseTimestampMs(raw) {
  if (typeof raw === "number" && Number.isFinite(raw)) return raw;
  if (raw && typeof raw.toMillis === "function") return raw.toMillis();
  if (raw && typeof raw.seconds === "number") return raw.seconds * 1000;
  const n = Number(raw);
  return Number.isFinite(n) && n > 0 ? n : 0;
}

function isPaymentLedgerEntry(entry) {
  const type = String(entry.type || "").trim().toUpperCase();
  const note = String(entry.note || "");
  if (PAYMENT_TYPES.has(type) || (type === "CREDIT" && /return|refund/i.test(note))) return true;
  return !(DEBIT_TYPES.has(type) || /credit|due|opening/i.test(note));
}

function formatSignedMoney(val) {
  const n = Number.isFinite(val) ? val : 0;
  return `${n < -0.005 ? "−" : ""}${formatMoney(Math.abs(n))}`;
}

function formatCleanQtyText(rawQty) {
  const clean = String(rawQty || "").trim().replace(/^(\d+)\.0+(?=\s|$)/, "$1");
  return state.lang === "bn" ? toBnDigits(clean) : clean;
}

function normalizeMirrorItems(rawItems) {
  if (!Array.isArray(rawItems)) return [];
  return rawItems.slice(0, 60).map((it) => {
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
  }).filter(Boolean);
}

function optionalNum(val) {
  if (val === null || val === undefined || val === "") return null;
  const n = Number(val);
  return Number.isFinite(n) ? n : null;
}

function computeLedgerRows(rawEntries) {
  const rankOf = (entry) => (isPaymentLedgerEntry(entry) ? 2 : 1);
  const sortedAsc = [...rawEntries].sort((a, b) =>
    (a.datetime - b.datetime) || (rankOf(a) - rankOf(b)) || a.id.localeCompare(b.id)
  );
  let running = 0, totalDebit = 0, totalCredit = 0;
  const annotated = sortedAsc.map((entry) => {
    const amt = Math.max(0, Number(entry.amount) || 0);
    const isPayment = isPaymentLedgerEntry(entry);
    const balanceBefore = Math.round(running * 100) / 100;
    if (isPayment) { running -= amt; totalCredit += amt; } else { running += amt; totalDebit += amt; }
    const balanceAfter = Math.round(running * 100) / 100;
    return { ...entry, amount: amt, isPayment, balanceBefore, runningBalance: balanceAfter };
  });
  return {
    rowsNewestFirst: annotated.reverse(),
    currentDue: Math.round(running * 100) / 100,
    totalDebit: Math.round(totalDebit * 100) / 100,
    totalCredit: Math.round(totalCredit * 100) / 100
  };
}

function buildDynamicUpiUrl(upiVpa, storeName, amount) {
  const cleanVpa = sanitizeVpa(upiVpa);
  const rounded = Math.round(amount * 100) / 100;
  if (!cleanVpa || !Number.isFinite(rounded) || rounded <= 0) return "";
  const pn = encodeURIComponent(String(storeName || "Store").trim().slice(0, 50));
  const tr = encodeURIComponent(`KHATA${state.token.slice(0, 12).toUpperCase()}`);
  return `upi://pay?pa=${cleanVpa}&pn=${pn}&am=${rounded.toFixed(2)}&cu=INR&tn=Khata%20Due%20Payment&tr=${tr}&mc=0000&mode=02&purpose=00`;
}

function renderQrToCanvas(canvas, text, borderPx) {
  if (typeof window.qrcode !== "function") return false;
  const qr = window.qrcode(0, "M");
  qr.addData(text);
  qr.make();
  const count = qr.getModuleCount();
  const cell = Math.max(4, Math.floor(220 / count));
  const totalPx = cell * count + borderPx * 2;
  canvas.width = totalPx;
  canvas.height = totalPx;
  const ctx = canvas.getContext("2d");
  ctx.fillStyle = "#FFFFFF";
  ctx.fillRect(0, 0, totalPx, totalPx);
  ctx.fillStyle = "#000000";
  for (let r = 0; r < count; r += 1) {
    for (let c = 0; c < count; c += 1) {
      if (qr.isDark(r, c)) ctx.fillRect(borderPx + c * cell, borderPx + r * cell, cell, cell);
    }
  }
  return true;
}

function showToast(msg) {
  const el = $("toast");
  el.textContent = msg;
  el.classList.remove("hidden");
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => el.classList.add("hidden"), 2600);
}

/* ---------- Local Claims History & Cooldown UI ---------- */
function getLastClaimStorageKey() {
  return `kmvs_khata_last_claim_${state.customerId || state.token || "default"}`;
}

function getClaimListStorageKey() {
  return `kmvs_khata_claims_${state.customerId || state.token || "default"}`;
}

function saveLastReportedClaim(claimInfo) {
  state.lastReportedClaim = claimInfo;
  try {
    sessionStorage.setItem(getLastClaimStorageKey(), JSON.stringify(claimInfo));
  } catch { /* ignore storage restrictions */ }
  const nextList = [claimInfo, ...state.localClaims.filter((c) => c.claimId !== claimInfo.claimId)].slice(0, 5);
  state.localClaims = nextList;
  try {
    localStorage.setItem(getClaimListStorageKey(), JSON.stringify(nextList));
  } catch { /* ignore storage restrictions */ }
}

function loadLastReportedClaim() {
  try {
    const rawList = localStorage.getItem(getClaimListStorageKey());
    if (rawList) {
      const arr = JSON.parse(rawList);
      if (Array.isArray(arr)) {
        state.localClaims = arr.filter((c) => c && Number.isFinite(c.amount) && c.amount > 0 && Number.isFinite(c.reportedAt)).slice(0, 5);
      }
    }
  } catch { /* ignore */ }
  try {
    const raw = sessionStorage.getItem(getLastClaimStorageKey());
    if (raw) {
      const parsed = JSON.parse(raw);
      if (parsed && Number.isFinite(parsed.amount) && parsed.amount > 0 && Number.isFinite(parsed.reportedAt)) {
        state.lastReportedClaim = parsed;
        if (!state.localClaims.some((c) => c.claimId === parsed.claimId)) {
          state.localClaims = [parsed, ...state.localClaims].slice(0, 5);
        }
        const remaining = parsed.reportedAt + CLAIM_COOLDOWN_MS - Date.now();
        if (remaining > 0) startClaimCooldown(parsed.reportedAt + CLAIM_COOLDOWN_MS);
      }
    }
  } catch { /* ignore storage restrictions */ }
}

function renderClaimTracker() {
  const card = $("claimTrackerCard");
  const list = $("claimTrackerList");
  const countChip = $("claimTrackerCount");
  if (!card || !list) return;
  if (!state.localClaims.length) {
    card.classList.add("hidden");
    list.replaceChildren();
    return;
  }
  const normalizedLedger = state.entries.map((r) => ({
    type: r.isPayment ? "CREDIT" : "DEBIT",
    amount: r.amount,
    timestampMs: r.datetime
  }));
  const reconciled = reconcileLocalClaims(state.localClaims, normalizedLedger);
  list.replaceChildren();
  for (const item of reconciled) {
    const li = makeEl("li", "claim-tracker-item");
    const left = makeEl("div", "claim-tracker-left");
    left.append(makeEl("strong", "claim-tracker-amt", formatMoney(item.amount)));
    const metaParts = [formatDateTime(item.reportedAt)];
    if (item.note) metaParts.push(item.note);
    left.append(makeEl("span", "claim-tracker-meta", metaParts.join(" • ")));
    const isConfirmed = item.status === "confirmed";
    const pill = makeEl(
      "span",
      `claim-status-pill ${isConfirmed ? "is-confirmed" : "is-pending"}`,
      isConfirmed ? t("claimStatusConfirmed") : t("claimStatusPending")
    );
    li.append(left, pill);
    list.append(li);
  }
  if (countChip) countChip.textContent = state.lang === "bn" ? toBnDigits(reconciled.length) : String(reconciled.length);
  card.classList.remove("hidden");
}

function ensureDynamicClaimUi() {
  const errorBox = $("claimErrorBox");
  if (errorBox && !$("retryClaimBtn")) {
    const retryBtn = makeEl("button", "m3-btn m3-btn-outlined hidden", t("tryAgainBtn"));
    retryBtn.id = "retryClaimBtn";
    retryBtn.type = "button";
    retryBtn.style.cssText = "width:100%;margin-top:10px;min-height:42px;";
    retryBtn.addEventListener("click", () => { void submitActiveClaim(); });
    errorBox.insertBefore(retryBtn, $("claimTechDetails"));
  }
  for (const [btnId, noteId] of [["openClaimBtn", "lastClaimNoteMain"], ["openClaimBtnAlt", "lastClaimNoteAlt"]]) {
    const btn = $(btnId);
    if (btn && !$(noteId)) {
      const note = makeEl("p", "field-hint hidden");
      note.id = noteId;
      note.style.cssText = "margin:8px 0 0;text-align:center;color:var(--md-primary);font-weight:600;font-size:12.5px;";
      btn.insertAdjacentElement("afterend", note);
    }
  }
}

function renderLastClaimNotes() {
  ensureDynamicClaimUi();
  const info = state.lastReportedClaim;
  const text = info
    ? t("lastClaimNote")
      .replace("{amount}", formatMoney(info.amount).replace(/^₹/, ""))
      .replace("{time}", formatTimeHHMM(info.reportedAt))
    : "";
  for (const id of ["lastClaimNoteMain", "lastClaimNoteAlt"]) {
    const el = $(id);
    if (!el) continue;
    el.textContent = text;
    el.classList.toggle("hidden", !info);
  }
}

function updatePaidButtonCooldownUi() {
  const remainingMs = state.claimCooldownUntil - Date.now();
  const secs = remainingMs > 0 ? Math.ceil(remainingMs / 1000) : 0;
  const baseLabel = t("ivePaidBtn");
  const label = secs > 0
    ? (state.lang === "bn" ? `${baseLabel} (${toBnDigits(secs)} সে.)` : `${baseLabel} (${secs}s)`)
    : baseLabel;
  for (const id of ["openClaimBtn", "openClaimBtnAlt"]) {
    const btn = $(id);
    if (!btn) continue;
    btn.disabled = secs > 0;
    const span = btn.querySelector("span") || btn;
    span.textContent = label;
  }
  if (secs <= 0 && state.cooldownTimerId !== null) {
    clearInterval(state.cooldownTimerId);
    state.cooldownTimerId = null;
  }
}

function startClaimCooldown(untilMs) {
  state.claimCooldownUntil = untilMs;
  updatePaidButtonCooldownUi();
  if (state.cooldownTimerId !== null) clearInterval(state.cooldownTimerId);
  state.cooldownTimerId = setInterval(updatePaidButtonCooldownUi, 500);
}

function resolveSelectedPayAmount() {
  const due = Math.max(0, Math.round(state.currentDue * 100) / 100);
  if (state.payChipMode === "500") return Math.min(due > 0 ? due : 500, 500);
  if (state.payChipMode === "200") return Math.min(due > 0 ? due : 200, 200);
  if (state.payChipMode === "CUSTOM") {
    const parsed = Number.parseFloat($("upiCustomAmtInput")?.value || "");
    if (Number.isFinite(parsed) && parsed > 0) return Math.round(parsed * 100) / 100;
    return due;
  }
  return due;
}

function updateDynamicUpiQrUi() {
  const hasDue = state.currentDue > 0.005;
  const hasValidUpi = Boolean(state.upiVpa);
  if (!hasDue || !hasValidUpi) return;

  const amt = resolveSelectedPayAmount();
  state.selectedPayAmount = amt;

  document.querySelectorAll(".upi-amt-chip").forEach((chip) => {
    const mode = chip.getAttribute("data-amt-mode");
    chip.classList.toggle("active", mode === state.payChipMode);
    if (mode === "500") chip.classList.toggle("hidden", state.currentDue <= 500.01);
    if (mode === "200") chip.classList.toggle("hidden", state.currentDue <= 200.01);
  });
  $("upiCustomAmtWrap")?.classList.toggle("hidden", state.payChipMode !== "CUSTOM");

  const safeUrl = buildSafeUpiUrl({
    vpa: state.upiVpa,
    payeeName: state.storeName || "Store",
    amount: amt,
    note: `Khata Payment ${state.token.slice(0, 8).toUpperCase()}`
  });
  state.lastQrUrl = safeUrl || buildDynamicUpiUrl(state.upiVpa, state.storeName, amt);
  $("qrAmountPill").textContent = formatMoney(amt);
  $("upiIdValue").textContent = state.upiVpa;

  if (state.lastQrUrl) renderQrToCanvas($("upiQrCanvas"), state.lastQrUrl, 12);
}

function renderMonthFilterBar() {
  const bar = $("txMonthFilterBar");
  if (!bar) return;
  bar.replaceChildren();
  const presets = [
    { key: "ALL", label: t("monthAll") },
    { key: "THIS_MONTH", label: t("monthThis") },
    { key: "LAST_MONTH", label: t("monthLast") },
    { key: "LAST_7D", label: t("month7d") }
  ];
  const normalizedForMonths = state.entries.map((r) => ({ timestampMs: r.datetime }));
  const dynamicMonths = extractAvailableMonths(normalizedForMonths, state.lang, 5);
  const allChips = [...presets, ...dynamicMonths.map((m) => ({ key: m.key, label: m.label }))];

  for (const chipDef of allChips) {
    const btn = makeEl("button", `tx-month-chip${state.monthFilter === chipDef.key ? " active" : ""}`, chipDef.label);
    btn.type = "button";
    btn.setAttribute("role", "tab");
    btn.setAttribute("aria-selected", String(state.monthFilter === chipDef.key));
    btn.addEventListener("click", () => {
      state.monthFilter = chipDef.key;
      renderMonthFilterBar();
      renderTransactionsList();
    });
    bar.append(btn);
  }
}

function applyTranslations() {
  document.documentElement.lang = state.lang === "bn" ? "bn" : "en";
  document.querySelectorAll("[data-i18n]").forEach((el) => { el.textContent = t(el.getAttribute("data-i18n")); });
  document.querySelectorAll("[data-i18n-placeholder]").forEach((el) => { el.setAttribute("placeholder", t(el.getAttribute("data-i18n-placeholder"))); });
  $("langEnBtn").classList.toggle("active", state.lang === "en");
  $("langBnBtn").classList.toggle("active", state.lang === "bn");
  themeToggleHandle?.refresh?.();
  const retryBtn = $("retryClaimBtn");
  if (retryBtn) retryBtn.textContent = t("tryAgainBtn");
  if (state.lastSuccessAmount !== null) {
    $("claimSuccessMsg").textContent = t("claimSubmittedBody").replace("{amount}", formatMoney(state.lastSuccessAmount).replace(/^₹/, ""));
  }
  renderStatement();
  renderLastClaimNotes();
  renderClaimTracker();
  updatePaidButtonCooldownUi();
  if (state.activeDrawerRow) renderBillDrawer(state.activeDrawerRow);
}

function renderStatement() {
  const title = state.storeName || "KMVS";
  $("storeName").textContent = title;
  $("footerStoreName").textContent = title;
  document.title = `${title} — ${t("statementSubtitle")}`;
  if (state.customerId) {
    $("customerName").textContent = state.customerName || t("customerLabel");
    $("customerMetaBar").classList.remove("hidden");
  }
  $("lastUpdated").textContent = state.lastUpdated ? formatDateTime(state.lastUpdated) : "—";

  const due = state.currentDue;
  const hasDue = due > 0.005;
  $("dueCard").classList.toggle("due-owing", hasDue);
  $("dueCard").classList.toggle("due-clear", !hasDue);
  $("dueAmount").textContent = hasDue ? formatMoney(due) : formatMoney(0);
  $("dueStatusText").textContent = hasDue ? t("dueRemaining") : (due < -0.005 ? `${t("advanceCredit")}: ${formatMoney(Math.abs(due))}` : t("noDues"));
  $("totalDebitText").textContent = formatMoney(state.totalDebit);
  $("totalCreditText").textContent = formatMoney(state.totalCredit);

  // Smart Due Reminder Badge (shown when unpaid for 7+ days)
  const normalizedForInsights = state.entries.map((r) => ({
    type: r.isPayment ? "CREDIT" : "DEBIT",
    amount: r.amount,
    timestampMs: r.datetime,
    balanceAfter: r.runningBalance
  }));
  const reminder = computeDueReminderInfo({
    currentDue: state.currentDue,
    entries: normalizedForInsights,
    nowMs: Date.now(),
    minDays: 7
  });
  const reminderEl = $("dueReminderPill");
  if (reminderEl) {
    if (reminder.shouldRemind) {
      const daysStr = state.lang === "bn" ? toBnDigits(reminder.daysPending) : String(reminder.daysPending);
      reminderEl.textContent = `⏰ ${t("dueReminderText").replace("{days}", daysStr)}`;
      reminderEl.classList.remove("hidden");
    } else {
      reminderEl.classList.add("hidden");
    }
  }

  // Monthly Spending Summary Card
  const monthCard = $("khataMonthlySummaryCard");
  if (monthCard) {
    const monthly = computeKhataMonthlySummary(normalizedForInsights, Date.now());
    const hasHistory = state.entries.length > 0;
    monthCard.classList.toggle("hidden", !hasHistory);
    if (hasHistory) {
      const curMonthKey = getMonthKeyFromMs(Date.now());
      const periodEl = $("monthlySummaryPeriod");
      if (periodEl) periodEl.textContent = formatMonthChipLabel(curMonthKey, state.lang);
      if ($("monthAddedVal")) $("monthAddedVal").textContent = formatMoney(monthly.thisMonthAdded);
      if ($("monthPaidVal")) $("monthPaidVal").textContent = formatMoney(monthly.thisMonthPaid);
      const netEl = $("monthNetVal");
      if (netEl) {
        const net = monthly.netChange;
        const prefix = net > 0.005 ? "+" : (net < -0.005 ? "−" : "");
        netEl.textContent = `${prefix}${formatMoney(Math.abs(net))}`;
        netEl.classList.toggle("is-debit", net > 0.005);
        netEl.classList.toggle("is-credit", net < -0.005);
      }
    }
  }

  // Visual Paid Ratio Meter
  const health = computeKhataHealthMetrics({
    currentDue: state.currentDue,
    totalCharged: state.totalDebit,
    totalPaid: state.totalCredit
  });
  const pctEl = $("khataHealthPct");
  const fillEl = $("khataHealthBarFill");
  if (pctEl) pctEl.textContent = `${state.lang === "bn" ? toBnDigits(health.paidPercent) : health.paidPercent}%`;
  if (fillEl) {
    fillEl.style.width = `${health.paidPercent}%`;
    fillEl.classList.toggle("is-full", health.paidPercent >= 100);
  }
  $("heroPayNowBtn")?.classList.toggle("hidden", !hasDue);

  const hasValidUpi = Boolean(state.upiVpa);
  $("paySection").classList.toggle("hidden", !hasDue);
  $("paidOnlySection").classList.toggle("hidden", hasDue);
  if (hasDue) {
    $("upiReadyBox").classList.toggle("hidden", !hasValidUpi);
    $("upiMissingBox").classList.toggle("hidden", hasValidUpi);
    if (hasValidUpi) {
      updateDynamicUpiQrUi();
    }
  }

  // Support WhatsApp / Call links
  const rawDigits = String(state.storePhone || "").replace(/\D+/g, "");
  const waDigits = rawDigits.length === 10 ? `91${rawDigits}` : (rawDigits.length === 11 && rawDigits.startsWith("0") ? `91${rawDigits.slice(1)}` : (rawDigits.length >= 11 && rawDigits.length <= 15 ? rawDigits : ""));
  const supportRow = $("khataSupportBtns");
  const waBtn = $("khataWaBtn");
  const callBtn = $("khataCallBtn");
  if (supportRow && waBtn && callBtn) {
    if (waDigits) {
      waBtn.href = `https://wa.me/${waDigits}?text=${encodeURIComponent(t("khataWaGreeting"))}`;
      waBtn.classList.remove("hidden");
    } else waBtn.classList.add("hidden");
    if (state.storePhone) {
      callBtn.href = `tel:${state.storePhone.replace(/\s+/g, "")}`;
      callBtn.classList.remove("hidden");
    } else callBtn.classList.add("hidden");
    supportRow.classList.toggle("hidden", !waDigits && !state.storePhone);
  }

  const fmtCount = (n) => (state.lang === "bn" ? toBnDigits(n) : String(n));
  const debitCount = state.entries.filter((r) => !r.isPayment).length;
  const paymentCount = state.entries.filter((r) => r.isPayment).length;
  $("txCountChip").textContent = fmtCount(state.entries.length);
  if ($("txCountAll")) $("txCountAll").textContent = fmtCount(state.entries.length);
  if ($("txCountDebit")) $("txCountDebit").textContent = fmtCount(debitCount);
  if ($("txCountPayment")) $("txCountPayment").textContent = fmtCount(paymentCount);

  document.querySelectorAll(".tx-filter-chip").forEach((chip) => {
    const active = chip.getAttribute("data-tx-filter") === state.txFilter;
    chip.classList.toggle("active", active);
    chip.setAttribute("aria-selected", String(active));
  });

  renderMonthFilterBar();
  renderClaimTracker();
  renderTransactionsList();
}

function entryMatchesSearch(row, queryLower) {
  if (!queryLower) return true;
  if (row.note && row.note.toLowerCase().includes(queryLower)) return true;
  if (row.billNo && row.billNo.toLowerCase().includes(queryLower)) return true;
  if (row.referenceId && row.referenceId.toLowerCase().includes(queryLower)) return true;
  if (row.paymentMode && row.paymentMode.toLowerCase().includes(queryLower)) return true;
  if (Array.isArray(row.items)) {
    for (const item of row.items) {
      if (item.n && item.n.toLowerCase().includes(queryLower)) return true;
      if (item.nb && item.nb.toLowerCase().includes(queryLower)) return true;
    }
  }
  return false;
}

function buildDetailSummaryRow(label, value, extraClass = "") {
  const row = makeEl("div", `tx-summary-row ${extraClass}`.trim());
  row.append(makeEl("span", "", label), makeEl("strong", "", value));
  return row;
}

function buildExpandedDetailsPanel(row, fallbackBillTag) {
  const panel = makeEl("div", "tx-details-panel");
  const displayBill = row.billNo || (fallbackBillTag ? `#${fallbackBillTag}` : "");
  const head = makeEl("div", "tx-detail-head");
  if (displayBill) {
    head.append(makeEl("span", "tx-detail-bill", `${t("billPrefix")} ${displayBill}`));
  }
  head.append(makeEl("span", "", formatDateTime(row.datetime)));
  panel.append(head);

  const hasItems = Array.isArray(row.items) && row.items.length > 0;
  const hasBillTotals = row.subtotal !== null || row.total !== null || row.dueAdded !== null;
  const hasPaymentMeta = row.isPayment && (row.paymentMode || row.billNo || row.note);

  if (hasItems) {
    const ul = makeEl("ul", "tx-items-list");
    for (const item of row.items) {
      const name = state.lang === "bn" && item.nb ? item.nb : item.n;
      const qty = formatCleanQtyText(item.q);
      const lineText = qty
        ? `${name} — ${qty} × ${formatMoney(item.r)} = ${formatMoney(item.a)}`
        : `${name} — ${formatMoney(item.a)}`;
      ul.append(makeEl("li", "tx-item-line", lineText));
    }
    panel.append(ul);

    const summary = makeEl("div", "tx-summary-grid");
    const itemsSum = row.items.reduce((acc, it) => acc + (Number(it.a) || 0), 0);
    const subVal = row.subtotal !== null ? row.subtotal : itemsSum;
    const discVal = row.discount !== null ? row.discount : 0;
    const totalVal = row.total !== null ? row.total : Math.max(0, subVal - discVal);
    summary.append(buildDetailSummaryRow(t("subtotalLabel"), formatMoney(subVal)));
    if (discVal > 0.005) {
      summary.append(buildDetailSummaryRow(t("discountLabel"), `−${formatMoney(discVal)}`, "is-discount"));
    }
    summary.append(buildDetailSummaryRow(t("totalLabel"), formatMoney(totalVal), "is-total"));
    if (row.paidNow !== null) {
      summary.append(buildDetailSummaryRow(t("paidNowLabel"), formatMoney(row.paidNow)));
    }
    if (row.dueAdded !== null) {
      summary.append(buildDetailSummaryRow(t("dueAddedLabel"), formatMoney(row.dueAdded), "is-due"));
    }
    if (row.paymentMode) {
      summary.append(buildDetailSummaryRow(t("paymentModeLabel"), row.paymentMode));
    }
    summary.append(
      buildDetailSummaryRow(
        t("balanceFlowLabel"),
        `${formatSignedMoney(row.balanceBefore)} → ${formatSignedMoney(row.runningBalance)}`
      )
    );
    panel.append(summary);
  } else if (hasBillTotals || hasPaymentMeta) {
    const summary = makeEl("div", "tx-summary-grid");
    if (row.paymentMode) {
      summary.append(buildDetailSummaryRow(t("paymentModeLabel"), row.paymentMode));
    }
    if (row.subtotal !== null) {
      summary.append(buildDetailSummaryRow(t("subtotalLabel"), formatMoney(row.subtotal)));
    }
    if (row.discount !== null && row.discount > 0.005) {
      summary.append(buildDetailSummaryRow(t("discountLabel"), `−${formatMoney(row.discount)}`, "is-discount"));
    }
    if (row.total !== null) {
      summary.append(buildDetailSummaryRow(t("totalLabel"), formatMoney(row.total), "is-total"));
    }
    if (row.paidNow !== null) {
      summary.append(buildDetailSummaryRow(t("paidNowLabel"), formatMoney(row.paidNow)));
    }
    if (row.dueAdded !== null) {
      summary.append(buildDetailSummaryRow(t("dueAddedLabel"), formatMoney(row.dueAdded), "is-due"));
    }
    if (row.note) {
      summary.append(buildDetailSummaryRow(t("noteFieldLabel"), row.note));
    }
    summary.append(
      buildDetailSummaryRow(
        t("balanceFlowLabel"),
        `${formatSignedMoney(row.balanceBefore)} → ${formatSignedMoney(row.runningBalance)}`
      )
    );
    panel.append(summary);
  } else {
    panel.append(makeEl("p", "tx-detail-empty", t("detailsUnavailable")));
    const summary = makeEl("div", "tx-summary-grid");
    if (row.note) {
      summary.append(buildDetailSummaryRow(t("noteFieldLabel"), row.note));
    }
    summary.append(
      buildDetailSummaryRow(
        t("balanceFlowLabel"),
        `${formatSignedMoney(row.balanceBefore)} → ${formatSignedMoney(row.runningBalance)}`
      )
    );
    panel.append(summary);
  }

  return panel;
}

function renderBillDrawer(row) {
  if (!row) return;
  const refTag = row.referenceId ? row.referenceId.slice(-6).toUpperCase() : "";
  const billLabel = row.billNo ? `${t("billPrefix")} ${row.billNo}` : (refTag ? `${t("billPrefix")} #${refTag}` : t("billDrawerTitle"));
  $("billDrawerTitle").textContent = billLabel;
  $("billDrawerSub").textContent = `${row.isPayment ? t("creditTag") : t("debitTag")} • ${formatDateTime(row.datetime)}`;
  const body = $("billDrawerBody");
  body.replaceChildren(buildExpandedDetailsPanel(row, refTag));
}

function openBillDrawer(row) {
  state.activeDrawerRow = row;
  renderBillDrawer(row);
  $("billDrawerBackdrop")?.classList.remove("hidden");
}

function closeBillDrawer() {
  state.activeDrawerRow = null;
  $("billDrawerBackdrop")?.classList.add("hidden");
  $("billDrawerBackdrop")?.classList.remove("print-active-bill");
  document.body.classList.remove("print-single-bill");
}

function handleShareSummaryWhatsApp() {
  const mappedEntries = state.entries.map((r) => ({
    type: r.isPayment ? "CREDIT" : "DEBIT",
    amount: r.amount,
    description: r.note || (r.billNo ? `Bill ${r.billNo}` : (r.isPayment ? t("defaultCreditDesc") : t("defaultDebitDesc")))
  }));
  const msg = buildStandaloneKhataWhatsAppText({
    storeName: state.storeName || "KMVS",
    customerName: state.customerName || "",
    currentDue: state.currentDue,
    totalCharged: state.totalDebit,
    totalPaid: state.totalCredit,
    entries: mappedEntries,
    lang: state.lang,
    khataUrl: window.location.href
  });
  window.open(buildWhatsAppShareUrl(state.storePhone, msg), "_blank", "noopener,noreferrer");
}

function handleShareDrawerBillWhatsApp() {
  const row = state.activeDrawerRow;
  if (!row) return;
  const items = Array.isArray(row.items)
    ? row.items.map((it) => ({
        name: state.lang === "bn" && it.nb ? it.nb : it.n,
        qty: it.q,
        unit: "",
        lineTotal: it.a
      }))
    : [];
  const msg = buildSingleBillWhatsAppText({
    storeName: state.storeName || "KMVS",
    customerName: state.customerName || "",
    entry: {
      type: row.isPayment ? "CREDIT" : "DEBIT",
      billNo: row.billNo || (row.referenceId ? row.referenceId.slice(-6).toUpperCase() : ""),
      dateText: formatDateTime(row.datetime),
      amount: row.amount,
      balanceAfter: row.runningBalance,
      items
    },
    lang: state.lang
  });
  window.open(buildWhatsAppShareUrl(state.storePhone, msg), "_blank", "noopener,noreferrer");
}

function renderTransactionsList() {
  const typeFilterMapped = state.txFilter === "PAYMENT" ? "CREDIT" : state.txFilter;
  const normalizedRows = state.entries.map((r) => ({
    ...r,
    type: r.isPayment ? "CREDIT" : "DEBIT",
    timestampMs: r.datetime,
    description: r.note || "",
    itemsForSearch: Array.isArray(r.items)
      ? r.items.map((it) => ({ name: `${it.n || ""} ${it.nb || ""}`, unit: it.q || "" }))
      : []
  }));
  const filteredIds = new Set(
    filterStandaloneKhataEntries(
      normalizedRows.map((r) => ({ ...r, items: r.itemsForSearch })),
      {
        typeFilter: typeFilterMapped,
        monthFilter: state.monthFilter,
        searchQuery: state.searchQuery
      }
    ).map((r) => r.id)
  );
  const visibleRows = state.entries.filter((r) => filteredIds.has(r.id));

  const listEl = $("txList");
  listEl.replaceChildren();
  const emptyTextEl = $("txEmptyText");
  if (emptyTextEl) {
    emptyTextEl.textContent = state.entries.length === 0
      ? t("noTransactions")
      : (state.searchQuery.trim() ? t("noSearchMatches") : t("noFilteredTransactions"));
  }
  $("txEmptyState").classList.toggle("hidden", visibleRows.length > 0);

  for (const row of visibleRows) {
    const li = makeEl("li", "tx-item");
    const mainRow = makeEl("div", "tx-main-row");
    const left = makeEl("div", "tx-left");
    const refTag = row.referenceId ? row.referenceId.slice(-6).toUpperCase() : "";
    const billDisplay = row.billNo ? `${t("billPrefix")} ${row.billNo}` : (refTag ? `${t("billPrefix")} #${refTag}` : "");
    left.append(makeEl("div", "tx-desc", row.note || billDisplay || (row.isPayment ? t("defaultCreditDesc") : t("defaultDebitDesc"))));

    const meta = makeEl("div", "tx-meta");
    meta.append(
      makeEl("span", `tx-badge ${row.isPayment ? "credit" : "debit"}`, row.isPayment ? t("creditTag") : t("debitTag")),
      makeEl("span", "", formatDateTime(row.datetime))
    );
    if (row.note && billDisplay && !row.note.includes(row.billNo || refTag)) {
      meta.append(makeEl("span", "", `• ${billDisplay}`));
    }
    if (row.paymentMode && row.isPayment && (!row.note || !row.note.toLowerCase().includes(row.paymentMode.toLowerCase()))) {
      meta.append(makeEl("span", "", `• ${row.paymentMode}`));
    }
    left.append(meta);

    const right = makeEl("div", "tx-right");
    right.append(
      makeEl("div", `tx-amount ${row.isPayment ? "credit" : "debit"}`, `${row.isPayment ? "−" : "+"}${formatMoney(row.amount)}`),
      makeEl("div", "tx-running", `${t("balPrefix")} ${formatSignedMoney(row.runningBalance)}`)
    );
    mainRow.append(left, right);
    mainRow.style.cursor = "pointer";
    mainRow.addEventListener("click", () => openBillDrawer(row));
    li.append(mainRow);

    const viewBillBtn = makeEl("button", "tx-details-toggle", t("viewBillBtn"));
    viewBillBtn.type = "button";
    viewBillBtn.addEventListener("click", () => openBillDrawer(row));
    li.append(viewBillBtn);

    listEl.append(li);
  }
}

function showInvalidLink(reason, allowRetry = false) {
  $("loadingView").classList.add("hidden");
  $("statementView").classList.add("hidden");
  $("invalidView").classList.remove("hidden");
  $("invalidTitle").textContent = t(allowRetry ? "loadErrTitle" : "invalidLinkTitle");
  $("invalidDesc").textContent = t(allowRetry ? "loadErrDesc" : "invalidLinkDesc");
  $("khataRetryBtn")?.classList.toggle("hidden", !allowRetry);
  $("invalidTechText").textContent = reason || "";
  $("invalidTechDetails").classList.toggle("hidden", !reason);
}

let activeKhataUnsubscribes = [];

function detachKhataListeners() {
  for (const unsub of activeKhataUnsubscribes) {
    try {
      if (typeof unsub === "function") unsub();
    } catch { /* ignore */ }
  }
  activeKhataUnsubscribes = [];
}

function applyStoreSettingsData(s) {
  if (!s || typeof s !== "object") return;
  state.storeName = String(s.storeName || s.store_name || s.shopName || s.name || "KMVS").trim() || "KMVS";
  state.storePhone = String(s.phone || s.storePhone || s.shopPhone || s.mobile || "").trim();
  state.upiVpa = sanitizeVpa(s.upiVpa || s.upi_vpa || s.upiId || s.upi_id || s.vpa || "");
}

function applyPublicLedgerSnapshotDocs(docs) {
  const rawEntries = normalizePublicLedgerDocs(docs, state.customerId);
  const computed = computeLedgerRows(rawEntries);
  Object.assign(state, {
    entries: computed.rowsNewestFirst,
    currentDue: computed.currentDue,
    totalDebit: computed.totalDebit,
    totalCredit: computed.totalCredit,
    lastUpdated: Date.now()
  });
  if (state.activeDrawerRow) {
    const refreshedRow = state.entries.find((r) => r.id === state.activeDrawerRow.id) || null;
    if (refreshedRow) {
      state.activeDrawerRow = refreshedRow;
      renderBillDrawer(refreshedRow);
    } else {
      closeBillDrawer();
    }
  }
  renderStatement();
}

function attachLiveKhataListeners(token, customerId) {
  detachKhataListeners();

  const ledgerUnsub = trackedOnSnapshot(
    collection(db, "customers", customerId, "public_ledger"),
    "customers/public_ledger",
    (snap) => {
      if (state.token !== token || state.customerId !== customerId) return;
      applyPublicLedgerSnapshotDocs(snap.docs || []);
    },
    (err) => {
      console.warn("Live public_ledger listener error:", err?.message || err);
    }
  );

  const shareUnsub = trackedOnSnapshot(
    doc(db, "shareLinks", token),
    "shareLinks",
    (snap) => {
      if (state.token !== token) return;
      if (!snap.exists()) {
        detachKhataListeners();
        showInvalidLink(`shareLinks/${token} not found.`, false);
        return;
      }
      const linkData = snap.data() || {};
      if (isShareLinkRevokedOrExpired(linkData)) {
        detachKhataListeners();
        showInvalidLink("Share link is revoked, expired, or missing customerId.", false);
        return;
      }
      const nextName = String(linkData.customerName || "").trim();
      if (nextName !== state.customerName) {
        state.customerName = nextName;
        renderStatement();
      }
    },
    (err) => {
      console.warn("Live shareLinks listener error:", err?.message || err);
    }
  );

  const storeUnsub = trackedOnSnapshot(
    doc(db, "store_settings", "main_store_profile"),
    "store_settings",
    (snap) => {
      if (state.token !== token) return;
      if (snap && snap.exists()) {
        applyStoreSettingsData(snap.data() || {});
        renderStatement();
      }
    },
    (err) => {
      console.warn("Live store_settings listener error:", err?.message || err);
    }
  );

  activeKhataUnsubscribes.push(ledgerUnsub, shareUnsub, storeUnsub);
}

async function loadKhataPage() {
  detachKhataListeners();
  const token = extractShareToken();
  if (!token) { showInvalidLink("Missing or malformed share token in URL.", false); return; }
  state.token = token;
  $("invalidView").classList.add("hidden");
  $("loadingView").classList.remove("hidden");
  try {
    const shareSnap = await fetchDocWithRestFallback({
      sdkFetch: () => trackedGetDoc(doc(db, "shareLinks", token), "shareLinks"),
      restConfig,
      pathSegments: ["shareLinks", token],
      label: "Khata share link",
      sdkTimeoutMs: 7000,
      restTimeoutMs: 9000
    });
    if (!shareSnap.exists()) { showInvalidLink(`shareLinks/${token} not found.`, false); return; }
    const linkData = shareSnap.data() || {};
    const customerId = String(linkData.customerId || "").trim();
    if (isShareLinkRevokedOrExpired(linkData)) {
      showInvalidLink("Share link is revoked, expired, or missing customerId.", false);
      return;
    }
    state.customerId = customerId;
    loadLastReportedClaim();
    renderLastClaimNotes();
    updatePaidButtonCooldownUi();

    const storeSnapPromise = fetchDocWithRestFallback({
      sdkFetch: () => trackedGetDoc(doc(db, "store_settings", "main_store_profile"), "store_settings"),
      restConfig,
      pathSegments: ["store_settings", "main_store_profile"],
      label: "Store profile",
      sdkTimeoutMs: 6000,
      restTimeoutMs: 8000
    }).catch(() => null);

    const snapshotPromise = fetchCollectionWithRestFallback({
      sdkFetch: () => trackedGetDocs(
        collection(db, "customers", customerId, "public_ledger"),
        "customers/public_ledger"
      ),
      restConfig,
      collectionPathSegments: ["customers", customerId, "public_ledger"],
      label: "Khata ledger",
      sdkTimeoutMs: 8000,
      restTimeoutMs: 12000
    });

    const [storeSnap, snapshot] = await Promise.all([storeSnapPromise, snapshotPromise]);
    if (storeSnap && storeSnap.exists()) {
      applyStoreSettingsData(storeSnap.data() || {});
    }
    state.customerName = String(linkData.customerName || "").trim();

    $("loadingView").classList.add("hidden");
    $("invalidView").classList.add("hidden");
    $("statementView").classList.remove("hidden");
    applyPublicLedgerSnapshotDocs(snapshot.docs || []);
    attachLiveKhataListeners(token, customerId);
  } catch (err) {
    showInvalidLink(`Load failed (${err.code || "error"}): ${err.message || err}`, true);
  }
}

/* ---------- Staged Payment Claim Pipeline ---------- */
function setPipelineStage(stage, message) {
  $("pipelineStatusBox").classList.remove("hidden");
  $("pipelineStatusText").textContent = message;
  const activeIdx = PIPELINE_STEPS.indexOf(stage);
  document.querySelectorAll(".step-pill").forEach((pill) => {
    const idx = PIPELINE_STEPS.indexOf(pill.getAttribute("data-step"));
    pill.classList.toggle("active", idx === activeIdx);
    pill.classList.toggle("done", idx >= 0 && idx < activeIdx);
  });
}

function showClaimError(friendlyMsg, techDetails, showRetry = false) {
  ensureDynamicClaimUi();
  $("claimErrorMsg").textContent = friendlyMsg;
  $("claimErrorBox").classList.remove("hidden");
  $("claimTechText").textContent = techDetails || "";
  $("claimTechDetails").classList.toggle("hidden", !techDetails);
  const retryBtn = $("retryClaimBtn");
  if (retryBtn) {
    retryBtn.textContent = t("tryAgainBtn");
    retryBtn.classList.toggle("hidden", !showRetry);
  }
}

function clearStoredScreenshot() {
  state.screenshotDataUrl = "";
  state.screenshotRawBytes = 0;
  $("claimFileInput").value = "";
  $("filePreviewThumb").removeAttribute("src");
  $("fileNameText").textContent = "";
  $("fileInfoRow").classList.add("hidden");
}

function readBufferWithFileReader(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      if (reader.result instanceof ArrayBuffer && reader.result.byteLength > 0) {
        resolve(reader.result);
      } else {
        reject(new Error("FileReader returned empty buffer."));
      }
    };
    reader.onerror = () => reject(reader.error || new Error("FileReader failed."));
    reader.onabort = () => reject(new Error("FileReader aborted."));
    reader.readAsArrayBuffer(file);
  });
}

async function readBufferOnce(file) {
  if (typeof file.arrayBuffer === "function") {
    try {
      return await file.arrayBuffer();
    } catch (arrErr) {
      try {
        return await readBufferWithFileReader(file);
      } catch {
        throw arrErr;
      }
    }
  }
  return await readBufferWithFileReader(file);
}

async function readFileBuffer(file) {
  return await readBufferOnce(file);
}

async function decodeBitmapFromBuffer(buffer, mimeType) {
  const blob = new Blob([buffer], { type: mimeType || "image/jpeg" });
  if (typeof createImageBitmap === "function") {
    return await createImageBitmap(blob);
  }
  const objectUrl = URL.createObjectURL(blob);
  try {
    return await new Promise((resolve, reject) => {
      const img = new Image();
      img.onload = () => resolve(img);
      img.onerror = () => reject(new Error("Could not decode selected image."));
      img.src = objectUrl;
    });
  } finally {
    URL.revokeObjectURL(objectUrl);
  }
}

async function compressBufferToDataUrl(buffer, mimeType) {
  const bitmap = await decodeBitmapFromBuffer(buffer, mimeType);
  const canvas = document.createElement("canvas");
  const ctx = canvas.getContext("2d");
  try {
    const srcW = bitmap.width || 1;
    const srcH = bitmap.height || 1;
    for (const maxWidth of [1000, 820, 680, 540, 420]) {
      const scale = Math.min(1, maxWidth / srcW, (maxWidth * 1.8) / srcH);
      canvas.width = Math.max(1, Math.round(srcW * scale));
      canvas.height = Math.max(1, Math.round(srcH * scale));
      ctx.fillStyle = "#FFFFFF";
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
      for (const q of [0.78, 0.66, 0.54, 0.44, 0.34, 0.26, 0.2]) {
        const encoded = canvas.toDataURL("image/jpeg", q);
        if (encoded.length < MAX_SCREENSHOT_CHARS) return encoded;
      }
    }
    throw makeErr("Compressed image exceeds 450,000 character limit.", "errTooLarge");
  } finally {
    if (bitmap && typeof bitmap.close === "function") bitmap.close();
  }
}

async function handleFileSelection() {
  const input = $("claimFileInput");
  const file = input.files && input.files[0] ? input.files[0] : null;
  const pickSeq = ++state.filePickSeq;
  $("claimErrorBox").classList.add("hidden");
  state.screenshotDataUrl = "";
  state.screenshotRawBytes = 0;
  $("filePreviewThumb").removeAttribute("src");
  $("fileInfoRow").classList.add("hidden");
  if (!file) return;

  state.readingFile = true;
  $("submitClaimBtn").disabled = true;
  try {
    const mime = String(file.type || "").toLowerCase();
    if (mime && !ALLOWED_MIME_TYPES.has(mime) && !mime.startsWith("image/")) {
      throw makeErr(`Unsupported MIME type: ${mime}`, "errNotImage");
    }
    if (file.size < MIN_FILE_BYTES) {
      throw makeErr(`File too small (${file.size} bytes < ${MIN_FILE_BYTES}).`, "errSmallFile");
    }

    setPipelineStage("read", t("statusRead"));
    const rawBuffer = await readFileBuffer(file);
    if (pickSeq !== state.filePickSeq) return;
    if (rawBuffer.byteLength < MIN_FILE_BYTES) {
      throw makeErr(`Read buffer too small (${rawBuffer.byteLength} bytes < ${MIN_FILE_BYTES}).`, "errSmallFile");
    }

    setPipelineStage("compress", t("statusCompress"));
    const dataUrl = await compressBufferToDataUrl(rawBuffer, mime);
    if (pickSeq !== state.filePickSeq) return;
    if (!dataUrl.startsWith("data:image/jpeg;base64,")) {
      throw makeErr("Unexpected compressed image format.", "errReadPhoto");
    }

    state.screenshotDataUrl = dataUrl;
    state.screenshotRawBytes = rawBuffer.byteLength;
    const sizeKb = Math.max(1, Math.round(dataUrl.length / 1024));
    $("filePreviewThumb").src = dataUrl;
    $("fileNameText").textContent = `${file.name || "screenshot.jpg"} (${sizeKb} KB)`;
    $("fileInfoRow").classList.remove("hidden");
  } catch (err) {
    if (pickSeq !== state.filePickSeq) return;
    clearStoredScreenshot();
    const friendly = err && err.userMessageKey ? t(err.userMessageKey) : t("errReadPhoto");
    const tech = `${err && err.name ? `[${err.name}] ` : ""}${err && err.message ? err.message : String(err)}`;
    showClaimError(friendly, tech, false);
  } finally {
    input.value = "";
    if (pickSeq === state.filePickSeq) {
      state.readingFile = false;
      if (!state.submitting) {
        $("pipelineStatusBox").classList.add("hidden");
        $("submitClaimBtn").disabled = false;
      }
    }
  }
}

function generateNewClaimId() {
  if (!state.customerId) return "";
  return doc(collection(db, "customers", state.customerId, "payment_claims")).id;
}

function resetClaimForm() {
  state.filePickSeq += 1;
  state.readingFile = false;
  $("claimForm").reset();
  clearStoredScreenshot();
  ["pipelineStatusBox", "claimErrorBox"].forEach((id) => $(id).classList.add("hidden"));
  if (!state.submitting) $("submitClaimBtn").disabled = false;
}

function openClaimModal() {
  if (Date.now() < state.claimCooldownUntil) return;
  ensureDynamicClaimUi();
  resetClaimForm();
  state.activeClaimId = generateNewClaimId();
  state.claimSentOnce = false;
  const prefill = state.selectedPayAmount > 0.005 ? state.selectedPayAmount : state.currentDue;
  if (prefill > 0.005) $("claimAmountInput").value = prefill.toFixed(2);
  $("submitClaimBtn").disabled = false;
  $("claimModalBackdrop").classList.remove("hidden");
  $("claimAmountInput").focus();
}

function closeClaimModal() {
  if (state.submitting) return;
  state.activeClaimId = "";
  state.claimSentOnce = false;
  $("claimModalBackdrop").classList.add("hidden");
}

function isDuplicateSaveError(err, isRetry) {
  const code = String((err && err.code) || "").toLowerCase();
  if (code.includes("already-exists")) return true;
  if (isRetry && code.includes("permission-denied")) return true;
  return false;
}

async function runClaimPipeline(amount, note) {
  setPipelineStage("check", t("statusCheck"));
  if (!state.customerId) throw new Error("Missing customerId.");
  if (!state.activeClaimId) state.activeClaimId = generateNewClaimId();
  const claimId = state.activeClaimId;

  const cleanNote = typeof note === "string" ? note.trim().slice(0, 240) : String(note || "").trim().slice(0, 240);
  const payload = { status: "pending", amount: Math.round(amount * 100) / 100, note: cleanNote, createdAt: serverTimestamp() };

  const storedDataUrl = state.screenshotDataUrl;
  if (storedDataUrl) {
    if (state.screenshotRawBytes > 0 && state.screenshotRawBytes < MIN_FILE_BYTES) {
      throw makeErr(`Screenshot source under 5 KB (${state.screenshotRawBytes} bytes).`, "errSmallFile");
    }
    if (!storedDataUrl.startsWith("data:image/jpeg;base64,") || storedDataUrl.length < 128) {
      throw makeErr("Stored screenshot data URL is incomplete.", "errReadPhoto");
    }
    if (storedDataUrl.length >= MAX_SCREENSHOT_CHARS) {
      throw makeErr(`Screenshot length ${storedDataUrl.length} exceeds 450,000 characters.`, "errTooLarge");
    }
    payload.screenshot = storedDataUrl;
  }

  setPipelineStage("upload", t("statusUpload"));
  const claimRef = doc(db, "customers", state.customerId, "payment_claims", claimId);
  const isRetry = state.claimSentOnce;
  state.claimSentOnce = true;
  try {
    await setDoc(claimRef, payload);
  } catch (err) {
    if (isDuplicateSaveError(err, isRetry)) return claimId;
    throw err;
  }
  return claimId;
}

async function submitActiveClaim() {
  if (state.submitting || state.readingFile) return;
  $("claimErrorBox").classList.add("hidden");

  const amount = Number.parseFloat($("claimAmountInput").value);
  const note = String($("claimNoteInput").value || "").trim().slice(0, 240);
  if (!Number.isFinite(amount) || amount <= 0) {
    showClaimError(t("errInvalidAmount"), "Validation failed: amount <= 0 or NaN.", false);
    return;
  }

  state.submitting = true;
  $("submitClaimBtn").disabled = true;
  $("cancelClaimBtn").disabled = true;
  $("closeClaimModalBtn").disabled = true;

  const slowTimeoutMs = state.screenshotDataUrl ? CLAIM_TIMEOUT_WITH_IMG_MS : CLAIM_TIMEOUT_NO_IMG_MS;
  let stillSendingTimerId = setTimeout(() => {
    if (state.submitting) {
      setPipelineStage("upload", t("statusStillSending"));
    }
  }, slowTimeoutMs);

  try {
    const savedClaimId = await runClaimPipeline(amount, note);
    const roundedAmt = Math.round(amount * 100) / 100;
    const now = Date.now();
    state.lastSuccessAmount = roundedAmt;
    saveLastReportedClaim({ amount: roundedAmt, reportedAt: now, claimId: savedClaimId, note });
    renderLastClaimNotes();
    renderClaimTracker();
    startClaimCooldown(now + CLAIM_COOLDOWN_MS);

    const formattedAmt = formatMoney(roundedAmt).replace(/^₹/, "");
    const confirmText = t("claimSubmittedBody").replace("{amount}", formattedAmt);
    $("claimSuccessMsg").textContent = confirmText;
    $("claimSuccessBanner").classList.remove("hidden");
    resetClaimForm();
    state.submitting = false;
    closeClaimModal();
    showToast(confirmText);
  } catch (err) {
    const friendly = err && err.userMessageKey ? t(err.userMessageKey) : t("errGenericClaim");
    const tech = `${err && err.code ? `[${err.code}] ` : ""}${err && err.message ? err.message : String(err)}`;
    showClaimError(friendly, tech, true);
  } finally {
    if (stillSendingTimerId !== null) clearTimeout(stillSendingTimerId);
    state.submitting = false;
    $("submitClaimBtn").disabled = false;
    $("cancelClaimBtn").disabled = false;
    $("closeClaimModalBtn").disabled = false;
    $("pipelineStatusBox").classList.add("hidden");
  }
}

async function handleClaimSubmit(event) {
  event.preventDefault();
  await submitActiveClaim();
}

async function handleCopyUpi() {
  if (!state.upiVpa) return;
  try {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      await navigator.clipboard.writeText(state.upiVpa);
    } else {
      const ta = makeEl("textarea");
      ta.value = state.upiVpa;
      ta.setAttribute("readonly", "");
      ta.style.cssText = "position:fixed;opacity:0";
      document.body.appendChild(ta);
      ta.select();
      document.execCommand("copy");
      document.body.removeChild(ta);
    }
    showToast(t("copiedUpi"));
  } catch { showToast(t("copyFailed")); }
}

function handleDownloadQr() {
  if (!state.lastQrUrl) { showToast(t("qrUnavailable")); return; }
  const exportCanvas = document.createElement("canvas");
  if (!renderQrToCanvas(exportCanvas, state.lastQrUrl, 40)) { showToast(t("qrUnavailable")); return; }
  const link = document.createElement("a");
  link.download = `khata-upi-qr-${state.token.slice(0, 8)}.png`;
  link.href = exportCanvas.toDataURL("image/png");
  link.click();
  showToast(t("qrDownloaded"));
}

let themeToggleHandle = null;

function bindEvents() {
  ensureDynamicClaimUi();
  $("langEnBtn").addEventListener("click", () => { state.lang = saveSharedLang("en"); applyTranslations(); });
  $("langBnBtn").addEventListener("click", () => { state.lang = saveSharedLang("bn"); applyTranslations(); });

  $("heroPayNowBtn")?.addEventListener("click", () => {
    $("paySection")?.scrollIntoView({ behavior: "smooth", block: "start" });
  });
  $("heroShareWaBtn")?.addEventListener("click", handleShareSummaryWhatsApp);
  $("shareSummaryWaBtn")?.addEventListener("click", handleShareSummaryWhatsApp);
  $("heroPrintBtn")?.addEventListener("click", () => window.print());

  document.querySelectorAll(".upi-amt-chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      state.payChipMode = chip.getAttribute("data-amt-mode") || "FULL";
      updateDynamicUpiQrUi();
      if (state.payChipMode === "CUSTOM") $("upiCustomAmtInput")?.focus();
    });
  });
  $("upiCustomAmtInput")?.addEventListener("input", () => {
    state.payChipMode = "CUSTOM";
    updateDynamicUpiQrUi();
  });

  $("copyUpiBtn").addEventListener("click", () => { handleCopyUpi(); });
  $("downloadQrBtn").addEventListener("click", handleDownloadQr);
  $("openClaimBtn").addEventListener("click", openClaimModal);
  $("openClaimBtnAlt").addEventListener("click", openClaimModal);
  $("closeClaimModalBtn").addEventListener("click", closeClaimModal);
  $("cancelClaimBtn").addEventListener("click", closeClaimModal);
  $("claimModalBackdrop").addEventListener("click", (e) => { if (e.target === $("claimModalBackdrop")) closeClaimModal(); });
  $("claimFileInput").addEventListener("change", () => { void handleFileSelection(); });
  $("clearFileBtn").addEventListener("click", () => {
    state.filePickSeq += 1;
    clearStoredScreenshot();
    $("claimErrorBox").classList.add("hidden");
  });

  $("closeBillDrawerBtn")?.addEventListener("click", closeBillDrawer);
  $("billDrawerBackdrop")?.addEventListener("click", (e) => {
    if (e.target === $("billDrawerBackdrop")) closeBillDrawer();
  });
  $("billDrawerWaBtn")?.addEventListener("click", handleShareDrawerBillWhatsApp);
  $("billDrawerPrintBtn")?.addEventListener("click", () => {
    document.body.classList.add("print-single-bill");
    $("billDrawerBackdrop")?.classList.add("print-active-bill");
    window.print();
  });
  window.addEventListener("afterprint", () => {
    document.body.classList.remove("print-single-bill");
    $("billDrawerBackdrop")?.classList.remove("print-active-bill");
  });

  document.querySelectorAll(".tx-filter-chip").forEach((chip) => {
    chip.addEventListener("click", () => {
      state.txFilter = chip.getAttribute("data-tx-filter") || "ALL";
      renderStatement();
    });
  });
  const txSearchInput = $("txSearchInput");
  if (txSearchInput) {
    txSearchInput.addEventListener("input", () => {
      state.searchQuery = txSearchInput.value || "";
      renderTransactionsList();
    });
  }
  const printBtn = $("printStatementBtn");
  if (printBtn) printBtn.addEventListener("click", () => window.print());
  $("khataRetryBtn")?.addEventListener("click", () => { void loadKhataPage(); });
  $("claimForm").addEventListener("submit", (e) => { void handleClaimSubmit(e); });

  document.addEventListener("keydown", (e) => {
    if (e.key !== "Escape") return;
    if (!$("billDrawerBackdrop")?.classList.contains("hidden")) { closeBillDrawer(); return; }
    if (!$("claimModalBackdrop")?.classList.contains("hidden")) closeClaimModal();
  });

  const cleanupTimers = () => {
    detachKhataListeners();
    if (state.cooldownTimerId !== null) {
      clearInterval(state.cooldownTimerId);
      state.cooldownTimerId = null;
    }
  };
  window.addEventListener("pagehide", cleanupTimers);
  window.addEventListener("beforeunload", cleanupTimers);
}

initSharedTheme();
themeToggleHandle = bindThemeToggleButton($("themeToggleBtn"), () => state.lang);
initReadCounterDebugFooter();
bindEvents();
applyTranslations();
void loadKhataPage();
