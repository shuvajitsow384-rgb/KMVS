package com.example.utils

import com.example.data.local.entities.LedgerEntry
import com.example.ui.components.LedgerBalanceFormatter
import com.example.ui.components.RunningBalanceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LedgerRunningBalanceTest {

    @Test
    fun customerRunningBalances_chainChronologically_andReconcileWithLiveBalance() {
        val entries = listOf(
            // Deliberately unsorted input to verify chronological replay
            LedgerEntry(
                id = "e4",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "shuk",
                type = "PAYMENT_RECEIVED",
                amount = 100.0,
                datetime = 4000L,
                note = "Payment received via CASH"
            ),
            LedgerEntry(
                id = "e1",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "shuk",
                type = "SALE_CREDIT",
                amount = 141.0,
                datetime = 1000L,
                note = "Credit sale"
            ),
            LedgerEntry(
                id = "e3",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "shuk",
                type = "SALE_CREDIT",
                amount = 145.0,
                datetime = 3000L,
                note = "Sale Invoice #79535A (Credit)"
            ),
            LedgerEntry(
                id = "e2",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "shuk",
                type = "PAYMENT_RECEIVED",
                amount = 241.0,
                datetime = 2000L,
                note = "Online payment"
            )
        )

        val snapshots = LedgerCalculator.calculateCustomerRunningBalances("c1", entries)
        val liveBalance = LedgerCalculator.calculateCustomerBalance("c1", entries)

        assertEquals(4, snapshots.size)

        // e1: 0.0 -> +141.0 (Due)
        assertEquals(0.0, snapshots["e1"]!!.balanceBefore, 0.001)
        assertEquals(141.0, snapshots["e1"]!!.balanceAfter, 0.001)

        // e2: +141.0 -> -100.0 (Advance)
        assertEquals(141.0, snapshots["e2"]!!.balanceBefore, 0.001)
        assertEquals(-100.0, snapshots["e2"]!!.balanceAfter, 0.001)

        // e3: -100.0 -> +45.0 (Due)
        assertEquals(-100.0, snapshots["e3"]!!.balanceBefore, 0.001)
        assertEquals(45.0, snapshots["e3"]!!.balanceAfter, 0.001)

        // e4: +45.0 -> -55.0 (Advance)
        assertEquals(45.0, snapshots["e4"]!!.balanceBefore, 0.001)
        assertEquals(-55.0, snapshots["e4"]!!.balanceAfter, 0.001)

        // Latest balanceAfter must reconcile identically with calculateCustomerBalance
        assertEquals(liveBalance, snapshots["e4"]!!.balanceAfter, 0.001)
        assertEquals(-55.0, liveBalance, 0.001)
    }

    @Test
    fun customerRunningBalances_sameTimestamp_usesDeterministicIdTieBreaker() {
        val entries = listOf(
            LedgerEntry(
                id = "tx_b",
                partyType = "CUSTOMER",
                partyId = "c2",
                type = "PAYMENT_RECEIVED",
                amount = 60.0,
                datetime = 5000L
            ),
            LedgerEntry(
                id = "tx_a",
                partyType = "CUSTOMER",
                partyId = "c2",
                type = "SALE_CREDIT",
                amount = 100.0,
                datetime = 5000L
            )
        )

        val snapshots = LedgerCalculator.calculateCustomerRunningBalances("c2", entries)

        // tx_a sorts before tx_b
        assertEquals(0.0, snapshots["tx_a"]!!.balanceBefore, 0.001)
        assertEquals(100.0, snapshots["tx_a"]!!.balanceAfter, 0.001)
        assertEquals(100.0, snapshots["tx_b"]!!.balanceBefore, 0.001)
        assertEquals(40.0, snapshots["tx_b"]!!.balanceAfter, 0.001)
    }

    @Test
    fun customerRunningBalances_normalizesFloatingPointNoiseAndHandlesCreditRefund() {
        val entries = listOf(
            LedgerEntry(
                id = "r1",
                partyType = "CUSTOMER",
                partyId = "c3",
                type = "SALE_CREDIT",
                amount = 0.1 + 0.2,
                datetime = 1000L
            ),
            LedgerEntry(
                id = "r2",
                partyType = "CUSTOMER",
                partyId = "c3",
                type = "CREDIT",
                amount = 0.3,
                datetime = 2000L,
                note = "Item return refund"
            )
        )

        val snapshots = LedgerCalculator.calculateCustomerRunningBalances("c3", entries)
        assertEquals(0.0, snapshots["r2"]!!.balanceAfter, 0.0)
        assertEquals(0.0, LedgerCalculator.calculateCustomerBalance("c3", entries), 0.0)
    }

    @Test
    fun allPartyRunningBalances_isolatesMultipleCustomersAndSuppliers() {
        val entries = listOf(
            LedgerEntry(
                id = "c1_1",
                partyType = "CUSTOMER",
                partyId = "cust_1",
                partyName = "Alice",
                type = "SALE_CREDIT",
                amount = 200.0,
                datetime = 1000L
            ),
            LedgerEntry(
                id = "s1_1",
                partyType = "SUPPLIER",
                partyId = "supp_1",
                partyName = "Metro Wholesale",
                type = "PURCHASE_CREDIT",
                amount = 500.0,
                datetime = 1500L
            ),
            LedgerEntry(
                id = "c2_1",
                partyType = "CUSTOMER",
                partyId = "cust_2",
                partyName = "Bob",
                type = "SALE_CREDIT",
                amount = 75.0,
                datetime = 2000L
            ),
            LedgerEntry(
                id = "s1_2",
                partyType = "SUPPLIER",
                partyId = "supp_1",
                partyName = "Metro Wholesale",
                type = "PAYMENT_MADE",
                amount = 650.0,
                datetime = 2500L
            ),
            LedgerEntry(
                id = "c1_2",
                partyType = "CUSTOMER",
                partyId = "cust_1",
                partyName = "Alice",
                type = "PAYMENT_RECEIVED",
                amount = 200.0,
                datetime = 3000L
            )
        )

        val allSnapshots = LedgerCalculator.calculateAllPartyRunningBalances(entries)

        assertNotNull(allSnapshots["c1_1"])
        assertEquals(0.0, allSnapshots["c1_1"]!!.balanceBefore, 0.001)
        assertEquals(200.0, allSnapshots["c1_1"]!!.balanceAfter, 0.001)

        assertEquals(200.0, allSnapshots["c1_2"]!!.balanceBefore, 0.001)
        assertEquals(0.0, allSnapshots["c1_2"]!!.balanceAfter, 0.001)

        assertEquals(0.0, allSnapshots["c2_1"]!!.balanceBefore, 0.001)
        assertEquals(75.0, allSnapshots["c2_1"]!!.balanceAfter, 0.001)

        assertEquals(0.0, allSnapshots["s1_1"]!!.balanceBefore, 0.001)
        assertEquals(500.0, allSnapshots["s1_1"]!!.balanceAfter, 0.001)

        assertEquals(500.0, allSnapshots["s1_2"]!!.balanceBefore, 0.001)
        assertEquals(-150.0, allSnapshots["s1_2"]!!.balanceAfter, 0.001)
        assertEquals(
            LedgerCalculator.calculateSupplierBalance("supp_1", entries),
            allSnapshots["s1_2"]!!.balanceAfter,
            0.001
        )
    }

    @Test
    fun ledgerBalanceFormatter_formatsCustomerAndSupplierLabelsInEnAndBn() {
        val custDueEn = LedgerBalanceFormatter.format(45.0, isSupplier = false, isBn = false)
        assertEquals("₹45.00 Due", custDueEn.text)
        assertEquals(RunningBalanceStatus.DUE, custDueEn.status)

        val custAdvEn = LedgerBalanceFormatter.format(-55.0, isSupplier = false, isBn = false)
        assertEquals("₹55.00 Advance", custAdvEn.text)
        assertEquals(RunningBalanceStatus.ADVANCE, custAdvEn.status)

        val custSettledEn = LedgerBalanceFormatter.format(-0.001, isSupplier = false, isBn = false)
        assertEquals("₹0.00 Settled", custSettledEn.text)
        assertEquals(RunningBalanceStatus.SETTLED, custSettledEn.status)

        val custDueBn = LedgerBalanceFormatter.format(120.5, isSupplier = false, isBn = true)
        assertEquals("₹120.50 বাকি", custDueBn.text)
        assertEquals(RunningBalanceStatus.DUE, custDueBn.status)

        val custAdvBn = LedgerBalanceFormatter.format(-55.0, isSupplier = false, isBn = true)
        assertEquals("₹55.00 অগ্রিম", custAdvBn.text)
        assertEquals(RunningBalanceStatus.ADVANCE, custAdvBn.status)

        val custSettledBn = LedgerBalanceFormatter.format(0.0, isSupplier = false, isBn = true)
        assertEquals("₹0.00 পরিশোধিত", custSettledBn.text)
        assertEquals(RunningBalanceStatus.SETTLED, custSettledBn.status)

        val suppPayableEn = LedgerBalanceFormatter.format(500.0, isSupplier = true, isBn = false)
        assertEquals("₹500.00 Payable", suppPayableEn.text)
        assertEquals(RunningBalanceStatus.DUE, suppPayableEn.status)

        val suppPayableBn = LedgerBalanceFormatter.format(500.0, isSupplier = true, isBn = true)
        assertEquals("₹500.00 দেনা", suppPayableBn.text)
        assertEquals(RunningBalanceStatus.DUE, suppPayableBn.status)

        val suppAdvEn = LedgerBalanceFormatter.format(-150.0, isSupplier = true, isBn = false)
        assertEquals("₹150.00 Advance", suppAdvEn.text)
        assertEquals(RunningBalanceStatus.ADVANCE, suppAdvEn.status)
    }
}
