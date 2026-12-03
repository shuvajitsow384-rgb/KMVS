package com.example.util

import java.util.Locale
import kotlinx.coroutines.CancellationException

data class FriendlyCloudError(
    val titleEn: String,
    val titleBn: String,
    val messageEn: String,
    val messageBn: String,
    val isQuotaOrServerError: Boolean,
    val isOfflineOrUnreachable: Boolean,
    val canOfferLocalWipeFallback: Boolean,
    val isCancellation: Boolean = false
) {
    fun message(isBn: Boolean): String = if (isBn) messageBn else messageEn
    fun title(isBn: Boolean): String = if (isBn) titleBn else titleEn
}

/**
 * Translates raw Firebase/Firestore SDK exceptions (such as the cryptic
 * "Failed to get documents from server. ... Run again without setting source to SERVER...")
 * into clear, actionable guidance while filtering out internal coroutine cancellations
 * and deduplicating repeated wrapped cause messages.
 */
object FirestoreSyncErrorHelper {

    fun isCancellationError(error: Throwable?): Boolean {
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is CancellationException) return true
            if (isCancellationMessage(cur.message)) return true
            cur = cur.cause
            depth++
        }
        return false
    }

    fun isCancellationMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase(Locale.US)
        return lower.contains("standalonecoroutine was cancelled") ||
            lower.contains("jobcancellationexception") ||
            lower.contains("deferredcoroutine was cancelled") ||
            lower.contains("scopecoroutine was cancelled") ||
            lower.contains("coroutine was cancelled") ||
            lower.contains("child of the scoped flow was cancelled")
    }

    fun extractUniqueCauseSummary(error: Throwable?): String {
        val uniqueParts = linkedSetOf<String>()
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 5) {
            val msg = cur.message?.trim().orEmpty()
            if (msg.isNotEmpty()) {
                uniqueParts.add(msg)
            }
            cur = cur.cause
            depth++
        }
        return uniqueParts.joinToString(" • ")
    }

    fun classify(error: Throwable?, nowMillis: Long = System.currentTimeMillis()): FriendlyCloudError {
        if (isCancellationError(error)) {
            return FriendlyCloudError(
                titleEn = "Sync Restarted",
                titleBn = "সিঙ্ক পুনরায় শুরু হয়েছে",
                messageEn = "Sync was interrupted while restarting. Tap Sync Now to refresh.",
                messageBn = "পুনরায় শুরু হওয়ার সময় সিঙ্ক থেমে গিয়েছিল। আবার সিঙ্ক করতে ট্যাপ করুন।",
                isQuotaOrServerError = false,
                isOfflineOrUnreachable = false,
                canOfferLocalWipeFallback = false,
                isCancellation = true
            )
        }
        val raw = extractUniqueCauseSummary(error)
        return classifyMessage(raw, nowMillis)
    }

    fun classifyMessage(rawMessage: String?, nowMillis: Long = System.currentTimeMillis()): FriendlyCloudError {
        val raw = rawMessage.orEmpty().trim()
        if (isCancellationMessage(raw)) {
            return FriendlyCloudError(
                titleEn = "Sync Restarted",
                titleBn = "সিঙ্ক পুনরায় শুরু হয়েছে",
                messageEn = "Sync was interrupted while restarting. Tap Sync Now to refresh.",
                messageBn = "পুনরায় শুরু হওয়ার সময় সিঙ্ক থেমে গিয়েছিল। আবার সিঙ্ক করতে ট্যাপ করুন।",
                isQuotaOrServerError = false,
                isOfflineOrUnreachable = false,
                canOfferLocalWipeFallback = false,
                isCancellation = true
            )
        }

        val lower = raw.lowercase(Locale.US)

        val isQuota = lower.contains("resource_exhausted") ||
            lower.contains("quota") ||
            lower.contains("daily usage limit") ||
            lower.contains("429")

        val isServerSourceUnavailable = lower.contains("failed to get documents from server") ||
            lower.contains("source to server") ||
            lower.contains("unavailable") ||
            lower.contains("deadline_exceeded") ||
            lower.contains("network error") ||
            lower.contains("unable to resolve host") ||
            lower.contains("client is offline")

        val isPermissionDenied = lower.contains("permission_denied") ||
            lower.contains("permission denied") ||
            lower.contains("missing or insufficient permissions")

        val countdown = QuotaResetCalculator.computeNextReset(nowMillis)

        return when {
            isQuota -> FriendlyCloudError(
                titleEn = "Firebase Daily Quota Limit Reached",
                titleBn = "ফায়ারবেস দৈনিক কোটা সীমা পূর্ণ হয়েছে",
                messageEn = "Firebase free Spark daily read/write limit was exceeded (resets in ${countdown.formattedHms} at ${countdown.localResetTimeFormatted}). You can clear this phone locally right now, or transfer store data offline using a Backup JSON (.json) file from your other device.",
                messageBn = "ফায়ারবেস ফ্রি Spark দৈনিক রিড/রাইট সীমা পূর্ণ হয়েছে (${countdown.formattedHms} পর ${countdown.localResetTimeFormatted}-এ রিসেট হবে)। আপনি এখনই এই ফোনের ডেটা লোকালি মুছতে পারেন অথবা অন্য ডিভাইস থেকে Backup JSON (.json) দিয়ে অফলাইনে ডেটা আনতে পারেন।",
                isQuotaOrServerError = true,
                isOfflineOrUnreachable = false,
                canOfferLocalWipeFallback = true
            )

            isServerSourceUnavailable -> FriendlyCloudError(
                titleEn = "Cloud Server Unreachable or Quota Busy",
                titleBn = "ক্লাউড সার্ভার সংযোগ পাওয়া যাচ্ছে না",
                messageEn = "Could not reach Firebase Cloud server (internet paused, server timeout, or free Spark daily limit hit — resets in ${countdown.formattedHms} at ${countdown.localResetTimeFormatted}). You can still clear this phone locally using 'Clear Phone Data Only' or transfer data via Backup JSON (.json).",
                messageBn = "ফায়ারবেস ক্লাউড সার্ভারে সংযোগ করা যায়নি (ইন্টারনেট সমস্যা, সার্ভার টাইমআউট অথবা দৈনিক Spark সীমা — ${countdown.formattedHms} পর ${countdown.localResetTimeFormatted}-এ রিসেট)। আপনি নিচের 'শুধু এই ফোনের ডেটা মুছুন' দিয়ে ফোন পরিষ্কার করতে পারেন বা Backup JSON (.json) দিয়ে ডেটা আনতে পারেন।",
                isQuotaOrServerError = true,
                isOfflineOrUnreachable = true,
                canOfferLocalWipeFallback = true
            )

            isPermissionDenied -> FriendlyCloudError(
                titleEn = "Cloud Permission Denied",
                titleBn = "ক্লাউড অনুমতি প্রত্যাখ্যান",
                messageEn = "Your current account does not have permission to modify this Firestore collection. Sign in with the Store Owner Google account or clear only this phone's local cache.",
                messageBn = "বর্তমান অ্যাকাউন্টের এই ফায়ারস্টোর ডেটা পরিবর্তনের অনুমতি নেই। স্টোর মালিক অ্যাকাউন্টে লগইন করুন অথবা শুধু এই ফোনের লোকাল ডেটা মুছুন।",
                isQuotaOrServerError = false,
                isOfflineOrUnreachable = false,
                canOfferLocalWipeFallback = true
            )

            else -> FriendlyCloudError(
                titleEn = "Cloud Sync Error",
                titleBn = "ক্লাউড সিঙ্ক ত্রুটি",
                messageEn = raw.ifBlank { "Could not complete cloud operation. Check internet connection and try again." },
                messageBn = if (raw.isBlank()) "ক্লাউড অপারেশন সম্পন্ন করা যায়নি। ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।" else raw,
                isQuotaOrServerError = QuotaResetCalculator.isQuotaOrServerExhaustedError(raw),
                isOfflineOrUnreachable = false,
                canOfferLocalWipeFallback = true
            )
        }
    }
}
