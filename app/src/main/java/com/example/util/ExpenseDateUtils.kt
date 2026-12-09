package com.example.util

import com.example.data.model.Expense
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class ExpensePeriod(val enLabel: String, val bnLabel: String) {
    DAY("Day", "দিন"),
    WEEK("Week", "সপ্তাহ"),
    MONTH("Month", "মাস")
}

data class ParsedExpenseDate(
    val dayKey: String,
    val timestampMillis: Long,
    val hasExplicitTime: Boolean
)

data class ExpenseDayGroup(
    val dayKey: String,
    val headerLabel: String,
    val items: List<Expense>,
    val shopTotal: Double,
    val personalTotal: Double,
    val grandTotal: Double
)

object ExpenseDateUtils {

    private val dateTimePatterns = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd'T'HH:mm",
        "dd/MM/yyyy HH:mm",
        "dd-MM-yyyy HH:mm"
    )

    private val dateOnlyPatterns = listOf(
        "yyyy-MM-dd",
        "dd/MM/yyyy",
        "dd-MM-yyyy",
        "dd MMM yyyy"
    )

    fun isPersonalUseExpense(expense: Expense): Boolean {
        return isPersonalUseCategory(expense.category) ||
            expense.note.trim().startsWith("Personal use", ignoreCase = true)
    }

    fun isPersonalUseCategory(category: String): Boolean {
        val norm = category.trim().uppercase(Locale.ROOT)
        return norm == "PERSONAL_USE" ||
            norm == "PERSONAL" ||
            norm == "PERSONAL USE" ||
            norm == "PERSONAL_DRAW" ||
            norm == "OWNER'S DRAWING" ||
            norm == "OWNERS_DRAWING" ||
            norm == "OWNERS DRAWING" ||
            norm == "OWNER DRAWING"
    }

    fun isStockLossExpense(expense: Expense): Boolean {
        return isStockLossCategory(expense.category)
    }

    fun isStockLossCategory(category: String): Boolean {
        val norm = category.trim().uppercase(Locale.ROOT)
        return norm == "STOCK LOSS" || norm == "STOCK_LOSS"
    }

    fun isShopUseExpense(expense: Expense): Boolean {
        return isShopUseCategory(expense.category)
    }

    fun isShopUseCategory(category: String): Boolean {
        val norm = category.trim().uppercase(Locale.ROOT)
        return norm == "SHOP USE" ||
            norm == "SHOP_USE" ||
            norm == "SHOP_EXPENSE" ||
            norm == "SHOP EXPENSE" ||
            norm == "SHOP EXPENSE USE"
    }

    fun parseExpenseDate(rawDate: String): ParsedExpenseDate? {
        val trimmed = rawDate.trim()
        if (trimmed.isBlank()) return null

        for (pattern in dateTimePatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                val date = sdf.parse(trimmed) ?: continue
                val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                return ParsedExpenseDate(
                    dayKey = dayFmt.format(date),
                    timestampMillis = date.time,
                    hasExplicitTime = true
                )
            } catch (_: Exception) {
            }
        }

        for (pattern in dateOnlyPatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                val date = sdf.parse(trimmed) ?: continue
                val cal = Calendar.getInstance().apply {
                    time = date
                    set(Calendar.HOUR_OF_DAY, 12)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                return ParsedExpenseDate(
                    dayKey = dayFmt.format(cal.time),
                    timestampMillis = cal.timeInMillis,
                    hasExplicitTime = false
                )
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun formatTimeLower12h(rawDate: String): String {
        val parsed = parseExpenseDate(rawDate) ?: return ""
        if (!parsed.hasExplicitTime) return ""
        val sdf = SimpleDateFormat("hh:mm a", Locale.US)
        return sdf.format(Date(parsed.timestampMillis)).lowercase(Locale.US)
    }

    fun periodRangeMillis(
        period: ExpensePeriod,
        offset: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = Calendar.getInstance()

        when (period) {
            ExpensePeriod.DAY -> {
                start.add(Calendar.DAY_OF_YEAR, offset)
                end.timeInMillis = start.timeInMillis
                end.add(Calendar.DAY_OF_YEAR, 1)
            }
            ExpensePeriod.WEEK -> {
                start.firstDayOfWeek = Calendar.MONDAY
                start.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                start.add(Calendar.WEEK_OF_YEAR, offset)
                end.timeInMillis = start.timeInMillis
                end.add(Calendar.DAY_OF_YEAR, 7)
            }
            ExpensePeriod.MONTH -> {
                start.set(Calendar.DAY_OF_MONTH, 1)
                start.add(Calendar.MONTH, offset)
                end.timeInMillis = start.timeInMillis
                end.add(Calendar.MONTH, 1)
            }
        }
        return start.timeInMillis to end.timeInMillis
    }

    fun formatPeriodLabel(
        period: ExpensePeriod,
        offset: Int,
        isBn: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val (startMillis, endExclusiveMillis) = periodRangeMillis(period, offset, nowMillis)
        return when (period) {
            ExpensePeriod.DAY -> {
                val dFmt = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
                val datePart = dFmt.format(Date(startMillis))
                when (offset) {
                    0 -> if (isBn) "আজ ($datePart)" else "Today ($datePart)"
                    -1 -> if (isBn) "গতকাল ($datePart)" else "Yesterday ($datePart)"
                    else -> datePart
                }
            }
            ExpensePeriod.WEEK -> {
                val endInclusive = endExclusiveMillis - 86_400_000L
                val sFmt = SimpleDateFormat("dd MMM", Locale.ENGLISH)
                val eFmt = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
                val rangeStr = "${sFmt.format(Date(startMillis))} - ${eFmt.format(Date(endInclusive))}"
                when (offset) {
                    0 -> if (isBn) "এই সপ্তাহ ($rangeStr)" else "This Week ($rangeStr)"
                    -1 -> if (isBn) "গত সপ্তাহ ($rangeStr)" else "Last Week ($rangeStr)"
                    else -> rangeStr
                }
            }
            ExpensePeriod.MONTH -> {
                val mFmt = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
                val monthStr = mFmt.format(Date(startMillis))
                when (offset) {
                    0 -> if (isBn) "এই মাস ($monthStr)" else "This Month ($monthStr)"
                    else -> monthStr
                }
            }
        }
    }

    fun filterExpensesByPeriod(
        expenses: List<Expense>,
        period: ExpensePeriod,
        offset: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): List<Expense> {
        val (startMillis, endMillis) = periodRangeMillis(period, offset, nowMillis)
        return expenses.filter { exp ->
            val parsed = parseExpenseDate(exp.date) ?: return@filter false
            parsed.timestampMillis in startMillis until endMillis
        }.sortedByDescending { exp ->
            parseExpenseDate(exp.date)?.timestampMillis ?: 0L
        }
    }

    fun formatDayHeaderLabel(
        dayKey: String,
        nowMillis: Long = System.currentTimeMillis(),
        isBn: Boolean = false
    ): String {
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayKey = dayFmt.format(Date(nowMillis))
        val yestCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val yesterdayKey = dayFmt.format(yestCal.time)

        return when (dayKey) {
            todayKey -> if (isBn) "আজ" else "Today"
            yesterdayKey -> if (isBn) "গতকাল" else "Yesterday"
            else -> {
                try {
                    val date = dayFmt.parse(dayKey)
                    if (date != null) {
                        SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(date)
                    } else dayKey
                } catch (_: Exception) {
                    dayKey
                }
            }
        }
    }

    fun groupExpensesByDay(
        expenses: List<Expense>,
        nowMillis: Long = System.currentTimeMillis(),
        isBn: Boolean = false
    ): List<ExpenseDayGroup> {
        val grouped = expenses.groupBy { exp ->
            parseExpenseDate(exp.date)?.dayKey ?: exp.date.take(10)
        }

        return grouped.entries
            .sortedByDescending { it.key }
            .map { (dayKey, items) ->
                val sortedItems = items.sortedByDescending { exp ->
                    parseExpenseDate(exp.date)?.timestampMillis ?: 0L
                }
                val personalSum = sortedItems.filter { isPersonalUseExpense(it) }.sumOf { it.amount }
                val shopSum = sortedItems.filterNot { isPersonalUseExpense(it) }.sumOf { it.amount }
                ExpenseDayGroup(
                    dayKey = dayKey,
                    headerLabel = formatDayHeaderLabel(dayKey, nowMillis, isBn),
                    items = sortedItems,
                    shopTotal = shopSum,
                    personalTotal = personalSum,
                    grandTotal = shopSum + personalSum
                )
            }
    }

    fun formatMoney(amount: Double): String {
        return String.format(Locale.US, "%,.2f", amount)
    }
}
