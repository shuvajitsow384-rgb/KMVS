package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeSalaryPayment
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.Sale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            countedCash = 500.0,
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

        assertEquals(1, summary.itemsFor(GallaCategory.PERSONAL_WITHDRAWAL).size)
        assertEquals(summary.personalWithdrawalTotal, summary.itemsFor(GallaCategory.PERSONAL_WITHDRAWAL).sumOf { it.amount }, 0.001)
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

    @Test
    fun continuousShift_afterMidnightClosingIncludesPreviousDaySalesAndExpenses() {
        // Exact user bug scenario: closing at 01:07 AM on 13 Dec after full sales on 12 Dec
        val dec13_0107 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 1, 7, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec12_1500 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 12, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec13_0030 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 0, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec11_2200 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val sales = listOf(
            Sale(id = "s-dec12", datetime = dec12_1500, finalAmount = 12000.0, paymentMode = "CASH"),
            Sale(id = "s-dec13-early", datetime = dec13_0030, finalAmount = 5.0, paymentMode = "CASH")
        )
        val expenses = listOf(
            Expense(id = "e-dec12-dateonly", date = "2026-12-12", category = "Tea", amount = 248.0)
        )

        // Case A: First-ever closing at 01:07 AM (no prior closings) — automatically includes 12 Dec
        val firstEverSummary = GallaRegisterCalculator.calculateLiveSummary(
            sales = sales,
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = expenses,
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = emptyList(),
            nowMillis = dec13_0107
        )
        assertEquals("2026-12-12", firstEverSummary.shiftDate)
        assertEquals(12005.0, firstEverSummary.cashSalesTotal, 0.001)
        assertEquals(248.0, firstEverSummary.cashExpensesTotal, 0.001)
        assertEquals(11757.0, firstEverSummary.expectedCash, 0.001)
        assertEquals(12005.0, firstEverSummary.totalCashIn, 0.001)
        assertEquals(248.0, firstEverSummary.totalCashOut, 0.001)

        // Case B: Continuous shift from prior closing on 11 Dec 10 PM with ₹300 retained float
        val priorClosing = CashRegisterClosing(
            id = "close-dec11",
            shiftDate = "2026-12-11",
            closedAt = dec11_2200,
            countedCash = 300.0,
            retainedFloatForNextDay = 300.0
        )
        val continuousSummary = GallaRegisterCalculator.calculateLiveSummary(
            sales = sales,
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = expenses,
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = listOf(priorClosing),
            nowMillis = dec13_0107
        )
        assertTrue(continuousSummary.isContinuousFromPreviousClosing)
        assertEquals(300.0, continuousSummary.openingFloat, 0.001)
        assertEquals(12057.0, continuousSummary.expectedCash, 0.001) // 300 + 12005 - 248
    }

    @Test
    fun continuousShift_sameDaySecondClosingDoesNotDoubleCountDateOnlyExpenses() {
        val dec13_0107 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 1, 7, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec13_1430 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec13_2021 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 20, 21, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val morningClosing = CashRegisterClosing(
            id = "close-dec13-am",
            shiftDate = "2026-12-12",
            closedAt = dec13_0107,
            countedCash = 470.0,
            retainedFloatForNextDay = 470.0
        )
        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s-pm", datetime = dec13_1430, finalAmount = 1200.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = listOf(
                Expense(id = "e-dateonly", date = "2026-12-13", category = "Misc", amount = 50.0),
                Expense(id = "e-timed", date = "2026-12-13 15:00", category = "Tea", amount = 103.0)
            ),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = listOf(morningClosing),
            nowMillis = dec13_2021
        )
        // Opening 470 + 1200 - 103 = 1567 (date-only expense skipped because a closing already occurred on 13 Dec)
        assertEquals(470.0, summary.openingFloat, 0.001)
        assertEquals(103.0, summary.cashExpensesTotal, 0.001)
        assertEquals(1567.0, summary.expectedCash, 0.001)
        assertTrue(summary.hasUnclosedActivity)
        assertTrue(summary.isContinuousFromPreviousClosing)
    }

    @Test
    fun recalculateHistoricalClosing_detectsMidnightBugAndRepairsExpectedAndVariance() {
        val dec13_0000 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec13_0107 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 1, 7, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec12_1800 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 12, 18, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec13_0020 = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 13, 0, 20, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val brokenClosing = CashRegisterClosing(
            id = "broken-dec13",
            shiftDate = "2026-12-13",
            openedAt = dec13_0000,
            closedAt = dec13_0107,
            openingFloat = 0.0,
            expectedCash = 5.0,
            countedCash = 11757.0,
            variance = 11752.0,
            cashSalesTotal = 5.0,
            retainedFloatForNextDay = 470.0,
            handedOverAmount = 11287.0,
            closedByStaffName = "Shuvajit Show",
            needsSync = false
        )

        assertTrue(GallaRegisterCalculator.isLikelyMidnightCutoffClosing(brokenClosing))

        val repaired = GallaRegisterCalculator.recalculateHistoricalClosing(
            existing = brokenClosing,
            windowPreset = GallaRecalcWindowPreset.INCLUDE_PREVIOUS_DAY,
            sales = listOf(
                Sale(id = "s-dec12", datetime = dec12_1800, finalAmount = 11752.0, paymentMode = "CASH"),
                Sale(id = "s-dec13", datetime = dec13_0020, finalAmount = 5.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            allClosings = listOf(brokenClosing),
            updatedAtMillis = 1_765_700_000_000L
        )

        assertEquals("2026-12-12", repaired.shiftDate)
        assertEquals(11757.0, repaired.expectedCash, 0.001)
        assertEquals(0.0, repaired.variance, 0.001)
        assertEquals(11757.0, repaired.countedCash, 0.001)
        assertEquals(470.0, repaired.retainedFloatForNextDay, 0.001)
        assertEquals(11287.0, repaired.handedOverAmount, 0.001)
        assertTrue(repaired.needsSync)
    }

    @Test
    fun supplierSplitPayment_deductsOnlyCashPortionFromGalla() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 15, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)

        val splitPurchase = Purchase(
            id = "purch-split-1",
            datetime = dayStart + 60_000,
            supplierId = "sup-1",
            supplierName = "Metro Wholesaler",
            totalAmount = 1200.0,
            amountPaid = 1000.0,
            paidVia = "SPLIT [Cash ₹350 + UPI ₹650]",
            dueAmount = 200.0,
            paymentMode = "CREDIT"
        )
        val unlinkedSplitPurchase = Purchase(
            id = "purch-split-unlinked",
            datetime = dayStart + 120_000,
            supplierId = "sup-2",
            supplierName = "Direct Mandi",
            totalAmount = 500.0,
            amountPaid = 500.0,
            paidVia = "SPLIT [Cash ₹100 + UPI ₹400]",
            dueAmount = 0.0,
            paymentMode = "SPLIT"
        )
        val upiPurchase = Purchase(
            id = "purch-upi-1",
            datetime = dayStart + 180_000,
            supplierId = "sup-3",
            supplierName = "Beverage Hub",
            totalAmount = 900.0,
            amountPaid = 900.0,
            paidVia = "UPI",
            dueAmount = 0.0,
            paymentMode = "UPI"
        )

        val ledger = listOf(
            // Linked payment for purch-split-1 -> Cash ₹350 only
            LedgerEntry(
                id = "purch_pay_purch-split-1",
                partyType = "SUPPLIER",
                partyId = "sup-1",
                partyName = "Metro Wholesaler",
                type = "PAYMENT_MADE",
                amount = 1000.0,
                datetime = dayStart + 60_001,
                note = "Purchase Invoice #plit-1 (Paid via SPLIT [Cash ₹350 + UPI ₹650])",
                referenceId = "purch-split-1"
            ),
            // Standalone Pay Supplier split payment -> Cash ₹250 only
            LedgerEntry(
                id = "sup-pay-split-1",
                partyType = "SUPPLIER",
                partyId = "sup-1",
                partyName = "Metro Wholesaler",
                type = "PAYMENT_MADE",
                amount = 800.0,
                datetime = dayStart + 240_000,
                note = "Settled old bill (SPLIT [Cash ₹250 + UPI ₹550])",
                referenceId = "SUP_PAY_1765800000"
            ),
            // Standalone UPI supplier payment -> ₹0 cash
            LedgerEntry(
                id = "sup-pay-upi-1",
                partyType = "SUPPLIER",
                partyId = "sup-3",
                partyName = "Beverage Hub",
                type = "PAYMENT_MADE",
                amount = 600.0,
                datetime = dayStart + 300_000,
                note = "Payment made via UPI",
                referenceId = "SUP_PAY_1765800500"
            )
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s-cash", datetime = dayStart + 10_000, finalAmount = 2000.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = ledger,
            expenses = emptyList(),
            purchases = listOf(splitPurchase, unlinkedSplitPurchase, upiPurchase),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = emptyList(),
            nowMillis = nowMs
        )

        // Supplier cash outflows: 350 + 250 + 100 = 700.0 (UPI parts and UPI-only payments excluded)
        // UPI supplier outflows (info only): 650 + 550 + 400 + 600 + 900 = 3100.0
        assertEquals(700.0, summary.cashPurchasesTotal, 0.001)
        assertEquals(3100.0, summary.upiPurchasesTotal, 0.001)
        assertEquals(1300.0, summary.expectedCash, 0.001)
        assertEquals(3, summary.itemsFor(GallaCategory.CASH_PURCHASES).size)
        assertEquals(5, summary.itemsFor(GallaCategory.UPI_PURCHASES).size)
    }

    @Test
    fun comprehensiveCashRegister_handlesCountedOpeningSplitAllMovementsUpiExclusionAndDedupe() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 15, 17, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

        // Opening must use retainedFloatForNextDay (610.0), NOT countedCash (5610.0)
        val priorClosing = CashRegisterClosing(
            id = "prev-closing",
            shiftDate = "2026-12-14",
            closedAt = dayStart - 3_600_000L,
            countedCash = 5610.0,
            retainedFloatForNextDay = 610.0,
            handedOverAmount = 5000.0
        )

        val sales = listOf(
            // Split bill: 300 cash + 200 UPI -> only 300 in Cash Sales, 200 in UPI Sales
            Sale(
                id = "s-split",
                datetime = dayStart + 10_000,
                finalAmount = 500.0,
                paymentMode = "SPLIT",
                notes = "[SPLIT:CASH=300.00|UPI=200.00]",
                receivedAmount = 500.0
            ),
            // Cancelled / Voided / Held bills must be excluded
            Sale(
                id = "s-void",
                datetime = dayStart + 12_000,
                finalAmount = 999.0,
                paymentMode = "CANCELLED"
            ),
            Sale(
                id = "s-hold",
                datetime = dayStart + 14_000,
                finalAmount = 888.0,
                paymentMode = "HOLD",
                isHeld = true
            )
        )

        val ledger = listOf(
            // Khata cash collected (+250)
            LedgerEntry(
                id = "k-in-1",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "Arijit",
                type = "PAYMENT_RECEIVED",
                amount = 250.0,
                datetime = dayStart + 20_000,
                note = "Collected cash"
            ),
            // Udhar movement also creates a linked CREDIT_GIVEN ledger entry (must not double-count anywhere)
            LedgerEntry(
                id = "udhar-ledger-1",
                partyType = "CUSTOMER",
                partyId = "c2",
                partyName = "Suman",
                type = "CREDIT_GIVEN",
                amount = 150.0,
                datetime = dayStart + 30_000,
                note = "Cash Udhar Given",
                referenceId = "m-udhar"
            ),
            // Supplier paid by Bank -> info only (UPI_PURCHASES), NOT Cash Out
            LedgerEntry(
                id = "sup-bank-1",
                partyType = "SUPPLIER",
                partyId = "sup1",
                partyName = "Wholesale Mart",
                type = "PAYMENT_MADE",
                amount = 450.0,
                datetime = dayStart + 40_000,
                note = "Paid via BANK"
            )
        )

        val expenses = listOf(
            // Legacy/blank paymentMode -> treated as Cash expense (-60)
            Expense(id = "exp-cash", date = "$todayStr 11:00", category = "Tea", amount = 60.0, paymentMode = ""),
            // UPI & Bank expenses -> excluded from Cash Out, shown in UPI_EXPENSES (120 + 80)
            Expense(id = "exp-upi", date = "$todayStr 11:30", category = "Electricity", amount = 120.0, paymentMode = "UPI"),
            Expense(id = "exp-bank", date = "$todayStr 11:45", category = "Internet", amount = 80.0, paymentMode = "BANK"),
            // Mirrored salary/advance expenses -> deduplicated against payroll records
            Expense(id = "sal_exp_sal1", date = "$todayStr 12:00", category = "Staff Salary", amount = 300.0, paymentMode = "CASH"),
            Expense(id = "adv_exp_adv1", date = "$todayStr 12:15", category = "Staff Advance", amount = 100.0, paymentMode = "CASH")
        )

        val salaryPayments = listOf(
            EmployeeSalaryPayment(id = "sal1", employeeId = "e1", employeeName = "Raju", amount = 300.0, paymentDate = dayStart + 50_000, paymentMode = "CASH"),
            EmployeeSalaryPayment(id = "sal-upi", employeeId = "e2", employeeName = "Bapi", amount = 500.0, paymentDate = dayStart + 52_000, paymentMode = "UPI")
        )

        val advances = listOf(
            EmployeeAdvance(id = "adv1", employeeId = "e1", employeeName = "Raju", amount = 100.0, date = dayStart + 55_000)
        )

        val movements = listOf(
            CashDrawerMovement(id = "m-add", datetime = dayStart + 60_000, type = GallaRegisterCalculator.MOVEMENT_CASH_ADDED, amount = 200.0),
            CashDrawerMovement(id = "m-bank-in", datetime = dayStart + 62_000, type = GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL, amount = 400.0),
            CashDrawerMovement(id = "m-adv-in", datetime = dayStart + 64_000, type = GallaRegisterCalculator.MOVEMENT_CUSTOMER_ADVANCE, amount = 150.0, customerId = "c1", customerName = "Arijit"),
            CashDrawerMovement(id = "m-sup-ref", datetime = dayStart + 66_000, type = GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND, amount = 50.0),
            CashDrawerMovement(id = "m-pers", datetime = dayStart + 68_000, type = GallaRegisterCalculator.MOVEMENT_PERSONAL_WITHDRAWAL, amount = 90.0),
            CashDrawerMovement(id = "m-bank-out", datetime = dayStart + 70_000, type = GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT, amount = 500.0),
            CashDrawerMovement(id = "m-cust-ref", datetime = dayStart + 72_000, type = GallaRegisterCalculator.MOVEMENT_CUSTOMER_REFUND, amount = 40.0, customerId = "c1", customerName = "Arijit"),
            CashDrawerMovement(id = "m-udhar", datetime = dayStart + 74_000, type = GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN, amount = 150.0, customerId = "c2", customerName = "Suman", linkedLedgerId = "udhar-ledger-1"),
            CashDrawerMovement(id = "m-adv-ret", datetime = dayStart + 76_000, type = GallaRegisterCalculator.MOVEMENT_ADVANCE_RETURNED, amount = 30.0, customerId = "c1", customerName = "Arijit")
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = sales,
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = ledger,
            expenses = expenses,
            purchases = emptyList(),
            salaryPayments = salaryPayments,
            movements = movements,
            closings = listOf(priorClosing),
            nowMillis = nowMs,
            employeeAdvances = advances
        )

        assertEquals(610.0, summary.openingFloat, 0.001)
        assertEquals(300.0, summary.cashSalesTotal, 0.001)
        assertEquals(200.0, summary.upiSalesTotal, 0.001)
        assertEquals(250.0, summary.khataCashCollected, 0.001)
        assertEquals(150.0, summary.customerAdvanceCashTotal, 0.001)
        assertEquals(600.0, summary.cashAddedTotal, 0.001) // 200 + 400
        assertEquals(50.0, summary.supplierRefundCashTotal, 0.001)

        // Cash Out rows
        assertEquals(0.0, summary.cashPurchasesTotal, 0.001)
        assertEquals(40.0, summary.cashRefundsTotal, 0.001)
        assertEquals(150.0, summary.udharGivenTotal, 0.001)
        assertEquals(30.0, summary.advanceReturnedTotal, 0.001)
        assertEquals(60.0, summary.cashExpensesTotal, 0.001)
        assertEquals(90.0, summary.personalWithdrawalTotal, 0.001)
        assertEquals(500.0, summary.bankDepositTotal, 0.001)
        assertEquals(400.0, summary.cashPayrollTotal, 0.001) // 300 salary + 100 advance (UPI salary excluded, sal_exp/adv_exp deduped)

        // Info Only
        assertEquals(450.0, summary.upiPurchasesTotal, 0.001)
        assertEquals(700.0, summary.upiExpensesTotal, 0.001) // 120 (UPI exp) + 80 (BANK exp) + 500 (UPI salary)

        // Sum invariants
        val sumCashInRows = summary.cashSalesTotal +
            summary.khataCashCollected +
            summary.customerAdvanceCashTotal +
            summary.cashAddedTotal +
            summary.supplierRefundCashTotal
        assertEquals(1350.0, sumCashInRows, 0.001)
        assertEquals(sumCashInRows, summary.totalCashIn, 0.001)

        val sumCashOutRows = summary.cashPurchasesTotal +
            summary.cashRefundsTotal +
            summary.udharGivenTotal +
            summary.advanceReturnedTotal +
            summary.cashExpensesTotal +
            summary.personalWithdrawalTotal +
            summary.bankDepositTotal +
            summary.cashPayrollTotal
        assertEquals(1270.0, sumCashOutRows, 0.001)
        assertEquals(sumCashOutRows, summary.totalCashOut, 0.001)

        // Should Be = 610 + 1350 - 1270 = 690
        assertEquals(690.0, summary.expectedCash, 0.001)
        assertFalse(summary.isExpectedCashNegative)
    }

    @Test
    fun negativeExpectedCash_flagsWarningFlagWithoutClampingToZero() {
        val nowMs = System.currentTimeMillis()
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)
        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s1", datetime = dayStart + 1000, finalAmount = 200.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = listOf(
                CashDrawerMovement(id = "m1", datetime = dayStart + 2000, type = GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT, amount = 500.0)
            ),
            closings = emptyList(),
            nowMillis = nowMs
        )
        assertEquals(-300.0, summary.expectedCash, 0.001)
        assertTrue(summary.isExpectedCashNegative)
    }

    @Test
    fun historySummaryTotals_computesNetVarFromActualCountedMinusShouldBe() {
        val c1 = CashRegisterClosing(
            id = "c1",
            shiftDate = "2026-12-13",
            expectedCash = 1000.0,
            countedCash = 1490.0,
            variance = 9999.0 // intentionally stale stored variance
        )
        val c2 = CashRegisterClosing(
            id = "c2",
            shiftDate = "2026-12-14",
            expectedCash = 500.0,
            countedCash = 566.0,
            variance = 1111.0 // intentionally stale stored variance
        )
        val c3 = CashRegisterClosing(
            id = "c3",
            shiftDate = "2026-12-15",
            expectedCash = 2000.0,
            countedCash = 1950.0,
            variance = 599.0 // intentionally stale stored variance
        )

        val totals = GallaRegisterCalculator.computeHistorySummaryTotals(listOf(c1, c2, c3))
        // Sum of (Actual Counted - Should Be): +490 + 66 - 50 = +506
        assertEquals(506.0, totals.netVariance, 0.001)

        // VARIANCE_ONLY filter should also classify using Actual Counted - Should Be
        val matchedWithStaleVar = CashRegisterClosing(
            id = "c-matched",
            shiftDate = "2026-12-15",
            expectedCash = 1000.0,
            countedCash = 1000.0,
            variance = 500.0
        )
        val filtered = GallaRegisterCalculator.filterClosingsHistory(
            closings = listOf(c1, matchedWithStaleVar),
            query = "",
            filter = GallaHistoryDateFilter.VARIANCE_ONLY
        )
        assertEquals(listOf("c1"), filtered.map { it.id })
    }

    @Test
    fun handoverAndRetained_capsKeptAtCountedCashAndComputesOwnerCash() {
        val (keptCapped, handedCapped) = GallaRegisterCalculator.resolveHandoverAndRetained(
            countedCash = 400.0,
            retainedFloatInput = 610.0
        )
        assertEquals(400.0, keptCapped, 0.001)
        assertEquals(0.0, handedCapped, 0.001)

        val (keptNormal, handedNormal) = GallaRegisterCalculator.resolveHandoverAndRetained(
            countedCash = 5610.0,
            retainedFloatInput = 610.0
        )
        assertEquals(610.0, keptNormal, 0.001)
        assertEquals(5000.0, handedNormal, 0.001)
    }

    @Test
    fun explainedClosingAndLegacyReclassification_excludeExplainedFromNetVarWithoutMutatingOldClosings() {
        val explainedClosing = CashPocketEngine.prepareClosingSubmission(
            closing = CashRegisterClosing(
                id = "c-explained",
                shiftDate = "2026-12-17",
                closedAt = 2_000_000L,
                expectedCash = 1000.0,
                countedCash = 9070.0,
                retainedFloatForNextDay = 1000.0,
                movedToReserveAmount = 6500.0,
                handedOverAmount = 1570.0,
                varianceReason = VarianceReason.OWNER_ADDED_CASH.key
            ),
            activeShiftId = "shift_1",
            nowMs = 2_000_000L
        ).closing

        // Old legacy closing stays Extra +500 even if notes/reason mention cash until owner edits it
        val legacyClosing = CashRegisterClosing(
            id = "c-legacy",
            shiftDate = "2026-12-16",
            closedAt = 1_000_000L,
            expectedCash = 1000.0,
            countedCash = 1500.0,
            variance = 500.0,
            retainedFloatForNextDay = 500.0,
            handedOverAmount = 1000.0,
            varianceReason = VarianceReason.OWNER_ADDED_CASH.key,
            explainedDifferenceAmount = 0.0
        )
        assertFalse(GallaRegisterCalculator.isExplainedDifference(legacyClosing))
        assertTrue(GallaRegisterCalculator.isExplainedDifference(explainedClosing))

        val totalsBeforeReclassify = GallaRegisterCalculator.computeHistorySummaryTotals(
            listOf(explainedClosing, legacyClosing)
        )
        // Explained contributes 0 to Net Var; untouched legacy still contributes +500
        assertEquals(500.0, totalsBeforeReclassify.netVariance, 0.001)
        val varianceOnlyBefore = GallaRegisterCalculator.filterClosingsHistory(
            closings = listOf(explainedClosing, legacyClosing),
            query = "",
            filter = GallaHistoryDateFilter.VARIANCE_ONLY
        )
        assertEquals(listOf("c-legacy"), varianceOnlyBefore.map { it.id })

        // Owner manually edits legacy closing via Reclassify difference
        val reclassifiedLegacy = GallaRegisterCalculator.recalculateEditedClosing(
            existing = legacyClosing,
            newDenomCount = GallaDenominationCount(
                entryMode = GallaCashEntryMode.DIRECT_TOTAL,
                directTotalRupees = 1500.0
            ),
            newRetainedFloatInput = 500.0,
            newNotes = "",
            updatedAtMillis = 3_000_000L,
            newMoveToReserve = 0.0,
            newHandToOwner = 1000.0,
            newVarianceReason = VarianceReason.OWNER_ADDED_CASH.key
        )
        assertEquals(0.0, reclassifiedLegacy.variance, 0.001)
        assertEquals(500.0, reclassifiedLegacy.explainedDifferenceAmount, 0.001)
        val totalsAfterReclassify = GallaRegisterCalculator.computeHistorySummaryTotals(
            listOf(explainedClosing, reclassifiedLegacy)
        )
        assertEquals(0.0, totalsAfterReclassify.netVariance, 0.001)
    }

    @Test
    fun currentShiftDrawerLedger_startsWithOpeningAndAddsUpExactlyWithoutClosedShiftEntries() {
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 18, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)

        // Prior day closing moved ₹6500 to Reserve and kept ₹1170 in Drawer for today
        val dec17Closing = CashRegisterClosing(
            id = "close-dec17",
            shiftDate = "2026-12-17",
            closedAt = dayStart - 3_600_000L,
            countedCash = 7670.0,
            retainedFloatForNextDay = 1170.0,
            movedToReserveAmount = 6500.0,
            handedOverAmount = 0.0
        )

        val closedShiftReserveEntry = com.example.data.model.CashLedgerEntry(
            id = CashLedgerIds.closingToReserveOut("close-dec17"),
            pocket = CashPocket.DRAWER.key,
            direction = LedgerDirection.OUT.key,
            amount = 6500.0,
            type = "CLOSING_TO_RESERVE",
            shiftId = "shift_initial",
            createdAt = dec17Closing.closedAt
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = listOf(
                Sale(id = "s-1", datetime = dayStart + 10_000L, finalAmount = 640.0, paymentMode = "CASH")
            ),
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = emptyList(),
            expenses = listOf(
                Expense(id = "e-1", date = "2026-12-18 11:00", category = "Tea", amount = 200.0, paymentMode = "CASH")
            ),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = emptyList(),
            closings = listOf(dec17Closing),
            cashLedgerEntries = listOf(closedShiftReserveEntry),
            nowMillis = nowMs
        )
        // Drawer should be 1170 + 640 - 200 = 1610
        assertEquals(1610.0, summary.expectedCash, 0.001)

        val drawerRows = GallaRegisterCalculator.buildCurrentShiftDrawerLedgerEntries(summary, isBn = false)
        assertEquals("OPENING_BALANCE", drawerRows.first().type)
        assertEquals("Opening (kept from last closing)", drawerRows.first().note)
        assertEquals(1170.0, drawerRows.first().amount, 0.001)
        assertTrue(drawerRows.none { it.type == "CLOSING_TO_RESERVE" })

        val signedSum = drawerRows.sumOf { row ->
            if (row.direction == LedgerDirection.OUT.key) -row.amount else row.amount
        }
        assertEquals(summary.expectedCash, signedSum, 0.001)
    }

    @Test
    fun manualCreditGoodsVsCashUdhar_followsDrawerRulesAndUpdatesCreditGivenToday() {
        val nowMs = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 18, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayStart = PnlCalculations.startOfTodayMillis(nowMs)

        val sharedCreditId = "shared-credit-1"
        val sharedCreditTime = dayStart + 25_000L
        val movements = listOf(
            // Goods credit: non-cash -> must NOT alter expectedCash or Drawer ledger
            CashDrawerMovement(
                id = sharedCreditId,
                datetime = sharedCreditTime,
                type = GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN,
                amount = 450.0,
                customerId = "c1",
                customerName = "Ramesh",
                linkedLedgerId = sharedCreditId,
                sourceRef = sharedCreditId,
                note = "Atta + Oil on credit"
            ),
            // Cash given / Udhar: cash out -> MUST reduce expectedCash and appear in Drawer ledger
            CashDrawerMovement(
                id = "udhar-cash-1",
                datetime = dayStart + 35_000L,
                type = GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN,
                amount = 150.0,
                customerId = "c2",
                customerName = "Bapi",
                linkedLedgerId = "udhar-cash-1",
                sourceRef = "udhar-cash-1",
                note = "Cash loan"
            )
        )
        val sales = listOf(
            Sale(id = "s-cash", datetime = dayStart + 10_000L, finalAmount = 1000.0, paymentMode = "CASH"),
            Sale(id = "s-credit", datetime = dayStart + 15_000L, finalAmount = 300.0, paymentMode = "CREDIT", customerId = "c1", customerName = "Ramesh")
        )
        val ledger = listOf(
            LedgerEntry(
                id = sharedCreditId,
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "Ramesh",
                type = "CREDIT_GIVEN",
                amount = 450.0,
                datetime = sharedCreditTime,
                note = "Atta + Oil on credit",
                referenceId = sharedCreditId
            ),
            LedgerEntry(
                id = "udhar-cash-1",
                partyType = "CUSTOMER",
                partyId = "c2",
                partyName = "Bapi",
                type = "CREDIT_GIVEN",
                amount = 150.0,
                datetime = dayStart + 35_000L,
                note = "Cash loan",
                referenceId = "udhar-cash-1"
            )
        )

        val summary = GallaRegisterCalculator.calculateLiveSummary(
            sales = sales,
            saleItems = emptyList(),
            saleReturns = emptyList(),
            returnItems = emptyList(),
            products = emptyList(),
            ledgerEntries = ledger,
            expenses = emptyList(),
            purchases = emptyList(),
            salaryPayments = emptyList(),
            movements = movements,
            closings = emptyList(),
            nowMillis = nowMs
        )

        // Drawer expected cash: 1000 (cash sale) - 150 (cash udhar) = 850 (Goods credit 450 & credit bill 300 untouched)
        assertEquals(450.0, summary.manualCreditGoodsTotal, 0.001)
        assertEquals(150.0, summary.udharGivenTotal, 0.001)
        assertEquals(300.0, summary.creditSalesTotal, 0.001)
        assertEquals(900.0, summary.creditGivenTodayTotal, 0.001)
        assertEquals(150.0, summary.totalCashOut, 0.001)
        assertEquals(850.0, summary.expectedCash, 0.001)
        assertEquals(1, summary.itemsFor(GallaCategory.MANUAL_CREDIT_GOODS).size)

        // Drawer ledger contains Cash Udhar OUT (-150), excludes Goods Credit
        val drawerEntries = GallaRegisterCalculator.buildCurrentShiftDrawerLedgerEntries(summary, isBn = false)
        assertTrue(drawerEntries.any { it.type == GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN })
        assertTrue(drawerEntries.none { it.type == GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN })
        val drawerSignedSum = drawerEntries.sumOf { if (it.direction == LedgerDirection.OUT.key) -it.amount else it.amount }
        assertEquals(850.0, drawerSignedSum, 0.001)

        // Closing + Z-report include Credit Given Today
        val closing = CashRegisterClosing(
            id = "close-credit-test",
            shiftDate = "2026-12-18",
            expectedCash = summary.expectedCash,
            countedCash = 850.0,
            cashSalesTotal = summary.cashSalesTotal,
            creditSalesTotal = summary.creditSalesTotal,
            manualCreditGoodsTotal = summary.manualCreditGoodsTotal,
            udharGivenTotal = summary.udharGivenTotal
        )
        assertEquals(900.0, GallaRegisterCalculator.creditGivenTodayForClosing(closing), 0.001)
        val zText = GallaRegisterCalculator.buildBilingualZReportText(closing, isBn = false)
        assertTrue(zText.contains("Credit Given Today"))
        assertTrue(zText.contains("900.00"))
    }

    @Test
    fun findMissingCustomerCreditsForGalla_detectsOnlyUnlinkedManualCustomerCredits() {
        val nowMs = 1_700_000_000_000L
        val sales = listOf(
            Sale(id = "sale-uuid-1", datetime = nowMs - 10_000L, finalAmount = 200.0, paymentMode = "CREDIT")
        )
        val movements = listOf(
            CashDrawerMovement(
                id = "linked-1",
                datetime = nowMs - 5_000L,
                type = GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN,
                amount = 100.0,
                linkedLedgerId = "linked-1"
            ),
            CashDrawerMovement(
                id = "mv-diff-id",
                datetime = nowMs - 4_000L,
                type = GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN,
                amount = 250.0,
                linkedLedgerId = "ledger-linked-via-field"
            )
        )
        val entries = listOf(
            // Missing manual CREDIT_GIVEN -> MUST be detected
            LedgerEntry(
                id = "missing-credit-1",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "Suman",
                type = "CREDIT_GIVEN",
                amount = 500.0,
                datetime = nowMs - 2_000L,
                note = "Manual goods credit"
            ),
            // Missing legacy manual DEBIT -> MUST be detected
            LedgerEntry(
                id = "missing-debit-2",
                partyType = "CUSTOMER",
                partyId = "c2",
                partyName = "Raju",
                type = "DEBIT",
                amount = 320.0,
                datetime = nowMs - 3_000L,
                note = "Legacy manual udhar"
            ),
            // Already linked by same id -> MUST be skipped
            LedgerEntry(
                id = "linked-1",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "Suman",
                type = "CREDIT_GIVEN",
                amount = 100.0,
                datetime = nowMs - 5_000L
            ),
            // Already linked via linkedLedgerId -> MUST be skipped
            LedgerEntry(
                id = "ledger-linked-via-field",
                partyType = "CUSTOMER",
                partyId = "c2",
                partyName = "Raju",
                type = "CREDIT_GIVEN",
                amount = 250.0,
                datetime = nowMs - 4_000L,
                referenceId = "mv-diff-id"
            ),
            // POS Sale entry (SALE prefix & Sale.id) -> MUST be skipped
            LedgerEntry(
                id = "pos-sale-entry",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "Suman",
                type = "CREDIT_GIVEN",
                amount = 200.0,
                datetime = nowMs - 10_000L,
                referenceId = "sale-uuid-1"
            ),
            LedgerEntry(
                id = "pos-sale-prefix",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "Suman",
                type = "CREDIT_GIVEN",
                amount = 120.0,
                datetime = nowMs - 9_000L,
                referenceId = "SALE_20261218_1"
            ),
            // Opening balance & supplier & payment -> MUST be skipped
            LedgerEntry(
                id = "opening-entry",
                partyType = "CUSTOMER",
                partyId = "c3",
                partyName = "Tapan",
                type = "CREDIT_GIVEN",
                amount = 900.0,
                datetime = nowMs - 8_000L,
                referenceId = "OPENING_BAL"
            ),
            LedgerEntry(
                id = "payment-received",
                partyType = "CUSTOMER",
                partyId = "c1",
                partyName = "Suman",
                type = "PAYMENT_RECEIVED",
                amount = 150.0,
                datetime = nowMs - 1_000L
            ),
            LedgerEntry(
                id = "supplier-debit",
                partyType = "SUPPLIER",
                partyId = "sup1",
                partyName = "Wholesale",
                type = "CREDIT_GIVEN",
                amount = 800.0,
                datetime = nowMs - 1_000L
            )
        )

        val candidates = GallaRegisterCalculator.findMissingCustomerCreditsForGalla(
            customers = listOf(
                com.example.data.model.Customer(id = "c1", name = "Suman"),
                com.example.data.model.Customer(id = "c2", name = "Raju"),
                com.example.data.model.Customer(id = "c3", name = "Tapan")
            ),
            ledgerEntries = entries,
            movements = movements,
            sales = sales
        )

        assertEquals(listOf("missing-credit-1", "missing-debit-2"), candidates.map { it.ledgerEntryId })
        assertEquals(500.0, candidates[0].amount, 0.001)
        assertEquals("Suman", candidates[0].customerName)
        assertEquals(320.0, candidates[1].amount, 0.001)
    }
}

