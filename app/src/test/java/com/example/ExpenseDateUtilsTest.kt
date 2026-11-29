package com.example

import com.example.data.model.Expense
import com.example.util.ExpenseDateUtils
import com.example.util.ExpensePeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ExpenseDateUtilsTest {

    @Test
    fun `isPersonalUseExpense detects category variants and personal note prefixes`() {
        assertTrue(ExpenseDateUtils.isPersonalUseExpense(Expense(category = "PERSONAL_USE", note = "Lunch")))
        assertTrue(ExpenseDateUtils.isPersonalUseExpense(Expense(category = "PERSONAL", note = "Cash")))
        assertTrue(ExpenseDateUtils.isPersonalUseExpense(Expense(category = "OTHER", note = "Personal use: SilkCut")))
        assertFalse(ExpenseDateUtils.isPersonalUseExpense(Expense(category = "ELECTRICITY", note = "Shop Bill")))
        assertFalse(ExpenseDateUtils.isPersonalUseExpense(Expense(category = "FOOD_TEA", note = "Staff Tea")))
    }

    @Test
    fun `formatTimeLower12h formats 24h strings to lowercase 12h clock`() {
        assertEquals("09:06 pm", ExpenseDateUtils.formatTimeLower12h("2026-11-12 21:06"))
        assertEquals("05:52 am", ExpenseDateUtils.formatTimeLower12h("2026-10-30 05:52"))
        assertEquals("", ExpenseDateUtils.formatTimeLower12h("2026-11-12"))
    }

    @Test
    fun `filterExpensesByPeriod filters month offsets accurately`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 13, 16, 18, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis

        val novExpense = Expense(id = "e1", date = "2026-11-11 08:53", category = "PERSONAL_USE", amount = 1060.0)
        val octExpense = Expense(id = "e2", date = "2026-10-30 05:52", category = "ELECTRICITY", amount = 978.0)

        val currentMonthList = ExpenseDateUtils.filterExpensesByPeriod(
            listOf(novExpense, octExpense),
            ExpensePeriod.MONTH,
            0,
            now
        )
        assertEquals(listOf("e1"), currentMonthList.map { it.id })

        val prevMonthList = ExpenseDateUtils.filterExpensesByPeriod(
            listOf(novExpense, octExpense),
            ExpensePeriod.MONTH,
            -1,
            now
        )
        assertEquals(listOf("e2"), prevMonthList.map { it.id })

        assertEquals(
            "This Month (November 2026)",
            ExpenseDateUtils.formatPeriodLabel(ExpensePeriod.MONTH, 0, isBn = false, nowMillis = now)
        )
        assertEquals(
            "October 2026",
            ExpenseDateUtils.formatPeriodLabel(ExpensePeriod.MONTH, -1, isBn = false, nowMillis = now)
        )
    }

    @Test
    fun `groupExpensesByDay computes Today Yesterday headers and Shop vs Personal totals`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 13, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val yestCal = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val yestStr = sdf.format(yestCal.time)

        val expenses = listOf(
            Expense(id = "1", date = "$yestStr 21:06", category = "PERSONAL_USE", amount = 3000.0, note = "Personal use: trading Loss"),
            Expense(id = "2", date = "2026-11-11 08:53", category = "PERSONAL_USE", amount = 1060.0, note = "Personal use: Item"),
            Expense(id = "3", date = "2026-11-11 10:00", category = "FOOD_TEA", amount = 200.0, note = "Tea & Snacks")
        )

        val groups = ExpenseDateUtils.groupExpensesByDay(expenses, nowMillis = now, isBn = false)
        assertEquals(2, groups.size)

        assertEquals("Yesterday", groups[0].headerLabel)
        assertEquals(0.0, groups[0].shopTotal, 0.001)
        assertEquals(3000.0, groups[0].personalTotal, 0.001)

        assertEquals("11 Nov 2026", groups[1].headerLabel)
        assertEquals(200.0, groups[1].shopTotal, 0.001)
        assertEquals(1060.0, groups[1].personalTotal, 0.001)
        assertEquals(1260.0, groups[1].grandTotal, 0.001)
    }
}
