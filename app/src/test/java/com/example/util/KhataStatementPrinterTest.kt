package com.example.util

import com.example.data.model.LedgerEntry
import com.example.utils.LedgerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataStatementPrinterTest {

    @Test
    fun buildStatementDocument_customerComputesChronologicalRowsAndPeriodTotals() {
        val entries = listOf(
            LedgerEntry(
                id = "e2",
                partyId = "c1",
                partyName = "Ramesh Mondal",
                partyType = "CUSTOMER",
                type = "PAYMENT",
                amount = 150.0,
                note = "Cash received",
                datetime = 2_000L
            ),
            LedgerEntry(
                id = "e1",
                partyId = "c1",
                partyName = "Ramesh Mondal",
                partyType = "CUSTOMER",
                type = "SALE_CREDIT",
                amount = 400.0,
                note = "Grocery bill #12",
                datetime = 1_000L
            ),
            LedgerEntry(
                id = "e3",
                partyId = "c1",
                partyName = "Ramesh Mondal",
                partyType = "CUSTOMER",
                type = "INTEREST",
                amount = 20.0,
                note = "Monthly interest",
                datetime = 3_000L
            )
        )
        val runningBalances = LedgerCalculator.calculateCustomerRunningBalances("c1", entries)
        val liveBalance = LedgerCalculator.calculateCustomerBalance("c1", entries)

        val doc = KhataStatementPrinter.buildStatementDocument(
            partyType = KhataStatementPartyType.CUSTOMER,
            partyId = "c1",
            partyName = "Ramesh Mondal",
            partyPhone = "7318864160",
            dateFilterKey = "This Month",
            filteredEntries = entries,
            runningBalancesByEntryId = runningBalances,
            liveBalance = liveBalance,
            storeProfile = ReceiptStoreProfile(storeName = "Kali Mata Variety Store", phone = "9876543210"),
            isBengali = false,
            nowMillis = 5_000L
        )

        assertEquals("+917318864160", doc.partyPhone)
        assertEquals("This Month", doc.dateFilterLabel)
        assertEquals(3, doc.rows.size)
        // Chronological order: e1 -> e2 -> e3
        assertEquals("e1", doc.rows[0].entryId)
        assertEquals("e2", doc.rows[1].entryId)
        assertEquals("e3", doc.rows[2].entryId)
        assertTrue(doc.rows[0].isIncrease)
        assertFalse(doc.rows[1].isIncrease)
        assertTrue(doc.rows[2].isIncrease)
        assertEquals(420.0, doc.totalAddedAmount, 0.001)
        assertEquals(150.0, doc.totalPaidAmount, 0.001)
        assertEquals(0.0, doc.openingBalance ?: -1.0, 0.001)
        assertEquals(270.0, doc.closingBalance, 0.001)
        assertEquals(400.0, doc.rows[0].balanceAfter ?: -1.0, 0.001)
        assertEquals(250.0, doc.rows[1].balanceAfter ?: -1.0, 0.001)
        assertEquals(270.0, doc.rows[2].balanceAfter ?: -1.0, 0.001)
    }

    @Test
    fun buildStatementDocument_supplierFilteredPeriodPreservesFullHistoryRunningBalances() {
        val allEntries = listOf(
            LedgerEntry(
                id = "s1",
                partyId = "sup1",
                partyName = "Shibam Hardware",
                partyType = "SUPPLIER",
                type = "PURCHASE_CREDIT",
                amount = 1000.0,
                note = "Bill #101",
                datetime = 1_000L
            ),
            LedgerEntry(
                id = "s2",
                partyId = "sup1",
                partyName = "Shibam Hardware",
                partyType = "SUPPLIER",
                type = "PAYMENT_MADE",
                amount = 400.0,
                note = "UPI transfer",
                datetime = 2_000L
            )
        )
        val runningBalances = LedgerCalculator.calculateSupplierRunningBalances("sup1", allEntries)
        val liveBalance = LedgerCalculator.calculateSupplierBalance("sup1", allEntries)

        // Active date filter only includes the second entry (s2)
        val doc = KhataStatementPrinter.buildStatementDocument(
            partyType = KhataStatementPartyType.SUPPLIER,
            partyId = "sup1",
            partyName = "Shibam Hardware",
            partyPhone = "073188-64160",
            partySecondaryMeta = "GST: 19ABCDE1234F1Z5",
            dateFilterKey = "Today",
            filteredEntries = listOf(allEntries[1]),
            runningBalancesByEntryId = runningBalances,
            liveBalance = liveBalance,
            isBengali = true,
            nowMillis = 5_000L
        )

        assertEquals(1, doc.rows.size)
        assertEquals("s2", doc.rows[0].entryId)
        assertFalse(doc.rows[0].isIncrease)
        assertEquals(0.0, doc.totalAddedAmount, 0.001)
        assertEquals(400.0, doc.totalPaidAmount, 0.001)
        assertEquals(1000.0, doc.openingBalance ?: -1.0, 0.001)
        assertEquals(600.0, doc.closingBalance, 0.001)
        assertEquals("আজ (Today)", doc.dateFilterLabel)
    }

    @Test
    fun buildStatementDocument_emptyPeriodProducesCleanBalanceCertificate() {
        val doc = KhataStatementPrinter.buildStatementDocument(
            partyType = KhataStatementPartyType.CUSTOMER,
            partyId = "c2",
            partyName = "Anita Das",
            partyPhone = "",
            dateFilterKey = "Today",
            filteredEntries = emptyList(),
            runningBalancesByEntryId = emptyMap(),
            liveBalance = 525.50,
            isBengali = false,
            nowMillis = 5_000L
        )

        assertTrue(doc.rows.isEmpty())
        assertEquals(0.0, doc.totalAddedAmount, 0.001)
        assertEquals(0.0, doc.totalPaidAmount, 0.001)
        assertEquals(525.50, doc.openingBalance ?: -1.0, 0.001)
        assertEquals(525.50, doc.closingBalance, 0.001)
    }

    @Test
    fun buildStatementFileName_sanitizesSpecialCharacters() {
        assertEquals(
            "Customer_Statement_Ramesh_Mondal_This_Month.pdf",
            KhataStatementPrinter.buildStatementFileName(
                KhataStatementPartyType.CUSTOMER,
                "Ramesh & Mondal!",
                "This Month"
            )
        )
        assertEquals(
            "Supplier_Statement_Shibam_Hardware_Co_All_Time.pdf",
            KhataStatementPrinter.buildStatementFileName(
                KhataStatementPartyType.SUPPLIER,
                "  Shibam Hardware / Co. ",
                "All Time"
            )
        )
    }

    @Test
    fun balanceStatusLabel_handlesDueAdvanceAndSettledForBothParties() {
        assertEquals("Due Balance", KhataStatementPrinter.balanceStatusLabel(KhataStatementPartyType.CUSTOMER, 100.0, false))
        assertEquals("Advance Credit", KhataStatementPrinter.balanceStatusLabel(KhataStatementPartyType.CUSTOMER, -50.0, false))
        assertEquals("Settled", KhataStatementPrinter.balanceStatusLabel(KhataStatementPartyType.CUSTOMER, 0.0, false))

        assertEquals("Payable Due", KhataStatementPrinter.balanceStatusLabel(KhataStatementPartyType.SUPPLIER, 200.0, false))
        assertEquals("Advance Paid", KhataStatementPrinter.balanceStatusLabel(KhataStatementPartyType.SUPPLIER, -75.0, false))
        assertEquals("পরিশোধিত (Settled)", KhataStatementPrinter.balanceStatusLabel(KhataStatementPartyType.SUPPLIER, 0.0, true))
    }
}
