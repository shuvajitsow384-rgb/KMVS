import { collection, doc, writeBatch } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { db } from "/shop/firebase-config.js";
import { fetchCustomerAccountProfile } from "/shop/auth.js";
import { trackedGetDoc } from "/shop/firestore-reads.js";
import {
  MAX_CART_ITEMS, MAX_ORDER_TOTAL, computeLineSubtotal, findMatchingPurchaseOption,
  formatErrorDetail, formatLooseQtyLabel, fromSmallIntUnits, isDecimalUnit, isLooseUnit,
  makeLineKey, normalizeProductDoc, roundClean, roundMoney, saveCartToStorage,
  toBnDigits, toSmallIntUnits, withTimeout
} from "/shop/cart.js";
import { createLocationMapController } from "/shop/location-map.js";
import { normalizeIndianMobile } from "/shop/khata-tab.js";
import { calculateWebDeliveryPricing, formatPaiseCleanNumber } from "/shop/delivery-pricing.js";
import { getDefaultAddressText, loadSavedAddresses, saveSavedAddresses, upsertSavedAddress } from "/shop/shop-features.js";
import { buildShopCartWhatsAppText, buildWhatsAppShareUrl } from "/shared/web-helpers.js";

const OPEN_HOUR = 8;
const CLOSE_HOUR = 21;
const SLOT_MINUTES = 60;
const MIN_LEAD_MINUTES = 60;
const ORDER_NUMBER_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
const CATALOG_TIMEOUT_MS = 10000;
const STILL_SENDING_MS = 20000;

const S = {
  title: ["Checkout", "চেকআউট"],
  subtitle: ["Confirm details and place your order", "তথ্য নিশ্চিত করে অর্ডার দিন"],
  nameLabel: ["Full Name", "পুরো নাম"],
  namePh: ["Your name", "আপনার নাম"],
  phoneLabel: ["Mobile Number", "মোবাইল নম্বর"],
  phonePh: ["10-digit mobile (starts with 6-9)", "১০ সংখ্যার মোবাইল নম্বর"],
  fulfillLabel: ["Fulfillment Method", "ডেলিভারি / পিকআপ"],
  pickup: ["Store Pickup", "দোকান থেকে পিকআপ"],
  delivery: ["Home Delivery", "হোম ডেলিভারি"],
  pickupOnly: ["Only Store Pickup is currently available.", "বর্তমানে শুধুমাত্র স্টোর পিকআপ চালু আছে।"],
  addrLabel: ["Delivery Address", "ডেলিভারি ঠিকানা"],
  savedAddrLabel: ["Saved Addresses", "সংরক্ষিত ঠিকানা"],
  addrHome: ["Home", "বাড়ি"],
  addrWork: ["Work", "অফিস"],
  addrOther: ["Other", "অন্যান্য"],
  addrPh: ["House/flat, street, landmark (10-300 chars)", "বাড়ি, রাস্তা ও ল্যান্ডমার্ক লিখুন (১০-৩০০ অক্ষর)"],
  useLoc: ["Use my location", "আমার লোকেশন দিন"],
  gettingLoc: ["Getting location…", "লোকেশন নেওয়া হচ্ছে…"],
  locSaved: ["Location attached", "লোকেশন যুক্ত হয়েছে"],
  clearLoc: ["Clear", "মুছুন"],
  locDenied: ["Location permission was denied. Please enter your address above.", "লোকেশনের অনুমতি দেওয়া হয়নি। অনুগ্রহ করে ঠিকানা লিখুন।"],
  locUnsupported: ["Location is not supported in this browser.", "এই ব্রাউজারে লোকেশন সাপোর্ট করে না।"],
  locFailed: ["Could not detect location. Please type your address above.", "লোকেশন পাওয়া যায়নি। অনুগ্রহ করে ঠিকানা লিখুন।"],
  mapHint: ["Drag pin or tap map to adjust delivery point", "সঠিক ডেলিভারি স্থান ঠিক করতে পিন টানুন বা ম্যাপে ট্যাপ করুন"],
  recenter: ["Recenter", "কেন্দ্রে আনুন"],
  mapUnavailable: ["Map preview unavailable, but your GPS coordinates are attached.", "ম্যাপ প্রিভিউ লোড হয়নি, তবে আপনার GPS লোকেশন যুক্ত আছে।"],
  slotLabel: ["Preferred Time Slot", "পছন্দের সময়"],
  noteLabel: ["Note / Instructions (optional)", "নোট / নির্দেশনা (ঐচ্ছিক)"],
  notePh: ["Any packing or delivery instructions...", "প্যাকিং বা ডেলিভারির নির্দেশনা লিখুন..."],
  payInfo: ["Pay when you receive or collect (cash or UPI)", "পণ্য নেওয়ার সময় নগদ বা UPI-তে পেমেন্ট করুন"],
  khataAvailCredit: ["Available Khata credit: {amt}", "উপলব্ধ খাতা ক্রেডিট: {amt}"],
  khataPayLater: ["Pay later from Khata (store will confirm)", "পরে খাতা থেকে পরিশোধ করুন (দোকান নিশ্চিত করবে)"],
  khataCreditHint: ["Store staff will verify your credit limit before adding to Khata.", "খাতায় যোগ করার আগে দোকানদার আপনার ক্রেডিট সীমা যাচাই করবেন।"],
  summaryTitle: ["Order Summary", "অর্ডারের বিবরণ"],
  itemsTotalLabel: ["Items total", "পণ্যের মোট"],
  deliveryChargeLabel: ["Delivery charge", "ডেলিভারি চার্জ"],
  deliveryFreeBadge: ["Free", "ফ্রি"],
  freeDeliveryHint: ["Add Rs {amt} more for free delivery", "আরও ₹{amt} কিনলে ডেলিভারি ফ্রি"],
  roundOffLabel: ["Round off", "রাউন্ড অফ"],
  totalLabel: ["Payable", "মোট প্রদেয়"],
  placeOrder: ["Place Order", "অর্ডার কনফার্ম করুন"],
  cancel: ["Cancel", "বাতিল"],
  stageVal: ["Checking latest stock and prices…", "সর্বশেষ স্টক ও দাম যাচাই হচ্ছে…"],
  stagePrep: ["Preparing order…", "অর্ডার তৈরি হচ্ছে…"],
  stageSend: ["Sending your order…", "আপনার অর্ডার পাঠানো হচ্ছে…"],
  stillSending: ["Still sending - do not press again", "এখনও পাঠানো হচ্ছে - অনুগ্রহ করে আর চাপবেন না"],
  techDetails: ["Technical details", "প্রযুক্তিগত বিবরণ"],
  errPaused: ["Online ordering is paused", "অনলাইন অর্ডার সাময়িকভাবে বন্ধ আছে"],
  errEmpty: ["Your cart is empty.", "আপনার কার্ট খালি।"],
  errMaxItems: ["Orders can have at most 60 items. Please reduce your cart.", "একটি অর্ডারে সর্বোচ্চ ৬০টি আইটেম রাখা যাবে। অনুগ্রহ করে কিছু আইটেম কমান।"],
  errTotalRange: ["Order total must be greater than ₹0 and at most ₹2,00,000.", "অর্ডারের মোট মূল্য ₹০-এর বেশি এবং সর্বোচ্চ ₹২,০০,০০০ হতে হবে।"],
  errName: ["Please enter your name (1 to 80 characters).", "অনুগ্রহ করে আপনার নাম লিখুন (১ থেকে ৮০ অক্ষর)।"],
  errPhone: ["Enter a valid 10-digit mobile number starting with 6-9.", "৬-৯ দিয়ে শুরু ১০ সংখ্যার সঠিক মোবাইল নম্বর দিন।"],
  errAddr: ["Please enter a delivery address between 10 and 300 characters.", "ডেলিভারি ঠিকানা ১০ থেকে ৩০০ অক্ষরের মধ্যে দিন।"],
  errSlot: ["Please select a valid time slot (up to 80 characters).", "অনুগ্রহ করে একটি সঠিক সময় স্লট বেছে নিন (সর্বোচ্চ ৮০ অক্ষর)।"],
  errNote: ["Note cannot exceed 240 characters.", "নোট ২৪০ অক্ষরের বেশি হতে পারবে না।"],
  errChanged: ["Some items in your cart changed. Review the updated summary before placing your order:", "আপনার কার্টের কিছু পণ্যের তথ্য পরিবর্তিত হয়েছে। অর্ডার দেওয়ার আগে আপডেট দেখুন:"],
  errFailed: ["Could not place your order right now. Please try again.", "এই মুহূর্তে অর্ডার সম্পন্ন করা যায়নি। আবার চেষ্টা করুন।"],
  errCopy: ["Could not copy order number automatically. Please select and copy it above.", "অর্ডার নম্বর স্বয়ংক্রিয়ভাবে কপি করা যায়নি। অনুগ্রহ করে উপর থেকে কপি করুন।"],
  okTitle: ["Order Placed!", "অর্ডার সম্পন্ন হয়েছে!"],
  okSub: ["Show this order number or QR when collecting or tracking.", "পিকআপ বা ট্র্যাক করার সময় এই অর্ডার নম্বর বা QR দেখান।"],
  orderNum: ["Order Number", "অর্ডার নম্বর"],
  copy: ["Copy", "কপি"],
  copied: ["Order number copied", "অর্ডার নম্বর কপি হয়েছে"],
  track: ["Track order", "অর্ডার ট্র্যাক করুন"],
  done: ["Back to Store", "দোকানে ফিরে যান"],
  shareOrderWa: ["Send Order on WhatsApp", "WhatsApp-এ অর্ডার পাঠান"]
};

const I18N_BINDINGS = [
  ["checkoutTitle", "title"], ["checkoutSub", "subtitle"], ["coNameLabel", "nameLabel"],
  ["coPhoneLabel", "phoneLabel"], ["coFulfillLabel", "fulfillLabel"], ["fulfillPickupBtn", "pickup"],
  ["fulfillDeliveryBtn", "delivery"], ["pickupOnlyNotice", "pickupOnly"], ["coAddrLabel", "addrLabel"],
  ["coSavedAddrLabel", "savedAddrLabel"],
  ["useLocationBtn", "useLoc"], ["clearLocationBtn", "clearLoc"], ["locationTechSummary", "techDetails"],
  ["locationMapHint", "mapHint"], ["recenterLocationBtn", "recenter"],
  ["coSlotLabel", "slotLabel"], ["coNoteLabel", "noteLabel"], ["coPaymentInfo", "payInfo"],
  ["coSummaryTitle", "summaryTitle"], ["coItemsTotalLabel", "itemsTotalLabel"],
  ["coDeliveryLabel", "deliveryChargeLabel"], ["coRoundOffLabel", "roundOffLabel"],
  ["coTotalLabel", "totalLabel"], ["placeOrderBtn", "placeOrder"],
  ["cancelCheckoutBtn", "cancel"], ["coTechSummary", "techDetails"], ["coSuccessTitle", "okTitle"],
  ["coSuccessSub", "okSub"], ["coOrderNumLabel", "orderNum"], ["copyOrderNumBtn", "copy"],
  ["coSuccessTechSummary", "techDetails"], ["trackOrderLink", "track"], ["coDoneBtn", "done"],
  ["coShareWaLabel", "shareOrderWa"]
];
const PLACEHOLDER_BINDINGS = [["coNameInput", "namePh"], ["coPhoneInput", "phonePh"], ["coAddrInput", "addrPh"], ["coNoteInput", "notePh"]];

const makeEl = (tag, cls, text) => {
  const n = document.createElement(tag);
  if (cls) n.className = cls;
  if (text !== undefined && text !== null) n.textContent = String(text);
  return n;
};

function generateOrderNumber() {
  const d = new Date();
  const ymd = `${String(d.getFullYear()).slice(-2)}${String(d.getMonth() + 1).padStart(2, "0")}${String(d.getDate()).padStart(2, "0")}`;
  const bytes = new Uint8Array(5);
  if (window.crypto?.getRandomValues) window.crypto.getRandomValues(bytes);
  else for (let i = 0; i < 5; i += 1) bytes[i] = Math.floor(Math.random() * 256);
  let tail = "";
  for (let i = 0; i < 5; i += 1) tail += ORDER_NUMBER_CHARS[bytes[i] % ORDER_NUMBER_CHARS.length];
  return `KM-${ymd}-${tail}`;
}

function fmtHour(mins) {
  const h24 = Math.floor(mins / 60) % 24;
  return `${h24 % 12 || 12}:${String(mins % 60).padStart(2, "0")} ${h24 >= 12 ? "PM" : "AM"}`;
}

export function buildAvailableTimeSlots(nowMs = Date.now()) {
  const slots = [], base = new Date(nowMs), cutoff = nowMs + MIN_LEAD_MINUTES * 60000;
  for (const [offset, enDay, bnDay] of [[0, "Today", "আজ"], [1, "Tomorrow", "আগামীকাল"]]) {
    const startMs = new Date(base.getFullYear(), base.getMonth(), base.getDate() + offset, 0, 0, 0, 0).getTime();
    for (let m = OPEN_HOUR * 60; m + SLOT_MINUTES <= CLOSE_HOUR * 60; m += SLOT_MINUTES) {
      if (startMs + m * 60000 < cutoff) continue;
      const range = `${fmtHour(m)} - ${fmtHour(m + SLOT_MINUTES)}`;
      slots.push({ value: `${enDay} ${range}`, labelEn: `${enDay} ${range}`, labelBn: `${bnDay} ${toBnDigits(range)}` });
    }
  }
  return slots;
}

function renderQrToCanvas(canvas, text, borderPx = 12) {
  if (typeof window.qrcode !== "function") return false;
  const qr = window.qrcode(0, "M");
  qr.addData(text); qr.make();
  const count = qr.getModuleCount(), cell = Math.max(4, Math.floor(200 / count)), total = cell * count + borderPx * 2;
  canvas.width = total; canvas.height = total;
  const ctx = canvas.getContext("2d");
  if (!ctx) return false;
  ctx.fillStyle = "#FFFFFF"; ctx.fillRect(0, 0, total, total);
  ctx.fillStyle = "#000000";
  for (let r = 0; r < count; r += 1) {
    for (let c = 0; c < count; c += 1) if (qr.isDark(r, c)) ctx.fillRect(borderPx + c * cell, borderPx + r * cell, cell, cell);
  }
  return true;
}

export function createCheckoutController({
  getLang, getCart, getStoreSettings, getUser, getKhataState, onCartUpdated, onOpenCheckout, onOrderPlaced, onToast, onReturnToCatalog
}) {
  const $ = (id) => document.getElementById(id);
  const tr = (k) => (S[k] ? S[k][getLang() === "bn" ? 1 : 0] : k);
  const fmtDigits = (v) => (getLang() === "bn" ? toBnDigits(v) : String(v));
  const fmtMoney = (n) => `₹${fmtDigits((Number.isFinite(n) ? Math.max(0, n) : 0).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 }))}`;

  let activeOrderId = "", activeOrderNumber = "", attemptSentOnce = false, submitting = false;
  let orderType = "PICKUP", savedProfileAddress = "", savedAddressesList = [], coords = null, originCoords = null, lastPlacedOrderNumber = "";

  function translateAddrLabel(label) {
    if (label === "Work") return tr("addrWork");
    if (label === "Other") return tr("addrOther");
    return tr("addrHome");
  }

  function renderSavedAddressChips() {
    const wrap = $("coSavedAddressesWrap");
    const chips = $("coSavedAddressesChips");
    if (!wrap || !chips) return;
    chips.replaceChildren();
    if (!savedAddressesList.length) {
      wrap.classList.add("hidden");
      return;
    }
    const currentText = String($("coAddrInput")?.value || "").trim();
    for (const addr of savedAddressesList) {
      const isSelected = currentText && currentText.toLowerCase() === addr.text.toLowerCase();
      const btn = makeEl("button", `co-addr-chip${isSelected ? " active" : ""}`);
      btn.type = "button";
      const icon = addr.label === "Work" ? "💼" : addr.label === "Other" ? "📍" : "🏠";
      btn.append(
        makeEl("span", "co-addr-chip-tag", `${icon} ${translateAddrLabel(addr.label)}`),
        makeEl("span", "co-addr-chip-preview", addr.text.length > 34 ? `${addr.text.slice(0, 34)}…` : addr.text)
      );
      btn.addEventListener("click", () => {
        $("coAddrInput").value = addr.text;
        renderSavedAddressChips();
      });
      chips.appendChild(btn);
    }
    wrap.classList.remove("hidden");
  }

  const resetAttemptIds = () => { activeOrderId = ""; activeOrderNumber = ""; attemptSentOnce = false; };

  function showErrBox(boxId, msgId, techId, techTextId, msg, detail = "") {
    $(msgId).textContent = msg;
    $(techTextId).textContent = detail || "";
    $(techId).classList.toggle("hidden", !detail);
    $(boxId).classList.remove("hidden");
  }

  function showFormError(msg, detail = "", changes = []) {
    const ul = $("checkoutChangesList");
    ul.replaceChildren(...changes.map((c) => makeEl("li", "", c)));
    ul.classList.toggle("hidden", changes.length === 0);
    showErrBox("checkoutErrorBox", "checkoutErrorMsg", "checkoutTechDetails", "checkoutTechText", msg, detail);
  }

  const showLocationError = (msg, detail = "") => showErrBox("locationErrWrap", "locationMsg", "locationTechDetails", "locationTechText", msg, detail);
  const showSuccessError = (msg, detail = "") => showErrBox("coSuccessErrorBox", "coSuccessErrorMsg", "coSuccessTechDetails", "coSuccessTechText", msg, detail);
  const setStatusBanner = (text) => { $("checkoutStatusText").textContent = text || ""; $("checkoutStatusBox").classList.toggle("hidden", !text); };

  function renderOrderSummary() {
    const list = $("checkoutSummaryList");
    if (!list) return;
    list.replaceChildren();
    let itemsSubtotalPaise = 0;
    const lang = getLang();
    for (const line of getCart()) {
      const sub = computeLineSubtotal(line);
      itemsSubtotalPaise += Math.round(sub * 100);
      const name = lang === "bn" ? (line.nameBn || line.nameEn) : (line.nameEn || line.nameBn);
      const isLoose = line.unitQtyInBase === 1 && isLooseUnit(line.unit);
      const qtyDisplay = isLoose
        ? formatLooseQtyLabel(line.qty, line.unit, lang)
        : `${fmtDigits(roundClean(line.qty))} ${line.unit}`;
      const row = makeEl("li", "summary-line");
      row.append(makeEl("span", "summary-item-name", `${name} × ${qtyDisplay}`), makeEl("span", "summary-item-price", fmtMoney(sub)));
      list.appendChild(row);
    }

    const storeSettings = getStoreSettings() || {};
    const effectiveType = storeSettings.homeDeliveryEnabled ? orderType : "PICKUP";
    const pricing = calculateWebDeliveryPricing({
      itemsSubtotalPaise,
      orderType: effectiveType,
      deliverySettings: storeSettings
    });

    if ($("checkoutItemsTotalValue")) {
      $("checkoutItemsTotalValue").textContent = fmtMoney(pricing.itemsSubtotalPaise / 100);
    }

    const delRow = $("coDeliveryRow");
    const delVal = $("checkoutDeliveryValue");
    if (delRow && delVal) {
      delRow.classList.remove("hidden");
      delVal.replaceChildren();
      if (effectiveType === "DELIVERY" && pricing.freeDeliveryApplied) {
        delVal.appendChild(makeEl("span", "delivery-free-badge", tr("deliveryFreeBadge")));
      } else {
        delVal.textContent = fmtMoney(pricing.deliveryChargePaise / 100);
      }
    }

    const hintBtn = $("coFreeDeliveryHintBtn");
    if (hintBtn) {
      if (effectiveType === "DELIVERY" && pricing.amountNeededForFreeDeliveryPaise > 0) {
        const gapText = fmtDigits(formatPaiseCleanNumber(pricing.amountNeededForFreeDeliveryPaise));
        hintBtn.replaceChildren(
          makeEl("span", "", tr("freeDeliveryHint").replace("{amt}", gapText)),
          makeEl("span", "free-delivery-hint-arrow", "→")
        );
        hintBtn.classList.remove("hidden");
      } else {
        hintBtn.classList.add("hidden");
      }
    }

    const roRow = $("coRoundOffRow");
    const roVal = $("checkoutRoundOffValue");
    if (roRow && roVal) {
      if (pricing.roundOffPaise !== 0) {
        roRow.classList.remove("hidden");
        const sign = pricing.roundOffPaise > 0 ? "+" : "-";
        roVal.textContent = `${sign}${fmtMoney(Math.abs(pricing.roundOffPaise) / 100)}`;
      } else {
        roRow.classList.add("hidden");
      }
    }

    $("checkoutTotalValue").textContent = fmtMoney(pricing.totalPaise / 100);
  }

  function populateSlots() {
    const sel = $("checkoutSlotSelect"), prev = sel.value, slots = buildAvailableTimeSlots();
    sel.replaceChildren(...slots.map((s) => Object.assign(document.createElement("option"), { value: s.value, textContent: getLang() === "bn" ? s.labelBn : s.labelEn })));
    if (prev && slots.some((s) => s.value === prev)) sel.value = prev;
  }

  const locationMap = createLocationMapController({
    containerId: "locationMapCanvas",
    coordsInputId: "coLocationCoordsInput",
    onPinMoved: (lat, lng) => {
      coords = { lat, lng };
      renderLocationBadge(false);
    },
    onError: (err) => showLocationError(tr("mapUnavailable"), formatErrorDetail(err))
  });

  function syncFulfillmentUi() {
    const { homeDeliveryEnabled } = getStoreSettings();
    if (!homeDeliveryEnabled) orderType = "PICKUP";
    $("fulfillDeliveryBtn").classList.toggle("hidden", !homeDeliveryEnabled);
    $("pickupOnlyNotice").classList.toggle("hidden", homeDeliveryEnabled);
    $("fulfillPickupBtn").classList.toggle("active", orderType === "PICKUP");
    $("fulfillDeliveryBtn").classList.toggle("active", orderType === "DELIVERY");
    $("deliveryFieldsWrap").classList.toggle("hidden", orderType !== "DELIVERY");
    renderLocationBadge(true);
    renderOrderSummary();
  }

  function renderLocationBadge(shouldCenter = true) {
    const showLocation = Boolean(coords && orderType === "DELIVERY");
    $("locationAttachedRow").classList.toggle("hidden", !coords);
    if (coords) $("locationCoordsText").textContent = `${tr("locSaved")} (${coords.lat.toFixed(5)}, ${coords.lng.toFixed(5)})`;
    $("coLocationCoordsInput").value = showLocation ? `${coords.lat.toFixed(6)},${coords.lng.toFixed(6)}` : "";
    $("locationErrWrap").classList.add("hidden");
    if (!showLocation) {
      $("locationMapWrap").classList.add("hidden");
      locationMap.clear();
      return;
    }
    $("locationMapWrap").classList.remove("hidden");
    const res = locationMap.show(coords.lat, coords.lng, shouldCenter);
    if (!res.ok) {
      $("locationMapWrap").classList.add("hidden");
      showLocationError(tr("mapUnavailable"), formatErrorDetail(res.error));
    }
  }

  function syncKhataCreditUi() {
    const box = $("coKhataCreditBox");
    if (!box) return;
    const ks = typeof getKhataState === "function" ? getKhataState() : null;
    const isApproved = Boolean(ks?.isApproved);
    box.classList.toggle("hidden", !isApproved);
    if (!isApproved) {
      const cb = $("coPayFromKhataCheckbox");
      if (cb) cb.checked = false;
      return;
    }
    const availEl = $("coKhataAvailText");
    if (availEl) availEl.textContent = tr("khataAvailCredit").replace("{amt}", fmtMoney(ks.availableCredit || 0));
    const lblEl = $("coPayFromKhataLabel");
    if (lblEl) lblEl.textContent = tr("khataPayLater");
    const hintEl = $("coKhataCreditHint");
    if (hintEl) hintEl.textContent = tr("khataCreditHint");
  }

  function refreshI18n() {
    if (!$("checkoutModalBackdrop")) return;
    for (const [id, key] of I18N_BINDINGS) $(id).textContent = tr(key);
    for (const [id, key] of PLACEHOLDER_BINDINGS) $(id).placeholder = tr(key);
    populateSlots(); renderOrderSummary(); syncFulfillmentUi(); syncKhataCreditUi(); renderSavedAddressChips();
  }

  async function open() {
    const user = getUser();
    if (!user) return;
    if (!getStoreSettings().onlineOrderingEnabled) { onToast(tr("errPaused")); return; }
    if (getCart().length === 0) { onToast(tr("errEmpty")); return; }

    resetAttemptIds();
    $("placeOrderBtn").disabled = false;
    $("checkoutErrorBox").classList.add("hidden");
    $("coSuccessErrorBox").classList.add("hidden");
    setStatusBanner("");
    $("checkoutFormView").classList.remove("hidden");
    $("checkoutSuccessView").classList.add("hidden");
    $("coNameInput").value = String(user.displayName || "").trim().slice(0, 80);
    $("coPhoneInput").value = ""; $("coAddrInput").value = ""; $("coNoteInput").value = "";
    if ($("coPayFromKhataCheckbox")) $("coPayFromKhataCheckbox").checked = false;
    savedProfileAddress = ""; savedAddressesList = loadSavedAddresses(user.uid, ""); coords = null; originCoords = null;
    const initialDefaultAddr = getDefaultAddressText(savedAddressesList);
    if (initialDefaultAddr) {
      savedProfileAddress = initialDefaultAddr.slice(0, 300);
      $("coAddrInput").value = savedProfileAddress;
    }

    refreshI18n();
    $("checkoutModalBackdrop").classList.remove("hidden");
    document.body.style.overflow = "hidden";
    try {
      let profile = typeof onOpenCheckout === "function" ? await onOpenCheckout(user.uid) : null;
      if (!profile) {
        profile = await fetchCustomerAccountProfile(user.uid);
      }
      syncKhataCreditUi();
      if (profile) {
        const profName = String(profile.name || "").trim();
        const profPhone = String(profile.phone || "").trim();
        const profAddr = String(profile.address || "").trim();
        if (profName) $("coNameInput").value = profName.slice(0, 80);
        if (profPhone) $("coPhoneInput").value = profPhone.slice(0, 10);
        savedAddressesList = loadSavedAddresses(user.uid, profAddr);
        const bestAddr = getDefaultAddressText(savedAddressesList) || profAddr;
        if (bestAddr) {
          savedProfileAddress = bestAddr.slice(0, 300);
          if (!$("coAddrInput").value.trim()) $("coAddrInput").value = savedProfileAddress;
        }
        renderSavedAddressChips();
      }
    } catch { /* optional profile prefill */ }
  }

  function close() {
    if (submitting) return;
    locationMap.clear();
    $("checkoutModalBackdrop").classList.add("hidden");
    document.body.style.overflow = "";
  }

  function handleUseLocation() {
    const btn = $("useLocationBtn");
    try {
      $("locationErrWrap").classList.add("hidden");
      if (!navigator.geolocation) { showLocationError(tr("locUnsupported"), "Geolocation API unavailable"); return; }
      btn.disabled = true; btn.textContent = tr("gettingLoc");
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          btn.disabled = false; btn.textContent = tr("useLoc");
          const lat = Number(pos.coords.latitude), lng = Number(pos.coords.longitude);
          if (Number.isFinite(lat) && Number.isFinite(lng) && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180) {
            originCoords = { lat, lng }; coords = { lat, lng };
            locationMap.setOrigin(lat, lng); renderLocationBadge(true);
          } else showLocationError(tr("locFailed"), `Invalid coordinates: ${lat}, ${lng}`);
        },
        (err) => {
          btn.disabled = false; btn.textContent = tr("useLoc");
          showLocationError(err?.code === 1 ? tr("locDenied") : tr("locFailed"), formatErrorDetail(err));
        },
        { enableHighAccuracy: true, timeout: 12000, maximumAge: 60000 }
      );
    } catch (err) {
      btn.disabled = false; btn.textContent = tr("useLoc");
      showLocationError(tr("locFailed"), formatErrorDetail(err));
    }
  }

  async function validateCartAgainstFreshCatalog(cartLines) {
    const uniqueIds = [...new Set(cartLines.map((l) => l.productId))];
    const freshById = new Map();
    await Promise.all(uniqueIds.map(async (pid) => {
      const snap = await withTimeout(trackedGetDoc(doc(db, "public_catalog", pid), "public_catalog"), CATALOG_TIMEOUT_MS, `Product ${pid}`);
      if (snap.exists()) freshById.set(pid, normalizeProductDoc(snap));
    }));

    const isBn = getLang() === "bn", changes = [], nextCart = [], orderItems = [], usedBase = new Map();
    for (const line of cartLines) {
      const label = (isBn ? line.nameBn || line.nameEn : line.nameEn || line.nameBn) || line.productId;
      const fresh = freshById.get(line.productId);
      if (!fresh || fresh.visible !== true) { changes.push(isBn ? `${label}: ক্যাটালগে আর নেই (সরানো হয়েছে)` : `${label}: no longer available (removed)`); continue; }
      if (!fresh.inStock || fresh.availableQty <= 0) { changes.push(isBn ? `${label}: স্টক শেষ (সরানো হয়েছে)` : `${label}: out of stock (removed)`); continue; }
      const option = findMatchingPurchaseOption(fresh, line.unit);
      if (!option || roundMoney(option.price) <= 0) { changes.push(isBn ? `${label} (${line.unit}): প্যাক বিকল্প আর নেই (সরানো হয়েছে)` : `${label} (${line.unit}): option unavailable (removed)`); continue; }

      const freshPrice = roundMoney(option.price);
      if (Math.abs(freshPrice - roundMoney(line.unitPrice)) > 0.001) {
        changes.push(isBn ? `${label} (${option.unit}): দাম ${fmtMoney(line.unitPrice)} থেকে ${fmtMoney(freshPrice)} হয়েছে` : `${label} (${option.unit}): price changed from ${fmtMoney(line.unitPrice)} to ${fmtMoney(freshPrice)}`);
      }

      const used = usedBase.get(fresh.id) || 0;
      const dec = option.qty === 1 && isDecimalUnit(option.unit);
      const loose = option.qty === 1 && isLooseUnit(option.unit);
      const maxStock = dec
        ? fromSmallIntUnits(toSmallIntUnits(Math.max(0, fresh.availableQty - used) / option.qty, option.unit), option.unit)
        : Math.floor((Math.max(0, fresh.availableQty - used) + 1e-9) / option.qty);
      const maxOrder = dec
        ? fromSmallIntUnits(toSmallIntUnits(Math.max(0, fresh.maxOrderQty - used) / option.qty, option.unit), option.unit)
        : Math.floor((Math.max(0, fresh.maxOrderQty - used) + 1e-9) / option.qty);
      const minU = dec ? roundClean(fresh.minOrderQty / option.qty) : Math.max(1, Math.ceil((fresh.minOrderQty - 1e-9) / option.qty));
      const maxU = dec
        ? fromSmallIntUnits(Math.min(toSmallIntUnits(maxStock, option.unit), toSmallIntUnits(maxOrder, option.unit)), option.unit)
        : Math.min(Math.max(0, maxStock), Math.max(0, maxOrder));
      if (maxU <= 0 || maxU < minU) { changes.push(isBn ? `${label}: পর্যাপ্ত স্টক বা সীমা নেই (সরানো হয়েছে)` : `${label}: unavailable for min/stock limit (removed)`); continue; }

      let qty = dec ? fromSmallIntUnits(toSmallIntUnits(line.qty, option.unit), option.unit) : Math.round(line.qty);
      const fmtChangedQty = (qVal) => (loose ? formatLooseQtyLabel(qVal, option.unit, getLang()) : `${fmtDigits(qVal)} ${option.unit}`);
      if (qty < minU) {
        changes.push(isBn ? `${label}: সর্বনিম্ন অর্ডার ${fmtChangedQty(minU)}-এ সমন্বয় হয়েছে` : `${label}: adjusted to minimum ${fmtChangedQty(minU)}`);
        qty = minU;
      } else if (qty > maxU) {
        const why = maxStock <= maxOrder ? (isBn ? "উপলব্ধ স্টক" : "available stock") : (isBn ? "সর্বোচ্চ সীমা" : "max limit");
        changes.push(isBn ? `${label}: ${why} অনুযায়ী ${fmtChangedQty(maxU)}-এ কমানো হয়েছে` : `${label}: reduced to ${fmtChangedQty(maxU)} (${why})`);
        qty = maxU;
      } else if (Math.abs(qty - line.qty) > 0.0005) {
        changes.push(isBn ? `${label}: পরিমাণ ${fmtChangedQty(qty)}-এ সমন্বয় হয়েছে` : `${label}: quantity adjusted to ${fmtChangedQty(qty)}`);
      }

      usedBase.set(fresh.id, roundClean(used + qty * option.qty));
      const nextLine = {
        lineKey: makeLineKey(fresh.id, option.unit), productId: fresh.id, unit: option.unit, unitQtyInBase: option.qty,
        unitPrice: freshPrice, nameEn: fresh.nameEn, nameBn: fresh.nameBn, baseUnit: fresh.unit, qty,
        minOrderQty: fresh.minOrderQty, maxOrderQty: fresh.maxOrderQty, availableQty: fresh.availableQty, imageUrl: fresh.imageUrl || ""
      };
      const subtotal = computeLineSubtotal(nextLine);
      nextCart.push(nextLine);
      orderItems.push({ productId: fresh.id, nameEn: fresh.nameEn, nameBn: fresh.nameBn, quantity: qty, unitType: option.unit, unitPrice: freshPrice, subtotal });
    }
    const totalAmount = roundMoney(orderItems.reduce((sum, i) => roundMoney(sum + i.subtotal), 0));
    return { changed: changes.length > 0, changes, nextCart, orderItems, totalAmount, freshById, uniqueIds };
  }

  let lastPlacedOrderSnapshot = null;

  function showOrderSuccess(orderNumber, snapshot = null) {
    lastPlacedOrderNumber = orderNumber;
    lastPlacedOrderSnapshot = snapshot;
    saveCartToStorage([]); onCartUpdated([], new Map(), []);
    $("checkoutFormView").classList.add("hidden");
    $("checkoutSuccessView").classList.remove("hidden");
    $("coSuccessErrorBox").classList.add("hidden");
    $("coPlacedOrderNum").textContent = orderNumber;
    const trackPath = `/shop/track.html?id=${encodeURIComponent(orderNumber)}`;
    const fullUrl = `${window.location.origin}${trackPath}`;
    $("trackOrderLink").href = trackPath;
    const qrRendered = renderQrToCanvas($("coSuccessQrCanvas"), fullUrl, 12);
    $("coSuccessQrFrame").classList.toggle("hidden", !qrRendered);
    $("coQrFallbackText").textContent = qrRendered ? "" : fullUrl;
    $("coQrFallbackText").classList.toggle("hidden", qrRendered);
    resetAttemptIds();
  }

  async function handleSubmit(event) {
    event.preventDefault();
    if (submitting) return;
    submitting = true;
    $("placeOrderBtn").disabled = true;
    $("checkoutErrorBox").classList.add("hidden");
    let orderSucceeded = false;
    let stillSendingTimer = null;

    try {
      const user = getUser();
      if (!user) return;
      const storeSettings = getStoreSettings() || {};
      const { onlineOrderingEnabled, homeDeliveryEnabled } = storeSettings;
      if (!onlineOrderingEnabled) { showFormError(tr("errPaused")); return; }
      const cart = getCart();
      if (cart.length < 1) { showFormError(tr("errEmpty")); return; }
      if (cart.length > MAX_CART_ITEMS) { showFormError(tr("errMaxItems")); return; }

      const customerName = String($("coNameInput").value || "").trim();
      if (customerName.length < 1 || customerName.length > 80) { showFormError(tr("errName")); $("coNameInput").focus(); return; }
      const customerPhone = normalizeIndianMobile($("coPhoneInput").value);
      if (!customerPhone) { showFormError(tr("errPhone")); $("coPhoneInput").focus(); return; }

      const effectiveType = homeDeliveryEnabled ? orderType : "PICKUP";
      const rawAddr = String($("coAddrInput").value || "").trim();
      if (effectiveType === "DELIVERY" && (rawAddr.length < 10 || rawAddr.length > 300)) { showFormError(tr("errAddr")); $("coAddrInput").focus(); return; }
      const deliveryTimeSlot = String($("checkoutSlotSelect").value || "").trim();
      if (!deliveryTimeSlot || deliveryTimeSlot.length > 80) { showFormError(tr("errSlot")); return; }
      const note = String($("coNoteInput").value || "").trim();
      if (note.length > 240) { showFormError(tr("errNote")); return; }

      for (const id of ["cancelCheckoutBtn", "closeCheckoutBtn"]) $(id).disabled = true;

      setStatusBanner(tr("stageVal"));
      const validation = await validateCartAgainstFreshCatalog(cart);
      if (validation.changed) {
        saveCartToStorage(validation.nextCart);
        onCartUpdated(validation.nextCart, validation.freshById, validation.uniqueIds);
        renderOrderSummary(); resetAttemptIds();
        showFormError(tr("errChanged"), "", validation.changes);
        return;
      }
      if (validation.orderItems.length < 1) { showFormError(tr("errEmpty")); return; }
      if (validation.orderItems.length > MAX_CART_ITEMS) { showFormError(tr("errMaxItems")); return; }

      let itemsSubtotalPaise = 0;
      for (const item of validation.orderItems) {
        itemsSubtotalPaise += Math.round((Number(item.subtotal) || 0) * 100);
      }
      const webPricing = calculateWebDeliveryPricing({
        itemsSubtotalPaise,
        orderType: effectiveType,
        deliverySettings: getStoreSettings() || storeSettings
      });
      if (webPricing.totalPaise <= 0 || (webPricing.totalPaise / 100) > MAX_ORDER_TOTAL) {
        showFormError(tr("errTotalRange"));
        return;
      }

      setStatusBanner(tr("stagePrep"));
      if (!activeOrderId) activeOrderId = doc(collection(db, "orders")).id;
      if (!activeOrderNumber) activeOrderNumber = generateOrderNumber();

      const now = Date.now();
      const itemsSubtotalRupees = itemsSubtotalPaise / 100;
      const finalPayableRupees = webPricing.totalPaise / 100;
      const orderPayload = {
        orderNumber: activeOrderNumber, customerId: user.uid, customerName, customerPhone,
        orderType: effectiveType, deliveryAddress: effectiveType === "DELIVERY" ? rawAddr : "", deliveryTimeSlot,
        status: "PENDING", paymentStatus: "PENDING", paymentMode: "COD",
        items: validation.orderItems,
        totalAmount: itemsSubtotalRupees,
        finalTotal: finalPayableRupees,
        itemsSubtotalPaise: webPricing.itemsSubtotalPaise,
        deliveryChargePaise: webPricing.deliveryChargePaise,
        freeDeliveryApplied: webPricing.freeDeliveryApplied,
        freeDeliveryThresholdPaise: webPricing.freeDeliveryThresholdPaise,
        chargeSource: "web",
        roundOffPaise: webPricing.roundOffPaise,
        totalPaise: webPricing.totalPaise,
        chargeLockedAt: now,
        createdAt: now, updatedAt: now, note
      };
      const ks = typeof getKhataState === "function" ? getKhataState() : null;
      if (ks?.isApproved && $("coPayFromKhataCheckbox")?.checked) {
        orderPayload.paymentPreference = "KHATA";
      }
      if (effectiveType === "DELIVERY" && coords && Number.isFinite(coords.lat) && Number.isFinite(coords.lng)) {
        orderPayload.latitude = coords.lat; orderPayload.longitude = coords.lng;
      }

      const batch = writeBatch(db);
      batch.set(doc(db, "orders", activeOrderId), orderPayload);
      batch.set(doc(db, "order_refs", activeOrderNumber), {
        orderNumber: activeOrderNumber, status: "PENDING", orderType: effectiveType, deliveryTimeSlot,
        itemCount: validation.orderItems.length,
        totalAmount: itemsSubtotalRupees,
        finalTotal: finalPayableRupees,
        itemsSubtotalPaise: webPricing.itemsSubtotalPaise,
        deliveryChargePaise: webPricing.deliveryChargePaise,
        freeDeliveryApplied: webPricing.freeDeliveryApplied,
        freeDeliveryThresholdPaise: webPricing.freeDeliveryThresholdPaise,
        chargeSource: "web",
        roundOffPaise: webPricing.roundOffPaise,
        totalPaise: webPricing.totalPaise,
        createdAt: now, updatedAt: now
      });
      batch.set(doc(db, "customer_accounts", user.uid), {
        name: customerName, phone: customerPhone,
        address: effectiveType === "DELIVERY" ? rawAddr : (rawAddr || savedProfileAddress || ""),
        email: String(user.email || "").trim(), updatedAt: now
      }, { merge: true });

      setStatusBanner(tr("stageSend"));
      stillSendingTimer = setTimeout(() => { if (submitting) setStatusBanner(tr("stillSending")); }, STILL_SENDING_MS);

      const isRetry = attemptSentOnce;
      attemptSentOnce = true;
      try {
        await batch.commit();
      } catch (commitErr) {
        if (isRetry && String(commitErr?.code || "").toLowerCase().includes("permission-denied")) {
          let existingSnap = null;
          try { existingSnap = await trackedGetDoc(doc(db, "orders", activeOrderId), "orders"); } catch { /* rethrow original */ }
          if (existingSnap && existingSnap.exists()) {
            orderSucceeded = true;
            const placedId = activeOrderId;
            const placedNum = String(existingSnap.data()?.orderNumber || activeOrderNumber);
            const recoveredSnapshot = { id: placedId, ...(existingSnap.data() || orderPayload), orderNumber: placedNum };
            showOrderSuccess(placedNum, recoveredSnapshot);
            onOrderPlaced?.(recoveredSnapshot);
            return;
          }
        }
        throw commitErr;
      }
      orderSucceeded = true;
      if (effectiveType === "DELIVERY" && rawAddr) {
        const currentList = loadSavedAddresses(user.uid, savedProfileAddress);
        const alreadySaved = currentList.some((a) => a.text.toLowerCase() === rawAddr.toLowerCase());
        if (!alreadySaved) {
          const updatedList = upsertSavedAddress(currentList, { label: currentList.length === 0 ? "Home" : "Other", text: rawAddr, isDefault: currentList.length === 0 });
          saveSavedAddresses(user.uid, updatedList);
        }
      }
      const placedSnapshot = { id: activeOrderId, ...orderPayload };
      showOrderSuccess(activeOrderNumber, placedSnapshot);
      onOrderPlaced?.(placedSnapshot);
    } catch (err) {
      showFormError(tr("errFailed"), formatErrorDetail(err));
    } finally {
      if (stillSendingTimer !== null) clearTimeout(stillSendingTimer);
      submitting = false; setStatusBanner("");
      for (const id of ["cancelCheckoutBtn", "closeCheckoutBtn"]) $(id).disabled = false;
      if (!orderSucceeded) $("placeOrderBtn").disabled = false;
    }
  }

  async function handleCopyOrderNumber() {
    if (!lastPlacedOrderNumber) return;
    $("coSuccessErrorBox").classList.add("hidden");
    try {
      if (!navigator.clipboard?.writeText) throw new Error("Clipboard API unavailable");
      await navigator.clipboard.writeText(lastPlacedOrderNumber);
      onToast(tr("copied"));
    } catch (err) {
      showSuccessError(tr("errCopy"), formatErrorDetail(err));
    }
  }

  const wrap = (fn) => () => { try { fn(); } catch (err) { showFormError(tr("errFailed"), formatErrorDetail(err)); } };
  $("fulfillPickupBtn")?.addEventListener("click", wrap(() => { orderType = "PICKUP"; syncFulfillmentUi(); }));
  $("fulfillDeliveryBtn")?.addEventListener("click", wrap(() => { if (getStoreSettings().homeDeliveryEnabled) { orderType = "DELIVERY"; syncFulfillmentUi(); } }));
  $("useLocationBtn")?.addEventListener("click", handleUseLocation);
  $("clearLocationBtn")?.addEventListener("click", wrap(() => { coords = null; originCoords = null; renderLocationBadge(); }));
  $("recenterLocationBtn")?.addEventListener("click", wrap(() => {
    const target = originCoords || coords;
    if (!target) return;
    coords = { lat: target.lat, lng: target.lng };
    $("locationCoordsText").textContent = `${tr("locSaved")} (${coords.lat.toFixed(5)}, ${coords.lng.toFixed(5)})`;
    $("coLocationCoordsInput").value = `${coords.lat.toFixed(6)},${coords.lng.toFixed(6)}`;
    locationMap.recenter(coords.lat, coords.lng);
  }));
  $("checkoutForm")?.addEventListener("submit", async (e) => { await handleSubmit(e); });
  $("coFreeDeliveryHintBtn")?.addEventListener("click", wrap(() => {
    close();
    if (typeof onReturnToCatalog === "function") onReturnToCatalog();
  }));
  $("cancelCheckoutBtn")?.addEventListener("click", wrap(close));
  $("closeCheckoutBtn")?.addEventListener("click", wrap(close));
  $("coShareWaBtn")?.addEventListener("click", wrap(() => {
    const snap = lastPlacedOrderSnapshot;
    const storeInfo = typeof getStoreSettings === "function" ? getStoreSettings() : {};
    const lang = getLang();
    const isBn = lang === "bn";
    const storeName = storeInfo?.storeName || "KMVS Store";
    const storePhone = storeInfo?.storePhone || "";
    const trackUrl = lastPlacedOrderNumber
      ? `${window.location.origin}/shop/track.html?id=${encodeURIComponent(lastPlacedOrderNumber)}`
      : window.location.href;
    const items = Array.isArray(snap?.items)
      ? snap.items.map((it) => ({
          name: isBn ? (it.nameBn || it.nameEn) : (it.nameEn || it.nameBn),
          qtyLabel: `${it.quantity} ${it.unitType || ""}`.trim(),
          lineTotal: Number(it.subtotal) || 0
        }))
      : [];
    const fulfillment = snap?.orderType === "DELIVERY"
      ? (isBn ? "হোম ডেলিভারি" : "Home Delivery")
      : (isBn ? "দোকান থেকে পিকআপ" : "Store Pickup");
    const msg = buildShopCartWhatsAppText({
      storeName,
      items,
      subtotal: Number(snap?.totalAmount) || 0,
      deliveryFee: (Number(snap?.deliveryChargePaise) || 0) / 100,
      total: Number(snap?.finalTotal ?? snap?.totalAmount) || 0,
      orderRef: lastPlacedOrderNumber || "",
      fulfillment,
      lang,
      shopUrl: trackUrl
    });
    window.open(buildWhatsAppShareUrl(storePhone, msg), "_blank", "noopener,noreferrer");
  }));
  $("coDoneBtn")?.addEventListener("click", wrap(close));
  $("copyOrderNumBtn")?.addEventListener("click", async () => { await handleCopyOrderNumber(); });
  $("checkoutModalBackdrop")?.addEventListener("click", (e) => { if (e.target === $("checkoutModalBackdrop")) close(); });
  document.addEventListener("keydown", (e) => { if (e.key === "Escape" && !$("checkoutModalBackdrop")?.classList.contains("hidden")) close(); });

  return { open, close, refreshI18n, renderOrderSummary, resetAttemptIds, syncFulfillmentUi, syncKhataCreditUi };
}
