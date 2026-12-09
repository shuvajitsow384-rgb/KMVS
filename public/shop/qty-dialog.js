/**
 * POS-style Add-Item Quantity & Weight Dialog controller for loose items
 * (kg / g / litre / ml) and multi-unit products (e.g. piece / packet).
 * Uses integer grams/millilitres internally to prevent float drift.
 */

import {
  SHOP_STRINGS as STRINGS,
  computeLoosePriceFromSmallInt,
  computeSmallIntFromRupees,
  formatLooseQtyFromSmallInt,
  fromSmallIntUnits,
  getDialogLoosePresets,
  getLooseUnitMeta,
  getPurchaseOptions,
  makeLineKey,
  resolveEffectiveLimits,
  roundMoney,
  toBnDigits,
  toSmallIntUnits
} from "/shop/cart.js";

const QUICK_AMOUNT_PRESETS = [10, 20, 50, 100, 200, 500];
const QUICK_DISCRETE_PRESETS = [1, 2, 3, 5, 10];

export function createQuantityDialogController({ getLang, getCart, onConfirm, onClose }) {
  const $ = (id) => document.getElementById(id);
  const t = (key) => (STRINGS[key] ? STRINGS[key][getLang() === "bn" ? 1 : 0] : key);
  const fmtDigits = (v) => (getLang() === "bn" ? toBnDigits(v) : String(v));
  const fmtMoney = (amt) => `₹${fmtDigits((Number.isFinite(amt) ? Math.max(0, amt) : 0).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 }))}`;

  const modal = {
    open: false,
    product: null,
    selectedUnit: "",
    editingLineKey: "", // non-empty when opened from an existing cart line
    activeTab: "PRESETS", // PRESETS | EXACT | AMOUNT
    exactUnitMode: "SMALL", // SMALL (g/ml) | LARGE (kg/litre)
    smallInt: 500, // exact integer grams/ml for loose items
    exactInputText: "500",
    amountInputText: "",
    discreteQty: 1
  };

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function getActiveOption() {
    if (!modal.product) return null;
    const options = getPurchaseOptions(modal.product);
    return options.find((o) => o.unit.toLowerCase() === modal.selectedUnit.toLowerCase()) || options[0];
  }

  function getOptionLimits(option) {
    const cart = getCart();
    // Exclude the line being edited (even if user switched units in the dialog)
    const filteredCart = modal.editingLineKey
      ? cart.filter((l) => l.lineKey !== modal.editingLineKey)
      : cart;
    return resolveEffectiveLimits(filteredCart, modal.product, option);
  }

  function getExistingCartLineForOption(productId, unit) {
    const key = makeLineKey(productId, unit);
    return getCart().find((l) => l.lineKey === key) || null;
  }

  function formatStockDisplay(product, option, limits) {
    const lang = getLang();
    const looseMeta = option.isBase ? getLooseUnitMeta(option.unit) : { isLoose: false };
    if (looseMeta.isLoose) {
      const stockSmallInt = toSmallIntUnits(limits.remainingStockBase, product.unit);
      if (looseMeta.baseIsSmall) {
        return formatLooseQtyFromSmallInt(stockSmallInt, product.unit, lang);
      }
      const kgStr = String(limits.remainingStockBase);
      const unitLabel = lang === "bn" ? looseMeta.largeLabelBn : looseMeta.largeUnit;
      return `${fmtDigits(kgStr)} ${unitLabel}`;
    }
    return `${fmtDigits(limits.maxStockUnits)} ${option.unit}`;
  }

  function formatRateDisplay(option) {
    const lang = getLang();
    const looseMeta = option.isBase ? getLooseUnitMeta(option.unit) : { isLoose: false };
    const unitLabel = looseMeta.isLoose
      ? (looseMeta.baseIsSmall
        ? (lang === "bn" ? looseMeta.smallLabelBn : looseMeta.smallUnit)
        : (lang === "bn" ? looseMeta.largeLabelBn : looseMeta.largeUnit))
      : option.unit;
    return `${t("qtyDialogRatePrefix")} ${fmtMoney(option.price)} / ${unitLabel}`;
  }

  function syncExactInputFromSmallInt(unit) {
    const meta = getLooseUnitMeta(unit);
    if (!meta.isLoose) return;
    if (modal.exactUnitMode === "SMALL") {
      modal.exactInputText = modal.smallInt > 0 ? String(modal.smallInt) : "";
    } else {
      const largeVal = modal.smallInt / 1000;
      modal.exactInputText = modal.smallInt > 0 ? String(largeVal) : "";
    }
    const input = $("qtyExactInput");
    if (input && document.activeElement !== input) {
      input.value = modal.exactInputText;
    }
  }

  function syncAmountInputFromSmallInt(unit, price) {
    const computed = computeLoosePriceFromSmallInt(modal.smallInt, unit, price);
    modal.amountInputText = computed > 0
      ? (Number.isInteger(computed) ? String(computed) : computed.toFixed(2))
      : "";
    const input = $("qtyAmountInput");
    if (input && document.activeElement !== input) {
      input.value = modal.amountInputText;
    }
  }

  function resolveCurrentSelection() {
    const option = getActiveOption();
    if (!option || !modal.product) {
      return { valid: false, qtyInBase: 0, price: 0, errorMsg: t("qtyDialogInvalidQty") };
    }
    const limits = getOptionLimits(option);
    const looseMeta = option.isBase ? getLooseUnitMeta(option.unit) : { isLoose: false };
    const lang = getLang();

    if (looseMeta.isLoose) {
      let selectedSmallInt = modal.smallInt;
      if (modal.activeTab === "AMOUNT") {
        const rupees = Number.parseFloat(modal.amountInputText);
        selectedSmallInt = Number.isFinite(rupees) && rupees > 0
          ? computeSmallIntFromRupees(rupees, option.unit, option.price)
          : 0;
      }

      const maxStockSmallInt = toSmallIntUnits(limits.maxStockUnits, option.unit);
      const maxOrderSmallInt = toSmallIntUnits(limits.maxOrderUnits, option.unit);
      const qtyInBase = fromSmallIntUnits(selectedSmallInt, option.unit);
      const price = computeLoosePriceFromSmallInt(selectedSmallInt, option.unit, option.price);

      if (selectedSmallInt <= 0) {
        return {
          valid: false,
          option,
          limits,
          looseMeta,
          smallInt: 0,
          qtyInBase: 0,
          price: 0,
          errorMsg: t("qtyDialogInvalidQty")
        };
      }
      if (selectedSmallInt > maxStockSmallInt) {
        const stockStr = formatLooseQtyFromSmallInt(maxStockSmallInt, option.unit, lang);
        return {
          valid: false,
          option,
          limits,
          looseMeta,
          smallInt: selectedSmallInt,
          qtyInBase,
          price,
          errorMsg: t("qtyDialogOverStock").replace("{stock}", stockStr)
        };
      }
      if (selectedSmallInt > maxOrderSmallInt) {
        const maxStr = formatLooseQtyFromSmallInt(maxOrderSmallInt, option.unit, lang);
        return {
          valid: false,
          option,
          limits,
          looseMeta,
          smallInt: selectedSmallInt,
          qtyInBase,
          price,
          errorMsg: t("qtyDialogOverMax").replace("{max}", maxStr)
        };
      }
      return {
        valid: true,
        option,
        limits,
        looseMeta,
        smallInt: selectedSmallInt,
        qtyInBase,
        price,
        errorMsg: ""
      };
    }

    // Discrete unit (piece / packet / box / Bag)
    const qty = Math.round(Number(modal.discreteQty) || 0);
    const price = roundMoney(qty * option.price);
    if (qty <= 0) {
      return {
        valid: false,
        option,
        limits,
        looseMeta,
        smallInt: 0,
        qtyInBase: 0,
        price: 0,
        errorMsg: t("qtyDialogInvalidQty")
      };
    }
    if (qty > limits.maxStockUnits) {
      return {
        valid: false,
        option,
        limits,
        looseMeta,
        smallInt: qty,
        qtyInBase: qty,
        price,
        errorMsg: t("qtyDialogOverStock").replace("{stock}", `${fmtDigits(limits.maxStockUnits)} ${option.unit}`)
      };
    }
    if (qty > limits.maxOrderUnits) {
      return {
        valid: false,
        option,
        limits,
        looseMeta,
        smallInt: qty,
        qtyInBase: qty,
        price,
        errorMsg: t("qtyDialogOverMax").replace("{max}", `${fmtDigits(limits.maxOrderUnits)} ${option.unit}`)
      };
    }
    return {
      valid: true,
      option,
      limits,
      looseMeta,
      smallInt: qty,
      qtyInBase: qty,
      price,
      errorMsg: ""
    };
  }

  function render() {
    if (!modal.open || !modal.product) return;
    const product = modal.product;
    const lang = getLang();
    const options = getPurchaseOptions(product);
    const sel = resolveCurrentSelection();
    const option = sel.option;
    const limits = sel.limits;
    const looseMeta = sel.looseMeta;

    const prodName = lang === "bn" ? (product.nameBn || product.nameEn) : (product.nameEn || product.nameBn);
    $("qtyModalTitle").textContent = prodName || product.id;
    $("qtyModalRate").textContent = formatRateDisplay(option);
    $("qtyModalStock").textContent = `${t("qtyDialogStockPrefix")} ${formatStockDisplay(product, option, limits)}`;

    // Unit selector (for products with 2+ sale units)
    const unitSection = $("qtyModalUnitSection");
    if (options.length > 1) {
      unitSection.classList.remove("hidden");
      $("qtyModalUnitLabel").textContent = t("qtyDialogUnitLabel");
      const chipsWrap = $("qtyModalUnitChips");
      chipsWrap.replaceChildren();
      for (const opt of options) {
        const active = opt.unit.toLowerCase() === option.unit.toLowerCase();
        const btn = el("button", `qty-unit-chip${active ? " active" : ""}`);
        btn.type = "button";
        btn.setAttribute("role", "radio");
        btn.setAttribute("aria-checked", String(active));
        btn.append(
          el("span", "qty-unit-chip-name", opt.unit),
          el("span", "qty-unit-chip-price", fmtMoney(opt.price))
        );
        btn.addEventListener("click", () => {
          if (modal.selectedUnit.toLowerCase() === opt.unit.toLowerCase()) return;
          selectUnit(opt.unit);
        });
        chipsWrap.appendChild(btn);
      }
    } else {
      unitSection.classList.add("hidden");
    }

    // Toggle loose vs discrete panels
    $("qtyModalLooseWrap").classList.toggle("hidden", !looseMeta.isLoose);
    $("qtyModalDiscreteWrap").classList.toggle("hidden", looseMeta.isLoose);

    if (looseMeta.isLoose) {
      // Tab labels & active states
      $("qtyTabPresetsBtn").textContent = t("qtyDialogTabPresets");
      $("qtyTabExactBtn").textContent = t("qtyDialogTabExact");
      $("qtyTabAmountBtn").textContent = t("qtyDialogTabAmount");

      const tabMap = [
        ["PRESETS", "qtyTabPresetsBtn", "qtyTabPanelPresets"],
        ["EXACT", "qtyTabExactBtn", "qtyTabPanelExact"],
        ["AMOUNT", "qtyTabAmountBtn", "qtyTabPanelAmount"]
      ];
      for (const [key, btnId, panelId] of tabMap) {
        const isActive = modal.activeTab === key;
        $(btnId).classList.toggle("active", isActive);
        $(btnId).setAttribute("aria-selected", String(isActive));
        $(panelId).classList.toggle("hidden", !isActive);
      }

      // Tab 1: Quick Presets (100g, 250g, 500g, 1kg, 2kg, 5kg)
      const maxAllowedSmall = toSmallIntUnits(limits.maxAllowedUnits, option.unit);
      const presetGrid = $("qtyPresetGrid");
      presetGrid.replaceChildren();
      for (const preset of getDialogLoosePresets(option.unit)) {
        const disabled = preset.intSmall > maxAllowedSmall;
        const selected = !disabled && sel.smallInt === preset.intSmall;
        const presetPrice = computeLoosePriceFromSmallInt(preset.intSmall, option.unit, option.price);
        const btn = el("button", `qty-preset-card${selected ? " active" : ""}`);
        btn.type = "button";
        btn.disabled = disabled;
        btn.append(
          el("span", "qty-preset-weight", lang === "bn" ? preset.labelBn : preset.labelEn),
          el("span", "qty-preset-price", fmtMoney(presetPrice))
        );
        btn.addEventListener("click", () => {
          modal.smallInt = preset.intSmall;
          modal.exactUnitMode = preset.intSmall < 1000 ? "SMALL" : "LARGE";
          syncExactInputFromSmallInt(option.unit);
          syncAmountInputFromSmallInt(option.unit, option.price);
          render();
        });
        presetGrid.appendChild(btn);
      }

      // Tab 2: Exact Qty / Weight
      $("qtyExactLabel").textContent = looseMeta.kind === "volume"
        ? t("qtyDialogExactVolumeHint")
        : t("qtyDialogExactWeightHint");
      const smallBtn = $("qtyExactUnitSmallBtn");
      const largeBtn = $("qtyExactUnitLargeBtn");
      smallBtn.textContent = lang === "bn" ? looseMeta.smallLabelBn : looseMeta.smallUnit;
      largeBtn.textContent = lang === "bn" ? looseMeta.largeLabelBn : looseMeta.largeUnit;
      smallBtn.classList.toggle("active", modal.exactUnitMode === "SMALL");
      largeBtn.classList.toggle("active", modal.exactUnitMode === "LARGE");

      const exactInput = $("qtyExactInput");
      if (document.activeElement !== exactInput) {
        exactInput.value = modal.exactInputText;
      }

      // Tab 3: Buy by Amount (₹)
      $("qtyAmountLabel").textContent = t("qtyDialogAmountHint");
      const amountInput = $("qtyAmountInput");
      if (document.activeElement !== amountInput) {
        amountInput.value = modal.amountInputText;
      }
      const quickAmtRow = $("qtyAmountQuickRow");
      quickAmtRow.replaceChildren();
      for (const amt of QUICK_AMOUNT_PRESETS) {
        const reqSmall = computeSmallIntFromRupees(amt, option.unit, option.price);
        const disabled = reqSmall <= 0 || reqSmall > maxAllowedSmall;
        const active = !disabled && Math.abs((Number.parseFloat(modal.amountInputText) || 0) - amt) < 0.001;
        const pill = el("button", `qty-quick-pill${active ? " active" : ""}`, `₹${fmtDigits(amt)}`);
        pill.type = "button";
        pill.disabled = disabled;
        pill.addEventListener("click", () => {
          modal.amountInputText = String(amt);
          modal.smallInt = reqSmall;
          $("qtyAmountInput").value = modal.amountInputText;
          render();
        });
        quickAmtRow.appendChild(pill);
      }
      const amtHint = $("qtyAmountComputedHint");
      if (modal.activeTab === "AMOUNT" && sel.smallInt > 0) {
        const formatted = formatLooseQtyFromSmallInt(sel.smallInt, option.unit, lang);
        amtHint.textContent = t("qtyDialogAmountComputed").replace("{qty}", formatted);
        amtHint.classList.remove("hidden");
      } else {
        amtHint.classList.add("hidden");
      }
    } else {
      // Discrete multi-unit panel
      $("qtyDiscreteLabel").textContent = t("qtyDialogQuantityLabel");
      const discInput = $("qtyDiscreteInput");
      if (document.activeElement !== discInput) {
        discInput.value = modal.discreteQty > 0 ? String(modal.discreteQty) : "";
      }
      $("qtyDiscreteMinusBtn").disabled = modal.discreteQty <= 1;
      $("qtyDiscretePlusBtn").disabled = modal.discreteQty >= limits.maxAllowedUnits;

      const discQuickRow = $("qtyDiscreteQuickRow");
      discQuickRow.replaceChildren();
      for (const count of QUICK_DISCRETE_PRESETS) {
        const disabled = count > limits.maxAllowedUnits;
        const active = !disabled && modal.discreteQty === count;
        const pill = el("button", `qty-quick-pill${active ? " active" : ""}`, `${fmtDigits(count)} ${option.unit}`);
        pill.type = "button";
        pill.disabled = disabled;
        pill.addEventListener("click", () => {
          modal.discreteQty = count;
          $("qtyDiscreteInput").value = String(count);
          render();
        });
        discQuickRow.appendChild(pill);
      }
    }

    // Error notice
    const errEl = $("qtyModalError");
    if (!sel.valid && sel.errorMsg) {
      errEl.textContent = sel.errorMsg;
      errEl.classList.remove("hidden");
    } else {
      errEl.textContent = "";
      errEl.classList.add("hidden");
    }

    // Summary Box
    $("qtySummaryQtyLabel").textContent = t("qtyDialogSelectedLabel");
    $("qtySummaryPriceLabel").textContent = t("qtyDialogPriceLabel");

    const subEl = $("qtySummarySubValue");
    if (looseMeta.isLoose) {
      $("qtySummaryQtyValue").textContent = sel.smallInt > 0
        ? formatLooseQtyFromSmallInt(sel.smallInt, option.unit, lang)
        : "—";
      if (sel.smallInt > 0 && !looseMeta.baseIsSmall && sel.smallInt < 1000) {
        const kgLabel = lang === "bn" ? looseMeta.largeLabelBn : looseMeta.largeUnit;
        subEl.textContent = `= ${fmtDigits(String(sel.qtyInBase))} ${kgLabel}`;
        subEl.classList.remove("hidden");
      } else {
        subEl.classList.add("hidden");
      }
    } else {
      $("qtySummaryQtyValue").textContent = sel.qtyInBase > 0
        ? `${fmtDigits(sel.qtyInBase)} ${option.unit}`
        : "—";
      if (!option.isBase && option.qty > 1 && sel.qtyInBase > 0) {
        subEl.textContent = `= ${fmtDigits(sel.qtyInBase * option.qty)} ${product.unit}`;
        subEl.classList.remove("hidden");
      } else {
        subEl.classList.add("hidden");
      }
    }
    $("qtySummaryPriceValue").textContent = fmtMoney(sel.price);

    // Footer buttons
    const existingForCurrentUnit = getExistingCartLineForOption(product.id, option.unit);
    const isUpdate = Boolean(modal.editingLineKey || existingForCurrentUnit);
    $("qtyModalCancelBtn").textContent = t("qtyDialogCancel");
    const confirmBtn = $("qtyModalConfirmBtn");
    confirmBtn.textContent = isUpdate ? t("qtyDialogUpdate") : t("qtyDialogAdd");
    confirmBtn.disabled = !sel.valid;
  }

  function selectUnit(unitName) {
    if (!modal.product) return;
    modal.selectedUnit = unitName;
    const option = getActiveOption();
    const limits = getOptionLimits(option);
    const looseMeta = option.isBase ? getLooseUnitMeta(option.unit) : { isLoose: false };
    const existing = getExistingCartLineForOption(modal.product.id, option.unit);

    if (looseMeta.isLoose) {
      const maxAllowedSmall = toSmallIntUnits(limits.maxAllowedUnits, option.unit);
      if (existing && existing.qty > 0) {
        modal.smallInt = toSmallIntUnits(existing.qty, option.unit);
      } else {
        // Default to 500 g/ml if available, else 250, else 100, else max stock
        const preferred = [500, 250, 100, 1000].find((w) => w <= maxAllowedSmall);
        modal.smallInt = preferred || Math.max(0, maxAllowedSmall);
      }
      const presets = getDialogLoosePresets(option.unit);
      const isPresetMatch = presets.some((p) => p.intSmall === modal.smallInt && p.intSmall <= maxAllowedSmall);
      modal.activeTab = existing && !isPresetMatch ? "EXACT" : "PRESETS";
      modal.exactUnitMode = modal.smallInt > 0 && modal.smallInt < 1000 ? "SMALL" : "LARGE";
      syncExactInputFromSmallInt(option.unit);
      syncAmountInputFromSmallInt(option.unit, option.price);
    } else {
      modal.discreteQty = existing && existing.qty > 0
        ? Math.max(1, Math.round(existing.qty))
        : Math.min(1, Math.max(1, limits.maxAllowedUnits));
    }
    render();
  }

  function open(product, initialUnit = "", editingLineKey = "") {
    if (!product || !product.inStock) return;
    modal.product = product;
    modal.editingLineKey = editingLineKey || "";
    modal.open = true;

    const options = getPurchaseOptions(product);
    const preferredUnit = initialUnit
      || (editingLineKey ? (getCart().find((l) => l.lineKey === editingLineKey)?.unit || "") : "")
      || options[0].unit;
    selectUnit(preferredUnit);

    $("qtyModalBackdrop").classList.remove("hidden");
    if (typeof onClose === "function") onClose(true);
  }

  function close() {
    if (!modal.open) return;
    modal.open = false;
    modal.product = null;
    modal.editingLineKey = "";
    $("qtyModalBackdrop").classList.add("hidden");
    if (typeof onClose === "function") onClose(false);
  }

  function switchTab(nextTab) {
    if (!modal.open || !modal.product) return;
    const option = getActiveOption();
    if (!option) return;

    if (modal.activeTab === "AMOUNT" && nextTab !== "AMOUNT") {
      const rupees = Number.parseFloat(modal.amountInputText);
      if (Number.isFinite(rupees) && rupees > 0) {
        modal.smallInt = computeSmallIntFromRupees(rupees, option.unit, option.price);
      }
    }
    modal.activeTab = nextTab;
    if (nextTab === "EXACT") {
      syncExactInputFromSmallInt(option.unit);
      render();
      $("qtyExactInput").focus();
      $("qtyExactInput").select();
      return;
    }
    if (nextTab === "AMOUNT") {
      syncAmountInputFromSmallInt(option.unit, option.price);
      render();
      $("qtyAmountInput").focus();
      $("qtyAmountInput").select();
      return;
    }
    render();
  }

  function bindEvents() {
    $("closeQtyModalBtn")?.addEventListener("click", close);
    $("qtyModalCancelBtn")?.addEventListener("click", close);
    $("qtyModalBackdrop")?.addEventListener("click", (e) => {
      if (e.target === $("qtyModalBackdrop")) close();
    });

    $("qtyTabPresetsBtn")?.addEventListener("click", () => switchTab("PRESETS"));
    $("qtyTabExactBtn")?.addEventListener("click", () => switchTab("EXACT"));
    $("qtyTabAmountBtn")?.addEventListener("click", () => switchTab("AMOUNT"));

    $("qtyExactUnitSmallBtn")?.addEventListener("click", () => {
      if (modal.exactUnitMode === "SMALL") return;
      modal.exactUnitMode = "SMALL";
      const option = getActiveOption();
      if (option) syncExactInputFromSmallInt(option.unit);
      render();
    });
    $("qtyExactUnitLargeBtn")?.addEventListener("click", () => {
      if (modal.exactUnitMode === "LARGE") return;
      modal.exactUnitMode = "LARGE";
      const option = getActiveOption();
      if (option) syncExactInputFromSmallInt(option.unit);
      render();
    });

    $("qtyExactInput")?.addEventListener("input", (e) => {
      modal.exactInputText = e.target.value;
      const val = Number.parseFloat(modal.exactInputText);
      if (!Number.isFinite(val) || val <= 0) {
        modal.smallInt = 0;
      } else if (modal.exactUnitMode === "SMALL") {
        modal.smallInt = Math.round(val);
      } else {
        modal.smallInt = Math.round(val * 1000);
      }
      render();
    });

    $("qtyAmountInput")?.addEventListener("input", (e) => {
      modal.amountInputText = e.target.value;
      const option = getActiveOption();
      const rupees = Number.parseFloat(modal.amountInputText);
      if (option && Number.isFinite(rupees) && rupees > 0) {
        modal.smallInt = computeSmallIntFromRupees(rupees, option.unit, option.price);
      } else {
        modal.smallInt = 0;
      }
      render();
    });

    $("qtyDiscreteMinusBtn")?.addEventListener("click", () => {
      if (modal.discreteQty > 1) {
        modal.discreteQty -= 1;
        $("qtyDiscreteInput").value = String(modal.discreteQty);
        render();
      }
    });
    $("qtyDiscretePlusBtn")?.addEventListener("click", () => {
      const option = getActiveOption();
      if (!option) return;
      const limits = getOptionLimits(option);
      if (modal.discreteQty < limits.maxAllowedUnits) {
        modal.discreteQty += 1;
        $("qtyDiscreteInput").value = String(modal.discreteQty);
        render();
      }
    });
    $("qtyDiscreteInput")?.addEventListener("input", (e) => {
      const parsed = Number.parseInt(e.target.value, 10);
      modal.discreteQty = Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
      render();
    });

    $("qtyModalConfirmBtn")?.addEventListener("click", () => {
      const sel = resolveCurrentSelection();
      if (!sel.valid || !modal.product) {
        render();
        return;
      }
      const product = modal.product;
      const option = sel.option;
      const qtyInBase = sel.qtyInBase;
      const prevLineKey = modal.editingLineKey;
      close();
      if (typeof onConfirm === "function") {
        onConfirm({ product, option, qtyInBase, prevLineKey });
      }
    });

    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape" && modal.open) {
        e.stopPropagation();
        close();
      }
    });
  }

  bindEvents();

  return {
    open,
    close,
    isOpen: () => modal.open,
    refresh: render
  };
}
