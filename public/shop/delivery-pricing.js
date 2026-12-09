/**
 * Pure integer-paise delivery charge, free-delivery threshold, nearest-rupee round-off,
 * and order-tracking bill summary helpers shared by the web checkout & tracking pages.
 *
 * All money values are integer paise (1 Rupee = 100 paise).
 */

export function toSafeNonNegIntPaise(value) {
  const n = Number(value);
  if (!Number.isFinite(n) || n <= 0) return 0;
  return Math.round(n);
}

export function rupeesToPaise(rupees) {
  const n = Number(rupees);
  if (!Number.isFinite(n) || n <= 0) return 0;
  return Math.round(n * 100);
}

/**
 * Extracts delivery charge policy strictly from `store_settings/main_store_profile`.
 * If missing, disabled, or invalid, charge = 0.
 */
export function extractDeliverySettings(docData) {
  if (!docData || typeof docData !== "object") {
    return {
      deliveryChargeEnabled: false,
      deliveryChargePaise: 0,
      freeDeliveryAbovePaise: 0
    };
  }
  const deliveryChargeEnabled = docData.deliveryChargeEnabled === true;
  const deliveryChargePaise = toSafeNonNegIntPaise(docData.deliveryChargePaise);
  const freeDeliveryAbovePaise = toSafeNonNegIntPaise(docData.freeDeliveryAbovePaise);
  return {
    deliveryChargeEnabled,
    deliveryChargePaise,
    freeDeliveryAbovePaise
  };
}

/**
 * Rounds an integer-paise amount to the nearest rupee (100 paise).
 * Exact half-rupee (50 paise) rounds up (+50p). Returns signed integer paise delta.
 */
export function computeNearestRupeeRoundOffPaise(amountPaise) {
  const safe = Math.max(0, Math.round(Number(amountPaise) || 0));
  const rem = safe % 100;
  if (rem === 0) return 0;
  return rem >= 50 ? (100 - rem) : -rem;
}

/**
 * Calculates web checkout delivery charge, free-delivery qualification, hint gap,
 * nearest-rupee round-off, and final payable — strictly in integer paise.
 *
 * Rules:
 * - Applies ONLY when fulfillment = DELIVERY. PICKUP is always 0.
 * - If settings are missing or deliveryChargeEnabled !== true, charge = 0.
 * - Compares itemsSubtotalPaise against freeDeliveryAbovePaise (0 = never free).
 * - Rounds payable (itemsSubtotalPaise + deliveryChargePaise) to nearest rupee.
 */
export function calculateWebDeliveryPricing({
  itemsSubtotalPaise,
  orderType,
  deliverySettings
}) {
  const subtotal = toSafeNonNegIntPaise(itemsSubtotalPaise);
  const isDelivery = String(orderType || "").trim().toUpperCase().includes("DELIV");
  const settings = extractDeliverySettings(deliverySettings);
  const policyEnabled = settings.deliveryChargeEnabled && settings.deliveryChargePaise > 0;
  const thresholdPaise = policyEnabled ? settings.freeDeliveryAbovePaise : 0;

  let deliveryChargePaise = 0;
  let freeDeliveryApplied = false;
  let amountNeededForFreeDeliveryPaise = 0;

  if (isDelivery && policyEnabled && subtotal > 0) {
    if (thresholdPaise > 0 && subtotal >= thresholdPaise) {
      deliveryChargePaise = 0;
      freeDeliveryApplied = true;
      amountNeededForFreeDeliveryPaise = 0;
    } else {
      deliveryChargePaise = settings.deliveryChargePaise;
      freeDeliveryApplied = false;
      amountNeededForFreeDeliveryPaise = thresholdPaise > 0
        ? Math.max(0, thresholdPaise - subtotal)
        : 0;
    }
  }

  const beforeRoundOffPaise = subtotal + deliveryChargePaise;
  const roundOffPaise = computeNearestRupeeRoundOffPaise(beforeRoundOffPaise);
  const totalPaise = Math.max(0, beforeRoundOffPaise + roundOffPaise);

  return {
    itemsSubtotalPaise: subtotal,
    isDelivery,
    deliveryChargeEnabled: policyEnabled,
    configuredDeliveryChargePaise: settings.deliveryChargePaise,
    deliveryChargePaise,
    freeDeliveryApplied,
    freeDeliveryThresholdPaise: thresholdPaise,
    amountNeededForFreeDeliveryPaise,
    beforeRoundOffPaise,
    roundOffPaise,
    totalPaise
  };
}

/**
 * Formats integer paise for human hints (e.g. 5000 -> "50", 5050 -> "50.50").
 */
export function formatPaiseCleanNumber(paise) {
  const safe = toSafeNonNegIntPaise(paise);
  if (safe % 100 === 0) return String(safe / 100);
  return (safe / 100).toFixed(2);
}

/**
 * Resolves bill summary lines for `public/shop/track.html` / `track.js`.
 * Old orders without delivery/round-off fields render identically to before.
 */
export function resolveTrackOrderBillSummary(orderData) {
  const d = orderData && typeof orderData === "object" ? orderData : {};
  const isDelivery = String(d.orderType || "").trim().toUpperCase().includes("DELIV");

  const hasItemsSubtotalField = d.itemsSubtotalPaise !== undefined && d.itemsSubtotalPaise !== null && Number.isFinite(Number(d.itemsSubtotalPaise));
  const hasDeliveryField = d.deliveryChargePaise !== undefined && d.deliveryChargePaise !== null && Number.isFinite(Number(d.deliveryChargePaise));
  const hasFreeDeliveryField = typeof d.freeDeliveryApplied === "boolean";
  const hasRoundOffField = d.roundOffPaise !== undefined && d.roundOffPaise !== null && Number.isFinite(Number(d.roundOffPaise));
  const hasTotalPaiseField = d.totalPaise !== undefined && d.totalPaise !== null && Number.isFinite(Number(d.totalPaise)) && Number(d.totalPaise) > 0;
  const hasDiscountPaiseField = d.discountPaise !== undefined && d.discountPaise !== null && Number.isFinite(Number(d.discountPaise));

  const itemsSubtotalPaise = hasItemsSubtotalField
    ? toSafeNonNegIntPaise(d.itemsSubtotalPaise)
    : rupeesToPaise(d.totalAmount);

  const discountPaise = hasDiscountPaiseField
    ? toSafeNonNegIntPaise(d.discountPaise)
    : rupeesToPaise(d.discountAmount);

  const deliveryChargePaise = hasDeliveryField
    ? toSafeNonNegIntPaise(d.deliveryChargePaise)
    : 0;

  const freeDeliveryApplied = hasFreeDeliveryField && d.freeDeliveryApplied === true && isDelivery && deliveryChargePaise === 0;

  const roundOffPaise = hasRoundOffField
    ? Math.round(Number(d.roundOffPaise))
    : 0;

  const hasDiscount = discountPaise > 0;
  // Hide Delivery line when 0 for pickup (and for legacy orders with no delivery fields)
  const hasDeliveryLine = deliveryChargePaise > 0 || freeDeliveryApplied;
  const hasRoundOffLine = roundOffPaise !== 0;

  let payablePaise;
  if (hasTotalPaiseField) {
    payablePaise = toSafeNonNegIntPaise(d.totalPaise);
  } else if (Number.isFinite(Number(d.finalTotal)) && Number(d.finalTotal) > 0) {
    payablePaise = rupeesToPaise(d.finalTotal);
  } else {
    payablePaise = Math.max(0, itemsSubtotalPaise - discountPaise + deliveryChargePaise + roundOffPaise);
  }

  const showBreakdownBox = hasDiscount || hasDeliveryLine || hasRoundOffLine;

  return {
    isDelivery,
    itemsSubtotalPaise,
    discountPaise,
    deliveryChargePaise,
    freeDeliveryApplied,
    roundOffPaise,
    payablePaise,
    hasDiscount,
    hasDeliveryLine,
    hasRoundOffLine,
    showBreakdownBox
  };
}
