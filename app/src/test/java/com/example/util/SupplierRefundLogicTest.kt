package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
import com.example.data.model.LedgerEntry
import com.example.data.model.Supplier
import com.example.utils.LedgerCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SupplierRefundLogicTest {

    @Test
    fun supplierBalance_refundReducesAdvanceByExactAmount() {
        val supId = "sup-advance-1"
        val entries = listOf(
            // Advance paid to supplier: -1000.0 (supplier owes shop 1000)
            LedgerEntry(
                id = "adv-1",
                partyType = "SUPPLIER",
                partyId = supId,
                partyName = "Apex Foods",
                type = "PAYMENT_MADE",
                amount = 1000.0,
                datetime = 1_000L
            ),
            // Supplier refunds 400.0: +400.0 -> net -600.0 (Advance ₹600 remaining)
            LedgerEntry(
                id = "ref-1",
                partyType = "SUPPLIER",
                partyId = supId,
                partyName = "Apex Foods",
                type = "SUPPLIER_REFUND",
                amount = 400.0,
                datetime = 2_000L,
                referenceId = "SUP_REF_ref-1",
                cashSource = CashPocket.DRAWER.key
            ),
            // Soft-deleted refund must be ignored
            LedgerEntry(
                id = "ref-del",
                partyType = "SUPPLIER",
                partyId = supId,
                partyName = "Apex Foods",
                type = "SUPPLIER_REFUND",
                amount = 250.0,
                datetime = 3_000L,
                referenceId = "SUP_REF_ref-del",
                cashSource = CashPocket.BANK.key,
                isDeleted = true
            )
        )

        val liveBalance = LedgerCalculator.calculateSupplierBalance(supId, entries)
        assertEquals(-600.0, liveBalance, 0.001)
        assertTrue(SupplierKhataHelper.isSupplierDueIncrease(entries[1]))
        assertTrue(SupplierKhataHelper.isSupplierRefundEntry(entries[1]))
        assertTrue(SupplierKhataHelper.isLinkedAtomicSupplierRefund(entries[1]))
        assertFalse(SupplierKhataHelper.isLinkedAtomicSupplierRefund(entries[0]))
    }

    @Test
    fun cashPocketEngine_buildsDeterministicRefundEntriesAndRecalculateIncludesReserveAndBank() {
        val drawerEntry = CashPocketEngine.buildSupplierRefundCashLedger(
            refundId = "ref-drawer",
            pocket = CashPocket.DRAWER,
            amount = 300.0,
            supplierName = "Apex Foods",
            note = "Damaged items return",
            shiftId = "shift-1",
            createdAtMs = 10_000L,
            createdByName = "Owner"
        )
        val reserveEntry = CashPocketEngine.buildSupplierRefundCashLedger(
            refundId = "ref-reserve",
            pocket = CashPocket.RESERVE,
            amount = 450.0,
            supplierName = "Apex Foods",
            note = "Box return cash",
            shiftId = "shift-1",
            createdAtMs = 11_000L,
            createdByName = "Owner"
        )
        val bankEntry = CashPocketEngine.buildSupplierRefundCashLedger(
            refundId = "ref-bank",
            pocket = CashPocket.BANK,
            amount = 700.0,
            supplierName = "Metro Supply",
            note = "UPI refund",
            shiftId = "shift-1",
            createdAtMs = 12_000L,
            createdByName = "Owner"
        )

        assertNotNull(drawerEntry)
        assertNotNull(reserveEntry)
        assertNotNull(bankEntry)
        assertEquals(CashLedgerIds.supplierRefundLeg("ref-drawer", "drawer_in"), drawerEntry!!.id)
        assertEquals(0.0, drawerEntry.pendingBalanceDelta, 0.001)
        assertEquals(CashPocket.DRAWER.key, drawerEntry.pocket)
        assertEquals(LedgerDirection.IN.key, drawerEntry.direction)

        assertEquals(CashLedgerIds.supplierRefundLeg("ref-reserve", "reserve_in"), reserveEntry!!.id)
        assertEquals(450.0, reserveEntry.pendingBalanceDelta, 0.001)

        assertEquals(CashLedgerIds.supplierRefundLeg("ref-bank", "bank_in"), bankEntry!!.id)
        assertEquals(700.0, bankEntry.pendingBalanceDelta, 0.001)

        val preview = CashPocketEngine.recalculateFromAllLedgerEntries(
            beforeReserve = 100.0,
            beforeBank = 200.0,
            allEntries = listOf(drawerEntry, reserveEntry, bankEntry)
        )
        assertEquals(450.0, preview.afterReserve, 0.001)
        assertEquals(700.0, preview.afterBank, 0.001)
    }

    @Test
    fun gallaLiveSummary_includesDrawerRefundOnly_andExcludesReserveAndBankFromDrawerCash() {
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 29, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)
        val openingClosing = CashRegisterClosing(
            id = "close-prev",
            shiftDate = "2026-12-28",
            closedAt = dayStart - 3_600_000L,
            countedCash = 1000.0,
            expectedCash = 1000.0,
            retainedFloatForNextDay = 1000.0
        )

        val drawerMovement = CashDrawerMovement(
            id = "ref-drawer-1",
            datetime = dayStart + 10_000L,
            type = GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
            amount = 350.0,
            note = "Refund from Apex",
            linkedLedgerId = "ref-drawer-1",
            sourceRef = "ref-drawer-1",
            pocket = CashPocket.DRAWER.key
        )
        val cashLedger = listOfNotNull(
            CashPocketEngine.buildSupplierRefundCashLedger(
                refundId = "ref-drawer-1",
                pocket = CashPocket.DRAWER,
                amount = 350.0,
                supplierName = "Apex",
                note = "",
                shiftId = "shift-1",
                createdAtMs = dayStart + 10_000L,
                createdByName = "Owner"
            ),
            CashPocketEngine.buildSupplierRefundCashLedger(
                refundId = "ref-reserve-1",
                pocket = CashPocket.RESERVE,
                amount = 500.0,
                supplierName = "Apex",
                note = "",
                shiftId = "shift-1",
                createdAtMs = dayStart + 20_000L,
                createdByName = "Owner"
            ),
            CashPocketEngine.buildSupplierRefundCashLedger(
                refundId = "ref-bank-1",
                pocket = CashPocket.BANK,
                amount = 800.0,
                supplierName = "Metro",
                note = "UPI",
                shiftId = "shift-1",
                createdAtMs = dayStart + 30_000L,
                createdByName = "Owner"
            )
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = emptyList(),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = listOf(drawerMovement),
            closings = listOf(openingClosing),
            cashLedgerEntries = cashLedger,
            nowMillis = nowMs
        )

        assertEquals(350.0, summary.supplierRefundCashTotal, 0.001)
        assertEquals(1350.0, summary.expectedCash, 0.001)
    }

    @Test
    fun findOldSupplierRefundCandidates_flagsLegacyUnlinkedRecordsAndIgnoresAtomicRefunds() {
        val sup = Supplier(id = "sup-1", name = "Apex Foods")

        // Properly linked atomic DRAWER refund -> must NOT be flagged
        val linkedDrawerLedger = LedgerEntry(
            id = "atomic-d",
            partyType = "SUPPLIER",
            partyId = "sup-1",
            partyName = "Apex Foods",
            type = "SUPPLIER_REFUND",
            amount = 250.0,
            datetime = 10_000L,
            note = "Atomic drawer refund",
            referenceId = "SUP_REF_atomic-d",
            cashSource = CashPocket.DRAWER.key
        )
        val linkedDrawerMovement = CashDrawerMovement(
            id = "atomic-d",
            datetime = 10_000L,
            type = GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
            amount = 250.0,
            linkedLedgerId = "atomic-d",
            sourceRef = "atomic-d",
            pocket = CashPocket.DRAWER.key
        )
        val linkedDrawerCash = CashPocketEngine.buildSupplierRefundCashLedger(
            refundId = "atomic-d",
            pocket = CashPocket.DRAWER,
            amount = 250.0,
            supplierName = "Apex Foods",
            note = "",
            shiftId = "s1",
            createdAtMs = 10_000L,
            createdByName = "Owner"
        )!!

        // Properly linked atomic BANK refund -> must NOT be flagged
        val linkedBankLedger = LedgerEntry(
            id = "atomic-b",
            partyType = "SUPPLIER",
            partyId = "sup-1",
            partyName = "Apex Foods",
            type = "SUPPLIER_REFUND",
            amount = 600.0,
            datetime = 11_000L,
            note = "Atomic UPI refund",
            referenceId = "SUP_REF_atomic-b",
            cashSource = CashPocket.BANK.key
        )
        val linkedBankCash = CashPocketEngine.buildSupplierRefundCashLedger(
            refundId = "atomic-b",
            pocket = CashPocket.BANK,
            amount = 600.0,
            supplierName = "Apex Foods",
            note = "",
            shiftId = "s1",
            createdAtMs = 11_000L,
            createdByName = "Owner"
        )!!

        // Old unlinked Galla SUPPLIER_REFUND movement -> MUST be flagged
        val oldGallaRefund = CashDrawerMovement(
            id = "old-mv-1",
            datetime = 1_000L,
            type = GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
            amount = 180.0,
            note = "Old cash refund"
        )

        // Old Khata entry mentioning "refund" without cash ledger -> MUST be flagged
        val oldKhataRefund = LedgerEntry(
            id = "old-khata-1",
            partyType = "SUPPLIER",
            partyId = "sup-1",
            partyName = "Apex Foods",
            type = "PURCHASE_CREDIT",
            amount = 420.0,
            datetime = 2_000L,
            note = "Damaged goods refund received"
        )

        // Old Khata entry mentioning Bengali "রিফান্ড" -> MUST be flagged
        val oldKhataRefundBn = LedgerEntry(
            id = "old-khata-2",
            partyType = "SUPPLIER",
            partyId = "sup-1",
            partyName = "Apex Foods",
            type = "SUPPLIER_REFUND",
            amount = 150.0,
            datetime = 3_000L,
            note = "রিফান্ড টাকা"
        )

        val candidates = GallaRegisterCalculator.findOldSupplierRefundCandidates(
            ledgerEntries = listOf(linkedDrawerLedger, linkedBankLedger, oldKhataRefund, oldKhataRefundBn),
            movements = listOf(linkedDrawerMovement, oldGallaRefund),
            cashLedgerEntries = listOf(linkedDrawerCash, linkedBankCash),
            suppliers = listOf(sup)
        )

        assertEquals(3, candidates.size)
        val ids = candidates.map { it.id }.toSet()
        assertTrue(ids.contains("mv_old-mv-1"))
        assertTrue(ids.contains("led_old-khata-1"))
        assertTrue(ids.contains("led_old-khata-2"))
        assertFalse(ids.contains("mv_atomic-d"))
        assertFalse(ids.contains("led_atomic-d"))
        assertFalse(ids.contains("led_atomic-b"))
    }

    @Test
    fun supplierKhataHelper_statementAndPocketLabelsIncludeRefundDetails() {
        assertEquals("Cash (Drawer)", SupplierKhataHelper.refundPocketLabel("DRAWER", false))
        assertEquals("Cash (Reserve)", SupplierKhataHelper.refundPocketLabel("RESERVE", false))
        assertEquals("UPI / Bank", SupplierKhataHelper.refundPocketLabel("BANK", false))
        assertEquals("UPI / ব্যাংক", SupplierKhataHelper.refundPocketLabel("BANK", true))

        val sup = Supplier(id = "sup-1", name = "Apex Foods", balance = -600.0)
        val refund = LedgerEntry(
            id = "ref-1",
            partyType = "SUPPLIER",
            partyId = "sup-1",
            partyName = "Apex Foods",
            type = "SUPPLIER_REFUND",
            amount = 400.0,
            datetime = 1_700_000_000_000L,
            referenceId = "SUP_REF_ref-1",
            cashSource = CashPocket.BANK.key,
            note = "Returned carton"
        )
        val statement = SupplierKhataHelper.buildShareStatementText(
            supplier = sup,
            liveBalance = -600.0,
            supplierEntries = listOf(refund),
            supplierPurchases = emptyList(),
            isBn = false
        )
        assertTrue(statement.contains("Refund from Supplier (UPI / Bank)"))
        assertTrue(statement.contains("Refund from Supplier: ₹400.00"))
        assertTrue(statement.contains("Total Paid: ₹0.00"))
    }

    @Test
    fun poltuScenario_advanceReducesFrom8110To7990_andPayableDueIncreases() {
        val poltuId = "sup-poltu"
        val entries = listOf(
            LedgerEntry(
                id = "poltu-adv",
                partyType = "SUPPLIER",
                partyId = poltuId,
                partyName = "Poltu",
                type = "PAYMENT_MADE",
                amount = 8110.0,
                datetime = 1_000L
            ),
            LedgerEntry(
                id = "poltu-ref",
                partyType = "SUPPLIER",
                partyId = poltuId,
                partyName = "Poltu",
                type = "SUPPLIER_REFUND",
                amount = 120.0,
                datetime = 2_000L,
                referenceId = "SUP_REF_poltu-ref",
                cashSource = CashPocket.BANK.key,
                note = "UPI refund"
            )
        )

        val liveBalance = LedgerCalculator.calculateSupplierBalance(poltuId, entries)
        assertEquals(-7990.0, liveBalance, 0.001)
        assertEquals("Advance ₹7990.00", SupplierKhataHelper.formatSupplierBalanceDisplay(liveBalance))

        val totals = SupplierKhataHelper.computePeriodTotals(entries)
        assertEquals(0.0, totals.totalCreditAdded, 0.001)
        assertEquals(8110.0, totals.totalPaymentsMade, 0.001)
        assertEquals(120.0, totals.totalRefundsFromSupplier, 0.001)

        // Payable due case: ₹500 due + ₹120 refund -> ₹620 due
        val dueSupplierId = "sup-due"
        val dueEntries = listOf(
            LedgerEntry(
                id = "due-1",
                partyType = "SUPPLIER",
                partyId = dueSupplierId,
                partyName = "Due Traders",
                type = "PURCHASE_CREDIT",
                amount = 500.0,
                datetime = 1_000L
            ),
            LedgerEntry(
                id = "due-ref",
                partyType = "SUPPLIER",
                partyId = dueSupplierId,
                partyName = "Due Traders",
                type = "SUPPLIER_REFUND",
                amount = 120.0,
                datetime = 2_000L,
                referenceId = "SUP_REF_due-ref",
                cashSource = CashPocket.DRAWER.key
            )
        )
        assertEquals(620.0, LedgerCalculator.calculateSupplierBalance(dueSupplierId, dueEntries), 0.001)
    }

    @Test
    fun khataStatementPrinter_labelsRefundFromSupplierAndExcludesFromPaymentsMade() {
        val entries = listOf(
            LedgerEntry(
                id = "pay-1",
                partyType = "SUPPLIER",
                partyId = "poltu",
                partyName = "Poltu",
                type = "PAYMENT_MADE",
                amount = 8110.0,
                datetime = 1_000L
            ),
            LedgerEntry(
                id = "ref-1",
                partyType = "SUPPLIER",
                partyId = "poltu",
                partyName = "Poltu",
                type = "SUPPLIER_REFUND",
                amount = 120.0,
                datetime = 2_000L,
                referenceId = "SUP_REF_ref-1",
                cashSource = CashPocket.BANK.key,
                note = "UPI Refund"
            )
        )
        val running = LedgerCalculator.calculateSupplierRunningBalances("poltu", entries)
        val doc = KhataStatementPrinter.buildStatementDocument(
            partyType = KhataStatementPartyType.SUPPLIER,
            partyId = "poltu",
            partyName = "Poltu",
            partyPhone = "",
            partySecondaryMeta = "",
            dateFilterKey = "All Time",
            filteredEntries = entries.sortedByDescending { it.datetime },
            runningBalancesByEntryId = running,
            liveBalance = -7990.0,
            isBengali = false,
            nowMillis = 5_000L
        )

        assertEquals(0.0, doc.totalAddedAmount, 0.001)
        assertEquals(8110.0, doc.totalPaidAmount, 0.001)
        assertEquals(120.0, doc.totalRefundsAmount, 0.001)
        val refundRow = doc.rows.first { it.entryId == "ref-1" }
        assertTrue(refundRow.isSupplierRefund)
        assertEquals("Refund from Supplier", refundRow.typeLabel)
        assertEquals(-7990.0, doc.closingBalance, 0.001)
    }

    @Test
    fun brokenAndLinkedOldRefundScanners_detectWrongSignOrStaleBalance_andSkipLinked1540() {
        val poltuBroken = Supplier(id = "poltu", name = "Poltu", balance = -8230.0)
        val poltuAdv = LedgerEntry(
            id = "p-adv",
            partyType = "SUPPLIER",
            partyId = "poltu",
            partyName = "Poltu",
            type = "PAYMENT_MADE",
            amount = 8110.0,
            datetime = 1_000L
        )
        // Broken refund saved earlier with wrong PAYMENT_MADE type & SUP_REF_ prefix
        val brokenRefund = LedgerEntry(
            id = "p-ref-broken",
            partyType = "SUPPLIER",
            partyId = "poltu",
            partyName = "Poltu",
            type = "PAYMENT_MADE",
            amount = 120.0,
            datetime = 2_000L,
            referenceId = "SUP_REF_p-ref-broken",
            cashSource = CashPocket.BANK.key,
            note = "Supplier refund"
        )
        val bankLeg = CashPocketEngine.buildSupplierRefundCashLedger(
            refundId = "p-ref-broken",
            pocket = CashPocket.BANK,
            amount = 120.0,
            supplierName = "Poltu",
            note = "",
            shiftId = "s1",
            createdAtMs = 2_000L,
            createdByName = "Owner"
        )!!

        val brokenList = GallaRegisterCalculator.findBrokenSupplierRefundCandidates(
            suppliers = listOf(poltuBroken),
            ledgerEntries = listOf(poltuAdv, brokenRefund),
            movements = emptyList(),
            cashLedgerEntries = listOf(bankLeg)
        )
        assertEquals(1, brokenList.size)
        val cand = brokenList.first()
        assertEquals("poltu", cand.supplierId)
        assertEquals(-8230.0, cand.currentBalance, 0.001)
        assertEquals(-7990.0, cand.correctedBalance, 0.001)
        assertFalse(cand.canCreateMoneyLeg) // BANK leg already exists

        // Old 1540 Galla refund after balance-only linking -> no longer flagged in Old or Broken scanners
        val supOld = Supplier(id = "sup-old", name = "Old Trader", balance = -460.0)
        val mv1540 = CashDrawerMovement(
            id = "mv-1540",
            datetime = 3_000L,
            type = GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
            amount = 1540.0,
            note = "Old cash refund",
            linkedLedgerId = "led-1540",
            sourceRef = "mv-1540",
            pocket = CashPocket.DRAWER.key
        )
        val ledAdv = LedgerEntry(
            id = "old-adv",
            partyType = "SUPPLIER",
            partyId = "sup-old",
            partyName = "Old Trader",
            type = "PAYMENT_MADE",
            amount = 2000.0,
            datetime = 1_000L
        )
        val led1540 = LedgerEntry(
            id = "led-1540",
            partyType = "SUPPLIER",
            partyId = "sup-old",
            partyName = "Old Trader",
            type = "SUPPLIER_REFUND",
            amount = 1540.0,
            datetime = 3_000L,
            referenceId = "SUP_REF_LINKED_mv-1540",
            cashSource = CashPocket.DRAWER.key,
            note = "Old cash refund"
        )

        val remainingOld = GallaRegisterCalculator.findOldSupplierRefundCandidates(
            ledgerEntries = listOf(ledAdv, led1540),
            movements = listOf(mv1540),
            cashLedgerEntries = emptyList(),
            suppliers = listOf(supOld)
        )
        assertTrue(remainingOld.isEmpty())

        val brokenForOldLinked = GallaRegisterCalculator.findBrokenSupplierRefundCandidates(
            suppliers = listOf(supOld),
            ledgerEntries = listOf(ledAdv, led1540),
            movements = listOf(mv1540),
            cashLedgerEntries = emptyList()
        )
        assertTrue(brokenForOldLinked.isEmpty())
    }

    @Test
    fun findOldSupplierRefundCandidates_hidesReviewedIdsAndPartialCrossDeviceLinks() {
        val sup = Supplier(id = "sup-r", name = "Rahman")
        val oldMv1 = CashDrawerMovement(
            id = "old-mv-1",
            datetime = 1_000L,
            type = GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
            amount = 500.0,
            note = "Old drawer refund"
        )
        val oldMv2 = CashDrawerMovement(
            id = "old-mv-2",
            datetime = 2_000L,
            type = GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND,
            amount = 300.0,
            note = "Second drawer refund"
        )
        val oldKhata = LedgerEntry(
            id = "old-led-1",
            partyType = "SUPPLIER",
            partyId = "sup-r",
            partyName = "Rahman",
            type = "PURCHASE_CREDIT",
            amount = 200.0,
            datetime = 3_000L,
            note = "Old refund note"
        )

        // Marking old-mv-1 and old-led-1 as reviewed hides only those two without altering anything else
        val afterReviewed = GallaRegisterCalculator.findOldSupplierRefundCandidates(
            ledgerEntries = listOf(oldKhata),
            movements = listOf(oldMv1, oldMv2),
            cashLedgerEntries = emptyList(),
            suppliers = listOf(sup),
            reviewedCandidateIds = setOf("mv_old-mv-1", "led_old-led-1")
        )
        assertEquals(listOf("mv_old-mv-2"), afterReviewed.map { it.id })

        // Cross-device link arrives: SUP_REF_LINKED_old-mv-2 is present even if oldMv2.linkedLedgerId is still blank
        val linkedLedgerOnly = LedgerEntry(
            id = "led-link-2",
            partyType = "SUPPLIER",
            partyId = "sup-r",
            partyName = "Rahman",
            type = "SUPPLIER_REFUND",
            amount = 300.0,
            datetime = 4_000L,
            referenceId = "SUP_REF_LINKED_old-mv-2",
            cashSource = CashPocket.DRAWER.key
        )
        val afterCrossDeviceLink = GallaRegisterCalculator.findOldSupplierRefundCandidates(
            ledgerEntries = listOf(oldKhata, linkedLedgerOnly),
            movements = listOf(oldMv1, oldMv2),
            cashLedgerEntries = emptyList(),
            suppliers = listOf(sup),
            reviewedCandidateIds = setOf("mv_old-mv-1", "led_old-led-1")
        )
        assertTrue(afterCrossDeviceLink.isEmpty())
    }
}

