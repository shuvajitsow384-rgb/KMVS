package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplierPaymentModeHelperTest {

    @Test
    fun computeSplitFromCash_autoCalculatesRemainingUpiAndDetectsOverflow() {
        val normal = SupplierPaymentModeHelper.computeSplitFromCash(
            totalPaid = 1250.0,
            cashInput = "450"
        )
        assertEquals(450.0, normal.cashAmount, 0.001)
        assertEquals(800.0, normal.upiAmount, 0.001)
        assertFalse(normal.isCashExceedingTotal)
        assertFalse(normal.isSplitBlank)

        val decimalSplit = SupplierPaymentModeHelper.computeSplitFromCash(
            totalPaid = 1000.50,
            cashInput = "300.25"
        )
        assertEquals(300.25, decimalSplit.cashAmount, 0.001)
        assertEquals(700.25, decimalSplit.upiAmount, 0.001)
        assertFalse(decimalSplit.isCashExceedingTotal)

        val overflow = SupplierPaymentModeHelper.computeSplitFromCash(
            totalPaid = 500.0,
            cashInput = "650"
        )
        assertTrue(overflow.isCashExceedingTotal)
        assertEquals(500.0, overflow.cashAmount, 0.001)
        assertEquals(0.0, overflow.upiAmount, 0.001)

        val blank = SupplierPaymentModeHelper.computeSplitFromCash(
            totalPaid = 500.0,
            cashInput = ""
        )
        assertTrue(blank.isSplitBlank)
        assertFalse(blank.isCashExceedingTotal)
    }

    @Test
    fun formatAndParseSplitStorage_roundTripsAcrossFormats() {
        val stored = SupplierPaymentModeHelper.formatPaidViaStorage(
            selectedMode = SupplierPaymentModeHelper.MODE_SPLIT,
            totalPaid = 1500.0,
            cashAmount = 600.0
        )
        assertEquals("SPLIT [Cash ₹600 + UPI ₹900]", stored)

        val parsed = SupplierPaymentModeHelper.parseSplitAmounts(stored, 1500.0)
        assertEquals(600.0 to 900.0, parsed)

        val legacyNote = "Purchase Invoice #a1b2c3 (Paid via SPLIT (Cash: ₹250.50, UPI: ₹749.50))"
        val parsedLegacy = SupplierPaymentModeHelper.parseSplitAmounts(legacyNote, 1000.0)
        assertEquals(250.50 to 749.50, parsedLegacy)

        assertNull(SupplierPaymentModeHelper.parseSplitAmounts("Payment made via UPI", 500.0))
    }

    @Test
    fun resolveSplitCashAmountOrNull_returnsOnlyCashForSplitAndNullForOthers() {
        assertEquals(
            350.0,
            SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(
                totalPaid = 1000.0,
                "Payment made via SPLIT [Cash ₹350 + UPI ₹650]"
            )!!,
            0.001
        )
        assertEquals(
            0.0,
            SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(
                totalPaid = 1000.0,
                "SPLIT [Cash ₹0 + UPI ₹1000]"
            )!!,
            0.001
        )
        assertNull(
            SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(
                totalPaid = 1000.0,
                "Payment made via UPI"
            )
        )
        assertNull(
            SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(
                totalPaid = 1000.0,
                "Payment made via CASH"
            )
        )
    }

    @Test
    fun khataHelper_extractsSplitPaymentDisplayCleanly() {
        val note = "Bill settlement (SPLIT [Cash ₹400 + UPI ₹600])"
        assertEquals(
            "Split: Cash ₹400 + UPI ₹600",
            SupplierKhataHelper.extractPaymentModeFromNote(note)
        )
    }

    @Test
    fun ledgerPaymentEditHelpers_roundTripCashUpiBankAndSplitWithCustomMemo() {
        val splitInfo = SupplierPaymentModeHelper.parseLedgerPaymentForEdit(
            note = "Paid at shop (Paid via SPLIT [Cash ₹300 + UPI ₹200])",
            totalPaid = 500.0
        )
        assertEquals(SupplierPaymentModeHelper.MODE_SPLIT, splitInfo.selectedMode)
        assertEquals("300", splitInfo.splitCashInput)
        assertEquals("Paid at shop", splitInfo.cleanMemo)

        val rebuiltNote = SupplierPaymentModeHelper.buildLedgerNoteWithPaymentMode(
            rawMemo = "Paid at shop",
            isDueIncrease = false,
            selectedMode = SupplierPaymentModeHelper.MODE_SPLIT,
            totalAmount = 500.0,
            cashAmount = 350.0
        )
        assertEquals("Paid at shop (Paid via SPLIT [Cash ₹350 + UPI ₹150])", rebuiltNote)
        assertEquals(
            SupplierPaymentModeHelper.MODE_SPLIT,
            SupplierPaymentModeHelper.normalizeCanonicalMode(
                SupplierPaymentModeHelper.extractPaidViaFromLedgerNote(rebuiltNote, 500.0)
            )
        )
        assertEquals(
            350.0,
            SupplierPaymentModeHelper.resolveSplitCashAmountOrNull(500.0, rebuiltNote)!!,
            0.001
        )

        val bankNote = SupplierPaymentModeHelper.buildLedgerNoteWithPaymentMode(
            rawMemo = "",
            isDueIncrease = false,
            selectedMode = SupplierPaymentModeHelper.MODE_BANK,
            totalAmount = 1200.0,
            cashAmount = 0.0
        )
        assertEquals("Payment made via BANK", bankNote)
        val bankParsed = SupplierPaymentModeHelper.parseLedgerPaymentForEdit(bankNote, 1200.0)
        assertEquals(SupplierPaymentModeHelper.MODE_BANK, bankParsed.selectedMode)
        assertEquals("", bankParsed.cleanMemo)

        val upiParsed = SupplierPaymentModeHelper.parseLedgerPaymentForEdit("Payment made via UPI", 800.0)
        assertEquals(SupplierPaymentModeHelper.MODE_UPI, upiParsed.selectedMode)
        assertEquals("", upiParsed.cleanMemo)
    }
}
