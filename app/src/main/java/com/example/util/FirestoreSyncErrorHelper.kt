package com.example.util

import com.google.firebase.firestore.FirebaseFirestoreException
import java.text.SimpleDateFormat
import java.util.Date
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

data class RawSyncErrorDetails(
    val errorCode: String,
    val fullMessage: String,
    val collectionName: String,
    val timestampMs: Long,
    val operation: String = ""
) {
    fun formattedTime(): String =
        SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()).format(Date(timestampMs))

    fun formatClipboardText(
        projectId: String = "",
        databaseId: String = ""
    ): String = buildString {
        appendLine("Error Code: ${errorCode.ifBlank { "UNKNOWN" }}")
        appendLine("Collection: ${collectionName.ifBlank { "unknown" }}")
        if (operation.isNotBlank()) {
            appendLine("Operation: $operation")
        }
        appendLine("Time: ${formattedTime()}")
        if (projectId.isNotBlank()) {
            appendLine("Project: $projectId")
        }
        if (databaseId.isNotBlank()) {
            appendLine("Database: $databaseId")
        }
        append("Message: $fullMessage")
    }
}

/**
 * Translates raw Firebase/Firestore SDK exceptions (such as the cryptic
 * "Failed to get documents from server. ... Run again without setting source to SERVER...")
 * into clear, actionable guidance while filtering out internal coroutine cancellations,
 * deduplicating repeated wrapped cause messages, and NEVER replacing PERMISSION_DENIED
 * with a generic account message.
 */
object FirestoreSyncErrorHelper {

    private val KNOWN_GRPC_CODES = listOf(
        "PERMISSION_DENIED",
        "RESOURCE_EXHAUSTED",
        "FAILED_PRECONDITION",
        "DEADLINE_EXCEEDED",
        "INVALID_ARGUMENT",
        "UNAUTHENTICATED",
        "ALREADY_EXISTS",
        "UNAVAILABLE",
        "NOT_FOUND",
        "OUT_OF_RANGE",
        "UNIMPLEMENTED",
        "DATA_LOSS",
        "ABORTED",
        "INTERNAL",
        "CANCELLED"
    )

    private val KNOWN_COLLECTION_TOKENS = listOf(
        "public_catalog",
        "product_batches",
        "product_full_images",
        "stock_out_entries",
        "ledger_entries",
        "sale_items",
        "held_bills",
        "sales_returns",
        "payment_claims",
        "khata_requests",
        "customer_accounts",
        "store_settings",
        "cash_register_closings",
        "cash_drawer_movements",
        "cash_ledger",
        "cash_balances",
        "reward_coupons",
        "loyalty_transactions",
        "stock_transfers",
        "shop2_payments",
        "shop2_shortages",
        "shop2_charges",
        "products",
        "customers",
        "suppliers",
        "purchases",
        "expenses",
        "sales",
        "orders"
    )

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
        while (cur != null && depth < 6) {
            val msg = cur.message?.trim().orEmpty()
            if (msg.isNotEmpty()) {
                uniqueParts.add(msg)
            }
            cur = cur.cause
            depth++
        }
        return uniqueParts.joinToString(" • ")
    }

    fun extractFirestoreErrorCode(error: Throwable?, fallbackMessage: String = ""): String {
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is FirebaseFirestoreException) {
                return cur.code.name
            }
            cur = cur.cause
            depth++
        }
        val combinedText = buildString {
            val errSummary = extractUniqueCauseSummary(error)
            if (errSummary.isNotBlank()) append(errSummary).append(' ')
            if (fallbackMessage.isNotBlank()) append(fallbackMessage)
        }
        val upper = combinedText.uppercase(Locale.US)
        for (code in KNOWN_GRPC_CODES) {
            if (upper.contains(code)) return code
        }
        val lower = combinedText.lowercase(Locale.US)
        if (lower.contains("permission denied") || lower.contains("missing or insufficient permissions")) {
            return "PERMISSION_DENIED"
        }
        if (error != null) {
            return error::class.java.simpleName.ifBlank { "ERROR" }
        }
        return "ERROR"
    }

    fun extractCompleteRawMessage(error: Throwable?, fallbackMessage: String = ""): String {
        val causeSummary = extractUniqueCauseSummary(error).trim()
        val fallback = fallbackMessage.trim()
        return when {
            causeSummary.isBlank() && fallback.isBlank() -> "Unknown Firestore error"
            causeSummary.isBlank() -> fallback
            fallback.isBlank() -> causeSummary
            causeSummary.contains(fallback) -> causeSummary
            fallback.contains(causeSummary) -> fallback
            else -> "$fallback | $causeSummary"
        }
    }

    fun inferCollectionName(collectionName: String, message: String): String {
        val explicit = collectionName.trim()
        if (explicit.isNotBlank()) return explicit
        val lower = message.lowercase(Locale.US)
        val matched = KNOWN_COLLECTION_TOKENS.filter { lower.contains(it) }
        if (matched.isNotEmpty()) {
            return matched.distinct().joinToString(", ")
        }
        return when {
            lower.contains("product sync") || lower.contains("low-stock alert") || lower.contains("low stock") -> "products"
            lower.contains("customer sync") -> "customers"
            lower.contains("supplier sync") -> "suppliers"
            lower.contains("purchase sync") -> "purchases"
            lower.contains("held bills sync") -> "held_bills"
            lower.contains("sale items sync") -> "sale_items"
            lower.contains("sales sync") -> "sales"
            lower.contains("expense sync") -> "expenses"
            lower.contains("stock-out sync") -> "stock_out_entries"
            lower.contains("ledger sync") -> "ledger_entries"
            lower.contains("batches sync") -> "product_batches"
            lower.contains("payment claims sync") -> "payment_claims"
            lower.contains("khata requests sync") -> "khata_requests"
            lower.contains("approved khata accounts sync") -> "customer_accounts"
            lower.contains("orders sync") -> "orders"
            lower.contains("galla closing sync") -> "cash_register_closings"
            lower.contains("drawer movement sync") -> "cash_drawer_movements"
            lower.contains("cash ledger sync") -> "cash_ledger"
            lower.contains("cash balances sync") -> "cash_balances"
            lower.contains("reward coupon sync") -> "reward_coupons"
            lower.contains("loyalty sync") -> "loyalty_transactions"
            lower.contains("stock transfers sync") -> "stock_transfers"
            lower.contains("shop 2 payments sync") -> "shop2_payments"
            lower.contains("shop 2 shortages sync") -> "shop2_shortages"
            lower.contains("shop 2 charges sync") -> "shop2_charges"
            lower.contains("store settings") -> "store_settings"
            else -> "unknown"
        }
    }

    fun buildRawErrorDetails(
        error: Throwable?,
        fallbackMessage: String = "",
        collectionName: String = "",
        operation: String = "",
        timestampMs: Long = System.currentTimeMillis()
    ): RawSyncErrorDetails {
        val completeMsg = extractCompleteRawMessage(error, fallbackMessage)
        val code = extractFirestoreErrorCode(error, completeMsg)
        val resolvedCollection = inferCollectionName(collectionName, completeMsg)
        return RawSyncErrorDetails(
            errorCode = code,
            fullMessage = completeMsg,
            collectionName = resolvedCollection,
            timestampMs = timestampMs,
            operation = operation.trim()
        )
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
                titleEn = "Cloud Quota or Rate Limit Reached",
                titleBn = "ক্লাউড কোটা বা রেট সীমা পূর্ণ হয়েছে",
                messageEn = "Firebase cloud quota or rate limit was exceeded (auto-retries after ${countdown.formattedHms} at ${countdown.localResetTimeFormatted}). Check Firebase billing/budgets if needed. You can clear this phone locally right now, or transfer store data offline using a Backup JSON (.json) file from your other device.",
                messageBn = "ফায়ারবেস ক্লাউড কোটা বা রেট সীমা পূর্ণ হয়েছে (${countdown.formattedHms} পর ${countdown.localResetTimeFormatted}-এ আবার চেষ্টা হবে)। প্রয়োজনে Firebase বিলিং/বাজেট পরীক্ষা করুন। আপনি এখনই এই ফোনের ডেটা লোকালি মুছতে পারেন অথবা অন্য ডিভাইস থেকে Backup JSON (.json) দিয়ে অফলাইনে ডেটা আনতে পারেন।",
                isQuotaOrServerError = true,
                isOfflineOrUnreachable = false,
                canOfferLocalWipeFallback = true
            )

            isServerSourceUnavailable -> FriendlyCloudError(
                titleEn = "Cloud Server Unreachable or Quota Busy",
                titleBn = "ক্লাউড সার্ভার সংযোগ পাওয়া যাচ্ছে না",
                messageEn = "Could not reach Firebase Cloud server (internet paused, server timeout, or cloud quota/rate limit hit — resets in ${countdown.formattedHms} at ${countdown.localResetTimeFormatted}). You can still clear this phone locally using 'Clear Phone Data Only' or transfer data via Backup JSON (.json).",
                messageBn = "ফায়ারবেস ক্লাউড সার্ভারে সংযোগ করা যায়নি (ইন্টারনেট সমস্যা, সার্ভার টাইমআউট অথবা ক্লাউড কোটা/রেট সীমা — ${countdown.formattedHms} পর ${countdown.localResetTimeFormatted}-এ রিসেট)। আপনি নিচের 'শুধু এই ফোনের ডেটা মুছুন' দিয়ে ফোন পরিষ্কার করতে পারেন বা Backup JSON (.json) দিয়ে ডেটা আনতে পারেন।",
                isQuotaOrServerError = true,
                isOfflineOrUnreachable = true,
                canOfferLocalWipeFallback = true
            )

            isPermissionDenied -> FriendlyCloudError(
                titleEn = "PERMISSION_DENIED",
                titleBn = "PERMISSION_DENIED",
                messageEn = raw.ifBlank { "PERMISSION_DENIED: Missing or insufficient permissions." },
                messageBn = raw.ifBlank { "PERMISSION_DENIED: Missing or insufficient permissions." },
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

