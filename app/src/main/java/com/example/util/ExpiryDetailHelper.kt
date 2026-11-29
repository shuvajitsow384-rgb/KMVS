package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class ShelfLifeUnit {
    DAYS,
    MONTHS,
    YEARS
}

data class ExpiryStatusSummary(
    val normalizedIso: String,
    val formattedDisplayDate: String,
    val daysRemaining: Int,
    val urgency: ExpiryUrgency,
    val countdownLabel: String,
    val warningMessage: String?
)

/**
 * Pure Kotlin helper for upgraded product expiry entry across Supplier Purchase Bill,
 * Add/Edit Product, and Stock-In flows.
 * Supports:
 * - MM/YYYY resolution to the exact end-of-month ISO date (including leap years)
 * - MFG date + shelf-life auto-calculation
 * - Canonical YYYY-MM-DD normalization from legacy formats (e.g. dd/MM/yyyy)
 * - Live bilingual countdown & urgency warning messages
 */
object ExpiryDetailHelper {

    val MONTH_LABELS_EN = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    val MONTH_LABELS_BN = listOf(
        "জানু", "ফেব্রু", "মার্চ", "এপ্রি", "মে", "জুন",
        "জুলা", "আগ", "সেপ্টে", "অক্টো", "নভে", "ডিসে"
    )

    /**
     * Converts a 1-based [month] (1..12) and 4-digit [year] into the last valid calendar day
     * of that month formatted as `YYYY-MM-DD` (standard FMCG convention for printed MM/YYYY expiry).
     */
    fun resolveMonthYearToIso(month: Int, year: Int): String? {
        if (month !in 1..12 || year !in 2000..2100) return null
        val cal = Calendar.getInstance(Locale.US).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
            val lastDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            set(Calendar.DAY_OF_MONTH, lastDay)
        }
        return formatCalendarIso(cal)
    }

    /**
     * Extracts (month 1..12, 4-digit year) from an existing ISO/formatted expiry string or `MM/YYYY`.
     */
    fun extractMonthYear(rawDate: String): Pair<Int, Int>? {
        val trimmed = rawDate.trim()
        if (trimmed.isBlank()) return null

        val parsed = ExpiryUtils.parseExpiry(trimmed) ?: return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = parsed.timestampMillis
        }
        return (cal.get(Calendar.MONTH) + 1) to cal.get(Calendar.YEAR)
    }

    /**
     * Normalizes any valid expiry string (e.g. `dd/MM/yyyy`, `MM/YYYY`, `YYYY-MM-DD`) into
     * canonical `YYYY-MM-DD`. Returns null if blank or unparseable.
     */
    fun normalizeToIso(rawDate: String): String? {
        val trimmed = rawDate.trim()
        if (trimmed.isBlank()) return null
        val parsed = ExpiryUtils.parseExpiry(trimmed) ?: return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = parsed.timestampMillis
        }
        return formatCalendarIso(cal)
    }

    /**
     * Calculates expiry date in `YYYY-MM-DD` given a manufacturing date and shelf life.
     */
    fun computeExpiryFromMfgAndShelfLife(
        mfgDateRaw: String,
        shelfLifeValue: Int,
        unit: ShelfLifeUnit
    ): String? {
        if (shelfLifeValue <= 0) return null
        val trimmedMfg = mfgDateRaw.trim()
        if (trimmedMfg.isBlank()) return null

        val parsedMfg = ExpiryUtils.parseExpiry(trimmedMfg) ?: return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = parsedMfg.timestampMillis
            when (unit) {
                ShelfLifeUnit.DAYS -> add(Calendar.DAY_OF_YEAR, shelfLifeValue)
                ShelfLifeUnit.MONTHS -> add(Calendar.MONTH, shelfLifeValue)
                ShelfLifeUnit.YEARS -> add(Calendar.YEAR, shelfLifeValue)
            }
        }
        return formatCalendarIso(cal)
    }

    /**
     * Returns today's date in canonical `YYYY-MM-DD`.
     */
    fun todayIso(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return formatCalendarIso(cal)
    }

    /**
     * Builds a rich status summary including countdown text and explicit warning message when
     * the entered expiry date is already expired or expiring soon.
     */
    fun buildStatusSummary(
        expiryDate: String,
        isBn: Boolean,
        thresholdDays: Int = 30,
        nowMillis: Long = System.currentTimeMillis()
    ): ExpiryStatusSummary? {
        val trimmed = expiryDate.trim()
        if (trimmed.isBlank()) return null

        val parsed = ExpiryUtils.parseExpiry(
            rawDate = trimmed,
            thresholdDays = thresholdDays,
            nowMillis = nowMillis
        ) ?: return null

        val cal = Calendar.getInstance().apply { timeInMillis = parsed.timestampMillis }
        val normalizedIso = formatCalendarIso(cal)
        val days = parsed.daysRemaining

        val countdownLabel = when {
            days < 0 -> {
                val ago = -days
                if (isBn) {
                    "মেয়াদ শেষ ($ago দিন আগে)"
                } else {
                    if (ago == 1) "Expired 1 day ago" else "Expired $ago days ago"
                }
            }
            days == 0 -> if (isBn) "আজই মেয়াদ শেষ" else "Expires today"
            days == 1 -> if (isBn) "১ দিন বাকি" else "Expires in 1 day"
            days < 60 -> if (isBn) "$days দিন বাকি" else "Expires in $days days"
            else -> {
                val months = days / 30
                if (isBn) {
                    "প্রায় $months মাস ($days দিন বাকি)"
                } else {
                    "Expires in ~$months mo ($days days)"
                }
            }
        }

        val warningMessage = when (parsed.urgency) {
            ExpiryUrgency.EXPIRED -> if (isBn) {
                "সতর্কতা: এই পণ্যের মেয়াদ ইতিমধ্যে শেষ হয়ে গেছে (${parsed.formattedDate})!"
            } else {
                "Alert: This product is already expired (${parsed.formattedDate})!"
            }
            ExpiryUrgency.EXPIRING_SOON -> if (isBn) {
                if (days == 0) "সতর্কতা: এই পণ্যের মেয়াদ আজই শেষ হচ্ছে!"
                else "সতর্কতা: খুব শীঘ্রই মেয়াদ শেষ হবে ($days দিন বাকি)।"
            } else {
                if (days == 0) "Warning: This product expires today!"
                else "Warning: Expiring soon — only $days day${if (days == 1) "" else "s"} remaining."
            }
            else -> null
        }

        return ExpiryStatusSummary(
            normalizedIso = normalizedIso,
            formattedDisplayDate = parsed.formattedDate,
            daysRemaining = days,
            urgency = parsed.urgency,
            countdownLabel = countdownLabel,
            warningMessage = warningMessage
        )
    }

    private fun formatCalendarIso(cal: Calendar): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(cal.time)
    }
}
