package com.example.util

import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Expense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class OwnerPayoutCalculatorTest {

    private fun millis(year: Int, monthZeroBased: Int, day: Int, hour: Int = 12, minute: Int = 0): Long {
        val cal = Calendar.getInstance()
        cal.set(year, monthZeroBased, day, hour, minute, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun dayStr(ts: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ts))

    @Test
    fun calculatesAllSources_andExcludesDeletedNonCashAndDuplicates() {
        val now = millis(2027, Calendar.JANUARY, 15, 20, 0)
        val todayNoon = millis(2027, Calendar.JANUARY, 15, 12, 0)
        val earlierThisMonth = millis(2027, Calendar.JANUARY, 5, 18, 0)
        val lastMonth = millis(2026, Calendar.DECEMBER, 20, 21, 0)

        val closings = listOf(
            CashRegisterClosing(id = "c1", shiftDate = "2027-01-15", closedAt = todayNoon, handedOverAmount = 500.0, closedByStaffName = "Shuvajit"),
            CashRegisterClosing(id = "c2", shiftDate = "2027-01-05", closedAt = earlierThisMonth, handedOverAmount = 300.0),
            CashRegisterClosing(id = "c3", shiftDate = "2026-12-20", closedAt = lastMonth, handedOverAmount = 1000.0),
            CashRegisterClosing(id = "c_del", shiftDate = "2027-01-15", closedAt = todayNoon, handedOverAmount = 999.0, isDeleted = true),
            CashRegisterClosing(id = "c_zero", shiftDate = "2027-01-15", closedAt = todayNoon, handedOverAmount = 0.0)
        )

        val movements = listOf(
            CashDrawerMovement(id = "m1", datetime = todayNoon + 1000L, type = "PERSONAL_WITHDRAWAL", amount = 200.0, note = "Home groceries"),
            CashDrawerMovement(id = "m2", datetime = earlierThisMonth + 1000L, type = "OWNER_DRAWING", amount = 150.0, note = "Legacy owner draw"),
            CashDrawerMovement(id = "m_bank", datetime = todayNoon, type = "BANK_DEPOSIT", amount = 400.0),
            CashDrawerMovement(id = "m_del", datetime = todayNoon, type = "PERSONAL_WITHDRAWAL", amount = 777.0, isDeleted = true)
        )

        val expenses = listOf(
            // Duplicate of movement m1 (same day + amount) -> MUST be skipped
            Expense(id = "e_dup", date = dayStr(todayNoon), category = "PERSONAL_USE", amount = 200.0, paymentMode = "CASH", note = "Home groceries"),
            // Unique manual cash personal expense -> MUST be included
            Expense(id = "e_unique", date = dayStr(earlierThisMonth), category = "PERSONAL_USE", amount = 75.0, paymentMode = "CASH", note = "Personal tea"),
            // Non-cash UPI personal expense -> MUST be skipped
            Expense(id = "e_upi", date = dayStr(todayNoon), category = "PERSONAL_USE", amount = 120.0, paymentMode = "UPI", note = "UPI personal"),
            // Regular shop expense -> MUST be skipped
            Expense(id = "e_shop", date = dayStr(todayNoon), category = "RENT", amount = 5000.0, paymentMode = "CASH", note = "Shop rent")
        )

        // ALL_TIME: closings (500 + 300 + 1000 = 1800) + withdrawals (200 + 150 + 75 = 425) = 2225
        val allTime = OwnerPayoutCalculator.calculate(
            closings = closings,
            movements = movements,
            expenses = expenses,
            period = OwnerPayoutPeriod.ALL_TIME,
            nowMillis = now
        )
        assertEquals(1800.0, allTime.closingHandoversTotal, 0.001)
        assertEquals(425.0, allTime.personalWithdrawalsTotal, 0.001)
        assertEquals(2225.0, allTime.totalAmount, 0.001)
        assertEquals(6, allTime.entries.size)
        // Sorted newest first
        assertTrue(allTime.entries[0].timestampMillis >= allTime.entries.last().timestampMillis)

        // THIS_MONTH: closings (500 + 300 = 800) + withdrawals (200 + 150 + 75 = 425) = 1225
        val thisMonth = OwnerPayoutCalculator.calculate(
            closings = closings,
            movements = movements,
            expenses = expenses,
            period = OwnerPayoutPeriod.THIS_MONTH,
            nowMillis = now
        )
        assertEquals(800.0, thisMonth.closingHandoversTotal, 0.001)
        assertEquals(425.0, thisMonth.personalWithdrawalsTotal, 0.001)
        assertEquals(1225.0, thisMonth.totalAmount, 0.001)

        // TODAY: closings (500) + withdrawals (200) = 700
        val today = OwnerPayoutCalculator.calculate(
            closings = closings,
            movements = movements,
            expenses = expenses,
            period = OwnerPayoutPeriod.TODAY,
            nowMillis = now
        )
        assertEquals(500.0, today.closingHandoversTotal, 0.001)
        assertEquals(200.0, today.personalWithdrawalsTotal, 0.001)
        assertEquals(700.0, today.totalAmount, 0.001)
    }

    @Test
    fun gallaHistoryFilter_supportsTodayThisMonthAndOwnerPayouts() {
        val now = millis(2027, Calendar.JANUARY, 15, 20, 0)
        val todayClosing = CashRegisterClosing(id = "c1", shiftDate = "2027-01-15", closedAt = millis(2027, Calendar.JANUARY, 15, 19, 0), handedOverAmount = 500.0)
        val monthZeroClosing = CashRegisterClosing(id = "c2", shiftDate = "2027-01-03", closedAt = millis(2027, Calendar.JANUARY, 3, 19, 0), handedOverAmount = 0.0)
        val oldPayoutClosing = CashRegisterClosing(id = "c3", shiftDate = "2026-12-10", closedAt = millis(2026, Calendar.DECEMBER, 10, 19, 0), handedOverAmount = 900.0)
        val all = listOf(todayClosing, monthZeroClosing, oldPayoutClosing)

        val todayOnly = GallaRegisterCalculator.filterClosingsHistory(all, "", GallaHistoryDateFilter.TODAY, now)
        assertEquals(listOf("c1"), todayOnly.map { it.id })

        val monthOnly = GallaRegisterCalculator.filterClosingsHistory(all, "", GallaHistoryDateFilter.THIS_MONTH, now)
        assertEquals(listOf("c1", "c2"), monthOnly.map { it.id })

        val payoutsOnly = GallaRegisterCalculator.filterClosingsHistory(all, "", GallaHistoryDateFilter.OWNER_PAYOUTS, now)
        assertEquals(listOf("c1", "c3"), payoutsOnly.map { it.id })
    }
}
