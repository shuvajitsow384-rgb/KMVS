package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SalesHistoryDetailHelpersTest {

    @Test
    fun calculateBillRoundOff_positiveOnePaisaAdjustment() {
        val roundOff = SalesHistoryHelper.calculateBillRoundOff(
            grossSubtotal = 137.99,
            discount = 0.0,
            finalBillAmount = 138.00
        )
        assertEquals(0.01, roundOff, 0.0001)
        assertEquals("+₹0.01", SalesHistoryHelper.formatSignedRoundOff(roundOff))
    }

    @Test
    fun calculateBillRoundOff_negativeAdjustmentAfterDiscount() {
        val roundOff = SalesHistoryHelper.calculateBillRoundOff(
            grossSubtotal = 150.25,
            discount = 10.00,
            finalBillAmount = 140.00
        )
        assertEquals(-0.25, roundOff, 0.0001)
        assertEquals("-₹0.25", SalesHistoryHelper.formatSignedRoundOff(roundOff))
    }

    @Test
    fun calculateBillRoundOff_exactMatchReturnsZero() {
        val roundOff = SalesHistoryHelper.calculateBillRoundOff(
            grossSubtotal = 138.00,
            discount = 8.00,
            finalBillAmount = 130.00
        )
        assertEquals(0.0, roundOff, 0.0001)
    }

    @Test
    fun formatItemQuantityWithReadableWeight_appendsReadableWeightOnlyWhenHelpful() {
        assertEquals("3.57 kg (3 kg 570 g)", SalesHistoryHelper.formatItemQuantityWithReadableWeight(3.57, "kg"))
        assertEquals("0.5 kg (500 g)", SalesHistoryHelper.formatItemQuantityWithReadableWeight(0.5, "kg"))
        assertEquals("2 kg", SalesHistoryHelper.formatItemQuantityWithReadableWeight(2.0, "kg"))
        assertEquals("1.25 ltr (1 L 250 ml)", SalesHistoryHelper.formatItemQuantityWithReadableWeight(1.25, "ltr"))
        assertEquals("1 piece", SalesHistoryHelper.formatItemQuantityWithReadableWeight(1.0, "piece"))
        assertEquals("1500 gm (1 kg 500 g)", SalesHistoryHelper.formatItemQuantityWithReadableWeight(1500.0, "gm"))
    }
}
