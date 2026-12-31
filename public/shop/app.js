import {
  collection, doc, query, where
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { DATABASE_ID, db, firebaseConfig, restConfig } from "/shop/firebase-config.js";
import { initReadCounterDebugFooter, trackedGetDoc, trackedGetDocs } from "/shop/firestore-reads.js";
import { fetchDocWithRestFallback, fetchVisibleCatalogWithRestFallback } from "/shared/firestore-rest.js";
import {
  SHOP_STRINGS as STRINGS, computeCartSavings, computeCartSummary, computeLineSubtotal,
  computeOptionDiscount, findMatchingPurchaseOption, formatErrorDetail, formatLooseQtyLabel, fromSmallIntUnits,
  getLooseUnitMeta, getPurchaseOptions, getQuickPresets, isLooseUnit, loadCartFromStorage,
  loadSavedLang, makeLineKey, normalizeProductDoc, reconcileCartWithCatalogMap, removeCartLine,
  resolveEffectiveLimits, roundClean, sanitizeProductImageUrl, saveLang, setCartLineQuantity,
  shouldUseAddDialog, toBnDigits, toSmallIntUnits, withTimeout
} from "/shop/cart.js";
import {
  clearCatalogCacheAsync, loadCatalogCacheAsync, patchCatalogCacheAsync, saveCatalogCacheAsync
} from "/shop/catalog-cache.js";
import { createQuantityDialogController } from "/shop/qty-dialog.js";
import { createAuthUiController, initAuthSession } from "/shop/auth.js";
import { createCheckoutController } from "/shop/checkout.js";
import { createKhataTabController } from "/shop/khata-tab.js";
import { createOrdersTabController } from "/shop/orders-tab.js";
import {
  calculateWebDeliveryPricing, extractDeliverySettings, formatPaiseCleanNumber
} from "/shop/delivery-pricing.js";
import {
  loadFavorites, loadRecentSearches, mergeGuestFavoritesIntoUser, reconcileReorderIntoCart,
  recordRecentSearch, removeRecentSearch, saveFavorites, saveRecentSearches, toggleFavoriteId
} from "/shop/shop-features.js";
import { bindThemeToggleButton, initSharedTheme } from "/shared/theme.js";
import {
  buildProductWhatsAppText, buildShopCartWhatsAppText, buildWhatsAppShareUrl,
  getCategoryIcon, getInstantSearchSuggestions, matchesProductSearch
} from "/shared/web-helpers.js";

const RENDER_CHUNK_SIZE = 16;
const LOAD_TIMEOUT_MS = 10000;
const SEARCH_DEBOUNCE_MS = 220;
const PENDING_CHECKOUT_KEY = "kmvs_pending_checkout";
const CACHE_NAMESPACE = `${firebaseConfig.projectId}:${DATABASE_ID}`;

const state = {
  lang: loadSavedLang(),
  store: {
    nameEn: "KMVS Store",
    nameBn: "",
    phone: "",
    address: "",
    upiId: "",
    onlineOrderingEnabled: true,
    homeDeliveryEnabled: false,
    deliveryChargeEnabled: false,
    deliveryChargePaise: 0,
    freeDeliveryAbovePaise: 0
  },
  products: [],
  productsById: new Map(),
  filteredProducts: [],
  renderedCount: 0,
  cardByProductId: new Map(),
  fullImageCache: new Map(),
  fullImageTried: new Set(),
  selectedPackUnitByProduct: new Map(),
  lineNoticeByKey: new Map(),
  cart: loadCartFromStorage(),
  favorites: loadFavorites(""),
  favoritesOnly: false,
  recentSearches: loadRecentSearches(),
  voiceListening: false,
  speechRec: null,
  recentRecordTimer: null,
  searchText: "",
  selectedCategory: "ALL",
  offersOnly: false,
  inStockOnly: false,
  under100Only: false,
  sortBy: "RECOMMENDED",
  catalogSyncStatus: "idle", // "idle" | "refreshing"
  catalogSyncRunId: 0,
  searchTimer: null,
  storeProfilePromise: null,
  previewProductId: null,
  previewZoomed: false,
  deferredInstallPrompt: null,
  gridObserver: null
};

const $ = (id) => document.getElementById(id);
const t = (key) => (STRINGS[key] ? STRINGS[key][state.lang === "bn" ? 1 : 0] : key);
const fmtDigits = (s) => (state.lang === "bn" ? toBnDigits(s) : String(s));
const fmtQty = (qty) => fmtDigits(String(roundClean(qty)));
const fmtMoney = (amt, dec = 2) => `₹${fmtDigits((Number.isFinite(amt) ? Math.max(0, amt) : 0).toLocaleString("en-IN", { minimumFractionDigits: dec, maximumFractionDigits: dec }))}`;
const getLocalizedProductName = (p) => (state.lang === "bn" ? p.nameBn || p.nameEn : p.nameEn || p.nameBn) || p.id;
const getSecondaryProductName = (p) => {
  const primary = getLocalizedProductName(p).trim();
  const other = (state.lang === "bn" ? p.nameEn : p.nameBn).trim();
  return other && other.toLowerCase() !== primary.toLowerCase() ? other : "";
};
const getStoreDisplayName = () => (state.lang === "bn" ? state.store.nameBn || state.store.nameEn : state.store.nameEn || state.store.nameBn) || "KMVS Store";

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
}

function sortProductsBySortKey(list) {
  return list.sort((a, b) => {
    const ka = String(a.sortKey || a.nameEn || a.id || "").toLowerCase();
    const kb = String(b.sortKey || b.nameEn || b.id || "").toLowerCase();
    return ka.localeCompare(kb) || String(a.id || "").localeCompare(String(b.id || ""));
  });
}

function normalizeWhatsAppPhone(raw) {
  const digits = String(raw || "").replace(/\D+/g, "");
  if (digits.length === 10) return `91${digits}`;
  if (digits.length === 11 && digits.startsWith("0")) return `91${digits.slice(1)}`;
  if (digits.length >= 11 && digits.length <= 15) return digits;
  return "";
}

function showBoxError(boxId, msgId, techBoxId, techTextId, friendlyMsg, err) {
  const detail = formatErrorDetail(err);
  $(msgId).textContent = friendlyMsg || t("actionErrorGeneric");
  $(techTextId).textContent = detail;
  $(techBoxId).classList.toggle("hidden", !detail);
  $(boxId).classList.remove("hidden");
}

const showActionError = (msg, err) => showBoxError("actionErrorBox", "actionErrorMsg", "actionErrorTechDetails", "actionErrorTechText", msg, err);
const clearActionError = () => $("actionErrorBox").classList.add("hidden");
const showCartError = (msg, err) => showBoxError("cartErrorBox", "cartErrorMsg", "cartTechDetails", "cartTechText", msg, err);
const clearCartError = () => $("cartErrorBox").classList.add("hidden");

function safeAction(fn, fallbackKey = "actionErrorGeneric") {
  return (event) => {
    try {
      const res = fn(event);
      if (res && typeof res.catch === "function") res.catch((err) => showActionError(t(fallbackKey), err));
    } catch (err) {
      showActionError(t(fallbackKey), err);
    }
  };
}

function buildBtn(className, text, onClick, disabled = false) {
  const btn = el("button", className, text);
  btn.type = "button";
  btn.disabled = disabled;
  if (onClick) btn.addEventListener("click", safeAction(onClick));
  return btn;
}

function getActiveOption(product) {
  const options = getPurchaseOptions(product);
  const selectedUnit = state.selectedPackUnitByProduct.get(product.id);
  return options.find((o) => o.unit === selectedUnit) || options[0];
}

function getCartQtyForOption(productId, unit) {
  const found = state.cart.find((l) => l.lineKey === makeLineKey(productId, unit));
  return found ? found.qty : 0;
}

function showToast(msg, options = null) {
  const toast = $("toast");
  if (!toast) return;
  toast.replaceChildren(el("span", "toast-msg", msg));
  if (options && options.actionLabel && typeof options.onAction === "function") {
    const actionBtn = el("button", "toast-action-btn", options.actionLabel);
    actionBtn.type = "button";
    actionBtn.addEventListener("click", safeAction(() => {
      toast.classList.add("hidden");
      options.onAction();
    }));
    toast.appendChild(actionBtn);
  }
  toast.classList.remove("hidden");
  clearTimeout(showToast.timer);
  const duration = options?.actionLabel ? 3200 : 2800;
  showToast.timer = setTimeout(() => toast.classList.add("hidden"), duration);
}

function formatLimitNotice(warningType, warningLimit, unit, isLoose = false) {
  if (warningType === "max_items") return t("maxCartItems").replace("{qty}", fmtQty(warningLimit));
  if (warningType === "out_of_stock") return t("outOfStock");
  if (isLoose) {
    const formatted = formatLooseQtyLabel(warningLimit, unit, state.lang);
    if (warningType === "stock") return t("onlyAvailableExact").replace("{qty}", formatted);
    if (warningType === "max") return t("maxLimitExact").replace("{qty}", formatted);
  }
  const q = fmtQty(warningLimit);
  if (warningType === "stock") return t("onlyAvailable").replace("{qty}", q).replace("{unit}", unit);
  if (warningType === "max") return t("maxLimit").replace("{qty}", q).replace("{unit}", unit);
  if (warningType === "min_adjusted") return t("minAdjusted").replace("{qty}", q).replace("{unit}", unit);
  if (warningType === "min_removed") return t("minRemoved").replace("{qty}", q).replace("{unit}", unit);
  return "";
}

function formatRateUnitLabel(unit) {
  const meta = getLooseUnitMeta(unit);
  if (!meta.isLoose) return unit;
  if (meta.baseIsSmall) return state.lang === "bn" ? meta.smallLabelBn : meta.smallLabelEn;
  return state.lang === "bn" ? meta.largeLabelBn : meta.largeLabelEn;
}

function createPlaceholderIcon(size = 40, className = "img-placeholder") {
  const ns = "http://www.w3.org/2000/svg";
  const mk = (tag, attrs) => {
    const n = document.createElementNS(ns, tag);
    for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, v);
    return n;
  };
  const wrap = el("div", className);
  const svg = mk("svg", { viewBox: "0 0 24 24", width: String(size), height: String(size), fill: "none", stroke: "currentColor", "stroke-width": "1.6", "aria-hidden": "true" });
  svg.append(mk("path", { d: "M6 2L3 6v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6l-3-4z" }), mk("line", { x1: "3", y1: "6", x2: "21", y2: "6" }), mk("path", { d: "M16 10a4 4 0 0 1-8 0" }));
  wrap.appendChild(svg);
  return wrap;
}

function createZoomHintBadge() {
  const ns = "http://www.w3.org/2000/svg";
  const mk = (tag, attrs) => {
    const n = document.createElementNS(ns, tag);
    for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, v);
    return n;
  };
  const badge = el("span", "img-zoom-hint");
  badge.setAttribute("aria-hidden", "true");
  const svg = mk("svg", { viewBox: "0 0 24 24", width: "14", height: "14", fill: "none", stroke: "currentColor", "stroke-width": "2.2", "stroke-linecap": "round", "stroke-linejoin": "round" });
  svg.append(
    mk("circle", { cx: "11", cy: "11", r: "7" }),
    mk("line", { x1: "21", y1: "21", x2: "16.65", y2: "16.65" }),
    mk("line", { x1: "11", y1: "8", x2: "11", y2: "14" }),
    mk("line", { x1: "8", y1: "11", x2: "14", y2: "11" })
  );
  badge.appendChild(svg);
  return badge;
}

function buildStepper(qty, isLoose, unit, onDelta, onOpenDialog) {
  const box = el("div", "qty-stepper");
  const minusBtn = buildBtn("stepper-btn", "−", () => onDelta(-1));
  minusBtn.setAttribute("aria-label", "Decrease quantity");
  const plusBtn = buildBtn("stepper-btn", "+", () => onDelta(1));
  plusBtn.setAttribute("aria-label", "Increase quantity");

  const qtyText = isLoose ? formatLooseQtyLabel(qty, unit, state.lang) : fmtQty(qty);
  if (typeof onOpenDialog === "function") {
    const valBtn = buildBtn("stepper-val-btn", qtyText, onOpenDialog);
    valBtn.setAttribute("title", t("qtyDialogEditHint"));
    valBtn.setAttribute("aria-label", `${qtyText} — ${t("qtyDialogEditHint")}`);
    box.append(minusBtn, valBtn, plusBtn);
  } else {
    box.append(minusBtn, el("span", "stepper-val", qtyText), plusBtn);
  }
  return box;
}

function stepCartQuantity(product, option, currentQty, dir, lineKey) {
  const looseMeta = option.isBase ? getLooseUnitMeta(option.unit) : { isLoose: false, stepSmallInt: 1 };
  if (looseMeta.isLoose) {
    const currentSmall = toSmallIntUnits(currentQty, option.unit);
    const nextSmall = Math.max(0, currentSmall + dir * looseMeta.stepSmallInt);
    const nextQty = fromSmallIntUnits(nextSmall, option.unit);
    applyQuantityUpdate(product, option, nextQty, lineKey);
    return;
  }
  const nextQty = Math.max(0, Math.round(currentQty) + dir);
  applyQuantityUpdate(product, option, nextQty, lineKey);
}

function updateProductCardInPlace(productId) {
  if (!productId) return;
  const existingCard = state.cardByProductId.get(productId);
  const product = state.productsById.get(productId);
  if (!existingCard || !existingCard.isConnected || !product) return;
  const freshCard = buildProductCard(product);
  existingCard.replaceWith(freshCard);
  state.cardByProductId.set(productId, freshCard);
}

function refreshCartUiOnly(affectedProductIds = []) {
  renderHeader();
  renderStickyCartBar();
  renderCartDrawer();
  const uniqueIds = [...new Set((affectedProductIds || []).filter(Boolean))];
  for (const pid of uniqueIds) {
    updateProductCardInPlace(pid);
  }
  if (state.previewProductId) {
    const previewProd = state.productsById.get(state.previewProductId);
    if (previewProd) renderPhotoPreviewModal(previewProd);
  }
}

function refreshAllViews() {
  renderHeader();
  renderStickyCartBar();
  renderProducts();
  renderCartDrawer();
  if (state.previewProductId) {
    const previewProd = state.productsById.get(state.previewProductId);
    if (previewProd) renderPhotoPreviewModal(previewProd);
  }
}

function applyQuantityUpdate(product, option, nextQty, noticeTargetKey) {
  clearCartError();
  const prevQty = getCartQtyForOption(product.id, option.unit);
  const isLoose = option.isBase && isLooseUnit(option.unit);
  const result = setCartLineQuantity(state.cart, product, option, nextQty);
  state.cart = result.lines;
  if (result.warningType) {
    const msg = formatLimitNotice(result.warningType, result.warningLimit, option.unit, isLoose);
    state.lineNoticeByKey.set(noticeTargetKey, msg);
    showToast(msg);
  } else {
    state.lineNoticeByKey.delete(noticeTargetKey);
    const cartOpen = !$("cartBackdrop")?.classList.contains("hidden");
    const finalQty = getCartQtyForOption(product.id, option.unit);
    if (!cartOpen && finalQty > prevQty + 1e-6) {
      const name = getLocalizedProductName(product);
      const shortName = name.length > 26 ? `${name.slice(0, 25)}…` : name;
      const qtyStr = isLoose
        ? formatLooseQtyLabel(finalQty, option.unit, state.lang)
        : `${fmtQty(finalQty)} ${option.unit}`;
      const isBn = state.lang === "bn";
      const addedText = isBn
        ? `${shortName} (${qtyStr}) কার্টে যোগ হয়েছে`
        : `Added ${shortName} (${qtyStr})`;
      showToast(addedText, {
        actionLabel: isBn ? "কার্ট দেখুন" : "View Cart",
        onAction: () => {
          renderCartDrawer();
          setCartOpen(true);
        }
      });
    }
  }
  refreshCartUiOnly([product.id]);
}

function renderHeader() {
  const storeTitle = getStoreDisplayName();
  $("storeName").textContent = storeTitle;
  $("footerStoreName").textContent = storeTitle;
  document.title = storeTitle;

  const phone = state.store.phone;
  const phoneEl = $("storePhoneLink");
  if (phone) {
    phoneEl.textContent = `📞 ${phone}`;
    phoneEl.href = `tel:${phone.replace(/\s+/g, "")}`;
    phoneEl.classList.remove("hidden");
  } else {
    phoneEl.classList.add("hidden");
  }
  $("storeAddress").textContent = state.store.address;
  $("storeAddress").classList.toggle("hidden", !state.store.address);

  const { lineCount } = computeCartSummary(state.cart);
  const badgeText = fmtDigits(lineCount);
  $("cartCountBadge").textContent = badgeText;
  $("cartCountBadge").classList.toggle("hidden", lineCount <= 0);
  const mobCartBadge = $("mobNavCartBadge");
  if (mobCartBadge) {
    mobCartBadge.textContent = badgeText;
    mobCartBadge.classList.toggle("hidden", lineCount <= 0);
  }
  const mobCartLabel = $("mobNavCartLabel");
  if (mobCartLabel) {
    mobCartLabel.textContent = t("cartBtnLabel");
  }
  $("orderingPausedBanner").classList.toggle("hidden", state.store.onlineOrderingEnabled);

  const isOpen = state.store.onlineOrderingEnabled;
  $("heroStatusPill").classList.toggle("paused", !isOpen);
  $("heroStatusLabel").textContent = isOpen ? t("heroOpenStatus") : t("heroPausedStatus");
  $("heroFulfillmentPill").textContent = state.store.homeDeliveryEnabled ? t("heroDeliveryBadge") : t("heroPickupOnlyBadge");

  const freePill = $("heroFreeDeliveryPill");
  if (freePill) {
    const showFreePill = state.store.homeDeliveryEnabled && state.store.deliveryChargeEnabled && state.store.freeDeliveryAbovePaise > 0;
    if (showFreePill) {
      const threshStr = fmtDigits(formatPaiseCleanNumber(state.store.freeDeliveryAbovePaise));
      freePill.textContent = `🚚 ${t("freeDeliveryAbovePill").replace("{amt}", threshStr)}`;
      freePill.classList.remove("hidden");
    } else {
      freePill.classList.add("hidden");
    }
  }

  const waPhone = normalizeWhatsAppPhone(phone);
  const waUrl = waPhone ? `https://wa.me/${waPhone}?text=${encodeURIComponent(t("whatsappGreeting"))}` : "";
  const telUrl = phone ? `tel:${phone.replace(/\s+/g, "")}` : "";

  const heroWa = $("heroWhatsAppBtn");
  const heroCall = $("heroCallBtn");
  const supBar = $("supportBar");
  const supWa = $("supportWhatsappBtn");
  const supCall = $("supportCallBtn");

  if (waUrl) {
    heroWa.href = waUrl;
    heroWa.classList.remove("hidden");
    supWa.href = waUrl;
    supWa.classList.remove("hidden");
  } else {
    heroWa.classList.add("hidden");
    supWa.classList.add("hidden");
  }
  if (telUrl) {
    heroCall.href = telUrl;
    heroCall.classList.remove("hidden");
    supCall.href = telUrl;
    supCall.classList.remove("hidden");
  } else {
    heroCall.classList.add("hidden");
    supCall.classList.add("hidden");
  }
  supBar.classList.toggle("hidden", !waUrl && !telUrl);
}

function renderStickyCartBar() {
  const { lineCount, subtotal } = computeCartSummary(state.cart);
  const bar = $("stickyCartBar");
  const shell = document.querySelector(".shop-shell");
  const isKhataView = typeof khataTabController !== "undefined" && khataTabController?.getActiveView?.() === "KHATA";
  const showBar = lineCount > 0 && !isKhataView;

  bar.classList.toggle("hidden", !showBar);
  if (shell) shell.classList.toggle("has-sticky-cart", showBar);
  if (!showBar) return;

  $("stickyCartCount").textContent = t("stickyItemsCount").replace("{n}", fmtDigits(lineCount));
  $("stickyCartSubtotal").textContent = fmtMoney(subtotal);

  const totalSavings = computeCartSavings(state.cart, state.productsById);
  const savingsEl = $("stickyCartSavings");
  if (totalSavings > 0.005) {
    savingsEl.textContent = t("saveShortBadge").replace("{amt}", fmtMoney(totalSavings, Number.isInteger(totalSavings) ? 0 : 2));
    savingsEl.classList.remove("hidden");
  } else {
    savingsEl.classList.add("hidden");
  }
}

function renderStaticI18n() {
  document.documentElement.lang = state.lang;
  $("langEnBtn").classList.toggle("active", state.lang === "en");
  $("langBnBtn").classList.toggle("active", state.lang === "bn");
  const isBn = state.lang === "bn";
  const u100Label = $("under100Label");
  if (u100Label) u100Label.textContent = isBn ? "₹১০০-এর নিচে" : "Under ₹100";
  const shareCartLbl = $("shareCartWaLabel");
  if (shareCartLbl) shareCartLbl.textContent = isBn ? "WhatsApp-এ তালিকা পাঠান" : "Share List on WhatsApp";
  const relTitle = $("photoPreviewRelatedTitle");
  if (relTitle) relTitle.textContent = isBn ? "একই ধরনের আরও পণ্য" : "Similar Items";
  const shareProdBtn = $("photoPreviewShareBtn");
  if (shareProdBtn) {
    const shareTitle = isBn ? "WhatsApp-এ শেয়ার করুন" : "Share on WhatsApp";
    shareProdBtn.setAttribute("aria-label", shareTitle);
    shareProdBtn.title = shareTitle;
  }
  themeToggleHandle?.refresh?.();
  document.querySelectorAll("[data-i18n]").forEach((n) => {
    const k = n.getAttribute("data-i18n");
    if (STRINGS[k]) n.textContent = t(k);
  });
  document.querySelectorAll("[data-i18n-placeholder]").forEach((n) => {
    const k = n.getAttribute("data-i18n-placeholder");
    if (STRINGS[k]) n.setAttribute("placeholder", t(k));
  });
}

function updateCatalogSyncBar() {
  const bar = $("catalogSyncBar");
  const syncText = $("catalogSyncText");
  const refreshBtn = $("refreshCatalogBtn");
  const busy = state.catalogSyncStatus === "refreshing";
  if (bar) {
    const showBgPill = busy && state.products.length > 0;
    bar.classList.toggle("hidden", !showBgPill);
    if (syncText && showBgPill) {
      syncText.textContent = state.lang === "bn" ? "দাম আপডেট হচ্ছে…" : "Updating prices…";
    }
  }
  if (refreshBtn) {
    refreshBtn.disabled = busy;
    refreshBtn.textContent = busy ? t("refreshingCatalogBtn") : t("refreshCatalogBtn");
  }
}

function renderFilterToolbarState() {
  const favCount = state.products.filter((p) => state.favorites.has(p.id)).length;
  const favBadge = $("favoritesCountBadge");
  if (favBadge) {
    favBadge.textContent = fmtDigits(favCount);
    favBadge.classList.toggle("hidden", favCount <= 0);
  }
  const favBtn = $("favoritesOnlyBtn");
  if (favBtn) {
    favBtn.classList.toggle("fav-active", state.favoritesOnly);
    favBtn.setAttribute("aria-pressed", String(state.favoritesOnly));
  }

  const offersCount = state.products.filter((p) => computeOptionDiscount(p, getActiveOption(p)).savings > 0).length;
  const badge = $("offersCountBadge");
  badge.textContent = fmtDigits(offersCount);
  badge.classList.toggle("hidden", offersCount <= 0);

  const offersBtn = $("offersOnlyBtn");
  offersBtn.classList.toggle("offers-active", state.offersOnly);
  offersBtn.setAttribute("aria-pressed", String(state.offersOnly));

  const stockBtn = $("inStockOnlyBtn");
  stockBtn.classList.toggle("active", state.inStockOnly);
  stockBtn.setAttribute("aria-pressed", String(state.inStockOnly));

  const under100Btn = $("under100OnlyBtn");
  if (under100Btn) {
    under100Btn.classList.toggle("active", state.under100Only);
    under100Btn.setAttribute("aria-pressed", String(state.under100Only));
  }

  $("sortSelect").value = state.sortBy;
}

function handleToggleFavorite(productId) {
  if (!productId) return;
  const uid = authController?.getUser?.()?.uid || "";
  const { favorites, isFavorite } = toggleFavoriteId(state.favorites, productId);
  state.favorites = favorites;
  saveFavorites(uid, state.favorites);
  showToast(isFavorite ? t("favAddedToast") : t("favRemovedToast"));
  renderFilterToolbarState();
  if (state.favoritesOnly) {
    renderProducts();
  } else {
    updateProductCardInPlace(productId);
  }
  if (state.previewProductId === productId) {
    const prod = state.productsById.get(productId);
    if (prod) renderPhotoPreviewModal(prod);
  }
}

function renderRecentSearches() {
  const bar = $("recentSearchesBar");
  if (!bar) return;
  bar.replaceChildren();
  if (!state.recentSearches.length) {
    bar.classList.add("hidden");
    return;
  }
  bar.appendChild(el("span", "recent-searches-label", t("recentSearchesLabel")));
  for (const term of state.recentSearches) {
    const wrap = el("span", "recent-search-chip");
    const qBtn = el("button", "recent-search-term", term);
    qBtn.type = "button";
    qBtn.addEventListener("click", safeAction(() => {
      $("searchInput").value = term;
      $("clearSearchBtn").classList.remove("hidden");
      state.searchText = term;
      renderProducts();
    }));
    const rmBtn = el("button", "recent-search-remove", "×");
    rmBtn.type = "button";
    rmBtn.setAttribute("aria-label", `Remove ${term}`);
    rmBtn.addEventListener("click", safeAction(() => {
      state.recentSearches = removeRecentSearch(state.recentSearches, term);
      saveRecentSearches(state.recentSearches);
      renderRecentSearches();
    }));
    wrap.append(qBtn, rmBtn);
    bar.appendChild(wrap);
  }
  const clearAll = el("button", "recent-search-clear", t("clearRecentBtn"));
  clearAll.type = "button";
  clearAll.addEventListener("click", safeAction(() => {
    state.recentSearches = [];
    saveRecentSearches([]);
    renderRecentSearches();
  }));
  bar.appendChild(clearAll);
  bar.classList.remove("hidden");
}

function commitSearchHistory(term) {
  const clean = String(term || "").trim();
  if (clean.length < 2) return;
  state.recentSearches = recordRecentSearch(state.recentSearches, clean);
  saveRecentSearches(state.recentSearches);
  renderRecentSearches();
}

function hideSearchSuggestions() {
  const box = $("searchSuggestionsList");
  if (!box) return;
  box.classList.add("hidden");
  box.replaceChildren();
}

function renderSearchSuggestions(rawQuery) {
  const box = $("searchSuggestionsList");
  if (!box) return;
  const q = String(rawQuery || "").trim();
  if (!q || state.products.length === 0) {
    hideSearchSuggestions();
    return;
  }
  const suggestions = getInstantSearchSuggestions(state.products, q, state.lang, 5);
  if (suggestions.length === 0) {
    hideSearchSuggestions();
    return;
  }
  box.replaceChildren();
  for (const item of suggestions) {
    const btn = el("button", "search-sug-item");
    btn.type = "button";
    btn.setAttribute("role", "option");

    const left = el("div", "search-sug-left");
    left.appendChild(el("span", "search-sug-icon", getCategoryIcon(item.category)));
    const copy = el("div", "search-sug-copy");
    copy.appendChild(el("span", "search-sug-name", item.name));
    const metaParts = [item.altName, item.category].filter(Boolean);
    if (metaParts.length > 0) {
      copy.appendChild(el("span", "search-sug-meta", metaParts.join(" • ")));
    }
    left.appendChild(copy);

    const right = el("div", "search-sug-right");
    const unitPart = item.unit ? ` / ${item.unit}` : "";
    right.appendChild(el("span", "search-sug-price", `${fmtMoney(item.price, Number.isInteger(item.price) ? 0 : 2)}${unitPart}`));
    if (!item.inStock) {
      right.appendChild(el("span", "search-sug-oos", t("outOfStock")));
    }

    btn.append(left, right);
    btn.addEventListener("click", safeAction(() => {
      hideSearchSuggestions();
      commitSearchHistory(item.name);
      const product = state.productsById.get(item.id);
      if (product) {
        openPhotoPreview(product);
      } else {
        $("searchInput").value = item.name;
        $("clearSearchBtn").classList.remove("hidden");
        state.searchText = item.name;
        renderProducts();
      }
    }));
    box.appendChild(btn);
  }
  box.classList.remove("hidden");
}

function initVoiceSearch() {
  const btn = $("voiceSearchBtn");
  const statusEl = $("voiceSearchStatus");
  const statusText = $("voiceSearchStatusText");
  if (!btn) return;
  const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (typeof SpeechRec !== "function") {
    btn.classList.add("hidden");
    return;
  }
  btn.classList.remove("hidden");
  btn.setAttribute("aria-label", t("voiceSearchAria"));
  btn.setAttribute("title", t("voiceSearchAria"));

  const setListeningUi = (active) => {
    state.voiceListening = Boolean(active);
    btn.classList.toggle("listening", state.voiceListening);
    btn.setAttribute("aria-pressed", String(state.voiceListening));
    if (statusEl && statusText) {
      statusText.textContent = t("voiceListening");
      statusEl.classList.toggle("hidden", !state.voiceListening);
    }
  };

  btn.addEventListener("click", safeAction(() => {
    if (state.voiceListening && state.speechRec) {
      try { state.speechRec.stop(); } catch { /* ignore */ }
      setListeningUi(false);
      return;
    }
    const rec = new SpeechRec();
    state.speechRec = rec;
    rec.lang = state.lang === "bn" ? "bn-IN" : "en-IN";
    rec.interimResults = false;
    rec.maxAlternatives = 1;
    rec.onstart = () => setListeningUi(true);
    rec.onresult = (event) => {
      const transcript = String(event?.results?.[0]?.[0]?.transcript || "").trim();
      setListeningUi(false);
      if (transcript) {
        $("searchInput").value = transcript;
        $("clearSearchBtn").classList.remove("hidden");
        state.searchText = transcript;
        commitSearchHistory(transcript);
        renderProducts();
      } else {
        showToast(t("voiceNoSpeech"));
      }
    };
    rec.onerror = (event) => {
      setListeningUi(false);
      const errCode = String(event?.error || "");
      if (errCode === "not-allowed" || errCode === "service-not-allowed") {
        showToast(t("voiceDenied"));
      } else if (errCode !== "aborted") {
        showToast(t("voiceNoSpeech"));
      }
    };
    rec.onend = () => setListeningUi(false);
    try {
      rec.start();
    } catch {
      setListeningUi(false);
      showToast(t("voiceNoSpeech"));
    }
  }));
}

function renderCategories() {
  const container = $("categoryChips");
  container.replaceChildren();
  const countsByLower = new Map();
  const labelByLower = new Map();
  for (const p of state.products) {
    if (p.category) {
      const key = p.category.toLowerCase();
      countsByLower.set(key, (countsByLower.get(key) || 0) + 1);
      if (!labelByLower.has(key)) labelByLower.set(key, p.category);
    }
  }
  const categories = [...labelByLower.values()].sort((a, b) => a.localeCompare(b));
  const addChip = (value, label, count, active) => {
    const btn = el("button", `cat-chip${active ? " active" : ""}`);
    btn.type = "button";
    const iconSpan = el("span", "cat-chip-icon", getCategoryIcon(value === "ALL" ? "all" : label));
    iconSpan.setAttribute("aria-hidden", "true");
    btn.append(iconSpan, el("span", "", label), el("span", "cat-chip-count", fmtDigits(count)));
    btn.addEventListener("click", safeAction(() => {
      state.selectedCategory = value;
      renderCategories();
      renderProducts();
    }));
    container.appendChild(btn);
  };
  addChip("ALL", t("allCategories"), state.products.length, state.selectedCategory === "ALL");
  for (const cat of categories) {
    addChip(cat, cat, countsByLower.get(cat.toLowerCase()) || 0, state.selectedCategory.toLowerCase() === cat.toLowerCase());
  }
  renderFilterToolbarState();
}

function productMatchesFilters(p) {
  const cat = state.selectedCategory;
  if (cat !== "ALL" && p.category.toLowerCase() !== cat.toLowerCase()) return false;
  if (state.favoritesOnly && !state.favorites.has(p.id)) return false;
  if (state.inStockOnly && !p.inStock) return false;
  if (state.under100Only && getActiveOption(p).price > 100.001) return false;
  if (state.offersOnly && computeOptionDiscount(p, getActiveOption(p)).savings <= 0) return false;
  if (state.searchText.trim() && !matchesProductSearch(p, state.searchText)) {
    return false;
  }
  return true;
}

function getFilteredProducts() {
  const filtered = state.products.filter(productMatchesFilters);
  if (state.sortBy === "PRICE_ASC") {
    filtered.sort((a, b) => getActiveOption(a).price - getActiveOption(b).price);
  } else if (state.sortBy === "PRICE_DESC") {
    filtered.sort((a, b) => getActiveOption(b).price - getActiveOption(a).price);
  } else if (state.sortBy === "DISCOUNT_DESC") {
    filtered.sort((a, b) => {
      const da = computeOptionDiscount(a, getActiveOption(a));
      const dbDiscount = computeOptionDiscount(b, getActiveOption(b));
      return (dbDiscount.discountPct - da.discountPct) || (dbDiscount.savings - da.savings);
    });
  } else if (state.sortBy === "NAME_ASC") {
    filtered.sort((a, b) => getLocalizedProductName(a).localeCompare(getLocalizedProductName(b)));
  }
  return filtered;
}

function hasActiveFilters() {
  return Boolean(
    state.searchText.trim() ||
    state.selectedCategory !== "ALL" ||
    state.favoritesOnly ||
    state.offersOnly ||
    state.inStockOnly ||
    state.under100Only ||
    state.sortBy !== "RECOMMENDED"
  );
}

function updateResultsCountDisplay() {
  $("resultsCountText").textContent = t("showingCount")
    .replace("{shown}", fmtDigits(state.filteredProducts.length))
    .replace("{total}", fmtDigits(state.products.length));
  $("clearActiveFiltersBtn").classList.toggle("hidden", !hasActiveFilters());
  updateCatalogSyncBar();
}

function ensureGridObserver() {
  const sentinel = $("gridRenderSentinel");
  if (!sentinel) return;
  if (typeof IntersectionObserver !== "function") {
    // Older browsers fallback: render remaining items immediately
    while (state.renderedCount < state.filteredProducts.length) {
      appendNextProductChunk();
    }
    return;
  }
  if (!state.gridObserver) {
    state.gridObserver = new IntersectionObserver((entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting && state.renderedCount < state.filteredProducts.length) {
          appendNextProductChunk();
        }
      }
    }, { rootMargin: "450px 0px" });
    state.gridObserver.observe(sentinel);
  }
}

function appendNextProductChunk() {
  const grid = $("productGrid");
  const sentinel = $("gridRenderSentinel");
  if (state.renderedCount >= state.filteredProducts.length) {
    if (sentinel) sentinel.classList.add("hidden");
    return;
  }
  const end = Math.min(state.filteredProducts.length, state.renderedCount + RENDER_CHUNK_SIZE);
  const frag = document.createDocumentFragment();
  for (let i = state.renderedCount; i < end; i++) {
    const product = state.filteredProducts[i];
    const card = buildProductCard(product);
    state.cardByProductId.set(product.id, card);
    frag.appendChild(card);
  }
  grid.appendChild(frag);
  state.renderedCount = end;
  if (sentinel) {
    sentinel.classList.toggle("hidden", state.renderedCount >= state.filteredProducts.length);
  }
}

function renderProducts() {
  renderFilterToolbarState();
  const filtered = getFilteredProducts();
  state.filteredProducts = filtered;
  state.renderedCount = 0;
  state.cardByProductId.clear();

  const grid = $("productGrid");
  const emptyEl = $("emptyState");
  const metaEl = $("catalogResultsMeta");
  const sentinel = $("gridRenderSentinel");

  if (state.products.length === 0 || filtered.length === 0) {
    grid.replaceChildren();
    grid.classList.add("hidden");
    if (sentinel) sentinel.classList.add("hidden");
    metaEl.classList.toggle("hidden", state.products.length === 0);
    updateCatalogSyncBar();
    if (state.products.length > 0) {
      $("resultsCountText").textContent = t("showingCount")
        .replace("{shown}", fmtDigits(0))
        .replace("{total}", fmtDigits(state.products.length));
      $("clearActiveFiltersBtn").classList.toggle("hidden", !hasActiveFilters());
    }
    emptyEl.classList.remove("hidden");
    const isFavEmpty = state.favoritesOnly && state.favorites.size === 0;
    $("emptyTitle").textContent = isFavEmpty ? t("emptyFavTitle") : t("emptyCatalogTitle");
    $("emptyDesc").textContent = isFavEmpty ? t("emptyFavDesc") : t("emptyCatalogDesc");
    $("resetFiltersBtn").classList.toggle("hidden", state.products.length === 0);
    return;
  }

  emptyEl.classList.add("hidden");
  metaEl.classList.remove("hidden");
  grid.classList.remove("hidden");
  updateResultsCountDisplay();

  grid.replaceChildren();
  appendNextProductChunk();
  ensureGridObserver();
}

function buildProductActionControl(product, activeOption, lineKey, currentQty, buttonVariant = "m3-btn-add") {
  if (!product.inStock) {
    return buildBtn("m3-btn m3-btn-tonal full-width", t("outOfStock"), null, true);
  }
  const useDialog = shouldUseAddDialog(product);
  const isLoose = activeOption.isBase && isLooseUnit(activeOption.unit);

  if (currentQty > 0) {
    return buildStepper(
      currentQty,
      isLoose,
      activeOption.unit,
      (dir) => stepCartQuantity(product, activeOption, currentQty, dir, lineKey),
      useDialog ? () => qtyDialogController.open(product, activeOption.unit, lineKey) : null
    );
  }

  if (useDialog) {
    return buildBtn(`m3-btn ${buttonVariant} full-width`, t("addBtn"), () => {
      qtyDialogController.open(product, activeOption.unit, "");
    });
  }

  return buildBtn(`m3-btn ${buttonVariant} full-width`, t("addBtn"), () => {
    const startQty = Math.max(1, Math.ceil((product.minOrderQty - 1e-9) / activeOption.qty));
    applyQuantityUpdate(product, activeOption, startQty, lineKey);
  });
}

function buildProductCard(product) {
  const activeOption = getActiveOption(product);
  const options = getPurchaseOptions(product);
  const lineKey = makeLineKey(product.id, activeOption.unit);
  const currentQty = getCartQtyForOption(product.id, activeOption.unit);
  const isLoose = activeOption.isBase && isLooseUnit(activeOption.unit);

  const card = el("article", `product-card${product.inStock ? "" : " out-of-stock"}`);
  card.dataset.productId = product.id;

  const media = el("div", "card-media");
  const safeImgUrl = sanitizeProductImageUrl(product.imageUrl);
  const triggerDetails = safeAction(() => openPhotoPreview(product));

  media.setAttribute("role", "button");
  media.tabIndex = 0;
  media.setAttribute("aria-label", `${getLocalizedProductName(product)} — ${t("viewPhotoLabel")}`);
  media.addEventListener("click", triggerDetails);
  media.addEventListener("keydown", (e) => {
    if (e.key === "Enter" || e.key === " ") { e.preventDefault(); triggerDetails(e); }
  });

  if (safeImgUrl) {
    media.classList.add("has-photo");
    const img = document.createElement("img");
    img.className = "product-img";
    img.loading = "lazy";
    img.decoding = "async";
    img.alt = getLocalizedProductName(product);
    const zoomHint = createZoomHintBadge();
    img.addEventListener("error", () => {
      media.classList.remove("has-photo");
      zoomHint.remove();
      img.replaceWith(createPlaceholderIcon());
    });
    img.src = safeImgUrl;
    media.append(img, zoomHint);
  } else {
    media.appendChild(createPlaceholderIcon());
  }

  const { effectiveMrp, savings, discountPct } = computeOptionDiscount(product, activeOption);
  if (savings > 0) {
    const badgeLabel = discountPct >= 5
      ? `${fmtDigits(discountPct)}${t("offSuffix")}`
      : `${t("savePrefix")} ${fmtMoney(savings, Number.isInteger(savings) ? 0 : 2)}`;
    media.appendChild(el("span", "save-badge", badgeLabel));
  }
  const isFav = state.favorites.has(product.id);
  const favBtn = el("button", `fav-heart-btn card-fav-btn${isFav ? " is-fav" : ""}`, isFav ? "♥" : "♡");
  favBtn.type = "button";
  favBtn.setAttribute("aria-pressed", String(isFav));
  favBtn.setAttribute("aria-label", isFav ? t("favRemoveAria") : t("favAddAria"));
  favBtn.addEventListener("click", (e) => {
    e.stopPropagation();
    handleToggleFavorite(product.id);
  });
  media.appendChild(favBtn);
  if (!product.inStock) media.appendChild(el("span", "oos-badge", t("outOfStock")));
  card.appendChild(media);

  const body = el("div", "card-body");
  const topMeta = el("div", "card-top-meta");
  if (product.category) topMeta.appendChild(el("span", "card-category", product.category));
  if (product.inStock && product.availableQty > 0 && product.availableQty <= 5) {
    topMeta.appendChild(el("span", "low-stock-tag", t("lowStockTag")));
  }
  if (topMeta.childElementCount > 0) body.appendChild(topMeta);

  const titleEl = el("h3", "product-name", getLocalizedProductName(product));
  titleEl.addEventListener("click", triggerDetails);
  body.appendChild(titleEl);

  const priceRow = el("div", "price-row");
  priceRow.append(el("span", "price-main", fmtMoney(activeOption.price)), el("span", "price-unit", `/ ${activeOption.unit}`));
  if (savings > 0) priceRow.appendChild(el("span", "price-mrp", fmtMoney(effectiveMrp)));
  body.appendChild(priceRow);

  if (options.length > 1) {
    const packRow = el("div", "pack-chips");
    for (const opt of options) {
      packRow.appendChild(buildBtn(
        `pack-chip${opt.unit === activeOption.unit ? " active" : ""}`,
        opt.isBase ? opt.unit : `${opt.unit} · ${fmtMoney(opt.price, Number.isInteger(opt.price) ? 0 : 2)}`,
        () => {
          state.selectedPackUnitByProduct.set(product.id, opt.unit);
          updateProductCardInPlace(product.id);
        },
        !product.inStock
      ));
    }
    body.appendChild(packRow);
  }

  const presets = isLoose ? getQuickPresets(activeOption.unit) : [];
  if (presets.length > 0 && product.inStock) {
    const limits = resolveEffectiveLimits(state.cart, product, activeOption);
    const maxAllowedSmall = toSmallIntUnits(limits.maxAllowedUnits, activeOption.unit);
    const currentSmall = toSmallIntUnits(currentQty, activeOption.unit);
    const presetRow = el("div", "preset-row");
    for (const preset of presets) {
      const disabled = preset.intSmall > maxAllowedSmall;
      presetRow.appendChild(buildBtn(
        `preset-chip${!disabled && currentSmall === preset.intSmall ? " active" : ""}`,
        state.lang === "bn" ? preset.labelBn : preset.labelEn,
        () => applyQuantityUpdate(product, activeOption, preset.qty, lineKey),
        disabled
      ));
    }
    body.appendChild(presetRow);
  }
  card.appendChild(body);

  const actionWrap = el("div", "card-action-wrap");
  const notice = state.lineNoticeByKey.get(lineKey);
  if (notice) actionWrap.appendChild(el("p", "qty-limit-msg", notice));
  actionWrap.appendChild(buildProductActionControl(product, activeOption, lineKey, currentQty, "m3-btn-add"));
  card.appendChild(actionWrap);
  return card;
}

function renderCartDrawer() {
  const { lineCount, subtotal } = computeCartSummary(state.cart);
  const totalSavings = computeCartSavings(state.cart, state.productsById);
  const isBn = state.lang === "bn";

  $("cartDrawerSub").textContent = t("cartLineCount").replace("{n}", fmtDigits(lineCount));

  let itemsSubtotalPaise = 0;
  for (const line of state.cart) {
    itemsSubtotalPaise += Math.round(computeLineSubtotal(line) * 100);
  }
  $("cartItemsTotalLabel").textContent = isBn ? "পণ্যের মোট" : "Items total";
  $("cartSubtotalValue").textContent = fmtMoney(itemsSubtotalPaise / 100);

  const deliveryPreviewType = state.store.homeDeliveryEnabled ? "DELIVERY" : "PICKUP";
  const pricing = calculateWebDeliveryPricing({
    itemsSubtotalPaise,
    orderType: deliveryPreviewType,
    deliverySettings: state.store
  });
  const showDeliverySummary = state.cart.length > 0 && state.store.homeDeliveryEnabled && pricing.deliveryChargeEnabled;

  const delRow = $("cartDeliveryRow");
  const delLabel = $("cartDeliveryLabel");
  const delVal = $("cartDeliveryValue");
  const hintBtn = $("cartFreeDeliveryHintBtn");
  const roRow = $("cartRoundOffRow");
  const roLabel = $("cartRoundOffLabel");
  const roVal = $("cartRoundOffValue");
  const payRow = $("cartPayableRow");
  const payLabel = $("cartPayableLabel");
  const payVal = $("cartPayableValue");

  const freeBarWrap = $("cartFreeDeliveryBarWrap");
  const freeBarFill = $("cartFreeDeliveryBarFill");
  if (showDeliverySummary) {
    delRow.classList.remove("hidden");
    delLabel.textContent = isBn ? "ডেলিভারি চার্জ" : "Delivery charge";
    delVal.replaceChildren();
    if (pricing.freeDeliveryApplied) {
      delVal.appendChild(el("span", "delivery-free-badge", isBn ? "ফ্রি" : "Free"));
    } else {
      delVal.textContent = fmtMoney(pricing.deliveryChargePaise / 100);
    }

    if (freeBarWrap && freeBarFill && state.store.freeDeliveryAbovePaise > 0) {
      const pct = Math.max(0, Math.min(100, Math.round((itemsSubtotalPaise / state.store.freeDeliveryAbovePaise) * 100)));
      freeBarFill.style.width = `${pct}%`;
      freeBarFill.classList.toggle("is-complete", pct >= 100);
      freeBarWrap.classList.remove("hidden");
    } else if (freeBarWrap) {
      freeBarWrap.classList.add("hidden");
    }

    if (pricing.amountNeededForFreeDeliveryPaise > 0) {
      const gapText = fmtDigits(formatPaiseCleanNumber(pricing.amountNeededForFreeDeliveryPaise));
      const hintCopy = isBn
        ? `আরও ₹${gapText} কিনলে ডেলিভারি ফ্রি`
        : `Add Rs ${gapText} more for free delivery`;
      hintBtn.replaceChildren(
        el("span", "", hintCopy),
        el("span", "free-delivery-hint-arrow", "→")
      );
      hintBtn.classList.remove("hidden");
    } else {
      hintBtn.classList.add("hidden");
    }

    if (pricing.roundOffPaise !== 0) {
      roRow.classList.remove("hidden");
      roLabel.textContent = isBn ? "রাউন্ড অফ" : "Round off";
      const sign = pricing.roundOffPaise > 0 ? "+" : "-";
      roVal.textContent = `${sign}${fmtMoney(Math.abs(pricing.roundOffPaise) / 100)}`;
    } else {
      roRow.classList.add("hidden");
    }

    payRow.classList.remove("hidden");
    payLabel.textContent = isBn ? "মোট প্রদেয়" : "Payable";
    payVal.textContent = fmtMoney(pricing.totalPaise / 100);
  } else {
    delRow.classList.add("hidden");
    hintBtn.classList.add("hidden");
    if (freeBarWrap) freeBarWrap.classList.add("hidden");
    if (state.cart.length > 0 && pricing.roundOffPaise !== 0) {
      roRow.classList.remove("hidden");
      roLabel.textContent = isBn ? "রাউন্ড অফ" : "Round off";
      const sign = pricing.roundOffPaise > 0 ? "+" : "-";
      roVal.textContent = `${sign}${fmtMoney(Math.abs(pricing.roundOffPaise) / 100)}`;
      payRow.classList.remove("hidden");
      payLabel.textContent = isBn ? "মোট প্রদেয়" : "Payable";
      payVal.textContent = fmtMoney(pricing.totalPaise / 100);
    } else {
      roRow.classList.add("hidden");
      payRow.classList.add("hidden");
    }
  }

  const savingsBanner = $("cartSavingsBanner");
  if (totalSavings > 0.005) {
    $("cartSavingsText").textContent = t("youSaveBanner").replace("{amt}", fmtMoney(totalSavings, Number.isInteger(totalSavings) ? 0 : 2));
    savingsBanner.classList.remove("hidden");
  } else {
    savingsBanner.classList.add("hidden");
  }

  const paused = !state.store.onlineOrderingEnabled;
  $("checkoutBtn").disabled = paused || state.cart.length === 0;
  $("checkoutBtn").textContent = paused ? t("orderingPausedBanner") : t("checkoutBtn");
  const shareCartBtn = $("shareCartWaBtn");
  if (shareCartBtn) shareCartBtn.disabled = state.cart.length === 0;
  $("checkoutNote").textContent = paused ? t("orderingPausedNote") : t("checkoutSignInHint");

  const listEl = $("cartList"), emptyEl = $("cartEmptyState");
  if (state.cart.length === 0) {
    listEl.classList.add("hidden");
    emptyEl.classList.remove("hidden");
    listEl.replaceChildren();
    return;
  }
  emptyEl.classList.add("hidden");
  listEl.classList.remove("hidden");

  const frag = document.createDocumentFragment();
  for (const line of state.cart) {
    const product = state.productsById.get(line.productId) || {
      id: line.productId, nameEn: line.nameEn, nameBn: line.nameBn, unit: line.baseUnit, price: line.unitPrice,
      mrp: 0, inStock: true, availableQty: line.availableQty, minOrderQty: line.minOrderQty, maxOrderQty: line.maxOrderQty,
      packs: line.unitQtyInBase > 1 ? [{ unit: line.unit, qty: line.unitQtyInBase, price: line.unitPrice }] : [],
      imageUrl: line.imageUrl || ""
    };
    const option = { unit: line.unit, qty: line.unitQtyInBase, price: line.unitPrice, isBase: line.unitQtyInBase === 1 };
    const isLoose = option.isBase && isLooseUnit(line.unit);
    const useDialog = shouldUseAddDialog(product) || isLoose;
    const lineTotal = computeLineSubtotal(line);

    const li = el("li", "cart-item");
    const top = el("div", "cart-item-top");
    const lead = el("div", "cart-item-lead");
    const info = el("div", "cart-item-info");
    const thumbWrap = el("div", "cart-thumb-wrap");
    const thumbUrl = sanitizeProductImageUrl(product.imageUrl || line.imageUrl);
    const localizedName = state.lang === "bn" ? (line.nameBn || line.nameEn) : (line.nameEn || line.nameBn);

    if (thumbUrl) {
      thumbWrap.classList.add("has-photo");
      thumbWrap.setAttribute("role", "button");
      thumbWrap.tabIndex = 0;
      thumbWrap.setAttribute("aria-label", `${localizedName} — ${t("viewPhotoLabel")}`);
      const thumbImg = Object.assign(document.createElement("img"), {
        className: "cart-thumb-img",
        loading: "lazy",
        decoding: "async",
        alt: localizedName,
        src: thumbUrl
      });
      const openFromCart = safeAction(() => openPhotoPreview({ ...product, imageUrl: thumbUrl }));
      thumbWrap.addEventListener("click", openFromCart);
      thumbWrap.addEventListener("keydown", (e) => {
        if (e.key === "Enter" || e.key === " ") { e.preventDefault(); openFromCart(e); }
      });
      thumbImg.addEventListener("error", () => {
        thumbWrap.classList.remove("has-photo");
        thumbWrap.removeAttribute("role");
        thumbWrap.removeAttribute("tabindex");
        thumbImg.replaceWith(createPlaceholderIcon(22, "cart-thumb-placeholder"));
      });
      thumbWrap.appendChild(thumbImg);
    } else {
      thumbWrap.appendChild(createPlaceholderIcon(22, "cart-thumb-placeholder"));
    }

    info.appendChild(el("h3", "cart-item-name", localizedName));
    if (isLoose) {
      const qtyLabel = formatLooseQtyLabel(line.qty, line.unit, state.lang);
      const unitLabel = formatRateUnitLabel(line.unit);
      info.appendChild(el("p", "cart-item-formula", `${qtyLabel} × ${fmtMoney(line.unitPrice)}/${unitLabel} = ${fmtMoney(lineTotal)}`));
    } else {
      info.appendChild(el("p", "cart-item-sub", `${fmtMoney(line.unitPrice)} / ${line.unit}`));
    }

    lead.append(thumbWrap, info);
    top.append(lead, buildBtn("cart-remove-btn", t("removeBtn"), () => {
      state.cart = removeCartLine(state.cart, line.lineKey);
      state.lineNoticeByKey.delete(line.lineKey);
      refreshCartUiOnly([line.productId]);
    }));
    li.appendChild(top);

    const notice = state.lineNoticeByKey.get(line.lineKey);
    if (notice) li.appendChild(el("p", "qty-limit-msg", notice));

    const bottom = el("div", "cart-item-bottom");
    const stepper = buildStepper(
      line.qty,
      isLoose,
      line.unit,
      (dir) => stepCartQuantity(product, option, line.qty, dir, line.lineKey),
      useDialog ? () => qtyDialogController.open(product, line.unit, line.lineKey) : null
    );
    stepper.classList.add("cart-stepper");
    bottom.append(stepper, el("span", "cart-line-total", fmtMoney(lineTotal)));
    li.appendChild(bottom);
    frag.appendChild(li);
  }
  listEl.replaceChildren(frag);
}

function applyStoreProfileData(s) {
  if (!s || typeof s !== "object") return;
  const delivery = extractDeliverySettings(s);
  state.store = {
    nameEn: String(s.storeName || s.store_name || s.shopName || s.name || "KMVS Store").trim(),
    nameBn: String(s.storeNameBn || s.store_name_bn || s.shopNameBn || s.nameBn || "").trim(),
    phone: String(s.phone || s.storePhone || s.shopPhone || s.mobile || "").trim(),
    address: String(s.address || s.storeAddress || s.shopAddress || "").trim(),
    upiId: String(s.upiId || s.upiVpa || s.vpa || "").trim(),
    onlineOrderingEnabled: s.onlineOrderingEnabled !== false,
    homeDeliveryEnabled: s.homeDeliveryEnabled === true,
    deliveryChargeEnabled: delivery.deliveryChargeEnabled,
    deliveryChargePaise: delivery.deliveryChargePaise,
    freeDeliveryAbovePaise: delivery.freeDeliveryAbovePaise
  };
  renderHeader();
  renderCartDrawer();
  checkoutController.syncFulfillmentUi();
  checkoutController.renderOrderSummary?.();
  khataTabController.refreshI18n();
}

async function fetchStoreProfile() {
  try {
    const snap = await fetchDocWithRestFallback({
      sdkFetch: () => trackedGetDoc(doc(db, "store_settings", "main_store_profile"), "store_settings"),
      restConfig,
      pathSegments: ["store_settings", "main_store_profile"],
      label: "Store profile",
      sdkTimeoutMs: 7000,
      restTimeoutMs: 9000
    });
    if (snap.exists()) {
      applyStoreProfileData(snap.data() || {});
      return;
    }
  } catch { /* fallback defaults */ }
  renderHeader();
  renderCartDrawer();
  checkoutController.syncFulfillmentUi();
  checkoutController.renderOrderSummary?.();
  khataTabController.refreshI18n();
}

async function reconcileCartFromCatalog() {
  if (state.cart.length === 0) return [];
  const checkMap = new Map(state.productsById);
  const missingIds = [...new Set(state.cart.map((l) => l.productId))].filter((id) => !checkMap.has(id));
  if (missingIds.length > 0) {
    await Promise.all(missingIds.map(async (pid) => {
      try {
        const snap = await fetchDocWithRestFallback({
          sdkFetch: () => trackedGetDoc(doc(db, "public_catalog", pid), "public_catalog"),
          restConfig,
          pathSegments: ["public_catalog", pid],
          label: `Product ${pid}`,
          sdkTimeoutMs: 7000,
          restTimeoutMs: 9000
        });
        if (snap.exists()) checkMap.set(pid, normalizeProductDoc(snap));
      } catch {
        const ex = state.cart.find((l) => l.productId === pid);
        if (ex) checkMap.set(pid, {
          id: pid, nameEn: ex.nameEn, nameBn: ex.nameBn, unit: ex.baseUnit, price: ex.unitPrice, mrp: 0,
          packs: ex.unitQtyInBase > 1 ? [{ unit: ex.unit, qty: ex.unitQtyInBase, price: ex.unitPrice }] : [],
          imageUrl: ex.imageUrl || "", inStock: true, availableQty: ex.availableQty, minOrderQty: ex.minOrderQty, maxOrderQty: ex.maxOrderQty, visible: true
        });
      }
    }));
  }
  const affectedIds = [...new Set(state.cart.map((l) => l.productId))];
  const reconciled = reconcileCartWithCatalogMap(state.cart, checkMap);
  state.cart = reconciled.lines;
  if (reconciled.removedCount > 0) showToast(t("cartItemsRemoved").replace("{n}", fmtDigits(reconciled.removedCount)));
  else if (reconciled.adjustedCount > 0) showToast(t("cartItemsAdjusted"));
  return affectedIds;
}

async function fetchFullVisibleCatalogOnce() {
  const snap = await fetchVisibleCatalogWithRestFallback({
    sdkFetch: () => trackedGetDocs(query(collection(db, "public_catalog"), where("visible", "==", true)), "public_catalog"),
    restConfig,
    label: "Catalog query",
    sdkTimeoutMs: 8000,
    restTimeoutMs: 12000
  });
  const docs = snap.docs || [];
  return sortProductsBySortKey(docs.map(normalizeProductDoc).filter((p) => p.visible === true));
}

async function refreshCatalogInBackground(runId, showRefreshedToast = false) {
  state.catalogSyncStatus = "refreshing";
  updateCatalogSyncBar();
  try {
    const items = await fetchFullVisibleCatalogOnce();
    if (runId !== state.catalogSyncRunId) return;

    state.products = items;
    state.productsById = new Map(state.products.map((p) => [p.id, p]));
    void saveCatalogCacheAsync(CACHE_NAMESPACE, state.products);

    $("skeletonGrid").classList.add("hidden");
    state.catalogSyncStatus = "idle";
    updateCatalogSyncBar();

    renderCategories();
    refreshAllViews();

    const affected = await reconcileCartFromCatalog();
    if (runId !== state.catalogSyncRunId) return;
    if (affected.length > 0) refreshCartUiOnly(affected);

    if (showRefreshedToast) {
      showToast(t("catalogRefreshedToast"));
    }
  } catch (err) {
    if (runId !== state.catalogSyncRunId) return;
    state.catalogSyncStatus = "idle";
    updateCatalogSyncBar();
    $("skeletonGrid").classList.add("hidden");
    if (state.products.length === 0) {
      $("errorState").classList.remove("hidden");
      const detail = formatErrorDetail(err);
      $("techText").textContent = detail;
      $("techDetails").classList.toggle("hidden", !detail);
    } else if (showRefreshedToast) {
      showActionError(t("errorTitle"), err);
    }
  }
}

async function loadInitialStore(forceRefresh = false) {
  const runId = ++state.catalogSyncRunId;
  state.catalogSyncStatus = forceRefresh ? "refreshing" : "idle";
  updateCatalogSyncBar();

  $("errorState").classList.add("hidden");
  $("emptyState").classList.add("hidden");
  if (!state.storeProfilePromise || forceRefresh) {
    state.storeProfilePromise = fetchStoreProfile();
  }

  if (forceRefresh) {
    await clearCatalogCacheAsync(CACHE_NAMESPACE);
  } else {
    // Stale-While-Revalidate: paint IndexedDB / localStorage catalog immediately (0ms perceived load)
    const cached = await loadCatalogCacheAsync(CACHE_NAMESPACE);
    if (runId !== state.catalogSyncRunId) return;
    if (cached && cached.products.length > 0) {
      state.products = sortProductsBySortKey(cached.products.slice());
      state.productsById = new Map(state.products.map((p) => [p.id, p]));
      $("skeletonGrid").classList.add("hidden");
      renderCategories();
      refreshAllViews();

      // Reconcile cart without blocking initial paint
      void state.storeProfilePromise.then(async () => {
        if (runId !== state.catalogSyncRunId) return;
        const affected = await reconcileCartFromCatalog();
        if (runId === state.catalogSyncRunId && affected.length > 0) {
          refreshCartUiOnly(affected);
        }
      });

      if (cached.isFresh) {
        return; // Fresh (<10m): 0 Firestore catalog reads!
      }
      // Stale (>=10m): keep cached catalog interactive and refresh silently in background
      void refreshCatalogInBackground(runId, false);
      return;
    }
  }

  if (state.products.length === 0) {
    $("skeletonGrid").classList.remove("hidden");
    $("productGrid").classList.add("hidden");
    $("catalogResultsMeta").classList.add("hidden");
  }

  // Cold load or forced refresh: fetch catalog without blocking on storeProfilePromise
  await refreshCatalogInBackground(runId, forceRefresh);
}

function syncBodyScrollLock() {
  const cartOpen = !$("cartBackdrop").classList.contains("hidden");
  const photoOpen = !$("photoPreviewBackdrop").classList.contains("hidden");
  const qtyOpen = qtyDialogController ? qtyDialogController.isOpen() : false;
  document.body.style.overflow = (cartOpen || photoOpen || qtyOpen) ? "hidden" : "";
}

const qtyDialogController = createQuantityDialogController({
  getLang: () => state.lang,
  getCart: () => state.cart,
  onConfirm: ({ product, option, qtyInBase, prevLineKey }) => {
    const newLineKey = makeLineKey(product.id, option.unit);
    if (prevLineKey && prevLineKey !== newLineKey) {
      state.cart = removeCartLine(state.cart, prevLineKey);
      state.lineNoticeByKey.delete(prevLineKey);
    }
    state.selectedPackUnitByProduct.set(product.id, option.unit);
    applyQuantityUpdate(product, option, qtyInBase, newLineKey);
  },
  onClose: () => syncBodyScrollLock()
});

const setCartOpen = (open) => {
  if (!open) clearCartError();
  $("cartBackdrop").classList.toggle("hidden", !open);
  syncBodyScrollLock();
};

function setPhotoZoom(zoomed) {
  state.previewZoomed = Boolean(zoomed);
  const stage = $("photoPreviewStage");
  stage.classList.toggle("zoomed", state.previewZoomed);
  if (!state.previewZoomed) {
    stage.scrollTop = 0;
    stage.scrollLeft = 0;
  }
  $("togglePhotoZoomLabel").textContent = state.previewZoomed ? t("zoomOutBtn") : t("zoomInBtn");
}

async function tryFetchFullResImage(productId) {
  if (!productId || state.fullImageCache.has(productId) || state.fullImageTried.has(productId)) return;
  state.fullImageTried.add(productId);
  try {
    const snap = await withTimeout(
      trackedGetDoc(doc(db, "product_full_images", productId), "product_full_images"),
      5000,
      "Full photo"
    );
    if (!snap.exists()) return;
    const data = snap.data() || {};
    const hdUrl = sanitizeProductImageUrl(data.fullImageData || data.fullImageUrl || data.imageUrl);
    if (!hdUrl) return;
    state.fullImageCache.set(productId, hdUrl);
    if (state.previewProductId === productId) {
      const imgEl = $("photoPreviewImg");
      imgEl.src = hdUrl;
      $("photoHdPill").classList.remove("hidden");
    }
  } catch {
    // Gracefully keep catalog image if product_full_images is unavailable
  }
}

function renderPhotoPreviewModal(product) {
  if (!product) { closePhotoPreview(); return; }
  const activeOption = getActiveOption(product);
  const options = getPurchaseOptions(product);
  const lineKey = makeLineKey(product.id, activeOption.unit);
  const currentQty = getCartQtyForOption(product.id, activeOption.unit);
  const isLoose = activeOption.isBase && isLooseUnit(activeOption.unit);

  const name = getLocalizedProductName(product);
  const altName = getSecondaryProductName(product);
  const { effectiveMrp, savings, discountPct } = computeOptionDiscount(product, activeOption);

  $("photoPreviewName").textContent = name;
  const altEl = $("photoPreviewAltName");
  altEl.textContent = altName;
  altEl.classList.toggle("hidden", !altName);

  const catEl = $("photoPreviewCategory");
  catEl.textContent = product.category || "";
  catEl.classList.toggle("hidden", !product.category);

  const stockEl = $("photoPreviewStockBadge");
  stockEl.classList.remove("hidden", "low", "oos");
  if (!product.inStock) {
    stockEl.textContent = t("outOfStock");
    stockEl.classList.add("oos");
  } else if (product.availableQty > 0 && product.availableQty <= 5) {
    stockEl.textContent = t("lowStockTag");
    stockEl.classList.add("low");
  } else {
    stockEl.textContent = t("inStockTag");
  }

  const cachedHd = state.fullImageCache.get(product.id) || "";
  const safeImgUrl = cachedHd || sanitizeProductImageUrl(product.imageUrl);
  const imgEl = $("photoPreviewImg");
  const placeholderEl = $("photoPreviewPlaceholder");
  const zoomBtn = $("togglePhotoZoomBtn");
  const hdPill = $("photoHdPill");

  if (safeImgUrl) {
    imgEl.src = safeImgUrl;
    imgEl.alt = name;
    imgEl.classList.remove("hidden");
    placeholderEl.classList.add("hidden");
    zoomBtn.classList.remove("hidden");
    hdPill.classList.toggle("hidden", !cachedHd);
    $("togglePhotoZoomLabel").textContent = state.previewZoomed ? t("zoomOutBtn") : t("zoomInBtn");
  } else {
    imgEl.removeAttribute("src");
    imgEl.classList.add("hidden");
    placeholderEl.replaceChildren(createPlaceholderIcon(54, "img-placeholder"));
    placeholderEl.classList.remove("hidden");
    zoomBtn.classList.add("hidden");
    hdPill.classList.add("hidden");
  }
  $("closePhotoPreviewBtn").setAttribute("aria-label", t("closePhotoLabel"));
  const modalFavBtn = $("photoPreviewFavBtn");
  if (modalFavBtn) {
    const isFav = state.favorites.has(product.id);
    modalFavBtn.textContent = isFav ? "♥" : "♡";
    modalFavBtn.classList.toggle("is-fav", isFav);
    modalFavBtn.setAttribute("aria-pressed", String(isFav));
    modalFavBtn.setAttribute("aria-label", isFav ? t("favRemoveAria") : t("favAddAria"));
  }

  $("photoPreviewPrice").textContent = fmtMoney(activeOption.price);
  $("photoPreviewUnit").textContent = `/ ${activeOption.unit}`;
  const mrpEl = $("photoPreviewMrp");
  mrpEl.textContent = fmtMoney(effectiveMrp);
  mrpEl.classList.toggle("hidden", !(savings > 0));

  const saveEl = $("photoPreviewSaveBadge");
  saveEl.textContent = savings > 0 ? `${t("savePrefix")} ${fmtMoney(savings, Number.isInteger(savings) ? 0 : 2)}` : "";
  saveEl.classList.toggle("hidden", !(savings > 0));

  const pctEl = $("photoPreviewDiscountPct");
  if (discountPct > 0) {
    pctEl.textContent = `${fmtDigits(discountPct)}${t("offSuffix")}`;
    pctEl.classList.remove("hidden");
  } else {
    pctEl.classList.add("hidden");
  }

  const packsWrap = $("photoPreviewPacks");
  packsWrap.replaceChildren();
  if (options.length > 1) {
    for (const opt of options) {
      packsWrap.appendChild(buildBtn(
        `pack-chip${opt.unit === activeOption.unit ? " active" : ""}`,
        `${opt.unit} · ${fmtMoney(opt.price, Number.isInteger(opt.price) ? 0 : 2)}`,
        () => {
          state.selectedPackUnitByProduct.set(product.id, opt.unit);
          updateProductCardInPlace(product.id);
          renderPhotoPreviewModal(product);
        },
        !product.inStock
      ));
    }
    packsWrap.classList.remove("hidden");
  } else {
    packsWrap.classList.add("hidden");
  }

  const presetsWrap = $("photoPreviewPresets");
  presetsWrap.replaceChildren();
  const presets = isLoose ? getQuickPresets(activeOption.unit) : [];
  if (presets.length > 0 && product.inStock) {
    const limits = resolveEffectiveLimits(state.cart, product, activeOption);
    const maxAllowedSmall = toSmallIntUnits(limits.maxAllowedUnits, activeOption.unit);
    const currentSmall = toSmallIntUnits(currentQty, activeOption.unit);
    for (const preset of presets) {
      const disabled = preset.intSmall > maxAllowedSmall;
      presetsWrap.appendChild(buildBtn(
        `preset-chip${!disabled && currentSmall === preset.intSmall ? " active" : ""}`,
        state.lang === "bn" ? preset.labelBn : preset.labelEn,
        () => applyQuantityUpdate(product, activeOption, preset.qty, lineKey),
        disabled
      ));
    }
    presetsWrap.classList.remove("hidden");
  } else {
    presetsWrap.classList.add("hidden");
  }

  const noticeEl = $("photoPreviewNotice");
  const notice = state.lineNoticeByKey.get(lineKey);
  noticeEl.textContent = notice || "";
  noticeEl.classList.toggle("hidden", !notice);

  const relatedWrap = $("photoPreviewRelatedWrap");
  const relatedList = $("photoPreviewRelatedList");
  if (relatedWrap && relatedList) {
    relatedList.replaceChildren();
    const catLower = String(product.category || "").toLowerCase();
    const related = catLower
      ? state.products
          .filter((p) => p.id !== product.id && p.inStock && String(p.category || "").toLowerCase() === catLower)
          .slice(0, 4)
      : [];
    if (related.length > 0) {
      for (const rel of related) {
        const relOpt = getActiveOption(rel);
        const relCard = el("button", "related-prod-chip");
        relCard.type = "button";
        const relName = el("span", "related-prod-name", getLocalizedProductName(rel));
        const relPrice = el("span", "related-prod-price", `${fmtMoney(relOpt.price, Number.isInteger(relOpt.price) ? 0 : 2)} / ${relOpt.unit}`);
        relCard.append(relName, relPrice);
        relCard.addEventListener("click", safeAction(() => openPhotoPreview(rel)));
        relatedList.appendChild(relCard);
      }
      relatedWrap.classList.remove("hidden");
    } else {
      relatedWrap.classList.add("hidden");
    }
  }

  const actionWrap = $("photoPreviewActionWrap");
  actionWrap.replaceChildren(
    buildProductActionControl(product, activeOption, lineKey, currentQty, "m3-btn-filled")
  );
}

function openPhotoPreview(product) {
  if (!product) return;
  state.previewProductId = product.id;
  setPhotoZoom(false);
  renderPhotoPreviewModal(product);
  $("photoPreviewBackdrop").classList.remove("hidden");
  syncBodyScrollLock();
  if (sanitizeProductImageUrl(product.imageUrl)) {
    void tryFetchFullResImage(product.id);
  }
}

function closePhotoPreview() {
  state.previewProductId = null;
  setPhotoZoom(false);
  $("photoPreviewBackdrop").classList.add("hidden");
  $("photoPreviewImg").removeAttribute("src");
  syncBodyScrollLock();
}

function handleReorderFromOrder(order) {
  if (!order || !Array.isArray(order.items) || order.items.length === 0) return;
  const res = reconcileReorderIntoCart({
    orderItems: order.items,
    currentCart: state.cart,
    productsById: state.productsById,
    setCartLineQuantityFn: setCartLineQuantity,
    findMatchingPurchaseOptionFn: findMatchingPurchaseOption
  });
  state.cart = res.lines;
  refreshCartUiOnly(res.addedProductIds);

  if (res.addedCount <= 0) {
    showToast(t("reorderEmptyToast"));
    return;
  }
  if (res.skippedItems.length > 0) {
    showToast(
      t("reorderPartialToast")
        .replace("{n}", fmtDigits(res.addedCount))
        .replace("{skipped}", fmtDigits(res.skippedItems.length))
    );
  } else if (res.adjustedCount > 0) {
    showToast(t("reorderAdjustedToast").replace("{n}", fmtDigits(res.addedCount)));
  } else {
    showToast(t("reorderAddedToast").replace("{n}", fmtDigits(res.addedCount)));
  }
  setCartOpen(true);
}

const ordersTabController = createOrdersTabController({
  getLang: () => state.lang,
  getStore: () => state.store,
  onRequestSignIn: () => { void authController.triggerSignIn(""); },
  onOpenShop: () => khataTabController.setActiveView("SHOP"),
  onOpenOrdersTab: () => khataTabController.setActiveView("ORDERS"),
  onReorderOrder: handleReorderFromOrder,
  onToast: showToast
});

const khataTabController = createKhataTabController({
  getLang: () => state.lang,
  getStore: () => state.store,
  getUser: () => authController.getUser(),
  onRequestSignIn: () => { void authController.triggerSignIn(""); },
  onToast: showToast,
  onKhataStateChanged: () => {
    checkoutController.syncKhataCreditUi?.();
  },
  onViewChange: (view) => {
    ordersTabController.setVisible(view === "ORDERS");
  }
});

const checkoutController = createCheckoutController({
  getLang: () => state.lang,
  getCart: () => state.cart,
  getStoreSettings: () => ({
    storeName: getStoreDisplayName(),
    storePhone: state.store.phone,
    onlineOrderingEnabled: state.store.onlineOrderingEnabled,
    homeDeliveryEnabled: state.store.homeDeliveryEnabled,
    deliveryChargeEnabled: state.store.deliveryChargeEnabled,
    deliveryChargePaise: state.store.deliveryChargePaise,
    freeDeliveryAbovePaise: state.store.freeDeliveryAbovePaise
  }),
  getUser: () => authController.getUser(),
  getKhataState: () => khataTabController.getKhataCreditState(),
  onReturnToCatalog: () => {
    setCartOpen(false);
    $("productGrid")?.scrollIntoView({ behavior: "smooth", block: "start" });
  },
  onCartUpdated: (nextCart, freshById, checkedIds) => {
    const prevProductIds = [...new Set(state.cart.map((l) => l.productId))];
    state.cart = nextCart;
    let structuralChange = false;
    const touchedIds = new Set(prevProductIds);
    for (const line of nextCart) touchedIds.add(line.productId);

    if (Array.isArray(checkedIds) && freshById instanceof Map) {
      const upserts = [];
      const removeIds = [];
      for (const pid of checkedIds) {
        touchedIds.add(pid);
        const fresh = freshById.get(pid);
        if (fresh && fresh.visible === true) {
          state.productsById.set(pid, fresh);
          const idx = state.products.findIndex((p) => p.id === pid);
          if (idx >= 0) state.products[idx] = fresh;
          else { state.products.push(fresh); structuralChange = true; }
          upserts.push(fresh);
        } else if (state.productsById.has(pid)) {
          state.productsById.delete(pid);
          state.products = state.products.filter((p) => p.id !== pid);
          removeIds.push(pid);
          structuralChange = true;
        }
      }
      if (upserts.length > 0 || removeIds.length > 0) {
        void patchCatalogCacheAsync(CACHE_NAMESPACE, upserts, removeIds);
      }
      renderCategories();
    }

    if (nextCart.length === 0) state.lineNoticeByKey.clear();
    if (structuralChange) {
      refreshAllViews();
    } else {
      refreshCartUiOnly([...touchedIds]);
    }
  },
  onOpenCheckout: async (uid) => {
    await khataTabController.syncStatusForCheckout?.(uid);
  },
  onOrderPlaced: (placedOrder) => {
    ordersTabController.addPlacedOrder?.(placedOrder);
  },
  onToast: showToast
});

async function resumePendingCheckoutIfNeeded() {
  let pending = "";
  try { pending = sessionStorage.getItem(PENDING_CHECKOUT_KEY) || ""; if (pending) sessionStorage.removeItem(PENDING_CHECKOUT_KEY); } catch { /* ignore */ }
  if (pending !== "checkout") return;
  try {
    if (state.storeProfilePromise) await state.storeProfilePromise;
    if (state.cart.length > 0 && state.store.onlineOrderingEnabled) {
      setCartOpen(false);
      await checkoutController.open();
    }
  } catch (err) {
    showActionError(t("checkoutOpenError"), err);
  }
}

const authController = createAuthUiController({
  getLang: () => state.lang,
  onBeforeRedirect: (intent) => { try { sessionStorage.setItem(PENDING_CHECKOUT_KEY, intent); } catch { /* ignore */ } },
  onOpenOrdersTab: () => khataTabController.setActiveView("ORDERS"),
  onAuthChanged: (user) => {
    state.favorites = user ? mergeGuestFavoritesIntoUser(user.uid) : loadFavorites("");
    renderFilterToolbarState();
    if (state.products.length > 0) renderProducts();
    khataTabController.handleAuthChanged(user);
    ordersTabController.handleAuthChanged(user);
    if (user) void resumePendingCheckoutIfNeeded();
  },
  onToast: showToast,
  onError: showActionError
});

async function handleCheckoutButtonClick() {
  clearCartError();
  try {
    if (state.storeProfilePromise) await state.storeProfilePromise;
    if (!state.store.onlineOrderingEnabled) { showToast(t("orderingPausedBanner")); return; }
    if (state.cart.length === 0) return;
    let user = authController.getUser();
    if (!user) { user = await authController.triggerSignIn("checkout"); if (!user) return; }
    setCartOpen(false);
    await checkoutController.open();
  } catch (err) {
    showCartError(t("checkoutOpenError"), err);
  }
}

function handleShareCartWhatsApp() {
  if (state.cart.length === 0) return;
  const isBn = state.lang === "bn";
  let itemsSubtotalPaise = 0;
  const items = state.cart.map((line) => {
    const lineTotal = computeLineSubtotal(line);
    itemsSubtotalPaise += Math.round(lineTotal * 100);
    const isLoose = line.unitQtyInBase === 1 && isLooseUnit(line.unit);
    return {
      name: isBn ? (line.nameBn || line.nameEn) : (line.nameEn || line.nameBn),
      qtyLabel: isLoose ? formatLooseQtyLabel(line.qty, line.unit, state.lang) : `${fmtQty(line.qty)} ${line.unit}`,
      lineTotal
    };
  });
  const deliveryPreviewType = state.store.homeDeliveryEnabled ? "DELIVERY" : "PICKUP";
  const pricing = calculateWebDeliveryPricing({
    itemsSubtotalPaise,
    orderType: deliveryPreviewType,
    deliverySettings: state.store
  });
  const totalSavings = computeCartSavings(state.cart, state.productsById);
  const msg = buildShopCartWhatsAppText({
    storeName: getStoreDisplayName(),
    items,
    subtotal: itemsSubtotalPaise / 100,
    deliveryFee: pricing.deliveryChargeEnabled ? (pricing.deliveryChargePaise / 100) : 0,
    total: pricing.totalPaise / 100,
    savings: totalSavings,
    lang: state.lang,
    shopUrl: `${window.location.origin}/shop/`
  });
  window.open(buildWhatsAppShareUrl(state.store.phone, msg), "_blank", "noopener,noreferrer");
}

function handleShareProductWhatsApp(product) {
  if (!product) return;
  const activeOption = getActiveOption(product);
  const { effectiveMrp } = computeOptionDiscount(product, activeOption);
  const msg = buildProductWhatsAppText({
    storeName: getStoreDisplayName(),
    productName: getLocalizedProductName(product),
    price: activeOption.price,
    mrp: effectiveMrp,
    unitLabel: activeOption.unit,
    lang: state.lang,
    shopUrl: `${window.location.origin}/shop/`
  });
  window.open(buildWhatsAppShareUrl("", msg), "_blank", "noopener,noreferrer");
}

function resetAllFilters() {
  $("searchInput").value = "";
  $("clearSearchBtn").classList.add("hidden");
  state.searchText = "";
  state.selectedCategory = "ALL";
  state.favoritesOnly = false;
  state.offersOnly = false;
  state.inStockOnly = false;
  state.under100Only = false;
  state.sortBy = "RECOMMENDED";
  renderCategories();
  renderProducts();
}

function initPwa() {
  if ("serviceWorker" in navigator) {
    window.addEventListener("load", () => {
      navigator.serviceWorker.register("/shop/sw.js", { scope: "/shop/" }).catch(() => {});
    });
  }
  window.addEventListener("beforeinstallprompt", (e) => {
    e.preventDefault();
    state.deferredInstallPrompt = e;
    $("installAppBtn").classList.remove("hidden");
  });
  window.addEventListener("appinstalled", () => {
    state.deferredInstallPrompt = null;
    $("installAppBtn").classList.add("hidden");
    showToast(t("installReadyToast"));
  });
  $("installAppBtn").addEventListener("click", safeAction(async () => {
    const promptEvent = state.deferredInstallPrompt;
    if (!promptEvent) return;
    promptEvent.prompt();
    const { outcome } = await promptEvent.userChoice;
    if (outcome === "accepted") {
      state.deferredInstallPrompt = null;
      $("installAppBtn").classList.add("hidden");
    }
  }));
}

function initEvents() {
  for (const [id, lang] of [["langEnBtn", "en"], ["langBnBtn", "bn"]]) {
    $(id).addEventListener("click", safeAction(() => {
      state.lang = lang;
      saveLang(lang);
      renderStaticI18n();
      renderCategories();
      refreshAllViews();
      renderRecentSearches();
      qtyDialogController.refresh();
      authController.refreshI18n();
      checkoutController.refreshI18n();
      khataTabController.refreshI18n();
      ordersTabController.refreshI18n();
    }));
  }

  window.addEventListener("kmvs:view-shop-restored", () => renderStickyCartBar());

  $("searchInput").addEventListener("input", safeAction((e) => {
    const val = e.target.value;
    $("clearSearchBtn").classList.toggle("hidden", !val);
    renderSearchSuggestions(val);
    clearTimeout(state.searchTimer);
    clearTimeout(state.recentRecordTimer);
    state.searchTimer = setTimeout(() => { state.searchText = val; renderProducts(); }, SEARCH_DEBOUNCE_MS);
    if (val.trim().length >= 2) {
      state.recentRecordTimer = setTimeout(() => commitSearchHistory(val), 1400);
    }
  }));
  $("searchInput").addEventListener("focus", safeAction(() => {
    const val = $("searchInput").value;
    if (val && val.trim()) renderSearchSuggestions(val);
  }));
  $("searchInput").addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      hideSearchSuggestions();
      commitSearchHistory($("searchInput").value);
    } else if (e.key === "Escape") {
      hideSearchSuggestions();
    }
  });
  document.addEventListener("click", (e) => {
    const searchRow = document.querySelector(".search-row");
    if (searchRow && !searchRow.contains(e.target)) {
      hideSearchSuggestions();
    }
  });
  $("clearSearchBtn").addEventListener("click", safeAction(() => {
    $("searchInput").value = "";
    $("clearSearchBtn").classList.add("hidden");
    hideSearchSuggestions();
    state.searchText = "";
    renderProducts();
  }));
  initVoiceSearch();
  renderRecentSearches();

  $("resetFiltersBtn").addEventListener("click", safeAction(resetAllFilters));
  $("clearActiveFiltersBtn").addEventListener("click", safeAction(resetAllFilters));

  $("favoritesOnlyBtn")?.addEventListener("click", safeAction(() => {
    state.favoritesOnly = !state.favoritesOnly;
    renderProducts();
  }));
  $("offersOnlyBtn").addEventListener("click", safeAction(() => {
    state.offersOnly = !state.offersOnly;
    renderProducts();
  }));
  $("inStockOnlyBtn").addEventListener("click", safeAction(() => {
    state.inStockOnly = !state.inStockOnly;
    renderProducts();
  }));
  $("under100OnlyBtn")?.addEventListener("click", safeAction(() => {
    state.under100Only = !state.under100Only;
    renderProducts();
  }));
  $("sortSelect").addEventListener("change", safeAction((e) => {
    state.sortBy = e.target.value || "RECOMMENDED";
    renderProducts();
  }));

  $("heroOffersBtn").addEventListener("click", safeAction(() => {
    const offersCount = state.products.filter((p) => computeOptionDiscount(p, getActiveOption(p)).savings > 0).length;
    if (offersCount <= 0) {
      showToast(t("noOffersToast"));
      return;
    }
    state.offersOnly = true;
    state.sortBy = "DISCOUNT_DESC";
    renderProducts();
    $("productGrid").scrollIntoView({ behavior: "smooth", block: "start" });
  }));

  $("closeActionErrorBtn").addEventListener("click", safeAction(clearActionError));
  $("retryBtn").addEventListener("click", safeAction(() => loadInitialStore(true)));
  $("refreshCatalogBtn")?.addEventListener("click", safeAction(() => loadInitialStore(true)));

  const openCart = safeAction(() => { renderCartDrawer(); setCartOpen(true); });
  $("openCartBtn").addEventListener("click", openCart);
  $("stickyCartBtn").addEventListener("click", openCart);
  $("mobNavCartBtn")?.addEventListener("click", openCart);
  $("mobNavShopBtn")?.addEventListener("click", safeAction(() => {
    setCartOpen(false);
    khataTabController.setActiveView("SHOP");
  }));
  $("mobNavOrdersBtn")?.addEventListener("click", safeAction(() => {
    setCartOpen(false);
    khataTabController.setActiveView("ORDERS");
  }));
  $("mobNavKhataBtn")?.addEventListener("click", safeAction(() => {
    setCartOpen(false);
    khataTabController.setActiveView("KHATA");
  }));
  $("closeCartBtn").addEventListener("click", safeAction(() => setCartOpen(false)));
  $("cartBackdrop").addEventListener("click", (e) => { if (e.target === $("cartBackdrop")) setCartOpen(false); });
  $("cartFreeDeliveryHintBtn")?.addEventListener("click", safeAction(() => {
    setCartOpen(false);
    khataTabController.setActiveView("SHOP");
    $("productGrid")?.scrollIntoView({ behavior: "smooth", block: "start" });
  }));
  $("shareCartWaBtn")?.addEventListener("click", safeAction(() => handleShareCartWhatsApp()));

  $("photoPreviewShareBtn")?.addEventListener("click", safeAction(() => {
    if (!state.previewProductId) return;
    const p = state.productsById.get(state.previewProductId);
    if (p) handleShareProductWhatsApp(p);
  }));
  $("photoPreviewFavBtn")?.addEventListener("click", safeAction(() => {
    if (state.previewProductId) handleToggleFavorite(state.previewProductId);
  }));
  $("closePhotoPreviewBtn").addEventListener("click", safeAction(() => closePhotoPreview()));
  $("photoPreviewBackdrop").addEventListener("click", (e) => { if (e.target === $("photoPreviewBackdrop")) closePhotoPreview(); });
  $("togglePhotoZoomBtn").addEventListener("click", safeAction(() => setPhotoZoom(!state.previewZoomed)));
  $("photoPreviewImg").addEventListener("click", safeAction(() => setPhotoZoom(!state.previewZoomed)));

  $("checkoutBtn").addEventListener("click", safeAction(() => handleCheckoutButtonClick(), "checkoutOpenError"));
  document.addEventListener("keydown", (e) => {
    if (e.key !== "Escape") return;
    if (qtyDialogController.isOpen()) { qtyDialogController.close(); return; }
    if (!$("photoPreviewBackdrop").classList.contains("hidden")) { closePhotoPreview(); return; }
    if (!$("cartBackdrop").classList.contains("hidden")) setCartOpen(false);
  });
}

let themeToggleHandle = null;

async function bootApp() {
  initSharedTheme();
  themeToggleHandle = bindThemeToggleButton($("themeToggleBtn"), () => state.lang);
  initReadCounterDebugFooter();
  renderStaticI18n();
  renderHeader();
  renderStickyCartBar();
  renderCartDrawer();
  initEvents();
  initPwa();
  authController.refreshI18n();
  checkoutController.refreshI18n();
  khataTabController.refreshI18n();
  ordersTabController.refreshI18n();
  const [authInit] = await Promise.all([initAuthSession(), loadInitialStore(false)]);
  if (authInit?.redirectError) showActionError(authController.getSignInErrorLabel(), authInit.redirectError);
  window.addEventListener("pagehide", () => {
    ordersTabController.destroy();
    khataTabController.destroy();
  });
}

void bootApp();
