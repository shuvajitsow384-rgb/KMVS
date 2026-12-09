import test from "node:test";
import assert from "node:assert/strict";
import {
  calculateWebDeliveryPricing,
  computeNearestRupeeRoundOffPaise,
  extractDeliverySettings,
  formatPaiseCleanNumber,
  resolveTrackOrderBillSummary
} from "./delivery-pricing.js";

const DEFAULT_SETTINGS = {
  deliveryChargeEnabled: true,
  deliveryChargePaise: 2000, // Rs 20
  freeDeliveryAbovePaise: 50000 // Rs 500
};

test("delivery under threshold charges configured delivery fee and computes exact hint gap", () => {
  const res = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 35000, // Rs 350
    orderType: "DELIVERY",
    deliverySettings: DEFAULT_SETTINGS
  });
  assert.equal(res.deliveryChargePaise, 2000);
  assert.equal(res.freeDeliveryApplied, false);
  assert.equal(res.freeDeliveryThresholdPaise, 50000);
  assert.equal(res.amountNeededForFreeDeliveryPaise, 15000); // Rs 150 more
  assert.equal(res.roundOffPaise, 0);
  assert.equal(res.totalPaise, 37000);
  assert.equal(formatPaiseCleanNumber(res.amountNeededForFreeDeliveryPaise), "150");
});

test("delivery at exact threshold qualifies for free delivery and hides hint", () => {
  const res = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 50000, // Rs 500
    orderType: "DELIVERY",
    deliverySettings: DEFAULT_SETTINGS
  });
  assert.equal(res.deliveryChargePaise, 0);
  assert.equal(res.freeDeliveryApplied, true);
  assert.equal(res.amountNeededForFreeDeliveryPaise, 0);
  assert.equal(res.totalPaise, 50000);
});

test("delivery above threshold qualifies for free delivery and hides hint", () => {
  const res = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 75000, // Rs 750
    orderType: "DELIVERY",
    deliverySettings: DEFAULT_SETTINGS
  });
  assert.equal(res.deliveryChargePaise, 0);
  assert.equal(res.freeDeliveryApplied, true);
  assert.equal(res.amountNeededForFreeDeliveryPaise, 0);
  assert.equal(res.totalPaise, 75000);
});

test("threshold 0 means never free and hides free-delivery hint", () => {
  const res = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 99900,
    orderType: "DELIVERY",
    deliverySettings: {
      deliveryChargeEnabled: true,
      deliveryChargePaise: 2500,
      freeDeliveryAbovePaise: 0
    }
  });
  assert.equal(res.deliveryChargePaise, 2500);
  assert.equal(res.freeDeliveryApplied, false);
  assert.equal(res.amountNeededForFreeDeliveryPaise, 0);
  assert.equal(res.totalPaise, 102400);
});

test("pickup always has 0 delivery charge even when enabled and under threshold", () => {
  const res = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 12000,
    orderType: "PICKUP",
    deliverySettings: DEFAULT_SETTINGS
  });
  assert.equal(res.isDelivery, false);
  assert.equal(res.deliveryChargePaise, 0);
  assert.equal(res.freeDeliveryApplied, false);
  assert.equal(res.amountNeededForFreeDeliveryPaise, 0);
  assert.equal(res.totalPaise, 12000);
});

test("disabled delivery charge always results in 0 charge", () => {
  const res = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 20000,
    orderType: "DELIVERY",
    deliverySettings: {
      deliveryChargeEnabled: false,
      deliveryChargePaise: 2000,
      freeDeliveryAbovePaise: 50000
    }
  });
  assert.equal(res.deliveryChargeEnabled, false);
  assert.equal(res.deliveryChargePaise, 0);
  assert.equal(res.freeDeliveryApplied, false);
  assert.equal(res.amountNeededForFreeDeliveryPaise, 0);
  assert.equal(res.totalPaise, 20000);
});

test("missing or empty delivery settings safely default to 0 charge", () => {
  for (const missing of [null, undefined, {}, { storeName: "KMVS" }]) {
    const extracted = extractDeliverySettings(missing);
    assert.equal(extracted.deliveryChargeEnabled, false);
    assert.equal(extracted.deliveryChargePaise, 0);
    assert.equal(extracted.freeDeliveryAbovePaise, 0);

    const res = calculateWebDeliveryPricing({
      itemsSubtotalPaise: 25000,
      orderType: "DELIVERY",
      deliverySettings: missing
    });
    assert.equal(res.deliveryChargePaise, 0);
    assert.equal(res.totalPaise, 25000);
  }
});

test("nearest rupee round-off in integer paise handles down, half-up, and exact rupee", () => {
  assert.equal(computeNearestRupeeRoundOffPaise(10000), 0);
  assert.equal(computeNearestRupeeRoundOffPaise(10003), -3);
  assert.equal(computeNearestRupeeRoundOffPaise(10049), -49);
  assert.equal(computeNearestRupeeRoundOffPaise(10050), 50);
  assert.equal(computeNearestRupeeRoundOffPaise(10097), 3);

  const resDown = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 32503, // Rs 325.03 + Rs 20 = Rs 345.03 -> round off -0.03 -> Rs 345.00
    orderType: "DELIVERY",
    deliverySettings: DEFAULT_SETTINGS
  });
  assert.equal(resDown.beforeRoundOffPaise, 34503);
  assert.equal(resDown.roundOffPaise, -3);
  assert.equal(resDown.totalPaise, 34500);

  const resUp = calculateWebDeliveryPricing({
    itemsSubtotalPaise: 32560, // Rs 325.60 + Rs 20 = Rs 345.60 -> round off +0.40 -> Rs 346.00
    orderType: "DELIVERY",
    deliverySettings: DEFAULT_SETTINGS
  });
  assert.equal(resUp.beforeRoundOffPaise, 34560);
  assert.equal(resUp.roundOffPaise, 40);
  assert.equal(resUp.totalPaise, 34600);
});

test("track page renders legacy orders without delivery or round-off fields identically to before", () => {
  const legacyOrder = {
    orderNumber: "KM-260101-OLD01",
    orderType: "DELIVERY",
    totalAmount: 420.5,
    status: "CONFIRMED"
  };
  const summary = resolveTrackOrderBillSummary(legacyOrder);
  assert.equal(summary.itemsSubtotalPaise, 42050);
  assert.equal(summary.deliveryChargePaise, 0);
  assert.equal(summary.freeDeliveryApplied, false);
  assert.equal(summary.roundOffPaise, 0);
  assert.equal(summary.hasDeliveryLine, false);
  assert.equal(summary.hasRoundOffLine, false);
  assert.equal(summary.showBreakdownBox, false);
  assert.equal(summary.payablePaise, 42050);
});

test("track page shows delivery charge, green Free badge, and round-off for new orders and hides 0 delivery for pickup", () => {
  const deliveryPaid = resolveTrackOrderBillSummary({
    orderType: "DELIVERY",
    itemsSubtotalPaise: 32503,
    deliveryChargePaise: 2000,
    freeDeliveryApplied: false,
    roundOffPaise: -3,
    totalPaise: 34500
  });
  assert.equal(deliveryPaid.showBreakdownBox, true);
  assert.equal(deliveryPaid.hasDeliveryLine, true);
  assert.equal(deliveryPaid.freeDeliveryApplied, false);
  assert.equal(deliveryPaid.deliveryChargePaise, 2000);
  assert.equal(deliveryPaid.hasRoundOffLine, true);
  assert.equal(deliveryPaid.roundOffPaise, -3);
  assert.equal(deliveryPaid.payablePaise, 34500);

  const deliveryFree = resolveTrackOrderBillSummary({
    orderType: "DELIVERY",
    itemsSubtotalPaise: 55000,
    deliveryChargePaise: 0,
    freeDeliveryApplied: true,
    roundOffPaise: 0,
    totalPaise: 55000
  });
  assert.equal(deliveryFree.showBreakdownBox, true);
  assert.equal(deliveryFree.hasDeliveryLine, true);
  assert.equal(deliveryFree.freeDeliveryApplied, true);
  assert.equal(deliveryFree.hasRoundOffLine, false);
  assert.equal(deliveryFree.payablePaise, 55000);

  const pickupOrder = resolveTrackOrderBillSummary({
    orderType: "PICKUP",
    itemsSubtotalPaise: 12000,
    deliveryChargePaise: 0,
    freeDeliveryApplied: false,
    roundOffPaise: 0,
    totalPaise: 12000
  });
  assert.equal(pickupOrder.hasDeliveryLine, false);
  assert.equal(pickupOrder.hasRoundOffLine, false);
  assert.equal(pickupOrder.showBreakdownBox, false);
  assert.equal(pickupOrder.payablePaise, 12000);
});
