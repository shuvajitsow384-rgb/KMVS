package com.example.utils

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerLiveBalanceTest {

    private fun customer(
        id: String,
        name: String,
        balance: Double,
        isDeleted: Boolean = false
    ) = Customer(
        id = id,
        name = name,
        phone = "9801600389",
        balance = balance,
        isDeleted = isDeleted
    )

    private fun entry(
        id: String,
        partyId: String,
        partyName: String,
        type: String,
        amount: Double,
        datetime: Long,
        partyType: String = "CUSTOMER",
        isDeleted: Boolean = false,
        note: String = ""
    ) = LedgerEntry(
        id = id,
        partyId = partyId,
        partyName = partyName,
        partyType = partyType,
        type = type,
        amount = amount,
        datetime = datetime,
        note = note,
        isDeleted = isDeleted
    )

    @Test
    fun `rajesh stale zero stored balance computes live 108 due and flags drift`() {
        val rajesh = customer(id = "cust_rajesh", name = "Rajesh", balance = 0.0)
        val entries = listOf(
            entry("e1", "cust_rajesh", "Rajesh", "SALE_CREDIT", 4633.0, 1000L, note = "Prior credit"),
            entry("e2", "cust_rajesh", "Rajesh", "PAYMENT_RECEIVED", 4633.0, 2000L, note = "Payment received via UPI"),
            entry("e3", "cust_rajesh", "Rajesh", "SALE_CREDIT", 108.0, 3000L, note = "Sale Invoice #214AC5 (Credit)")
        )

        val liveBalance = LedgerCalculator.computeLiveCustomerBalance(rajesh, entries)
        assertEquals(108.0, liveBalance, 0.001)

        val map = LedgerCalculator.computeLiveCustomerBalances(listOf(rajesh), entries)
        assertEquals(108.0, map["cust_rajesh"] ?: -1.0, 0.001)

        val drifted = LedgerCalculator.findDriftedCustomerBalances(listOf(rajesh), entries)
        assertEquals(1, drifted.size)
        assertEquals("cust_rajesh", drifted.first().id)
        assertEquals(108.0, drifted.first().balance, 0.001)
    }

    @Test
    fun `soft-deleted customer ledger entries are ignored in all balance and running helpers`() {
        val cust = customer(id = "c1", name = "Anita", balance = 500.0)
        val entries = listOf(
            entry("e_live_credit", "c1", "Anita", "SALE_CREDIT", 500.0, 1000L),
            entry("e_deleted_pay", "c1", "Anita", "PAYMENT_RECEIVED", 500.0, 2000L, isDeleted = true),
            entry("e_deleted_credit", "c1", "Anita", "CREDIT_GIVEN", 250.0, 3000L, isDeleted = true),
            entry("s_deleted_credit", "s1", "Depot", "PURCHASE_CREDIT", 900.0, 1500L, partyType = "SUPPLIER", isDeleted = true)
        )

        assertEquals(500.0, LedgerCalculator.calculateCustomerBalance("c1", entries), 0.001)
        assertEquals(500.0, LedgerCalculator.computeLiveCustomerBalance(cust, entries), 0.001)
        assertEquals(500.0, LedgerCalculator.calculateAllCustomerBalances(entries)["c1"] ?: -1.0, 0.001)

        val custRunning = LedgerCalculator.calculateCustomerRunningBalances("c1", entries)
        assertEquals(1, custRunning.size)
        assertEquals(500.0, custRunning["e_live_credit"]?.balanceAfter ?: -1.0, 0.001)
        assertNull(custRunning["e_deleted_pay"])
        assertNull(custRunning["e_deleted_credit"])

        val allPartyRunning = LedgerCalculator.calculateAllPartyRunningBalances(entries)
        assertEquals(1, allPartyRunning.size)
        assertEquals(500.0, allPartyRunning["e_live_credit"]?.balanceAfter ?: -1.0, 0.001)
        assertNull(allPartyRunning["s_deleted_credit"])

        assertTrue(LedgerCalculator.findDriftedCustomerBalances(listOf(cust), entries).isEmpty())
    }

    @Test
    fun `zero-entry customer keeps stored balance and is never flagged as drifted`() {
        val noEntriesCust = customer(id = "c_empty", name = "Suman", balance = 750.256)

        val live = LedgerCalculator.computeLiveCustomerBalance(noEntriesCust, emptyList())
        assertEquals(750.26, live, 0.001)

        val map = LedgerCalculator.computeLiveCustomerBalances(listOf(noEntriesCust), emptyList())
        assertEquals(750.26, map["c_empty"] ?: -1.0, 0.001)

        val drifted = LedgerCalculator.findDriftedCustomerBalances(listOf(noEntriesCust), emptyList())
        assertTrue(drifted.isEmpty())
    }

    @Test
    fun `tolerance suppresses tiny rounding noise and detects real drift`() {
        val tinyNoiseCust = customer(id = "c_tiny", name = "Mina", balance = 100.00)
        val realDriftCust = customer(id = "c_drift", name = "Raju", balance = 100.00)
        val entries = listOf(
            entry("e1", "c_tiny", "Mina", "SALE_CREDIT", 100.01, 1000L),
            entry("e2", "c_drift", "Raju", "SALE_CREDIT", 100.02, 1000L)
        )

        val drifted = LedgerCalculator.findDriftedCustomerBalances(
            customers = listOf(tinyNoiseCust, realDriftCust),
            allLedgerEntries = entries,
            tolerance = 0.01
        )
        assertEquals(listOf("c_drift"), drifted.map { it.id })
        assertEquals(100.02, drifted.first().balance, 0.001)
    }

    @Test
    fun `single-pass live map matches blank partyId by case-insensitive customer name`() {
        val custA = customer(id = "c_a", name = "Rajesh Das", balance = 0.0)
        val custB = customer(id = "c_b", name = "Bikash", balance = 40.0)
        val entries = listOf(
            entry("e1", "c_a", "Rajesh Das", "SALE_CREDIT", 200.0, 1000L),
            entry("e2", "", "rajesh das", "PAYMENT_RECEIVED", 50.0, 2000L),
            entry("e3", "c_b", "Bikash", "SALE_CREDIT", 40.0, 1000L),
            entry("e4", "c_b", "Bikash", "PURCHASE_CREDIT", 999.0, 2000L, partyType = "SUPPLIER")
        )

        val balances = LedgerCalculator.computeLiveCustomerBalances(listOf(custA, custB), entries)
        assertEquals(150.0, balances["c_a"] ?: -1.0, 0.001)
        assertEquals(40.0, balances["c_b"] ?: -1.0, 0.001)

        val drifted = LedgerCalculator.findDriftedCustomerBalances(listOf(custA, custB), entries)
        assertEquals(listOf("c_a"), drifted.map { it.id })
    }
}
