package com.example.util

import com.google.firebase.firestore.FirebaseFirestoreException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class QuotaResetCountdown(
    val remainingMillis: Long,
    val hours: Long,
    val minutes: Long,
    val seconds: Long,
    val resetAtMillis: Long,
    val localResetTimeFormatted: String
) {
    val formattedHms: String
        get() = String.format(Locale.US, "%02dh %02dm %02ds", hours, minutes, seconds)
}

/**
 * Computes the exact time remaining until Firebase Spark's daily Cloud Firestore quota resets
 * (00:00 America/Los_Angeles, DST-aware) and detects Firestore quota/server-exhaustion errors.
 */
object QuotaResetCalculator {

    private val PACIFIC_TZ: TimeZone = TimeZone.getTimeZone("America/Los_Angeles")

    fun computeNextReset(
        nowMillis: Long = System.currentTimeMillis(),
        displayTimeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault()
    ): QuotaResetCountdown {
        val cal = Calendar.getInstance(PACIFIC_TZ).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val resetAtMillis = cal.timeInMillis
        val remaining = (resetAtMillis - nowMillis).coerceAtLeast(0L)
        val totalSeconds = remaining / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        val formatter = SimpleDateFormat("h:mm a z", locale).apply {
            timeZone = displayTimeZone
        }
        val localResetStr = formatter.format(Date(resetAtMillis))

        return QuotaResetCountdown(
            remainingMillis = remaining,
            hours = hours,
            minutes = minutes,
            seconds = seconds,
            resetAtMillis = resetAtMillis,
            localResetTimeFormatted = localResetStr
        )
    }

    /**
     * Returns the current Firebase Spark billing day key (`yyyy-MM-dd`) in America/Los_Angeles
     * so daily write budgets roll over cleanly at midnight Pacific.
     */
    fun pacificBillingDayKey(nowMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = PACIFIC_TZ
        }
        return formatter.format(Date(nowMillis))
    }

    /**
     * Strict matcher for genuine Firebase Spark daily quota exhaustion (`RESOURCE_EXHAUSTED`,
     * HTTP 429, explicit quota exceeded). Intentionally excludes transient network errors
     * like `UNAVAILABLE` or `Failed to get documents from server` so a brief Wi-Fi drop
     * never triggers a full-day quota circuit-breaker pause.
     */
    fun isHardQuotaExhaustedError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase(Locale.US)
        return lower.contains("resource_exhausted") ||
            lower.contains("quota limit exceeded") ||
            lower.contains("quota exceeded") ||
            lower.contains("daily usage limit") ||
            lower.contains("daily read/write limit") ||
            lower.contains("http 429") ||
            lower.contains("status 429") ||
            lower.contains("code=429") ||
            lower.contains("too many requests") ||
            (lower.contains("quota") && (lower.contains("exceed") || lower.contains("exhaust") || lower.contains("limit")))
    }

    fun isHardQuotaExhaustedThrowable(error: Throwable?): Boolean {
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is FirebaseFirestoreException &&
                cur.code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED
            ) {
                return true
            }
            if (isHardQuotaExhaustedError(cur.message)) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    /**
     * Broad matcher used for user-facing fallback guidance (includes both hard quota errors
     * and server-unreachable errors where local-only fallback actions remain helpful).
     */
    fun isQuotaOrServerExhaustedError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        if (isHardQuotaExhaustedError(message)) return true
        val lower = message.lowercase(Locale.US)
        return lower.contains("quota") ||
            lower.contains("429") ||
            lower.contains("exceeded") ||
            lower.contains("failed to get documents from server") ||
            lower.contains("unavailable")
    }
}
