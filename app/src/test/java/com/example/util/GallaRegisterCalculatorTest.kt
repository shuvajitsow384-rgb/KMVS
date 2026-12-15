package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.Sale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class GallaRegisterCalculatorTest {

    @Test
    fun denominationCount_totalsAndJsonRoundTripAreExact() {
        val denom = GallaDenominationCount(
            counts = mapOf(500 to 3, 200 to 2, 100 to 4, 50 to 1, 20 to 2, 10 to 5, 5 to 2, 2 to 3, 1 to 4),
            coinsRupees = 17.50
        )
        // Notes: 1500 + 400 + 400 + 50 + 40 + 50 + 10 + 6 + 4 = 2460; + 17.50 coins = 2477.50
        assertEquals(2460.0, denom.notesTotal, 0.001)
        assertEquals(2477.50, denom.totalCounted, 0.001)
        assertEquals(26, denom.totalNoteCount)

        val json = denom.toJson()
        val parsed = GallaDenominationCount.fromJson(json)
        assertEquals(denom.totalCounted, parsed.totalCounted, 0.001)
        assertEquals(3, parsed.counts[500])
        assertEquals(17.50, parsed.coinsRupees, 0.001)

        val empty = GallaDenominationCount.fromJson("not-json")
        assertEquals(0.0, empty.totalCounted, 0.001)
    }

    @Test
    fun calculateLiveSummary_combinesCashInflowsOutflowsAndPreviousRetainedFloat() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 18)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val todayStart = PnlCalculations.startOfTodayMillis(nowMs)
        val yesterdayMs = todayStart - 6L * 60 * 60 * 1000
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

        val previousClosing = CashRegisterClosing(
            id = "close-prev",
            shiftDate = "2026-12-10",
            closedAt = yesterdayMs,
            retainedFloatForNextDay = 500.0
        )
        val sales = listOf(
            Sale(id = "s-cash", datetime = todayStart + 10_000, finalAmount = 1200.0, paymentMode = "CASH", receivedAmount = 1200.0),
            Sale(id = "s-upi", datetime = todayStart + 20_000, finalAmount = 800.0, paymentMode = "UPI", receivedAmount = 800.0),
            Sale(id = "s-credit", datetime = todayStart + 30_000, finalAmount = 400.0, paymentMode = "CREDIT", receivedAmount = 0.0, dueAmount = 400.0),
            Sale(id = "s-deleted", datetime = todayStart + 40_000, finalAmount = 999.0, paymentMode = "CASH", isDeleted = true)
        )
        val ledger = listOf(
            // Cash repayment on Khata (+300)
            LedgerEntry(id = "l1", partyType = "CUSTOMER", partyId = "c1", type = "PAYMENT_RECEIVED", amount = 300.0, datetime = todayStart + 50_000, note = "Cash due paid"),
            // UPI excess deposit attached to UPI sale (excluded from cash drawer)
            LedgerEntry(id = "l2", partyType = "CUSTOMER", partyId = "c2", type = "PAYMENT_RECEIVED", amount = 150.0, datetime = todayStart + 60_000, note = "[UPI] extra paid", referenceId = "s-upi")
        )
        val expenses = listOf(
            Expense(id = "e1", date = "$todayStr 14:00", category = "Tea & Snacks", amount = 80.0),
            // Stock loss is non-cash and must be excluded
            Expense(id = "e2", date = "$todayStr 15:00", category = "STOCK LOSS", amount = 250.0)
        )
        val purchases = listOf(
            Purchase(id = "p1", datetime = todayStart + 70_000, amountPaid = 400.0, paidVia = "CASH", paymentMode = "CASH"),
            Purchase(id = "p2", datetime = todayStart + 80_000, amountPaid = 600.0, paidVia = "UPI", paymentMode = "UPI")
        )
        val payroll = listOf(
            EmployeeSalaryPayment(id = "pay1", employeeId = "emp1", amount = 200.0, paymentDate = todayStart + 90_000, paymentMode = "CASH")
        )
        val movements = listOf(
            CashDrawerMovement(id = "m1", datetime = todayStart + 100_000, type = GallaRegisterCalculator.MOVEMENT_FLOAT_IN, amount = 150.0),
            CashDrawerMovement(id = "m2", datetime = todayStart + 110_000, type = GallaRegisterCalculator.MOVEMENT_CASH_DROP, amount = 300.0),
            CashDrawerMovement(id = "m3", datetime = todayStart + 120_000, type = GallaRegisterCalculator.MOVEMENT_OWNER_DRAWING, amount = 100.0)
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = sales,
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = ledger,
            expenses = expenses,
            purchases = purchases,
            salaryPayments = payroll,
            movements = movements,
            closings = listOf(previousClosing),
            nowMillis = nowMs
        )

        // Expected Cash = 500 + 1200 + 300 + 150 - 80 - 400 - 200 - 400 = 1070.0
        assertEquals(500.0, summary.openingFloat, 0.001)
        assertEquals(1200.0, summary.cashSalesTotal, 0.001)
        assertEquals(800.0, summary.upiSalesTotal, 0.001)
        assertEquals(400.0, summary.creditSalesTotal, 0.001)
        assertEquals(300.0, summary.khataCashCollected, 0.001)
        assertEquals(80.0, summary.cashExpensesTotal, 0.001)
        assertEquals(400.0, summary.cashPurchasesTotal, 0.001)
        assertEquals(200.0, summary.cashPayrollTotal, 0.001)
        assertEquals(150.0, summary.cashAddedTotal, 0.001)
        assertEquals(400.0, summary.cashDroppedTotal, 0.001)
        assertEquals(1070.0, summary.expectedCash, 0.001)
        assertEquals(3, summary.billsCount)
    }

    @Test
    fun varianceHandoverAndBilingualZReport_workCorrectly() {
        assertEquals(GallaVarianceStatus.MATCHED, GallaRegisterCalculator.classifyVariance(0.25))
        assertEquals(GallaVarianceStatus.MATCHED, GallaRegisterCalculator.classifyVariance(-0.50))
        assertEquals(GallaVarianceStatus.EXCESS, GallaRegisterCalculator.classifyVariance(15.0))
        assertEquals(GallaVarianceStatus.SHORTAGE, GallaRegisterCalculator.classifyVariance(-20.0))

        val (retained, handedOver) = GallaRegisterCalculator.resolveHandoverAndRetained(2500.0, 700.0)
        assertEquals(700.0, retained, 0.001)
        assertEquals(1800.0, handedOver, 0.001)

        val (clampedRetained, clampedHandover) = GallaRegisterCalculator.resolveHandoverAndRetained(400.0, 900.0)
        assertEquals(400.0, clampedRetained, 0.001)
        assertEquals(0.0, clampedHandover, 0.001)

        val closing = CashRegisterClosing(
            id = "c1",
            shiftDate = "2026-12-12",
            openingFloat = 500.0,
            expectedCash = 2480.0,
            countedCash = 2500.0,
            variance = 20.0,
            cashSalesTotal = 2000.0,
            upiSalesTotal = 650.0,
            creditSalesTotal = 300.0,
            retainedFloatForNextDay = 700.0,
            handedOverAmount = 1800.0,
            closedByStaffName = "Raju"
        )
        val enReport = GallaRegisterCalculator.buildBilingualZReportText(closing, isBn = false, storeName = "Kali Mata Store")
        val bnReport = GallaRegisterCalculator.buildBilingualZReportText(closing, isBn = true, storeName = "কালী মাতা স্টোর")

        assertTrue(enReport.contains("Daily Galla (Cash Register) Z-Report"))
        assertTrue(enReport.contains("EXCESS"))
        assertTrue(enReport.contains("Handed Over"))
        assertTrue(bnReport.contains("দৈনিক গাল্লা (ক্যাশ রেজিস্টার) Z-রিপোর্ট"))
        assertTrue(bnReport.contains("বেশি আছে"))
        assertTrue(bnReport.contains("কালকের জন্য গাল্লায় রাখা"))
    }

    @Test
    fun directTotalEntryMode_roundTripsCleanlyThroughJson() {
        val direct = GallaDenominationCount(
            counts = mapOf(500 to 2),
            coinsRupees = 10.0,
            entryMode = GallaCashEntryMode.DIRECT_TOTAL,
            directTotalRupees = 4325.50
        )
        assertEquals(4325.50, direct.totalCounted, 0.001)

        val parsed = GallaDenominationCount.fromJson(direct.toJson())
        assertEquals(GallaCashEntryMode.DIRECT_TOTAL, parsed.entryMode)
        assertEquals(4325.50, parsed.totalCounted, 0.001)
        assertTrue(parsed.counts.isEmpty())
        assertEquals(0.0, parsed.coinsRupees, 0.001)
    }

    @Test
    fun categoryDrilldowns_matchCategoryTotalsExactly() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 19)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val todayStart = PnlCalculations.startOfTodayMillis(nowMs)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s1", datetime = todayStart + 10_000, finalAmount = 600.0, paymentMode = "CASH", customerName = "Ramesh"),
                Sale(id = "s2", datetime = todayStart + 20_000, finalAmount = 450.0, paymentMode = "UPI", customerName = "Anita"),
                Sale(id = "s3", datetime = todayStart + 30_000, finalAmount = 300.0, paymentMode = "CREDIT", dueAmount = 300.0, customerName = "Suman")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = listOf(
                LedgerEntry(id = "k1", partyType = "CUSTOMER", partyId = "c1", partyName = "Bikash", type = "PAYMENT_RECEIVED", amount = 250.0, datetime = todayStart + 40_000)
            ),
            expenses = listOf(
                Expense(id = "e1", date = "$todayStr 12:30", category = "Electricity", amount = 120.0)
            ),
            purchases = listOf(
                Purchase(id = "p1", datetime = todayStart + 50_000, supplierName = "Metro Wholesale", amountPaid = 350.0, paidVia = "CASH")
            ),
            salaryPayments = listOf(
                EmployeeSalaryPayment(id = "sal1", employeeId = "emp1", employeeName = "Dipak", amount = 150.0, paymentDate = todayStart + 60_000, paymentMode = "CASH")
            ),
            movements = listOf(
                CashDrawerMovement(id = "m1", datetime = todayStart + 70_000, type = GallaRegisterCalculator.MOVEMENT_FLOAT_IN, amount = 200.0, note = "Change added"),
                CashDrawerMovement(id = "m2", datetime = todayStart + 80_000, type = GallaRegisterCalculator.MOVEMENT_OWNER_DRAWING, amount = 180.0, note = "Home cash")
            ),
            closings = emptyList(),
            nowMillis = nowMs
        )

        assertEquals(1, summary.itemsFor(GallaCategory.CASH_SALES).size)
        assertEquals(summary.cashSalesTotal, summary.itemsFor(GallaCategory.CASH_SALES).sumOf { it.amount }, 0.001)
        assertEquals("Ramesh", summary.itemsFor(GallaCategory.CASH_SALES).first().title)

        assertEquals(1, summary.itemsFor(GallaCategory.UPI_SALES).size)
        assertEquals(summary.upiSalesTotal, summary.itemsFor(GallaCategory.UPI_SALES).sumOf { it.amount }, 0.001)

        assertEquals(1, summary.itemsFor(GallaCategory.CREDIT_SALES).size)
        assertEquals(summary.creditSalesTotal, summary.itemsFor(GallaCategory.CREDIT_SALES).sumOf { it.amount }, 0.001)

        assertEquals(1, summary.itemsFor(GallaCategory.KHATA_CASH).size)
        assertEquals(summary.khataCashCollected, summary.itemsFor(GallaCategory.KHATA_CASH).sumOf { it.amount }, 0.001)

        assertEquals(1, summary.itemsFor(GallaCategory.CASH_EXPENSES).size)
        assertEquals(summary.cashExpensesTotal, summary.itemsFor(GallaCategory.CASH_EXPENSES).sumOf { it.amount }, 0.001)

        assertEquals(1, summary.itemsFor(GallaCategory.CASH_PURCHASES).size)
        assertEquals(summary.cashPurchasesTotal, summary.itemsFor(GallaCategory.CASH_PURCHASES).sumOf { it.amount }, 0.001)

        assertEquals(1, summary.itemsFor(GallaCategory.CASH_PAYROLL).size)
        assertEquals(summary.cashPayrollTotal, summary.itemsFor(GallaCategory.CASH_PAYROLL).sumOf { it.amount }, 0.001)

        assertEquals(1, summary.itemsFor(GallaCategory.FLOAT_IN).size)
        assertEquals(summary.cashAddedTotal, summary.itemsFor(GallaCategory.FLOAT_IN).sumOf { it.amount }, 0.001)

        assertEquals(1, summary.itemsFor(GallaCategory.CASH_DROPS).size)
        assertEquals(summary.cashDroppedTotal, summary.itemsFor(GallaCategory.CASH_DROPS).sumOf { it.amount }, 0.001)
    }

    @Test
    fun historyFilteringAndSummaryTotals_excludeDeletedAndMatchSearchAndFilters() {
        val nowMs = 1_765_600_000_000L
        val dayMs = 86_400_000L
        val cRecentMatched = CashRegisterClosing(
            id = "c1",
            shiftDate = "2026-12-13",
            closedAt = nowMs - 2L * dayMs,
            expectedCash = 2000.0,
            countedCash = 2000.0,
            variance = 0.0,
            retainedFloatForNextDay = 500.0,
            handedOverAmount = 1500.0,
            closedByStaffName = "Raju",
            notes = "All balanced"
        )
        val cRecentShort = CashRegisterClosing(
            id = "c2",
            shiftDate = "2026-12-10",
            closedAt = nowMs - 4L * dayMs,
            expectedCash = 3000.0,
            countedCash = 2900.0,
            variance = -100.0,
            retainedFloatForNextDay = 400.0,
            handedOverAmount = 2500.0,
            closedByStaffName = "Suman",
            notes = "Missing ₹100 change"
        )
        val cOlderExcess = CashRegisterClosing(
            id = "c3",
            shiftDate = "2026-11-25",
            closedAt = nowMs - 18L * dayMs,
            expectedCash = 1500.0,
            countedCash = 1550.0,
            variance = 50.0,
            retainedFloatForNextDay = 300.0,
            handedOverAmount = 1250.0,
            closedByStaffName = "Raju",
            notes = "Banked"
        )
        val cDeleted = CashRegisterClosing(
            id = "c4",
            shiftDate = "2026-12-13",
            closedAt = nowMs - 1000L,
            countedCash = 9999.0,
            isDeleted = true
        )
        val all = listOf(cOlderExcess, cDeleted, cRecentShort, cRecentMatched)

        val activeAll = GallaRegisterCalculator.filterClosingsHistory(all, "", GallaHistoryDateFilter.ALL, nowMs)
        assertEquals(listOf("c1", "c2", "c3"), activeAll.map { it.id })

        val last7 = GallaRegisterCalculator.filterClosingsHistory(all, "", GallaHistoryDateFilter.LAST_7_DAYS, nowMs)
        assertEquals(listOf("c1", "c2"), last7.map { it.id })

        val varianceOnly = GallaRegisterCalculator.filterClosingsHistory(all, "", GallaHistoryDateFilter.VARIANCE_ONLY, nowMs)
        assertEquals(listOf("c2", "c3"), varianceOnly.map { it.id })

        val searchRaju = GallaRegisterCalculator.filterClosingsHistory(all, "raju", GallaHistoryDateFilter.ALL, nowMs)
        assertEquals(listOf("c1", "c3"), searchRaju.map { it.id })

        val totals = GallaRegisterCalculator.computeHistorySummaryTotals(activeAll)
        assertEquals(3, totals.count)
        assertEquals(6450.0, totals.totalCounted, 0.001)
        assertEquals(5250.0, totals.totalHandedOver, 0.001)
        assertEquals(1200.0, totals.totalRetainedFloat, 0.001)
        assertEquals(-50.0, totals.netVariance, 0.001)
    }

    @Test
    fun recalculateEditedClosing_updatesCountedVarianceHandoverAndPreservesExpected() {
        val original = CashRegisterClosing(
            id = "edit-1",
            shiftDate = "2026-12-12",
            expectedCash = 2400.0,
            countedCash = 2000.0,
            variance = -400.0,
            cashSalesTotal = 1900.0,
            openingFloat = 500.0,
            retainedFloatForNextDay = 500.0,
            handedOverAmount = 1500.0,
            notes = "Initial note",
            needsSync = false
        )
        val updatedDenom = GallaDenominationCount(
            counts = mapOf(500 to 4, 200 to 2, 50 to 1), // 2000 + 400 + 50 = 2450
            coinsRupees = 10.0,
            entryMode = GallaCashEntryMode.DENOMINATIONS
        )
        val recalculated = GallaRegisterCalculator.recalculateEditedClosing(
            existing = original,
            newDenomCount = updatedDenom,
            newRetainedFloatInput = 600.0,
            newNotes = " Recounted drawer ",
            updatedAtMillis = 999_999L
        )

        assertEquals(2400.0, recalculated.expectedCash, 0.001)
        assertEquals(1900.0, recalculated.cashSalesTotal, 0.001)
        assertEquals(2460.0, recalculated.countedCash, 0.001)
        assertEquals(60.0, recalculated.variance, 0.001)
        assertEquals(600.0, recalculated.retainedFloatForNextDay, 0.001)
        assertEquals(1860.0, recalculated.handedOverAmount, 0.001)
        assertEquals("Recounted drawer", recalculated.notes)
        assertEquals(999_999L, recalculated.updatedAt)
        assertTrue(recalculated.needsSync)
        assertEquals(GallaCashEntryMode.DENOMINATIONS, GallaDenominationCount.fromJson(recalculated.denominationsJson).entryMode)
    }

    @Test
    fun supplierCashLedgerPayments_areIncludedInCashPaidAndSubtractedFromExpectedCash() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 16)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val todayStart = PnlCalculations.startOfTodayMillis(nowMs)

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s-cash", datetime = todayStart + 60_000, finalAmount = 1550.0, paymentMode = "CASH", receivedAmount = 1550.0)
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = listOf(
                // Today's CASH payment to উত্তম জেঠু (exact bug scenario)
                LedgerEntry(
                    id = "sup-cash-1",
                    partyType = "SUPPLIER",
                    partyId = "sup1",
                    partyName = "উত্তম জেঠু",
                    type = "PAYMENT_MADE",
                    amount = 1024.0,
                    datetime = todayStart + 120_000,
                    note = "Payment made via CASH",
                    referenceId = "SUP_PAY_1"
                ),
                // Non-cash supplier payments must NOT count
                LedgerEntry(
                    id = "sup-upi-1",
                    partyType = "SUPPLIER",
                    partyId = "sup2",
                    partyName = "Metro Wholesale",
                    type = "PAYMENT_MADE",
                    amount = 500.0,
                    datetime = todayStart + 130_000,
                    note = "Payment made via UPI",
                    referenceId = "SUP_PAY_2"
                ),
                LedgerEntry(
                    id = "sup-bank-1",
                    partyType = "SUPPLIER",
                    partyId = "sup3",
                    partyName = "Bengal Distributors",
                    type = "PAYMENT_MADE",
                    amount = 750.0,
                    datetime = todayStart + 140_000,
                    note = "Settled invoice (BANK TRANSFER)",
                    referenceId = "SUP_PAY_3"
                ),
                // Yesterday's supplier cash payment must NOT count today
                LedgerEntry(
                    id = "sup-yest-1",
                    partyType = "SUPPLIER",
                    partyId = "sup1",
                    partyName = "উত্তম জেঠু",
                    type = "PAYMENT_MADE",
                    amount = 300.0,
                    datetime = todayStart - 60_000,
                    note = "Payment made via CASH",
                    referenceId = "SUP_PAY_OLD"
                )
            ),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = emptyList(),
            customOpeningFloat = 500.0,
            nowMillis = nowMs
        )

        assertEquals(1024.0, summary.cashPurchasesTotal, 0.001)
        assertEquals(1026.0, summary.expectedCash, 0.001) // 500 + 1550 - 1024 = 1026
        val drilldowns = summary.itemsFor(GallaCategory.CASH_PURCHASES)
        assertEquals(1, drilldowns.size)
        assertEquals("উত্তম জেঠু", drilldowns.first().title)
        assertEquals(1024.0, drilldowns.first().amount, 0.001)
    }

    @Test
    fun supplierCashPayments_deduplicateLinkedPurchasesAndMirroredExpenses() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 17)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val todayStart = PnlCalculations.startOfTodayMillis(nowMs)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s1", datetime = todayStart + 10_000, finalAmount = 3000.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = listOf(
                // Purchase-linked ledger payment (must NOT double-count with Purchase p1)
                LedgerEntry(
                    id = "purch_pay_p1",
                    partyType = "SUPPLIER",
                    partyId = "sup1",
                    partyName = "Rana Traders",
                    type = "PAYMENT_MADE",
                    amount = 400.0,
                    datetime = todayStart + 20_000,
                    note = "Purchase Invoice #p1 (Paid via CASH)",
                    referenceId = "p1"
                ),
                // Standalone supplier cash payment (also logged as an expense below -> must count once)
                LedgerEntry(
                    id = "sup-pay-standalone",
                    partyType = "SUPPLIER",
                    partyId = "sup2",
                    partyName = "উত্তম জেঠু",
                    type = "PAYMENT_MADE",
                    amount = 1024.0,
                    datetime = todayStart + 30_000,
                    note = "Payment made via CASH",
                    referenceId = "SUP_PAY_999"
                )
            ),
            expenses = listOf(
                // Mirrored expense for the same supplier payment -> excluded from cashExpensesTotal
                Expense(
                    id = "exp-dup-sup",
                    date = "$todayStr 11:00",
                    category = "Supplier Payment",
                    amount = 1024.0,
                    note = "Paid উত্তম জেঠু cash"
                ),
                // Real shop expense -> still counted
                Expense(
                    id = "exp-tea",
                    date = "$todayStr 12:00",
                    category = "Food & Tea",
                    amount = 60.0,
                    note = "Tea & Biscuits"
                )
            ),
            purchases = listOf(
                Purchase(
                    id = "p1",
                    datetime = todayStart + 20_000,
                    supplierId = "sup1",
                    supplierName = "Rana Traders",
                    totalAmount = 900.0,
                    amountPaid = 400.0,
                    paidVia = "CASH",
                    paymentMode = "CASH"
                ),
                // Walk-in cash purchase without ledger entry -> still counted
                Purchase(
                    id = "p-walkin",
                    datetime = todayStart + 40_000,
                    supplierId = "",
                    supplierName = "Local Mandi",
                    totalAmount = 250.0,
                    amountPaid = 250.0,
                    paidVia = "CASH",
                    paymentMode = "CASH"
                )
            ),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = emptyList(),
            customOpeningFloat = 500.0,
            nowMillis = nowMs
        )

        // Supplier Cash Paid = 400 (p1 once) + 1024 (standalone) + 250 (walk-in) = 1674
        assertEquals(1674.0, summary.cashPurchasesTotal, 0.001)
        assertEquals(3, summary.itemsFor(GallaCategory.CASH_PURCHASES).size)
        // Only the ₹60 tea expense counts; the ₹1024 duplicate supplier expense is excluded
        assertEquals(60.0, summary.cashExpensesTotal, 0.001)
        // Expected Cash = 500 + 3000 - 60 - 1674 = 1766
        assertEquals(1766.0, summary.expectedCash, 0.001)
    }

    @Test
    fun khataCashCollected_includesOnlyCashAndExcludesBankClaimsCustomUpiAndCreditReduced() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 18)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val todayStart = PnlCalculations.startOfTodayMillis(nowMs)

        val customPhonePe = com.example.data.model.PaymentModeOption(
            id = "custom_phonepe",
            nameEn = "PhonePe",
            nameBn = "ফোনপে",
            behavior = com.example.data.model.PaymentModeBehavior.UPI_LIKE
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s-phonepe", datetime = todayStart + 10_000, finalAmount = 200.0, paymentMode = "PhonePe", khataDeposit = 75.0),
                Sale(id = "s-online-cash", datetime = todayStart + 12_000, finalAmount = 100.0, paymentMode = "CASH", khataDeposit = 50.0)
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = listOf(
                // Real cash collections
                LedgerEntry(id = "k-cash-1", partyType = "CUSTOMER", partyId = "c1", partyName = "Raju", type = "PAYMENT", amount = 300.0, datetime = todayStart + 20_000, note = "Payment received via CASH"),
                LedgerEntry(id = "k-cash-2", partyType = "CUSTOMER", partyId = "c2", partyName = "Mina", type = "PAYMENT", amount = 200.0, datetime = todayStart + 21_000, note = "Part due (CASH)"),
                LedgerEntry(id = "k-cash-online", partyType = "CUSTOMER", partyId = "c3", partyName = "Arun", type = "PAYMENT_RECEIVED", amount = 50.0, datetime = todayStart + 22_000, note = "Adjusted excess cash from Online order #10", referenceId = "s-online-cash"),
                // Non-cash / adjustment entries that MUST be excluded
                LedgerEntry(id = "k-upi", partyType = "CUSTOMER", partyId = "c4", partyName = "Suman", type = "PAYMENT", amount = 150.0, datetime = todayStart + 23_000, note = "Payment received via UPI"),
                LedgerEntry(id = "k-bank", partyType = "CUSTOMER", partyId = "c5", partyName = "Anita", type = "PAYMENT", amount = 400.0, datetime = todayStart + 24_000, note = "Payment received via BANK TRANSFER"),
                LedgerEntry(id = "k-note-upi", partyType = "CUSTOMER", partyId = "c6", partyName = "Dipak", type = "PAYMENT", amount = 100.0, datetime = todayStart + 25_000, note = "Paid cash (UPI)"),
                LedgerEntry(id = "k-claim", partyType = "CUSTOMER", partyId = "c7", partyName = "Kiran", type = "PAYMENT", amount = 250.0, datetime = todayStart + 26_000, note = "Claim #998877 approved: Paid today", referenceId = "claim-998877"),
                LedgerEntry(id = "k-custom-upi", partyType = "CUSTOMER", partyId = "c8", partyName = "Babu", type = "PAYMENT_RECEIVED", amount = 75.0, datetime = todayStart + 27_000, note = "Deposit extra from Sale #s-phonepe", referenceId = "s-phonepe"),
                LedgerEntry(id = "k-adj", partyType = "CUSTOMER", partyId = "c9", partyName = "Pintu", type = "CREDIT_REDUCED", amount = 500.0, datetime = todayStart + 28_000, note = "Manual Adjustment")
            ),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = emptyList(),
            configuredPaymentModes = listOf(customPhonePe),
            nowMillis = nowMs
        )

        // Only 300 + 200 + 50 = 550 should count
        assertEquals(550.0, summary.khataCashCollected, 0.001)
        assertEquals(3, summary.itemsFor(GallaCategory.KHATA_CASH).size)
    }
}
