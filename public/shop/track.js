import { doc } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { db, restConfig } from "/shop/firebase-config.js";
import { initReadCounterDebugFooter, trackedGetDoc, trackedOnSnapshot } from "/shop/firestore-reads.js";
import { fetchDocWithRestFallback, fetchRestDocument, isRetryableFirestoreError } from "/shared/firestore-rest.js";
import { formatErrorDetail, loadSavedLang, saveLang, toBnDigits } from "/shop/cart.js";
import { resolveTrackOrderBillSummary } from "/shop/delivery-pricing.js";

const ORDER_REF_ID_PATTERN = /^[A-Za-z0-9_-]{1,64}$/;

const TRACK_STRINGS = {
  headerSub: ["Live Order Tracking", "লাইভ অর্ডার ট্র্যাকিং"],
  backToShop: ["Shop", "দোকান"],
  lookupLabel: ["Order Number", "অর্ডার নম্বর"],
  lookupPlaceholder: ["e.g. KM-261126-A7K2M", "যেমন KM-261126-A7K2M"],
  lookupBtn: ["Track", "ট্র্যাক"],
  retryBtn: ["Retry", "আবার চেষ্টা করুন"],
  loadingTitle: ["Loading order status…", "অর্ডারের তথ্য লোড হচ্ছে…"],
  notFoundTitle: ["Order not found", "অর্ডার খুঁজে পাওয়া যায়নি"],
  notFoundDesc: ["Please check your order number and try again.", "অনুগ্রহ করে আপনার অর্ডার নম্বর যাচাই করে আবার চেষ্টা করুন।"],
  emptyInputErr: ["Please enter an order number to track.", "ট্র্যাক করার জন্য একটি অর্ডার নম্বর লিখুন।"],
  errorTitle: ["Could not load order", "অর্ডার লোড করা যায়নি"],
  errorDesc: ["Please check your internet connection and try again.", "ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"],
  technicalDetails: ["Technical details", "প্রযুক্তিগত বিবরণ"],
  orderLabel: ["Order Number", "অর্ডার নম্বর"],
  liveLabel: ["Live", "লাইভ"],
  cancelledTitle: ["Cancelled", "অর্ডার বাতিল হয়েছে"],
  cancelReasonPrefix: ["Reason:", "কারণ:"],
  noReason: ["Cancelled by store.", "দোকান থেকে বাতিল করা হয়েছে।"],
  stepPlaced: ["Placed", "অর্ডার হয়েছে"],
  stepConfirmed: ["Confirmed", "নিশ্চিত হয়েছে"],
  stepReady: ["Ready", "পিকআপের জন্য প্রস্তুত"],
  stepOutForDelivery: ["Out for delivery", "ডেলিভারির জন্য বের হয়েছে"],
  stepCompleted: ["Completed", "সম্পন্ন হয়েছে"],
  metaType: ["Fulfillment", "ডেলিভারি / পিকআপ"],
  pickup: ["Store Pickup", "দোকান থেকে পিকআপ"],
  delivery: ["Home Delivery", "হোম ডেলিভারি"],
  metaSlot: ["Time Slot", "পছন্দের সময়"],
  metaItems: ["Items", "পণ্য সংখ্যা"],
  metaTotal: ["Total", "মোট মূল্য"],
  subtotalLabel: ["Items total", "পণ্যের মোট"],
  discountLabel: ["Store Discount", "দোকানের ছাড়"],
  deliveryLabel: ["Delivery charge", "ডেলিভারি চার্জ"],
  deliveryFreeBadge: ["Free", "ফ্রি"],
  roundOffLabel: ["Round off", "রাউন্ড অফ"],
  finalTotalLabel: ["Payable", "মোট প্রদেয়"],
  updatedPrefix: ["Last updated:", "সর্বশেষ আপডেট:"],
  editedTitle: ["Updated by store", "দোকান থেকে পরিবর্তন করা হয়েছে"],
  itemsHeading: ["Order Items", "অর্ডারের পণ্যসমূহ"],
  footerTag: ["Live Order Status", "লাইভ অর্ডার স্ট্যাটাস"]
};

const state = {
  lang: loadSavedLang(),
  storeNameEn: "KMVS Store",
  storeNameBn: "",
  orderNumber: "",
  orderData: null,
  statusMode: "idle", // idle | loading | ready | not_found | error
  errorDescKey: "errorDesc",
  errorDetail: "",
  unsubscribe: null
};

const $ = (id) => document.getElementById(id);
const tr = (key) => (TRACK_STRINGS[key] ? TRACK_STRINGS[key][state.lang === "bn" ? 1 : 0] : key);
const fmtDigits = (v) => (state.lang === "bn" ? toBnDigits(v) : String(v));

function fmtMoney(n) {
  const num = Number.isFinite(Number(n)) ? Math.max(0, Number(n)) : 0;
  return `₹${fmtDigits(num.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 }))}`;
}

function fmtDateTime(ms) {
  if (!Number.isFinite(Number(ms)) || Number(ms) <= 0) return "—";
  const str = new Date(Number(ms)).toLocaleString("en-IN", {
    day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hour12: true
  });
  return fmtDigits(str);
}

function makeEl(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
}

export function resolveOrderStage(rawStatus, orderType) {
  const s = String(rawStatus || "").trim().toUpperCase();
  const isDelivery = String(orderType || "").trim().toUpperCase().includes("DELIV");

  if (s === "CANCELLED" || s === "REJECTED") {
    return { cancelled: true, stepIndex: -1, isDelivery, raw: s };
  }
  if (s === "COMPLETED" || s === "DELIVERED") {
    return { cancelled: false, stepIndex: 3, isDelivery, raw: s };
  }
  if (s === "READY" || s === "READY_FOR_PICKUP" || s === "OUT_FOR_DELIVERY") {
    return { cancelled: false, stepIndex: 2, isDelivery: isDelivery || s === "OUT_FOR_DELIVERY", raw: s };
  }
  if (["ACCEPTED", "CONFIRMED", "PREPARING", "PACKING", "IN_PROGRESS"].includes(s)) {
    return { cancelled: false, stepIndex: 1, isDelivery, raw: s };
  }
  return { cancelled: false, stepIndex: 0, isDelivery, raw: s || "PENDING" };
}

function extractOrderNumberFromUrl() {
  const params = new URLSearchParams(window.location.search);
  const candidate = (params.get("id") || params.get("orderId") || params.get("order") || "").trim();
  return candidate.replace(/^#/, "").trim();
}

function showTrackError(descKey, err) {
  state.statusMode = "error";
  state.errorDescKey = descKey || "errorDesc";
  state.errorDetail = formatErrorDetail(err);
  renderView();
}

function renderI18n() {
  document.documentElement.lang = state.lang;
  $("langEnBtn").classList.toggle("active", state.lang === "en");
  $("langBnBtn").classList.toggle("active", state.lang === "bn");
  const storeName = (state.lang === "bn" ? state.storeNameBn || state.storeNameEn : state.storeNameEn || state.storeNameBn) || "KMVS Store";
  $("trackStoreName").textContent = storeName;
  $("trackFooterName").textContent = storeName;
  $("trackHeaderSub").textContent = tr("headerSub");
  $("backToShopLink").textContent = tr("backToShop");
  $("lookupLabel").textContent = tr("lookupLabel");
  $("lookupInput").placeholder = tr("lookupPlaceholder");
  $("lookupSubmitBtn").textContent = tr("lookupBtn");
  $("trackLoadingTitle").textContent = tr("loadingTitle");
  $("trackNotFoundTitle").textContent = tr("notFoundTitle");
  $("trackNotFoundDesc").textContent = tr("notFoundDesc");
  $("trackErrorTitle").textContent = tr("errorTitle");
  $("trackRetryBtn").textContent = tr("retryBtn");
  $("trackTechSummary").textContent = tr("technicalDetails");
  $("trackOrderLabel").textContent = tr("orderLabel");
  $("trackLiveLabel").textContent = tr("liveLabel");
  $("trackCancelledTitle").textContent = tr("cancelledTitle");
  $("metaTypeLabel").textContent = tr("metaType");
  $("metaSlotLabel").textContent = tr("metaSlot");
  $("metaItemsLabel").textContent = tr("metaItems");
  $("metaTotalLabel").textContent = tr("metaTotal");
  if ($("trackSubtotalLabel")) $("trackSubtotalLabel").textContent = tr("subtotalLabel");
  if ($("trackDeliveryLabel")) $("trackDeliveryLabel").textContent = tr("deliveryLabel");
  if ($("trackRoundOffLabel")) $("trackRoundOffLabel").textContent = tr("roundOffLabel");
  if ($("trackFinalTotalLabel")) $("trackFinalTotalLabel").textContent = tr("finalTotalLabel");
  if ($("trackEditedTitle")) $("trackEditedTitle").textContent = tr("editedTitle");
  if ($("trackItemsHeading")) $("trackItemsHeading").textContent = tr("itemsHeading");
  $("trackFooterTag").textContent = tr("footerTag");
  renderView();
}

function renderView() {
  $("trackLoadingCard").classList.toggle("hidden", state.statusMode !== "loading");
  $("trackNotFoundCard").classList.toggle("hidden", state.statusMode !== "not_found");
  $("trackErrorCard").classList.toggle("hidden", state.statusMode !== "error");
  $("trackDetailsCard").classList.toggle("hidden", state.statusMode !== "ready");

  if (state.statusMode === "error") {
    $("trackErrorDesc").textContent = tr(state.errorDescKey || "errorDesc");
    $("trackTechText").textContent = state.errorDetail;
    $("trackTechDetails").classList.toggle("hidden", !state.errorDetail);
    return;
  }
  if (state.statusMode !== "ready" || !state.orderData) return;

  const d = state.orderData;
  const stage = resolveOrderStage(d.status, d.orderType);

  const itemsArray = Array.isArray(d.items) ? d.items : [];
  const editedBanner = $("trackEditedBanner");
  const editedNoteEl = $("trackEditedNote");
  if (editedBanner) {
    const isEdited = d.editedByStore === true;
    editedBanner.classList.toggle("hidden", !isEdited);
    if (editedNoteEl) {
      const noteText = isEdited ? String(d.editedNote || "").trim() : "";
      editedNoteEl.textContent = noteText;
      editedNoteEl.classList.toggle("hidden", !noteText);
    }
  }

  $("trackOrderNum").textContent = `#${d.orderNumber || state.orderNumber}`;
  $("metaTypeVal").textContent = stage.isDelivery ? tr("delivery") : tr("pickup");
  $("metaSlotVal").textContent = d.deliveryTimeSlot ? fmtDigits(d.deliveryTimeSlot) : "—";
  const resolvedCount = itemsArray.length > 0
    ? itemsArray.length
    : (Number.isFinite(Number(d.itemCount)) ? Number(d.itemCount) : null);
  $("metaItemsVal").textContent = resolvedCount !== null ? fmtDigits(resolvedCount) : "—";
  const summary = resolveTrackOrderBillSummary(d);
  $("metaTotalVal").textContent = fmtMoney(summary.payablePaise / 100);

  const itemsBox = $("trackItemsBox");
  const itemsList = $("trackItemsList");
  if (itemsBox && itemsList) {
    itemsList.replaceChildren();
    itemsBox.classList.toggle("hidden", itemsArray.length === 0);
    if (itemsArray.length > 0) {
      const itemsFrag = document.createDocumentFragment();
      itemsArray.forEach((rawItem) => {
        if (!rawItem || typeof rawItem !== "object") return;
        const nameEn = String(rawItem.nameEn || "").trim();
        const nameBn = String(rawItem.nameBn || "").trim();
        const displayName = (state.lang === "bn" ? (nameBn || nameEn) : (nameEn || nameBn)) || "—";
        const qtyNum = Number(rawItem.quantity);
        const qtyStr = Number.isFinite(qtyNum)
          ? fmtDigits(Number.isInteger(qtyNum) ? String(qtyNum) : String(Number(qtyNum.toFixed(3))))
          : "0";
        const unitType = String(rawItem.unitType || "").trim();
        const unitPriceNum = Number(rawItem.unitPrice);
        const unitPriceStr = Number.isFinite(unitPriceNum) ? fmtMoney(unitPriceNum) : "";
        const subtotalRaw = Number(rawItem.subtotal);
        const computedSub = Number.isFinite(subtotalRaw) && subtotalRaw >= 0
          ? subtotalRaw
          : ((Number.isFinite(qtyNum) && Number.isFinite(unitPriceNum)) ? Math.max(0, qtyNum * unitPriceNum) : 0);

        const li = makeEl("li", "track-item-row");
        const info = makeEl("div", "track-item-info");
        info.appendChild(makeEl("span", "track-item-name", displayName));
        const metaParts = [`${qtyStr}${unitType ? ` ${unitType}` : ""}`];
        if (unitPriceStr) {
          metaParts.push(`${unitPriceStr}${unitType ? ` / ${unitType}` : ""}`);
        }
        info.appendChild(makeEl("span", "track-item-meta", metaParts.join(" × ")));
        const subEl = makeEl("span", "track-item-subtotal", fmtMoney(computedSub));
        li.append(info, subEl);
        itemsFrag.appendChild(li);
      });
      itemsList.appendChild(itemsFrag);
    }
  }
  const discountBox = $("trackDiscountBox");
  if (discountBox) {
    discountBox.classList.toggle("hidden", !summary.showBreakdownBox);
    if (summary.showBreakdownBox) {
      $("trackSubtotalVal").textContent = fmtMoney(summary.itemsSubtotalPaise / 100);

      const discountRow = $("trackDiscountRow");
      if (discountRow) {
        discountRow.classList.toggle("hidden", !summary.hasDiscount);
        if (summary.hasDiscount) {
          const pctSuffix = String(d.discountType || "").toUpperCase() === "PERCENT" && Number(d.discountValue) > 0
            ? ` (${fmtDigits(Number(d.discountValue))}%)`
            : "";
          $("trackDiscountLabel").textContent = `${tr("discountLabel")}${pctSuffix}`;
          $("trackDiscountVal").textContent = `-${fmtMoney(summary.discountPaise / 100)}`;
        }
      }

      const deliveryRow = $("trackDeliveryRow");
      const deliveryVal = $("trackDeliveryVal");
      if (deliveryRow && deliveryVal) {
        deliveryRow.classList.toggle("hidden", !summary.hasDeliveryLine);
        if (summary.hasDeliveryLine) {
          deliveryVal.replaceChildren();
          if (summary.freeDeliveryApplied) {
            deliveryVal.appendChild(makeEl("span", "delivery-free-badge", tr("deliveryFreeBadge")));
          } else {
            deliveryVal.textContent = fmtMoney(summary.deliveryChargePaise / 100);
          }
        }
      }

      const roundOffRow = $("trackRoundOffRow");
      const roundOffVal = $("trackRoundOffVal");
      if (roundOffRow && roundOffVal) {
        roundOffRow.classList.toggle("hidden", !summary.hasRoundOffLine);
        if (summary.hasRoundOffLine) {
          const sign = summary.roundOffPaise > 0 ? "+" : "-";
          roundOffVal.textContent = `${sign}${fmtMoney(Math.abs(summary.roundOffPaise) / 100)}`;
        }
      }

      $("trackFinalTotalVal").textContent = fmtMoney(summary.payablePaise / 100);
    }
  }
  $("trackUpdatedText").textContent = `${tr("updatedPrefix")} ${fmtDateTime(d.updatedAt || d.createdAt)}`;

  const cancelBox = $("trackCancelledBox");
  const timeline = $("trackTimeline");
  timeline.replaceChildren();

  if (stage.cancelled) {
    const reason = String(d.cancellationReason || d.rejectionReason || "").trim();
    $("trackCancelReason").textContent = reason ? `${tr("cancelReasonPrefix")} ${reason}` : tr("noReason");
    cancelBox.classList.remove("hidden");
    timeline.classList.add("hidden");
    return;
  }

  cancelBox.classList.add("hidden");
  timeline.classList.remove("hidden");

  const steps = [
    tr("stepPlaced"),
    tr("stepConfirmed"),
    stage.isDelivery ? tr("stepOutForDelivery") : tr("stepReady"),
    tr("stepCompleted")
  ];

  const frag = document.createDocumentFragment();
  steps.forEach((label, idx) => {
    const li = makeEl("li", "timeline-step");
    if (idx < stage.stepIndex) li.classList.add("done");
    else if (idx === stage.stepIndex) li.classList.add("current");
    const dot = makeEl("span", "timeline-dot", idx <= stage.stepIndex ? "✓" : String(idx + 1));
    const text = makeEl("span", "timeline-label", label);
    li.append(dot, text);
    frag.appendChild(li);
  });
  timeline.replaceChildren(frag);
}

function unsubscribeOrder() {
  if (typeof state.unsubscribe === "function") {
    state.unsubscribe();
    state.unsubscribe = null;
  }
}

function subscribeToOrderRef(orderNumber) {
  try {
    unsubscribeOrder();
    const clean = String(orderNumber || "").replace(/^#/, "").trim();
    state.orderNumber = clean;
    $("lookupInput").value = clean;

    if (!clean || !ORDER_REF_ID_PATTERN.test(clean)) {
      state.statusMode = "not_found";
      state.orderData = null;
      renderView();
      return;
    }

    state.statusMode = "loading";
    state.orderData = null;
    renderView();

    const refDoc = doc(db, "order_refs", clean);
    state.unsubscribe = trackedOnSnapshot(
      refDoc,
      (snap) => {
        if (!snap.exists()) {
          state.statusMode = "not_found";
          state.orderData = null;
          renderView();
          return;
        }
        state.orderData = snap.data() || {};
        state.statusMode = "ready";
        renderView();
      },
      (err) => {
        if (isRetryableFirestoreError(err)) {
          fetchRestDocument({
            ...restConfig,
            pathSegments: ["order_refs", clean],
            timeoutMs: 9000
          }).then((snap) => {
            if (state.orderNumber !== clean) return;
            if (!snap.exists()) {
              state.statusMode = "not_found";
              state.orderData = null;
              renderView();
              return;
            }
            state.orderData = snap.data() || {};
            state.statusMode = "ready";
            renderView();
          }).catch((restErr) => {
            if (state.orderNumber !== clean) return;
            showTrackError("errorDesc", restErr || err);
          });
          return;
        }
        showTrackError("errorDesc", err);
      },
      "order_refs"
    );
  } catch (err) {
    showTrackError("errorDesc", err);
  }
}

async function fetchStoreName() {
  try {
    const snap = await fetchDocWithRestFallback({
      sdkFetch: () => trackedGetDoc(doc(db, "store_settings", "main_store_profile"), "store_settings"),
      restConfig,
      pathSegments: ["store_settings", "main_store_profile"],
      label: "Store profile",
      sdkTimeoutMs: 6000,
      restTimeoutMs: 8000
    });
    if (snap.exists()) {
      const s = snap.data() || {};
      state.storeNameEn = String(s.storeName || s.store_name || s.shopName || "KMVS Store").trim();
      state.storeNameBn = String(s.storeNameBn || s.store_name_bn || s.shopNameBn || "").trim();
      renderI18n();
    }
  } catch { /* fallback defaults */ }
}

function initEvents() {
  for (const [id, lang] of [["langEnBtn", "en"], ["langBnBtn", "bn"]]) {
    $(id).addEventListener("click", () => {
      try {
        state.lang = lang;
        saveLang(lang);
        renderI18n();
      } catch (err) {
        showTrackError("errorDesc", err);
      }
    });
  }
  $("trackLookupForm").addEventListener("submit", (e) => {
    e.preventDefault();
    try {
      const raw = String($("lookupInput").value || "").replace(/^#/, "").trim();
      if (!raw) {
        showTrackError("emptyInputErr", null);
        return;
      }
      const targetUrl = `/shop/track.html?id=${encodeURIComponent(raw)}`;
      window.history.replaceState(null, "", targetUrl);
      subscribeToOrderRef(raw);
    } catch (err) {
      showTrackError("errorDesc", err);
    }
  });
  $("trackRetryBtn").addEventListener("click", () => {
    try {
      const target = state.orderNumber || String($("lookupInput").value || "").replace(/^#/, "").trim();
      if (!target) {
        showTrackError("emptyInputErr", null);
        return;
      }
      subscribeToOrderRef(target);
    } catch (err) {
      showTrackError("errorDesc", err);
    }
  });
  window.addEventListener("pagehide", unsubscribeOrder);
  window.addEventListener("beforeunload", unsubscribeOrder);
}

initReadCounterDebugFooter();
initEvents();
renderI18n();
void fetchStoreName();
subscribeToOrderRef(extractOrderNumberFromUrl());
