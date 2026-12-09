package com.example.util

import com.example.data.model.LedgerEntry
import com.example.utils.LedgerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosKhataBreakdownCalculatorTest {

    private fun entry(
        id: String,
        customerId: String,
        type: String,
        amount: Double,
        datetime: Long = 1_000L
    ): LedgerEntry = LedgerEntry(
        id = id,
        partyType = "CUSTOMER",
        partyId = customerId,
        partyName = "Akash Bagd",
        type = type,
        amount = amount,
        datetime = datetime,
        note = ""
    )

    @Test
    fun noPreviousDue_hidesPreviousDueRowAndCalculatesNewDue() {
        val exactCash = PosKhataBreakdownCalculator.calculate(
            previousDue = 0.0,
            netPayable = 150.0,
            paidNow = 150.0
        )
        assertFalse(exactCash.showPreviousDueRow)
        assertEquals(0.0, exactCash.previousDue, 0.001)
        assertEquals(150.0, exactCash.netPayable, 0.001)
        assertEquals(150.0, exactCash.paidNow, 0.001)
        assertEquals(0.0, exactCash.newTotalDue, 0.001)
        assertFalse(exactCash.hasNewDue)
        assertNull(PosKhataBreakdownCalculator.formatSubLine(exactCash, isBn = false))

        val partialPay = PosKhataBreakdownCalculator.calculate(
            previousDue = 0.0,
            netPayable = 150.0,
            paidNow = 50.0
        )
        assertFalse(partialPay.showPreviousDueRow)
        assertEquals(100.0, partialPay.newTotalDue, 0.001)
        assertTrue(partialPay.hasNewDue)
    }

    @Test
    fun previousDueWithPartialPay_addsRemainingBillToPreviousDue() {
        val breakdown = PosKhataBreakdownCalculator.calculate(
            previousDue = 183.0,
            netPayable = 100.0,
            paidNow = 50.0
        )
        assertTrue(breakdown.showPreviousDueRow)
        assertEquals(183.0, breakdown.previousDue, 0.001)
        assertEquals(100.0, breakdown.netPayable, 0.001)
        assertEquals(50.0, breakdown.paidNow, 0.001)
        assertEquals(233.0, breakdown.newTotalDue, 0.001)
        assertTrue(breakdown.hasNewDue)
        assertEquals(0.0, breakdown.oldDueCleared, 0.001)
        assertEquals(0.0, breakdown.advanceAdded, 0.001)
        assertNull(PosKhataBreakdownCalculator.formatSubLine(breakdown, isBn = false))
    }

    @Test
    fun overpayClearingOldDue_realExampleAkashBagd() {
        // Real example: Akash Bagd, previous due ₹183, bill ₹10, paid ₹100 -> ₹90 old due cleared, new due ₹93
        val breakdown = PosKhataBreakdownCalculator.calculate(
            previousDue = 183.0,
            netPayable = 10.0,
            paidNow = 100.0,
            depositExtraToKhata = true
        )
        assertTrue(breakdown.showPreviousDueRow)
        assertEquals(183.0, breakdown.previousDue, 0.001)
        assertEquals(10.0, breakdown.netPayable, 0.001)
        assertEquals(100.0, breakdown.paidNow, 0.001)
        assertEquals(90.0, breakdown.extraPaid, 0.001)
        assertEquals(90.0, breakdown.oldDueCleared, 0.001)
        assertEquals(0.0, breakdown.advanceAdded, 0.001)
        assertEquals(93.0, breakdown.newTotalDue, 0.001)
        assertTrue(breakdown.hasNewDue)
        assertEquals(
            "₹90 of old due cleared",
            PosKhataBreakdownCalculator.formatSubLine(breakdown, isBn = false)
        )
        assertEquals(
            "₹90 আগের বকেয়া শোধ হবে",
            PosKhataBreakdownCalculator.formatSubLine(breakdown, isBn = true)
        )
    }

    @Test
    fun overpayClearingExactAndBeyondOldDue_andReturnCashToggle() {
        // Exact clearance to ₹0
        val exactClear = PosKhataBreakdownCalculator.calculate(
            previousDue = 90.0,
            netPayable = 10.0,
            paidNow = 100.0,
            depositExtraToKhata = true
        )
        assertEquals(0.0, exactClear.newTotalDue, 0.001)
        assertFalse(exactClear.hasNewDue)
        assertEquals(90.0, exactClear.oldDueCleared, 0.001)
        assertEquals(0.0, exactClear.advanceAdded, 0.001)
        assertEquals(
            "₹90 of old due cleared",
            PosKhataBreakdownCalculator.formatSubLine(exactClear, isBn = false)
        )

        // Clears ₹50 old due + ₹40 advance
        val clearsAndAdvance = PosKhataBreakdownCalculator.calculate(
            previousDue = 50.0,
            netPayable = 10.0,
            paidNow = 100.0,
            depositExtraToKhata = true
        )
        assertEquals(0.0, clearsAndAdvance.newTotalDue, 0.001)
        assertEquals(50.0, clearsAndAdvance.oldDueCleared, 0.001)
        assertEquals(40.0, clearsAndAdvance.advanceAdded, 0.001)
        assertEquals(40.0, clearsAndAdvance.newAdvanceBalance, 0.001)
        assertEquals(
            "₹50 of old due cleared · ₹40 advance",
            PosKhataBreakdownCalculator.formatSubLine(clearsAndAdvance, isBn = false)
        )

        // When shopkeeper toggles Deposit extra to Khata OFF -> returns ₹90 cash, old due unchanged
        val returnChange = PosKhataBreakdownCalculator.calculate(
            previousDue = 183.0,
            netPayable = 10.0,
            paidNow = 100.0,
            depositExtraToKhata = false
        )
        assertEquals(183.0, returnChange.newTotalDue, 0.001)
        assertEquals(0.0, returnChange.oldDueCleared, 0.001)
        assertEquals(90.0, returnChange.changeToReturn, 0.001)
        assertEquals(
            "Change to return: ₹90",
            PosKhataBreakdownCalculator.formatSubLine(returnChange, isBn = false)
        )
    }

    @Test
    fun fullCredit_paidZero_addsEntireBillAndFormatsCreditButtonSubLine() {
        val entries = listOf(
            entry("e1", "c1", "SALE_CREDIT", 250.0, 1000L),
            entry("e2", "c1", "PAYMENT_RECEIVED", 67.0, 2000L)
        )
        // Ledger balance = 250 - 67 = 183
        val breakdown = PosKhataBreakdownCalculator.calculateFromLedger(
            customerId = "c1",
            ledgerEntries = entries,
            rawSubtotal = 100.0,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT,
            rawReceivedInput = null
        )
        assertTrue(breakdown.showPreviousDueRow)
        assertEquals(183.0, breakdown.previousDue, 0.001)
        assertEquals(100.0, breakdown.netPayable, 0.001)
        assertEquals(0.0, breakdown.paidNow, 0.001)
        assertEquals(283.0, breakdown.newTotalDue, 0.001)
        assertEquals(
            "Total due after sale: ₹283",
            PosKhataBreakdownCalculator.formatCreditButtonDueSubLine(breakdown.newTotalDue, isBn = false)
        )
        assertEquals(
            "বিক্রির পর মোট বাকি: ₹283",
            PosKhataBreakdownCalculator.formatCreditButtonDueSubLine(breakdown.newTotalDue, isBn = true)
        )
    }

    @Test
    fun overpayWithNoPreviousDue_showsAdvanceCreditMessageAndHidesPreviousDueRow() {
        val breakdown = PosKhataBreakdownCalculator.calculate(
            previousDue = 0.0,
            netPayable = 60.0,
            paidNow = 100.0,
            depositExtraToKhata = true
        )
        assertFalse(breakdown.showPreviousDueRow)
        assertTrue(breakdown.isOverpayWithNoPreviousDue)
        assertEquals(0.0, breakdown.newTotalDue, 0.001)
        assertFalse(breakdown.hasNewDue)
        assertEquals(0.0, breakdown.oldDueCleared, 0.001)
        assertEquals(40.0, breakdown.advanceAdded, 0.001)
        assertEquals(40.0, breakdown.newAdvanceBalance, 0.001)
        assertEquals(
            "Extra ₹40 will be added as advance/credit",
            PosKhataBreakdownCalculator.formatSubLine(breakdown, isBn = false)
        )
        assertEquals(
            "অতিরিক্ত ₹40 অগ্রিম/খাতায় জমা হবে",
            PosKhataBreakdownCalculator.formatSubLine(breakdown, isBn = true)
        )
    }

    @Test
    fun discountAndRoundOffChanges_updateNetPayableAndNewDueLive() {
        val entries = listOf(
            entry("e1", "c1", "OPENING_BALANCE", 183.0, 1000L)
        )

        // Raw subtotal ₹105.40, no discount, no round-off, paid ₹50 -> net 105.40, new due = 183 + 105.40 - 50 = 238.40
        val base = PosKhataBreakdownCalculator.calculateFromLedger(
            customerId = "c1",
            ledgerEntries = entries,
            rawSubtotal = 105.40,
            discountType = BillDiscountType.AMOUNT,
            discountValue = 0.0,
            isRoundOffEnabled = false,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT,
            rawReceivedInput = "50"
        )
        assertEquals(105.40, base.netPayable, 0.001)
        assertEquals(238.40, base.newTotalDue, 0.001)
        assertEquals("238.40", PosKhataBreakdownCalculator.formatAmount(base.newTotalDue))

        // Apply ₹5 flat discount -> net 100.40, new due = 233.40
        val withFlatDiscount = PosKhataBreakdownCalculator.calculateFromLedger(
            customerId = "c1",
            ledgerEntries = entries,
            rawSubtotal = 105.40,
            discountType = BillDiscountType.AMOUNT,
            discountValue = 5.0,
            isRoundOffEnabled = false,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT,
            rawReceivedInput = "50"
        )
        assertEquals(100.40, withFlatDiscount.netPayable, 0.001)
        assertEquals(233.40, withFlatDiscount.newTotalDue, 0.001)

        // Enable round-off -> net rounds from 100.40 to 100.00, new due = 233.00
        val withRoundOff = PosKhataBreakdownCalculator.calculateFromLedger(
            customerId = "c1",
            ledgerEntries = entries,
            rawSubtotal = 105.40,
            discountType = BillDiscountType.AMOUNT,
            discountValue = 5.0,
            isRoundOffEnabled = true,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT,
            rawReceivedInput = "50"
        )
        assertEquals(100.0, withRoundOff.netPayable, 0.001)
        assertEquals(233.0, withRoundOff.newTotalDue, 0.001)
        assertEquals("233", PosKhataBreakdownCalculator.formatAmount(withRoundOff.newTotalDue))

        // Apply 10% discount + round-off on Cash tab with default received (exact) -> net = 95, paid = 95, new due = 183
        val cashPercentWithRoundOff = PosKhataBreakdownCalculator.calculateFromLedger(
            customerId = "c1",
            ledgerEntries = entries,
            rawSubtotal = 105.40,
            discountType = BillDiscountType.PERCENT,
            discountValue = 10.0,
            isRoundOffEnabled = true,
            paymentMode = PosCreditSaleLogic.PAYMENT_MODE_CASH,
            rawReceivedInput = null
        )
        assertEquals(95.0, cashPercentWithRoundOff.netPayable, 0.001)
        assertEquals(95.0, cashPercentWithRoundOff.paidNow, 0.001)
        assertEquals(183.0, cashPercentWithRoundOff.newTotalDue, 0.001)
    }

    @Test
    fun ledgerBalanceMapAndCustomerSelectorFormatting_matchKhataSource() {
        val entries = listOf(
            entry("1", "c1", "SALE_CREDIT", 200.0, 1000L),
            entry("2", "c1", "PAYMENT_RECEIVED", 17.0, 2000L),
            entry("3", "c2", "PAYMENT_RECEIVED", 40.0, 3000L),
            // Supplier entry must be ignored in customer balances
            LedgerEntry("4", "SUPPLIER", "c1", "Sup", "PURCHASE_CREDIT", 500.0, 4000L, "")
        )
        val balances = LedgerCalculator.calculateAllCustomerBalances(entries)
        assertEquals(183.0, balances["c1"] ?: 0.0, 0.001)
        assertEquals(-40.0, balances["c2"] ?: 0.0, 0.001)
        assertEquals(0.0, balances["c3"] ?: 0.0, 0.001)

        assertEquals(
            "Akash Bagd · Due ₹183",
            PosKhataBreakdownCalculator.formatCustomerSelectorLabel("Akash Bagd", 183.0, isBn = false)
        )
        assertEquals(
            "Akash Bagd · বাকি ₹183",
            PosKhataBreakdownCalculator.formatCustomerSelectorLabel("Akash Bagd", 183.0, isBn = true)
        )
        assertEquals(
            "Akash Bagd · Adv ₹40",
            PosKhataBreakdownCalculator.formatCustomerSelectorLabel("Akash Bagd", -40.0, isBn = false)
        )
        assertEquals(
            "Akash Bagd",
            PosKhataBreakdownCalculator.formatCustomerSelectorLabel("Akash Bagd", 0.0, isBn = false)
        )
    }
}
