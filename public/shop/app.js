import {
  collection, doc, getDoc, getDocs, limit, orderBy, query, startAfter, where
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";
import { db } from "/shop/firebase-config.js";
import {
  SHOP_STRINGS as STRINGS, computeCartSummary, formatErrorDetail, getPurchaseOptions, getQuickPresets,
  isDecimalUnit, loadCartFromStorage, loadSavedLang, makeLineKey, normalizeProductDoc,
  reconcileCartWithCatalogMap, removeCartLine, roundClean, roundMoney, sanitizeProductImageUrl, saveLang,
  setCartLineQuantity, toBnDigits, withTimeout
} from "/shop/cart.js";
import { createAuthUiController, initAuthSession } from "/shop/auth.js";
import { createCheckoutController } from "/shop/checkout.js";

const PAGE_SIZE = 40;
const LOAD_TIMEOUT_MS = 10000;
const SEARCH_DEBOUNCE_MS = 220;
const PENDING_CHECKOUT_KEY = "kmvs_pending_checkout";

const state = {
  lang: loadSavedLang(),
  store: { nameEn: "KMVS Store", nameBn: "", phone: "", address: "", onlineOrderingEnabled: true, homeDeliveryEnabled: false },
  products: [],
  productsById: new Map(),
  selectedPackUnitByProduct: new Map(),
  lineNoticeByKey: new Map(),
  cart: loadCartFromStorage(),
  searchText: "",
  selectedCategory: "ALL",
  lastDoc: null,
  hasMore: false,
  loadingMore: false,
  searchTimer: null,
  storeProfilePromise: null,
  previewProductId: null
};

const $ = (id) => document.getElementById(id);
const t = (key) => (STRINGS[key] ? STRINGS[key][state.lang === "bn" ? 1 : 0] : key);
const fmtDigits = (s) => (state.lang === "bn" ? toBnDigits(s) : String(s));
const fmtQty = (qty) => fmtDigits(String(roundClean(qty)));
const fmtMoney = (amt, dec = 2) => `₹${fmtDigits((Number.isFinite(amt) ? Math.max(0, amt) : 0).toLocaleString("en-IN", { minimumFractionDigits: dec, maximumFractionDigits: dec }))}`;
const getLocalizedProductName = (p) => (state.lang === "bn" ? p.nameBn || p.nameEn : p.nameEn || p.nameBn) || p.id;
const getStoreDisplayName = () => (state.lang === "bn" ? state.store.nameBn || state.store.nameEn : state.store.nameEn || state.store.nameBn) || "KMVS Store";

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined && text !== null) node.textContent = String(text);
  return node;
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

function showToast(msg) {
  const toast = $("toast");
  toast.textContent = msg;
  toast.classList.remove("hidden");
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => toast.classList.add("hidden"), 2800);
}

function formatLimitNotice(warningType, warningLimit, unit) {
  const q = fmtQty(warningLimit);
  if (warningType === "stock") return t("onlyAvailable").replace("{qty}", q).replace("{unit}", unit);
  if (warningType === "max") return t("maxLimit").replace("{qty}", q).replace("{unit}", unit);
  if (warningType === "max_items") return t("maxCartItems").replace("{qty}", q);
  if (warningType === "min_adjusted") return t("minAdjusted").replace("{qty}", q).replace("{unit}", unit);
  if (warningType === "min_removed") return t("minRemoved").replace("{qty}", q).replace("{unit}", unit);
  return warningType === "out_of_stock" ? t("outOfStock") : "";
}

function createPlaceholderIcon(size = 38, className = "img-placeholder") {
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

function buildStepper(qty, isDecimal, unit, onDelta, onSetExact) {
  const box = el("div", "qty-stepper");
  const minusBtn = buildBtn("stepper-btn", "−", () => onDelta(-1));
  minusBtn.setAttribute("aria-label", "Decrease quantity");
  const plusBtn = buildBtn("stepper-btn", "+", () => onDelta(1));
  plusBtn.setAttribute("aria-label", "Increase quantity");
  if (isDecimal) {
    const input = Object.assign(document.createElement("input"), { type: "number", inputMode: "decimal", step: "any", min: "0", className: "stepper-input", value: String(roundClean(qty)) });
    input.setAttribute("aria-label", `Quantity in ${unit}`);
    input.addEventListener("change", safeAction(() => {
      const parsed = Number(input.value);
      onSetExact(Number.isFinite(parsed) ? parsed : qty);
    }));
    box.append(minusBtn, input, plusBtn);
  } else {
    box.append(minusBtn, el("span", "stepper-val", fmtQty(qty)), plusBtn);
  }
  return box;
}

function refreshCartViews() { renderHeader(); renderProducts(); renderCartDrawer(); }

function applyQuantityUpdate(product, option, nextQty, noticeTargetKey) {
  clearCartError();
  const result = setCartLineQuantity(state.cart, product, option, nextQty);
  state.cart = result.lines;
  if (result.warningType) {
    const msg = formatLimitNotice(result.warningType, result.warningLimit, option.unit);
    state.lineNoticeByKey.set(noticeTargetKey, msg);
    showToast(msg);
  } else {
    state.lineNoticeByKey.delete(noticeTargetKey);
  }
  refreshCartViews();
}

function renderHeader() {
  const storeTitle = getStoreDisplayName();
  $("storeName").textContent = storeTitle; $("footerStoreName").textContent = storeTitle; document.title = storeTitle;
  const phoneEl = $("storePhoneLink");
  if (state.store.phone) {
    phoneEl.textContent = `📞 ${state.store.phone}`; phoneEl.href = `tel:${state.store.phone.replace(/\s+/g, "")}`; phoneEl.classList.remove("hidden");
  } else phoneEl.classList.add("hidden");
  $("storeAddress").textContent = state.store.address;
  $("storeAddress").classList.toggle("hidden", !state.store.address);
  const { lineCount } = computeCartSummary(state.cart);
  $("cartCountBadge").textContent = fmtDigits(lineCount);
  $("cartCountBadge").classList.toggle("hidden", lineCount <= 0);
  $("orderingPausedBanner").classList.toggle("hidden", state.store.onlineOrderingEnabled);
}

function renderStaticI18n() {
  document.documentElement.lang = state.lang;
  $("langEnBtn").classList.toggle("active", state.lang === "en");
  $("langBnBtn").classList.toggle("active", state.lang === "bn");
  document.querySelectorAll("[data-i18n]").forEach((n) => { const k = n.getAttribute("data-i18n"); if (STRINGS[k]) n.textContent = t(k); });
  document.querySelectorAll("[data-i18n-placeholder]").forEach((n) => { const k = n.getAttribute("data-i18n-placeholder"); if (STRINGS[k]) n.setAttribute("placeholder", t(k)); });
}

function renderCategories() {
  const container = $("categoryChips");
  container.replaceChildren();
  const seen = new Set(), categories = [];
  for (const p of state.products) {
    if (p.category && !seen.has(p.category.toLowerCase())) { seen.add(p.category.toLowerCase()); categories.push(p.category); }
  }
  categories.sort((a, b) => a.localeCompare(b));
  const addChip = (value, label, active) => container.appendChild(buildBtn(`cat-chip${active ? " active" : ""}`, label, () => {
    state.selectedCategory = value; renderCategories(); renderProducts();
  }));
  addChip("ALL", t("allCategories"), state.selectedCategory === "ALL");
  for (const cat of categories) addChip(cat, cat, state.selectedCategory.toLowerCase() === cat.toLowerCase());
}

function getFilteredProducts() {
  const q = state.searchText.trim().toLowerCase(), cat = state.selectedCategory;
  return state.products.filter((p) => (cat === "ALL" || p.category.toLowerCase() === cat.toLowerCase()) &&
    (!q || p.nameEn.toLowerCase().includes(q) || p.nameBn.toLowerCase().includes(q) || p.category.toLowerCase().includes(q)));
}

function renderProducts() {
  const filtered = getFilteredProducts(), grid = $("productGrid"), emptyEl = $("emptyState"), metaEl = $("catalogResultsMeta");
  if (state.products.length === 0 || filtered.length === 0) {
    grid.classList.add("hidden"); metaEl.classList.add("hidden"); emptyEl.classList.remove("hidden");
    $("resetFiltersBtn").classList.toggle("hidden", state.products.length === 0);
    return;
  }
  emptyEl.classList.add("hidden"); metaEl.classList.remove("hidden"); grid.classList.remove("hidden");
  $("resultsCountText").textContent = t("showingCount").replace("{shown}", fmtDigits(filtered.length)).replace("{loaded}", fmtDigits(state.products.length));
  grid.replaceChildren(...filtered.map(buildProductCard));
  $("loadMoreWrap").classList.toggle("hidden", !state.hasMore);
  $("loadMoreBtn").disabled = state.loadingMore;
  $("loadMoreLabel").textContent = state.loadingMore ? t("loadingMoreBtn") : t("loadMoreBtn");
}

function buildProductCard(product) {
  const activeOption = getActiveOption(product), options = getPurchaseOptions(product);
  const lineKey = makeLineKey(product.id, activeOption.unit), currentQty = getCartQtyForOption(product.id, activeOption.unit);
  const decimalMode = activeOption.isBase && isDecimalUnit(activeOption.unit), step = decimalMode ? 0.25 : 1;

  const card = el("article", `product-card${product.inStock ? "" : " out-of-stock"}`);
  const media = el("div", "card-media");
  const safeImgUrl = sanitizeProductImageUrl(product.imageUrl);
  if (safeImgUrl) {
    media.classList.add("has-photo");
    media.setAttribute("role", "button");
    media.tabIndex = 0;
    media.setAttribute("aria-label", `${getLocalizedProductName(product)} — ${t("viewPhotoLabel")}`);
    const img = document.createElement("img");
    img.className = "product-img";
    img.loading = /^https:/i.test(safeImgUrl) ? "lazy" : "eager";
    img.decoding = "async";
    img.alt = getLocalizedProductName(product);
    const zoomHint = createZoomHintBadge();
    const triggerPreview = safeAction(() => {
      if (media.classList.contains("has-photo")) openPhotoPreview(product);
    });
    media.addEventListener("click", triggerPreview);
    media.addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") { e.preventDefault(); triggerPreview(e); }
    });
    img.addEventListener("error", () => {
      media.classList.remove("has-photo");
      media.removeAttribute("role");
      media.removeAttribute("tabindex");
      zoomHint.remove();
      img.replaceWith(createPlaceholderIcon());
    });
    img.src = safeImgUrl;
    media.append(img, zoomHint);
  } else {
    media.appendChild(createPlaceholderIcon());
  }

  const effectiveMrp = activeOption.isBase ? product.mrp : roundMoney(product.mrp * activeOption.qty);
  const savings = effectiveMrp > activeOption.price ? roundMoney(effectiveMrp - activeOption.price) : 0;
  if (savings > 0) media.appendChild(el("span", "save-badge", `${t("savePrefix")} ${fmtMoney(savings, Number.isInteger(savings) ? 0 : 2)}`));
  if (!product.inStock) media.appendChild(el("span", "oos-badge", t("outOfStock")));
  card.appendChild(media);

  const body = el("div", "card-body");
  if (product.category) body.appendChild(el("span", "card-category", product.category));
  body.appendChild(el("h3", "product-name", getLocalizedProductName(product)));
  const priceRow = el("div", "price-row");
  priceRow.append(el("span", "price-main", fmtMoney(activeOption.price)), el("span", "price-unit", `/ ${activeOption.unit}`));
  if (savings > 0) priceRow.appendChild(el("span", "price-mrp", fmtMoney(effectiveMrp)));
  body.appendChild(priceRow);

  if (options.length > 1) {
    const packRow = el("div", "pack-chips");
    for (const opt of options) {
      packRow.appendChild(buildBtn(`pack-chip${opt.unit === activeOption.unit ? " active" : ""}`, opt.isBase ? opt.unit : `${opt.unit} · ${fmtMoney(opt.price, 0)}`, () => {
        state.selectedPackUnitByProduct.set(product.id, opt.unit); renderProducts();
      }, !product.inStock));
    }
    body.appendChild(packRow);
  }

  const presets = activeOption.isBase ? getQuickPresets(activeOption.unit) : [];
  if (presets.length > 0 && product.inStock) {
    const presetRow = el("div", "preset-row");
    for (const preset of presets) {
      presetRow.appendChild(buildBtn(`preset-chip${Math.abs(currentQty - preset.qty) < 0.001 ? " active" : ""}`, state.lang === "bn" ? preset.labelBn : preset.labelEn, () => applyQuantityUpdate(product, activeOption, preset.qty, lineKey)));
    }
    body.appendChild(presetRow);
  }
  card.appendChild(body);

  const actionWrap = el("div", "card-action-wrap");
  const notice = state.lineNoticeByKey.get(lineKey);
  if (notice) actionWrap.appendChild(el("p", "qty-limit-msg", notice));
  if (!product.inStock) {
    actionWrap.appendChild(buildBtn("m3-btn m3-btn-tonal full-width", t("outOfStock"), null, true));
  } else if (currentQty > 0) {
    actionWrap.appendChild(buildStepper(currentQty, decimalMode, activeOption.unit, (dir) => applyQuantityUpdate(product, activeOption, roundClean(currentQty + dir * step), lineKey), (exact) => applyQuantityUpdate(product, activeOption, exact, lineKey)));
  } else {
    actionWrap.appendChild(buildBtn("m3-btn m3-btn-filled full-width", t("addBtn"), () => {
      const startQty = decimalMode ? product.minOrderQty : Math.max(1, Math.ceil((product.minOrderQty - 1e-9) / activeOption.qty));
      applyQuantityUpdate(product, activeOption, startQty, lineKey);
    }));
  }
  card.appendChild(actionWrap);
  return card;
}

function renderCartDrawer() {
  const { lineCount, subtotal } = computeCartSummary(state.cart);
  $("cartDrawerSub").textContent = t("cartLineCount").replace("{n}", fmtDigits(lineCount));
  $("cartSubtotalValue").textContent = fmtMoney(subtotal);
  const paused = !state.store.onlineOrderingEnabled;
  $("checkoutBtn").disabled = paused || state.cart.length === 0;
  $("checkoutBtn").textContent = paused ? t("orderingPausedBanner") : t("checkoutBtn");
  $("checkoutNote").textContent = paused ? t("orderingPausedNote") : t("checkoutSignInHint");

  const listEl = $("cartList"), emptyEl = $("cartEmptyState");
  if (state.cart.length === 0) { listEl.classList.add("hidden"); emptyEl.classList.remove("hidden"); listEl.replaceChildren(); return; }
  emptyEl.classList.add("hidden"); listEl.classList.remove("hidden");
  const frag = document.createDocumentFragment();
  for (const line of state.cart) {
    const product = state.productsById.get(line.productId) || {
      id: line.productId, nameEn: line.nameEn, nameBn: line.nameBn, unit: line.baseUnit, price: line.unitPrice,
      inStock: true, availableQty: line.availableQty, minOrderQty: line.minOrderQty, maxOrderQty: line.maxOrderQty, packs: []
    };
    const option = { unit: line.unit, qty: line.unitQtyInBase, price: line.unitPrice, isBase: line.unitQtyInBase === 1 };
    const decimalMode = option.isBase && isDecimalUnit(line.unit), step = decimalMode ? 0.25 : 1;
    const li = el("li", "cart-item"), top = el("div", "cart-item-top"), lead = el("div", "cart-item-lead"), info = el("div", "cart-item-info");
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
        loading: /^https:/i.test(thumbUrl) ? "lazy" : "eager",
        alt: localizedName,
        src: thumbUrl
      });
      const openFromCart = safeAction(() => {
        if (thumbWrap.classList.contains("has-photo")) {
          openPhotoPreview({ ...product, imageUrl: thumbUrl });
        }
      });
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
    info.append(el("h3", "cart-item-name", localizedName), el("p", "cart-item-sub", `${fmtMoney(line.unitPrice)} / ${line.unit}`));
    lead.append(thumbWrap, info);
    top.append(lead, buildBtn("cart-remove-btn", t("removeBtn"), () => {
      state.cart = removeCartLine(state.cart, line.lineKey);
      state.lineNoticeByKey.delete(line.lineKey);
      refreshCartViews();
    }));
    li.appendChild(top);
    const notice = state.lineNoticeByKey.get(line.lineKey);
    if (notice) li.appendChild(el("p", "qty-limit-msg", notice));
    const bottom = el("div", "cart-item-bottom");
    const stepper = buildStepper(line.qty, decimalMode, line.unit, (dir) => applyQuantityUpdate(product, option, roundClean(line.qty + dir * step), line.lineKey), (exact) => applyQuantityUpdate(product, option, exact, line.lineKey));
    stepper.classList.add("cart-stepper");
    bottom.append(stepper, el("span", "cart-line-total", fmtMoney(roundMoney(line.qty * line.unitPrice))));
    li.appendChild(bottom);
    frag.appendChild(li);
  }
  listEl.replaceChildren(frag);
}

async function fetchStoreProfile() {
  try {
    const snap = await withTimeout(getDoc(doc(db, "store_settings", "main_store_profile")), LOAD_TIMEOUT_MS, "Store profile");
    if (snap.exists()) {
      const s = snap.data() || {};
      state.store = {
        nameEn: String(s.storeName || s.store_name || s.shopName || s.name || "KMVS Store").trim(),
        nameBn: String(s.storeNameBn || s.store_name_bn || s.shopNameBn || s.nameBn || "").trim(),
        phone: String(s.phone || s.storePhone || s.shopPhone || s.mobile || "").trim(),
        address: String(s.address || s.storeAddress || s.shopAddress || "").trim(),
        onlineOrderingEnabled: s.onlineOrderingEnabled !== false,
        homeDeliveryEnabled: s.homeDeliveryEnabled === true
      };
    }
  } catch { /* fallback defaults */ }
  renderHeader(); renderCartDrawer(); checkoutController.syncFulfillmentUi();
}

async function reconcileCartFromCatalog() {
  if (state.cart.length === 0) return;
  const checkMap = new Map(state.productsById);
  const missingIds = [...new Set(state.cart.map((l) => l.productId))].filter((id) => !checkMap.has(id));
  if (missingIds.length > 0) {
    await Promise.all(missingIds.map(async (pid) => {
      try {
        const snap = await withTimeout(getDoc(doc(db, "public_catalog", pid)), LOAD_TIMEOUT_MS, `Product ${pid}`);
        if (snap.exists()) checkMap.set(pid, normalizeProductDoc(snap));
      } catch {
        const ex = state.cart.find((l) => l.productId === pid);
        if (ex) checkMap.set(pid, {
          id: pid, nameEn: ex.nameEn, nameBn: ex.nameBn, unit: ex.baseUnit, price: ex.unitPrice,
          packs: ex.unitQtyInBase > 1 ? [{ unit: ex.unit, qty: ex.unitQtyInBase, price: ex.unitPrice }] : [],
          imageUrl: ex.imageUrl || "", inStock: true, availableQty: ex.availableQty, minOrderQty: ex.minOrderQty, maxOrderQty: ex.maxOrderQty, visible: true
        });
      }
    }));
  }
  const reconciled = reconcileCartWithCatalogMap(state.cart, checkMap);
  state.cart = reconciled.lines;
  if (reconciled.removedCount > 0) showToast(t("cartItemsRemoved").replace("{n}", fmtDigits(reconciled.removedCount)));
  else if (reconciled.adjustedCount > 0) showToast(t("cartItemsAdjusted"));
}

async function loadCatalogPage(isMore) {
  const constraints = [where("visible", "==", true), orderBy("sortKey")];
  if (isMore && state.lastDoc) constraints.push(startAfter(state.lastDoc));
  constraints.push(limit(PAGE_SIZE));
  const snap = await withTimeout(getDocs(query(collection(db, "public_catalog"), ...constraints)), LOAD_TIMEOUT_MS, "Catalog query");
  const docs = snap.docs || [], items = docs.map(normalizeProductDoc).filter((p) => p.visible === true);
  if (!isMore) {
    state.products = items;
    state.productsById = new Map(items.map((p) => [p.id, p]));
  } else {
    for (const item of items) { if (!state.productsById.has(item.id)) state.products.push(item); state.productsById.set(item.id, item); }
  }
  state.lastDoc = docs.length > 0 ? docs[docs.length - 1] : state.lastDoc;
  state.hasMore = docs.length === PAGE_SIZE;
}

async function loadInitialStore() {
  $("skeletonGrid").classList.remove("hidden");
  for (const id of ["errorState", "emptyState", "productGrid", "catalogResultsMeta", "loadMoreWrap"]) $(id).classList.add("hidden");
  try {
    state.storeProfilePromise = fetchStoreProfile();
    await Promise.all([state.storeProfilePromise, loadCatalogPage(false)]);
    await reconcileCartFromCatalog();
    $("skeletonGrid").classList.add("hidden"); renderCategories(); refreshCartViews();
  } catch (err) {
    $("skeletonGrid").classList.add("hidden"); $("errorState").classList.remove("hidden");
    const detail = formatErrorDetail(err);
    $("techText").textContent = detail; $("techDetails").classList.toggle("hidden", !detail);
  }
}

async function loadMoreProducts() {
  if (state.loadingMore || !state.hasMore) return;
  state.loadingMore = true; $("loadMoreErrorBox").classList.add("hidden"); renderProducts();
  try {
    await loadCatalogPage(true); await reconcileCartFromCatalog(); renderCategories(); refreshCartViews();
  } catch (err) {
    showBoxError("loadMoreErrorBox", "loadMoreErrorMsg", "loadMoreTechDetails", "loadMoreTechText", t("loadingErrorMore"), err);
  } finally { state.loadingMore = false; renderProducts(); }
}

function syncBodyScrollLock() {
  const cartOpen = !$("cartBackdrop").classList.contains("hidden");
  const photoOpen = !$("photoPreviewBackdrop").classList.contains("hidden");
  document.body.style.overflow = (cartOpen || photoOpen) ? "hidden" : "";
}

const setCartOpen = (open) => {
  if (!open) clearCartError();
  $("cartBackdrop").classList.toggle("hidden", !open);
  syncBodyScrollLock();
};

function renderPhotoPreviewModal(product) {
  const safeImgUrl = sanitizeProductImageUrl(product?.imageUrl);
  if (!product || !safeImgUrl) { closePhotoPreview(); return; }
  const activeOption = getActiveOption(product);
  const name = getLocalizedProductName(product);
  const effectiveMrp = activeOption.isBase ? (product.mrp || 0) : roundMoney((product.mrp || 0) * activeOption.qty);
  const savings = effectiveMrp > activeOption.price ? roundMoney(effectiveMrp - activeOption.price) : 0;

  $("photoPreviewName").textContent = name;
  const catEl = $("photoPreviewCategory");
  catEl.textContent = product.category || "";
  catEl.classList.toggle("hidden", !product.category);

  const imgEl = $("photoPreviewImg");
  imgEl.src = safeImgUrl;
  imgEl.alt = name;
  $("closePhotoPreviewBtn").setAttribute("aria-label", t("closePhotoLabel"));

  $("photoPreviewPrice").textContent = fmtMoney(activeOption.price);
  $("photoPreviewUnit").textContent = `/ ${activeOption.unit}`;
  const mrpEl = $("photoPreviewMrp");
  mrpEl.textContent = fmtMoney(effectiveMrp);
  mrpEl.classList.toggle("hidden", !(savings > 0));

  const saveEl = $("photoPreviewSaveBadge");
  saveEl.textContent = savings > 0 ? `${t("savePrefix")} ${fmtMoney(savings, Number.isInteger(savings) ? 0 : 2)}` : "";
  saveEl.classList.toggle("hidden", !(savings > 0));
}

function openPhotoPreview(product) {
  const safeImgUrl = sanitizeProductImageUrl(product?.imageUrl);
  if (!product || !safeImgUrl) return;
  state.previewProductId = product.id;
  renderPhotoPreviewModal(product);
  $("photoPreviewBackdrop").classList.remove("hidden");
  syncBodyScrollLock();
}

function closePhotoPreview() {
  state.previewProductId = null;
  $("photoPreviewBackdrop").classList.add("hidden");
  $("photoPreviewImg").removeAttribute("src");
  syncBodyScrollLock();
}

const checkoutController = createCheckoutController({
  getLang: () => state.lang,
  getCart: () => state.cart,
  getStoreSettings: () => ({ onlineOrderingEnabled: state.store.onlineOrderingEnabled, homeDeliveryEnabled: state.store.homeDeliveryEnabled }),
  getUser: () => authController.getUser(),
  onCartUpdated: (nextCart, freshById, checkedIds) => {
    state.cart = nextCart;
    if (Array.isArray(checkedIds) && freshById instanceof Map) {
      for (const pid of checkedIds) {
        const fresh = freshById.get(pid);
        if (fresh && fresh.visible === true) {
          state.productsById.set(pid, fresh);
          const idx = state.products.findIndex((p) => p.id === pid);
          if (idx >= 0) state.products[idx] = fresh;
        } else {
          state.productsById.delete(pid);
          state.products = state.products.filter((p) => p.id !== pid);
        }
      }
      renderCategories();
    }
    if (nextCart.length === 0) state.lineNoticeByKey.clear();
    refreshCartViews();
  },
  onToast: showToast
});

async function resumePendingCheckoutIfNeeded() {
  let pending = "";
  try { pending = sessionStorage.getItem(PENDING_CHECKOUT_KEY) || ""; if (pending) sessionStorage.removeItem(PENDING_CHECKOUT_KEY); } catch { /* ignore */ }
  if (pending !== "checkout") return;
  try {
    if (state.storeProfilePromise) await state.storeProfilePromise;
    if (state.cart.length > 0 && state.store.onlineOrderingEnabled) { setCartOpen(false); await checkoutController.open(); }
  } catch (err) { showActionError(t("checkoutOpenError"), err); }
}

const authController = createAuthUiController({
  getLang: () => state.lang,
  onBeforeRedirect: (intent) => { try { sessionStorage.setItem(PENDING_CHECKOUT_KEY, intent); } catch { /* ignore */ } },
  onAuthChanged: (user) => { if (user) void resumePendingCheckoutIfNeeded(); },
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
  } catch (err) { showCartError(t("checkoutOpenError"), err); }
}

function initEvents() {
  for (const [id, lang] of [["langEnBtn", "en"], ["langBnBtn", "bn"]]) {
    $(id).addEventListener("click", safeAction(() => {
      state.lang = lang; saveLang(lang);
      renderStaticI18n(); renderCategories(); refreshCartViews(); authController.refreshI18n(); checkoutController.refreshI18n();
      if (state.previewProductId) {
        const previewProd = state.productsById.get(state.previewProductId);
        if (previewProd) renderPhotoPreviewModal(previewProd);
      }
    }));
  }
  $("searchInput").addEventListener("input", safeAction((e) => {
    const val = e.target.value; $("clearSearchBtn").classList.toggle("hidden", !val);
    clearTimeout(state.searchTimer);
    state.searchTimer = setTimeout(() => { state.searchText = val; renderProducts(); }, SEARCH_DEBOUNCE_MS);
  }));
  const resetSearch = (clearCat) => {
    $("searchInput").value = ""; $("clearSearchBtn").classList.add("hidden"); state.searchText = "";
    if (clearCat) { state.selectedCategory = "ALL"; renderCategories(); }
    renderProducts();
  };
  $("clearSearchBtn").addEventListener("click", safeAction(() => resetSearch(false)));
  $("resetFiltersBtn").addEventListener("click", safeAction(() => resetSearch(true)));
  $("closeActionErrorBtn").addEventListener("click", safeAction(clearActionError));
  $("retryBtn").addEventListener("click", safeAction(() => loadInitialStore()));
  $("loadMoreBtn").addEventListener("click", safeAction(() => loadMoreProducts()));
  $("openCartBtn").addEventListener("click", safeAction(() => { renderCartDrawer(); setCartOpen(true); }));
  $("closeCartBtn").addEventListener("click", safeAction(() => setCartOpen(false)));
  $("cartBackdrop").addEventListener("click", (e) => { if (e.target === $("cartBackdrop")) setCartOpen(false); });
  $("closePhotoPreviewBtn").addEventListener("click", safeAction(() => closePhotoPreview()));
  $("photoPreviewBackdrop").addEventListener("click", (e) => { if (e.target === $("photoPreviewBackdrop")) closePhotoPreview(); });
  $("checkoutBtn").addEventListener("click", safeAction(() => handleCheckoutButtonClick(), "checkoutOpenError"));
  document.addEventListener("keydown", (e) => {
    if (e.key !== "Escape") return;
    if (!$("photoPreviewBackdrop").classList.contains("hidden")) { closePhotoPreview(); return; }
    if (!$("cartBackdrop").classList.contains("hidden")) setCartOpen(false);
  });
}

let lastCatalogRefreshMs = Date.now();
let quietRefreshInFlight = false;

async function refreshCatalogOnFocus() {
  if (quietRefreshInFlight || state.loadingMore) return;
  if (state.products.length > PAGE_SIZE) return;
  const now = Date.now();
  if (now - lastCatalogRefreshMs < 3000) return;
  quietRefreshInFlight = true;
  try {
    await Promise.all([fetchStoreProfile(), loadCatalogPage(false)]);
    await reconcileCartFromCatalog();
    lastCatalogRefreshMs = Date.now();
    $("skeletonGrid").classList.add("hidden");
    $("errorState").classList.add("hidden");
    renderCategories();
    refreshCartViews();
    if (state.previewProductId) {
      const updatedPreview = state.productsById.get(state.previewProductId);
      if (updatedPreview) renderPhotoPreviewModal(updatedPreview);
    }
  } catch { /* keep current rendered catalog if background refresh fails */ }
  finally { quietRefreshInFlight = false; }
}

async function bootApp() {
  renderStaticI18n(); renderHeader(); renderCartDrawer(); initEvents();
  authController.refreshI18n(); checkoutController.refreshI18n();
  const [authInit] = await Promise.all([initAuthSession(), loadInitialStore()]);
  lastCatalogRefreshMs = Date.now();
  if (authInit?.redirectError) showActionError(authController.getSignInErrorLabel(), authInit.redirectError);
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") void refreshCatalogOnFocus();
  });
  window.addEventListener("pageshow", (e) => {
    if (e.persisted) void refreshCatalogOnFocus();
  });
}

void bootApp();
