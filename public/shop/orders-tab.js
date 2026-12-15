import {
  collection, limit, orderBy, query, where
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { db } from "./firebase-config.js";
import { trackedGetDocs } from "./firestore-reads.js";
import { formatErrorDetail, formatLooseQtyLabel, isLooseUnit, roundClean, toBnDigits, withTimeout } from "./cart.js";
import {
  countOrdersForTab,
  filterOrdersForTab,
  getOrderStepProgress,
  isOrderActive,
  normalizeCustomerOrderDoc,
  pickPrimaryActiveOrder
} from "./shop-features.js";

const ORDERS_LOAD_TIMEOUT_MS = 10000;

const OSTR = {
  tabOrders: ["Orders", "অর্ডার"],
  ordersTitle: ["Your Orders", "আপনার অর্ডারসমূহ"],
  ordersSub: ["Live order tracking, bills & 1-tap reorder", "লাইভ অর্ডার ট্র্যাকিং, বিল ও ১-ট্যাপ রিঅর্ডার"],
  livePill: ["Live updates", "লাইভ আপডেট"],
  signInTitle: ["Sign in to view your orders", "আপনার অর্ডার দেখতে সাইন ইন করুন"],
  signInDesc: [
    "Track live deliveries, view past bills, and reorder your daily groceries in one tap.",
    "লাইভ ডেলিভারি ট্র্যাক করুন, পুরনো বিল দেখুন এবং ১-ট্যাপে আবার অর্ডার করুন।"
  ],
  signInBtn: ["Sign in with Google", "গুগল দিয়ে সাইন ইন করুন"],
  guestTrackTitle: ["Or track an order by number", "অথবা অর্ডার নম্বর দিয়ে ট্র্যাক করুন"],
  guestTrackPh: ["e.g. KM-261209-AB12C", "যেমন KM-261209-AB12C"],
  guestTrackBtn: ["Track", "ট্র্যাক"],
  filterAll: ["All", "সব"],
  filterActive: ["Active", "চলমান"],
  filterCompleted: ["Completed", "সম্পন্ন"],
  filterCancelled: ["Cancelled", "বাতিল"],
  emptyTitle: ["No orders yet", "এখনও কোনো অর্ডার নেই"],
  emptyDesc: ["Start shopping to see your orders, bills, and 1-tap reorder here.", "কেনাকাটা শুরু করলে আপনার অর্ডার, বিল ও রিঅর্ডার এখানে দেখাবে।"],
  emptyFilterTitle: ["No orders in this filter", "এই ফিল্টারে কোনো অর্ডার নেই"],
  emptyFilterDesc: ["Try switching to All orders to see your complete history.", "সব অর্ডার দেখতে 'সব' ফিল্টার বেছে নিন।"],
  startShopping: ["Start Shopping", "কেনাকাটা শুরু করুন"],
  showAllOrders: ["Show all orders", "সব অর্ডার দেখুন"],
  refreshBtn: ["Refresh", "রিফ্রেশ"],
  refreshingBtn: ["Refreshing…", "রিফ্রেশ হচ্ছে…"],
  loadErr: ["Could not load your orders right now.", "এই মুহূর্তে আপনার অর্ডার লোড করা যায়নি।"],
  retryBtn: ["Retry", "আবার চেষ্টা করুন"],
  deliveryBadge: ["Home Delivery", "হোম ডেলিভারি"],
  pickupBadge: ["Store Pickup", "স্টোর পিকআপ"],
  statusPlaced: ["Order Placed", "অর্ডার হয়েছে"],
  statusConfirmed: ["Packing Order", "প্যাকিং হচ্ছে"],
  statusReady: ["Ready for Pickup", "পিকআপের জন্য প্রস্তুত"],
  statusOutForDelivery: ["Out for Delivery", "ডেলিভারির পথে"],
  statusCompleted: ["Completed", "সম্পন্ন"],
  statusCancelled: ["Cancelled", "বাতিল"],
  itemsCount: ["{n} item(s)", "{n}টি আইটেম"],
  showAllItems: ["Show all {n} items ▾", "সব {n}টি আইটেম দেখুন ▾"],
  hideItems: ["Hide items ▴", "আইটেম লুকান ▴"],
  itemsTotal: ["Items total", "পণ্যের মোট"],
  discount: ["Discount", "ডিসকাউন্ট"],
  deliveryCharge: ["Delivery charge", "ডেলিভারি চার্জ"],
  freeBadge: ["Free", "ফ্রি"],
  roundOff: ["Round off", "রাউন্ড অফ"],
  payable: ["Payable", "মোট প্রদেয়"],
  reorderBtn: ["Reorder", "আবার অর্ডার"],
  viewBillBtn: ["View Bill", "বিল দেখুন"],
  trackBtn: ["Track Live", "লাইভ ট্র্যাক"],
  viewOrderBtn: ["View Order", "অর্ডার দেখুন"],
  activeBannerSingle: ["Active Order", "চলমান অর্ডার"],
  activeBannerMulti: ["+{n} more active", "আরও +{n}টি চলমান"],
  billModalTitle: ["Order Bill Summary", "অর্ডার বিলের বিবরণ"],
  billPrintBtn: ["Print / Save PDF", "প্রিন্ট / PDF সেভ"],
  billCloseBtn: ["Close", "বন্ধ করুন"],
  billOrderNo: ["Order No.", "অর্ডার নং"],
  billDate: ["Date", "তারিখ"],
  billFulfillment: ["Fulfillment", "ডেলিভারি মাধ্যম"],
  billPayment: ["Payment", "পেমেন্ট"],
  billAddress: ["Delivery Address", "ডেলিভারি ঠিকানা"],
  billSlot: ["Time Slot", "সময় স্লট"],
  billNote: ["Note", "নোট"],
  billItemsHead: ["Items", "পণ্যসমূহ"],
  billPaid: ["Paid", "পরিশোধিত"],
  billPending: ["Pay on handover", "পণ্য নেওয়ার সময় পেমেন্ট"],
  billKhataPref: ["Khata (credit)", "খাতা (বাকি)"]
};

function makeEl(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
}

export function createOrdersTabController({
  getLang,
  getStore,
  onRequestSignIn,
  onOpenShop,
  onOpenOrdersTab,
  onReorderOrder,
  onToast
}) {
  const $ = (id) => document.getElementById(id);
  const tr = (key) => (OSTR[key] ? OSTR[key][getLang() === "bn" ? 1 : 0] : key);
  const fmtDigits = (v) => (getLang() === "bn" ? toBnDigits(v) : String(v));
  const fmtMoney = (rupees) => {
    const val = Number.isFinite(Number(rupees)) ? Number(rupees) : 0;
    const str = Math.abs(val).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    return `${val < -0.005 ? "-" : ""}₹${fmtDigits(str)}`;
  };
  const fmtPaise = (paise) => fmtMoney((Number(paise) || 0) / 100);

  let currentUser = null;
  let orders = [];
  let ordersLoaded = false;
  let loading = false;
  let loadError = null;
  let activeFilter = "ALL";
  let isTabVisible = false;
  let highlightedOrderId = "";
  let activeBillOrder = null;
  const expandedOrderIds = new Set();

  function statusBadgeFor(order) {
    const s = order.status;
    if (order.bucket === "CANCELLED") return { label: tr("statusCancelled"), cls: "is-cancelled" };
    if (order.bucket === "COMPLETED") return { label: tr("statusCompleted"), cls: "is-completed" };
    if (s === "OUT_FOR_DELIVERY") return { label: tr("statusOutForDelivery"), cls: "is-progress" };
    if (s === "READY" || s === "READY_FOR_PICKUP") {
      return {
        label: order.orderType === "DELIVERY" ? tr("statusOutForDelivery") : tr("statusReady"),
        cls: "is-progress"
      };
    }
    if (order.bucket === "IN_PROGRESS") return { label: tr("statusConfirmed"), cls: "is-progress" };
    return { label: tr("statusPlaced"), cls: "is-placed" };
  }

  function formatOrderDate(ms) {
    if (!ms) return "—";
    return fmtDigits(
      new Date(ms).toLocaleString("en-IN", {
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
        hour12: true
      })
    );
  }

  function formatItemQty(item) {
    const loose = isLooseUnit(item.unitType);
    if (loose) return formatLooseQtyLabel(item.quantity, item.unitType, getLang());
    return `${fmtDigits(roundClean(item.quantity))} ${item.unitType}`;
  }

  function clearOrdersState() {
    orders = [];
    ordersLoaded = false;
    loading = false;
    loadError = null;
    expandedOrderIds.clear();
  }

  async function loadOrders(uid, force = false) {
    if (!uid) return;
    if (loading && !force) return;
    if (ordersLoaded && !force) return;

    loading = true;
    loadError = null;
    renderOrdersTab();

    try {
      let snap;
      const primaryQuery = query(
        collection(db, "orders"),
        where("customerId", "==", uid),
        orderBy("createdAt", "desc"),
        limit(30)
      );
      try {
        snap = await withTimeout(trackedGetDocs(primaryQuery, "orders"), ORDERS_LOAD_TIMEOUT_MS, "Orders query");
      } catch (qErr) {
        const code = String(qErr?.code || "").toLowerCase();
        const msg = String(qErr?.message || "").toLowerCase();
        if (code.includes("failed-precondition") || msg.includes("index")) {
          const fallbackQuery = query(collection(db, "orders"), where("customerId", "==", uid), limit(50));
          snap = await withTimeout(trackedGetDocs(fallbackQuery, "orders"), ORDERS_LOAD_TIMEOUT_MS, "Orders fallback query");
        } else {
          throw qErr;
        }
      }

      if (!currentUser || currentUser.uid !== uid) return;
      orders = snap.docs
        .map((d) => normalizeCustomerOrderDoc(d, d.id))
        .sort((a, b) => (b.createdMs || 0) - (a.createdMs || 0))
        .slice(0, 30);
      ordersLoaded = true;
      loadError = null;
    } catch (err) {
      if (!currentUser || currentUser.uid !== uid) return;
      ordersLoaded = false;
      loadError = err;
    } finally {
      if (currentUser && currentUser.uid === uid) {
        loading = false;
        renderTabBadge();
        renderLiveActiveBanner();
        renderOrdersTab();
      }
    }
  }

  function addPlacedOrder(rawOrder) {
    if (!rawOrder || !currentUser) return;
    const normalized = normalizeCustomerOrderDoc(
      { data: () => rawOrder },
      String(rawOrder.id || rawOrder.orderNumber || "")
    );
    orders = [normalized, ...orders.filter((o) => o.id !== normalized.id && o.orderNumber !== normalized.orderNumber)]
      .sort((a, b) => (b.createdMs || 0) - (a.createdMs || 0))
      .slice(0, 30);
    ordersLoaded = true;
    loadError = null;
    renderTabBadge();
    renderLiveActiveBanner();
    renderOrdersTab();
  }

  function renderTabBadge() {
    const labelEl = $("navTabOrdersLabel");
    if (labelEl) labelEl.textContent = tr("tabOrders");
    const mobLabelEl = $("mobNavOrdersLabel");
    if (mobLabelEl) mobLabelEl.textContent = tr("tabOrders");
    const { activeCount } = pickPrimaryActiveOrder(orders);
    const showBadge = Boolean(currentUser && activeCount > 0);
    const badgeText = fmtDigits(activeCount);
    for (const id of ["navTabOrdersBadge", "mobNavOrdersBadge"]) {
      const badgeEl = $(id);
      if (!badgeEl) continue;
      if (showBadge) {
        badgeEl.textContent = badgeText;
        badgeEl.classList.remove("hidden");
      } else {
        badgeEl.classList.add("hidden");
      }
    }
  }

  function renderLiveActiveBanner() {
    const wrap = $("liveOrderBannerWrap");
    if (!wrap) return;
    wrap.replaceChildren();
    if (!currentUser) {
      wrap.classList.add("hidden");
      return;
    }
    const { primary, activeCount } = pickPrimaryActiveOrder(orders);
    if (!primary) {
      wrap.classList.add("hidden");
      return;
    }

    const badge = statusBadgeFor(primary);
    const prog = getOrderStepProgress(primary.status, primary.orderType);

    const card = makeEl("div", "live-order-banner");
    const top = makeEl("div", "live-order-top");

    const left = makeEl("div", "live-order-left");
    const pulseRow = makeEl("div", "live-order-eyebrow-row");
    const pulseDot = makeEl("span", "live-pulse-dot");
    pulseDot.setAttribute("aria-hidden", "true");
    pulseRow.append(pulseDot, makeEl("span", "live-order-status-text", badge.label));
    if (activeCount > 1) {
      pulseRow.appendChild(
        makeEl("span", "live-order-more-pill", tr("activeBannerMulti").replace("{n}", fmtDigits(activeCount - 1)))
      );
    }

    const subText = `#${primary.orderNumber} • ${tr("itemsCount").replace("{n}", fmtDigits(primary.items.length))} • ${fmtPaise(primary.totalPaise)}`;
    left.append(pulseRow, makeEl("div", "live-order-meta", subText));

    const actions = makeEl("div", "live-order-actions");
    const viewBtn = makeEl("button", "live-order-cta-btn", tr("viewOrderBtn"));
    viewBtn.type = "button";
    viewBtn.addEventListener("click", () => {
      highlightedOrderId = primary.id;
      activeFilter = "ACTIVE";
      if (typeof onOpenOrdersTab === "function") onOpenOrdersTab();
    });

    const trackA = makeEl("a", "live-order-track-link", tr("trackBtn"));
    trackA.href = `/shop/track.html?id=${encodeURIComponent(primary.orderNumber)}`;
    actions.append(viewBtn, trackA);

    top.append(left, actions);

    const bar = makeEl("div", "live-order-progress-bar");
    bar.setAttribute("aria-hidden", "true");
    for (let i = 0; i < prog.steps.length; i += 1) {
      const seg = makeEl("span", `live-progress-seg${i <= prog.stepIndex ? " is-done" : ""}`);
      bar.appendChild(seg);
    }

    card.append(top, bar);
    wrap.appendChild(card);
    wrap.classList.remove("hidden");
  }

  function buildStepRail(order) {
    const prog = getOrderStepProgress(order.status, order.orderType);
    if (prog.isCancelled) return null;
    const isBn = getLang() === "bn";
    const rail = makeEl("div", "order-step-rail");
    prog.steps.forEach((step, idx) => {
      const done = idx <= prog.stepIndex;
      const current = idx === prog.stepIndex;
      const item = makeEl("div", `order-step-item${done ? " is-done" : ""}${current ? " is-current" : ""}`);
      const dot = makeEl("span", "order-step-dot", done ? "✓" : fmtDigits(idx + 1));
      const lbl = makeEl("span", "order-step-label", isBn ? step.bn : step.en);
      item.append(dot, lbl);
      rail.appendChild(item);
    });
    return rail;
  }

  function openBillView(order) {
    if (order.publicBillToken) {
      const url = `/bill/?t=${encodeURIComponent(order.publicBillToken)}`;
      window.open(url, "_blank", "noopener,noreferrer");
      return;
    }
    activeBillOrder = order;
    renderBillModal();
    $("orderBillModalBackdrop")?.classList.remove("hidden");
    document.body.style.overflow = "hidden";
  }

  function closeBillModal() {
    activeBillOrder = null;
    $("orderBillModalBackdrop")?.classList.add("hidden");
    document.body.style.overflow = "";
  }

  function renderBillModal() {
    const body = $("orderBillModalBody");
    if (!body || !activeBillOrder) return;
    const order = activeBillOrder;
    const store = getStore() || {};
    const isBn = getLang() === "bn";
    const storeName = (isBn ? store.nameBn || store.nameEn : store.nameEn || store.nameBn) || "KMVS Store";

    $("orderBillModalTitle").textContent = tr("billModalTitle");
    $("orderBillPrintBtn").textContent = tr("billPrintBtn");
    $("orderBillCloseFooterBtn").textContent = tr("billCloseBtn");

    body.replaceChildren();

    const storeHead = makeEl("div", "bill-modal-store-head");
    storeHead.appendChild(makeEl("strong", "bill-modal-store-name", storeName));
    if (store.address) storeHead.appendChild(makeEl("div", "bill-modal-store-sub", store.address));
    if (store.phone) storeHead.appendChild(makeEl("div", "bill-modal-store-sub", `📞 ${store.phone}`));
    body.appendChild(storeHead);

    const metaGrid = makeEl("div", "bill-modal-meta");
    const addMeta = (label, value) => {
      const row = makeEl("div", "bill-meta-row");
      row.append(makeEl("span", "bill-meta-k", label), makeEl("strong", "bill-meta-v", value));
      metaGrid.appendChild(row);
    };
    addMeta(tr("billOrderNo"), `#${order.orderNumber}`);
    addMeta(tr("billDate"), formatOrderDate(order.createdMs));
    addMeta(tr("billFulfillment"), order.orderType === "DELIVERY" ? tr("deliveryBadge") : tr("pickupBadge"));
    const payLabel = order.paymentStatus === "PAID"
      ? `${tr("billPaid")} (${order.paymentMode})`
      : order.paymentPreference === "KHATA"
        ? tr("billKhataPref")
        : tr("billPending");
    addMeta(tr("billPayment"), payLabel);
    if (order.deliveryTimeSlot) addMeta(tr("billSlot"), order.deliveryTimeSlot);
    if (order.deliveryAddress) addMeta(tr("billAddress"), order.deliveryAddress);
    if (order.note) addMeta(tr("billNote"), order.note);
    body.appendChild(metaGrid);

    const itemsWrap = makeEl("div", "bill-modal-items-wrap");
    itemsWrap.appendChild(makeEl("div", "bill-section-label", tr("billItemsHead")));
    const ul = makeEl("ul", "bill-items-list");
    for (const item of order.items) {
      const li = makeEl("li", "bill-item-row");
      const name = (isBn ? item.nameBn || item.nameEn : item.nameEn || item.nameBn) || item.productId;
      const left = makeEl("div", "bill-item-left");
      left.append(
        makeEl("div", "bill-item-name", name),
        makeEl("div", "bill-item-sub", `${formatItemQty(item)} × ${fmtMoney(item.unitPrice)}`)
      );
      li.append(left, makeEl("strong", "bill-item-total", fmtMoney(item.subtotal)));
      ul.appendChild(li);
    }
    itemsWrap.appendChild(ul);
    body.appendChild(itemsWrap);

    const totals = makeEl("div", "bill-totals-box");
    const addTot = (label, valNodeOrText, cls = "") => {
      const r = makeEl("div", `bill-total-row ${cls}`.trim());
      r.appendChild(makeEl("span", "", label));
      if (typeof valNodeOrText === "string") r.appendChild(makeEl("strong", "", valNodeOrText));
      else r.appendChild(valNodeOrText);
      totals.appendChild(r);
    };
    addTot(tr("itemsTotal"), fmtPaise(order.itemsSubtotalPaise));
    if (order.discountPaise > 0) {
      addTot(tr("discount"), `−${fmtPaise(order.discountPaise)}`, "is-discount");
    }
    if (order.orderType === "DELIVERY" || order.deliveryChargePaise > 0) {
      if (order.freeDeliveryApplied && order.deliveryChargePaise === 0) {
        addTot(tr("deliveryCharge"), makeEl("span", "delivery-free-badge", tr("freeBadge")));
      } else if (order.deliveryChargePaise > 0) {
        addTot(tr("deliveryCharge"), fmtPaise(order.deliveryChargePaise));
      }
    }
    if (order.roundOffPaise !== 0) {
      const sign = order.roundOffPaise > 0 ? "+" : "−";
      addTot(tr("roundOff"), `${sign}${fmtPaise(Math.abs(order.roundOffPaise))}`);
    }
    addTot(tr("payable"), fmtPaise(order.totalPaise), "is-grand");
    body.appendChild(totals);
  }

  function printActiveBill() {
    if (!activeBillOrder) return;
    const order = activeBillOrder;
    const store = getStore() || {};
    const isBn = getLang() === "bn";
    const storeName = (isBn ? store.nameBn || store.nameEn : store.nameEn || store.nameBn) || "KMVS Store";
    const win = window.open("", "_blank", "width=640,height=800");
    if (!win) {
      window.print();
      return;
    }
    const doc = win.document;
    doc.open();
    doc.write("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title></title><style></style></head><body></body></html>");
    doc.close();
    doc.title = `${storeName} - #${order.orderNumber}`;
    doc.querySelector("style").textContent = [
      "body{font-family:system-ui,-apple-system,sans-serif;color:#111827;margin:24px;line-height:1.45;}",
      "h1{margin:0 0 4px;font-size:18px;} .sub{color:#4b5563;font-size:12px;margin:0 0 12px;}",
      ".meta{border-top:1px solid #e5e7eb;border-bottom:1px solid #e5e7eb;padding:10px 0;margin:12px 0;font-size:13px;}",
      ".meta div{display:flex;justify-content:space-between;margin:3px 0;}",
      "table{width:100%;border-collapse:collapse;font-size:13px;margin:12px 0;}",
      "th,td{text-align:left;padding:6px 4px;border-bottom:1px solid #e5e7eb;}",
      "th:last-child,td:last-child{text-align:right;font-variant-numeric:tabular-nums;}",
      ".tot{margin-top:10px;font-size:13px;} .tot div{display:flex;justify-content:space-between;margin:4px 0;}",
      ".grand{font-size:16px;font-weight:800;border-top:2px solid #111827;padding-top:8px;margin-top:8px;}",
      "@media print{body{margin:12px;}}"
    ].join("");

    const mk = (tag, cls, txt) => {
      const n = doc.createElement(tag);
      if (cls) n.className = cls;
      if (txt !== undefined) n.textContent = String(txt);
      return n;
    };
    doc.body.appendChild(mk("h1", "", storeName));
    if (store.address || store.phone) {
      doc.body.appendChild(mk("p", "sub", [store.address, store.phone].filter(Boolean).join(" • ")));
    }
    const meta = mk("div", "meta");
    const addM = (k, v) => {
      const r = mk("div");
      r.append(mk("span", "", k), mk("strong", "", v));
      meta.appendChild(r);
    };
    addM(tr("billOrderNo"), `#${order.orderNumber}`);
    addM(tr("billDate"), formatOrderDate(order.createdMs));
    addM(tr("billFulfillment"), order.orderType === "DELIVERY" ? tr("deliveryBadge") : tr("pickupBadge"));
    if (order.deliveryAddress) addM(tr("billAddress"), order.deliveryAddress);
    doc.body.appendChild(meta);

    const table = mk("table");
    const thead = mk("thead");
    const htr = mk("tr");
    htr.append(mk("th", "", tr("billItemsHead")), mk("th", "", "Qty"), mk("th", "", "Amt"));
    thead.appendChild(htr);
    table.appendChild(thead);
    const tbody = mk("tbody");
    for (const item of order.items) {
      const trEl = mk("tr");
      const name = (isBn ? item.nameBn || item.nameEn : item.nameEn || item.nameBn) || item.productId;
      trEl.append(mk("td", "", name), mk("td", "", formatItemQty(item)), mk("td", "", fmtMoney(item.subtotal)));
      tbody.appendChild(trEl);
    }
    table.appendChild(tbody);
    doc.body.appendChild(table);

    const tot = mk("div", "tot");
    const addT = (k, v, cls = "") => {
      const r = mk("div", cls);
      r.append(mk("span", "", k), mk("strong", "", v));
      tot.appendChild(r);
    };
    addT(tr("itemsTotal"), fmtPaise(order.itemsSubtotalPaise));
    if (order.discountPaise > 0) addT(tr("discount"), `−${fmtPaise(order.discountPaise)}`);
    if (order.orderType === "DELIVERY" || order.deliveryChargePaise > 0) {
      addT(tr("deliveryCharge"), order.freeDeliveryApplied && order.deliveryChargePaise === 0 ? tr("freeBadge") : fmtPaise(order.deliveryChargePaise));
    }
    if (order.roundOffPaise !== 0) {
      addT(tr("roundOff"), `${order.roundOffPaise > 0 ? "+" : "−"}${fmtPaise(Math.abs(order.roundOffPaise))}`);
    }
    addT(tr("payable"), fmtPaise(order.totalPaise), "grand");
    doc.body.appendChild(tot);

    win.focus();
    setTimeout(() => { try { win.print(); } catch { /* ignore */ } }, 180);
  }

  function renderOrderCard(order) {
    const isBn = getLang() === "bn";
    const badge = statusBadgeFor(order);
    const active = isOrderActive(order);
    const card = makeEl("article", `order-history-card${active ? " is-active-order" : ""}${highlightedOrderId === order.id ? " is-highlighted" : ""}`);
    card.dataset.orderId = order.id;

    // Header row
    const head = makeEl("div", "oh-card-head");
    const headLeft = makeEl("div", "oh-card-head-left");
    const numRow = makeEl("div", "oh-num-row");
    numRow.append(
      makeEl("strong", "oh-order-num", `#${order.orderNumber}`),
      makeEl("span", `oh-fulfill-pill ${order.orderType === "DELIVERY" ? "is-delivery" : "is-pickup"}`, order.orderType === "DELIVERY" ? tr("deliveryBadge") : tr("pickupBadge"))
    );
    headLeft.append(numRow, makeEl("div", "oh-date", formatOrderDate(order.createdMs)));

    const statusPill = makeEl("span", `oh-status-pill ${badge.cls}`);
    if (active) {
      const dot = makeEl("span", "oh-status-dot");
      dot.setAttribute("aria-hidden", "true");
      statusPill.appendChild(dot);
    }
    statusPill.appendChild(document.createTextNode(badge.label));
    head.append(headLeft, statusPill);
    card.appendChild(head);

    // Live progress rail for active orders
    if (active) {
      const rail = buildStepRail(order);
      if (rail) card.appendChild(rail);
    }

    // Items list (compact preview + expand toggle)
    if (order.items.length > 0) {
      const expanded = expandedOrderIds.has(order.id);
      const visibleItems = expanded ? order.items : order.items.slice(0, 2);
      const itemsBox = makeEl("div", "oh-items-box");
      const ul = makeEl("ul", "oh-items-list");
      for (const it of visibleItems) {
        const li = makeEl("li", "oh-item-line");
        const nm = (isBn ? it.nameBn || it.nameEn : it.nameEn || it.nameBn) || it.productId;
        li.append(
          makeEl("span", "oh-item-name", `${nm} × ${formatItemQty(it)}`),
          makeEl("span", "oh-item-price", fmtMoney(it.subtotal))
        );
        ul.appendChild(li);
      }
      itemsBox.appendChild(ul);

      if (order.items.length > 2) {
        const toggleBtn = makeEl(
          "button",
          "oh-items-toggle-btn",
          expanded ? tr("hideItems") : tr("showAllItems").replace("{n}", fmtDigits(order.items.length))
        );
        toggleBtn.type = "button";
        toggleBtn.addEventListener("click", () => {
          if (expandedOrderIds.has(order.id)) expandedOrderIds.delete(order.id);
          else expandedOrderIds.add(order.id);
          renderOrdersTab();
        });
        itemsBox.appendChild(toggleBtn);
      }
      card.appendChild(itemsBox);
    }

    // Pricing summary strip
    const pricingBox = makeEl("div", "oh-pricing-strip");
    const addPriceLine = (label, valueNodeOrStr, extraCls = "") => {
      const r = makeEl("div", `oh-price-row ${extraCls}`.trim());
      r.appendChild(makeEl("span", "oh-price-lbl", label));
      if (typeof valueNodeOrStr === "string") r.appendChild(makeEl("span", "oh-price-val", valueNodeOrStr));
      else r.appendChild(valueNodeOrStr);
      pricingBox.appendChild(r);
    };

    const hasExtras = order.discountPaise > 0 || order.deliveryChargePaise > 0 || order.freeDeliveryApplied || order.roundOffPaise !== 0;
    if (hasExtras) {
      addPriceLine(tr("itemsTotal"), fmtPaise(order.itemsSubtotalPaise));
      if (order.discountPaise > 0) {
        addPriceLine(tr("discount"), `−${fmtPaise(order.discountPaise)}`, "is-discount");
      }
      if (order.orderType === "DELIVERY" || order.deliveryChargePaise > 0) {
        if (order.freeDeliveryApplied && order.deliveryChargePaise === 0) {
          addPriceLine(tr("deliveryCharge"), makeEl("span", "delivery-free-badge", tr("freeBadge")));
        } else if (order.deliveryChargePaise > 0) {
          addPriceLine(tr("deliveryCharge"), fmtPaise(order.deliveryChargePaise));
        }
      }
      if (order.roundOffPaise !== 0) {
        const sign = order.roundOffPaise > 0 ? "+" : "−";
        addPriceLine(tr("roundOff"), `${sign}${fmtPaise(Math.abs(order.roundOffPaise))}`);
      }
    }
    addPriceLine(tr("payable"), fmtPaise(order.totalPaise), "is-total");
    card.appendChild(pricingBox);

    if (order.deliveryAddress || order.deliveryTimeSlot) {
      const metaText = [order.deliveryTimeSlot, order.deliveryAddress].filter(Boolean).join(" • ");
      card.appendChild(makeEl("div", "oh-address-note", metaText));
    }

    // Action buttons
    const actions = makeEl("div", "oh-card-actions");
    if (order.items.length > 0) {
      const reorderBtn = makeEl("button", "m3-btn m3-btn-filled btn-compact oh-reorder-btn", `↻ ${tr("reorderBtn")}`);
      reorderBtn.type = "button";
      reorderBtn.addEventListener("click", () => {
        if (typeof onReorderOrder === "function") onReorderOrder(order);
      });
      actions.appendChild(reorderBtn);
    }

    const billBtn = makeEl("button", "m3-btn m3-btn-outlined btn-compact", `🧾 ${tr("viewBillBtn")}`);
    billBtn.type = "button";
    billBtn.addEventListener("click", () => openBillView(order));
    actions.appendChild(billBtn);

    const trackA = makeEl("a", "m3-btn m3-btn-tonal btn-compact", `📍 ${tr("trackBtn")}`);
    trackA.href = `/shop/track.html?id=${encodeURIComponent(order.orderNumber)}`;
    actions.appendChild(trackA);

    card.appendChild(actions);
    return card;
  }

  function renderOrdersTab() {
    renderTabBadge();
    const root = $("ordersTabContent");
    if (!root || !isTabVisible) return;
    root.replaceChildren();

    // Header
    const head = makeEl("div", "orders-tab-header");
    const headCopy = makeEl("div");
    headCopy.append(
      makeEl("h2", "orders-tab-title", tr("ordersTitle")),
      makeEl("p", "orders-tab-sub", tr("ordersSub"))
    );
    head.appendChild(headCopy);
    if (currentUser && !loadError) {
      const refreshBtn = makeEl(
        "button",
        "results-refresh-btn",
        loading ? tr("refreshingBtn") : `↻ ${tr("refreshBtn")}`
      );
      refreshBtn.type = "button";
      refreshBtn.disabled = loading;
      refreshBtn.addEventListener("click", () => { void loadOrders(currentUser.uid, true); });
      head.appendChild(refreshBtn);
    }
    root.appendChild(head);

    if (!currentUser) {
      const guestCard = makeEl("section", "khata-status-card orders-guest-card");
      guestCard.append(
        makeEl("div", "khata-status-icon", "📦"),
        makeEl("h3", "khata-status-title", tr("signInTitle")),
        makeEl("p", "khata-status-desc", tr("signInDesc"))
      );
      const signInBtn = makeEl("button", "m3-btn m3-btn-filled", tr("signInBtn"));
      signInBtn.type = "button";
      signInBtn.addEventListener("click", () => { if (typeof onRequestSignIn === "function") onRequestSignIn(); });
      guestCard.appendChild(signInBtn);

      const lookupWrap = makeEl("form", "guest-track-form");
      lookupWrap.appendChild(makeEl("label", "guest-track-label", tr("guestTrackTitle")));
      const inputRow = makeEl("div", "guest-track-row");
      const inp = document.createElement("input");
      inp.type = "text";
      inp.className = "m3-input";
      inp.placeholder = tr("guestTrackPh");
      inp.autocomplete = "off";
      const goBtn = makeEl("button", "m3-btn m3-btn-outlined btn-compact", tr("guestTrackBtn"));
      goBtn.type = "submit";
      inputRow.append(inp, goBtn);
      lookupWrap.appendChild(inputRow);
      lookupWrap.addEventListener("submit", (e) => {
        e.preventDefault();
        const val = String(inp.value || "").trim();
        if (!val) {
          onToast?.(tr("guestTrackPh"));
          return;
        }
        window.location.href = `/shop/track.html?id=${encodeURIComponent(val)}`;
      });
      guestCard.appendChild(lookupWrap);
      root.appendChild(guestCard);
      return;
    }

    if (loading && orders.length === 0) {
      const skel = makeEl("div", "orders-skeleton-list");
      for (let i = 0; i < 3; i += 1) {
        const s = makeEl("div", "orders-skeleton-card");
        s.append(makeEl("div", "skel-line skel-w50"), makeEl("div", "skel-line skel-w80"), makeEl("div", "skel-btn"));
        skel.appendChild(s);
      }
      root.appendChild(skel);
      return;
    }

    if (loadError) {
      const errCard = makeEl("section", "khata-status-card");
      errCard.append(
        makeEl("div", "khata-status-icon", "!"),
        makeEl("h3", "khata-status-title", tr("loadErr")),
        makeEl("p", "khata-status-desc", formatErrorDetail(loadError))
      );
      const retryBtn = makeEl("button", "m3-btn m3-btn-filled", tr("retryBtn"));
      retryBtn.type = "button";
      retryBtn.addEventListener("click", () => { void loadOrders(currentUser.uid, true); });
      errCard.appendChild(retryBtn);
      root.appendChild(errCard);
      return;
    }

    // Filter chips
    const counts = countOrdersForTab(orders);
    if (orders.length > 0) {
      const filterRow = makeEl("div", "orders-filter-row");
      filterRow.setAttribute("role", "tablist");
      const filterDefs = [
        ["ALL", "filterAll"],
        ["ACTIVE", "filterActive"],
        ["COMPLETED", "filterCompleted"],
        ["CANCELLED", "filterCancelled"]
      ];
      for (const [key, labelKey] of filterDefs) {
        const chip = makeEl("button", `order-filter-chip${activeFilter === key ? " active" : ""}`);
        chip.type = "button";
        chip.setAttribute("role", "tab");
        chip.setAttribute("aria-selected", String(activeFilter === key));
        chip.append(
          makeEl("span", "order-filter-label", tr(labelKey)),
          makeEl("span", "order-filter-count", fmtDigits(counts[key] || 0))
        );
        chip.addEventListener("click", () => {
          activeFilter = key;
          renderOrdersTab();
        });
        filterRow.appendChild(chip);
      }
      root.appendChild(filterRow);
    }

    const filtered = filterOrdersForTab(orders, activeFilter);
    if (filtered.length === 0) {
      const empty = makeEl("section", "khata-status-card");
      const isFiltered = orders.length > 0 && activeFilter !== "ALL";
      empty.append(
        makeEl("div", "khata-status-icon", "🛍"),
        makeEl("h3", "khata-status-title", tr(isFiltered ? "emptyFilterTitle" : "emptyTitle")),
        makeEl("p", "khata-status-desc", tr(isFiltered ? "emptyFilterDesc" : "emptyDesc"))
      );
      const cta = makeEl("button", "m3-btn m3-btn-filled", tr(isFiltered ? "showAllOrders" : "startShopping"));
      cta.type = "button";
      cta.addEventListener("click", () => {
        if (isFiltered) {
          activeFilter = "ALL";
          renderOrdersTab();
        } else if (typeof onOpenShop === "function") {
          onOpenShop();
        }
      });
      empty.appendChild(cta);
      root.appendChild(empty);
      return;
    }

    const list = makeEl("div", "orders-card-list");
    for (const order of filtered) {
      list.appendChild(renderOrderCard(order));
    }
    root.appendChild(list);

    if (highlightedOrderId) {
      const targetId = highlightedOrderId;
      highlightedOrderId = "";
      requestAnimationFrame(() => {
        const cards = list.querySelectorAll("[data-order-id]");
        for (const card of cards) {
          if (card.dataset.orderId === targetId) {
            card.scrollIntoView({ behavior: "smooth", block: "center" });
            break;
          }
        }
      });
    }
  }

  function handleAuthChanged(user) {
    const prevUid = currentUser?.uid || "";
    const nextUid = user?.uid || "";
    currentUser = user || null;
    if (prevUid !== nextUid) {
      clearOrdersState();
    }
    renderTabBadge();
    renderLiveActiveBanner();
    renderOrdersTab();
  }

  function setVisible(visible) {
    isTabVisible = Boolean(visible);
    if (!isTabVisible) return;
    renderOrdersTab();
    if (currentUser && !ordersLoaded && !loading && !loadError) {
      void loadOrders(currentUser.uid, false);
    }
  }

  // Bind bill modal controls once
  $("closeOrderBillBtn")?.addEventListener("click", closeBillModal);
  $("orderBillCloseFooterBtn")?.addEventListener("click", closeBillModal);
  $("orderBillPrintBtn")?.addEventListener("click", printActiveBill);
  $("orderBillModalBackdrop")?.addEventListener("click", (e) => {
    if (e.target === $("orderBillModalBackdrop")) closeBillModal();
  });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && activeBillOrder) closeBillModal();
  });

  renderTabBadge();

  return {
    handleAuthChanged,
    setVisible,
    addPlacedOrder,
    refreshOrders: () => (currentUser ? loadOrders(currentUser.uid, true) : Promise.resolve()),
    refreshI18n: () => {
      renderTabBadge();
      renderLiveActiveBanner();
      renderOrdersTab();
      if (activeBillOrder) renderBillModal();
    },
    getOrders: () => orders.slice(),
    destroy: clearOrdersState
  };
}
