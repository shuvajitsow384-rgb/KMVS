package com.example.util

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import java.security.SecureRandom
import java.util.Locale

/**
 * Pure Kotlin/JVM-safe helper for Customer Khata share tokens, URLs, shareLinks payloads,
 * live public_ledger eligibility, and web payment claim field normalization.
 */
object KhataLinkHelper {

    const val WEB_BASE_URL = "https://kmvs-49221.web.app"
    const val DEFAULT_KHATA_WEB_BASE_URL = "$WEB_BASE_URL/khata/"
    const val MIN_SHARE_TOKEN_LENGTH = 32
    const val DEFAULT_SHARE_TOKEN_LENGTH = 36

    private const val URL_SAFE_CHARSET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val secureRandom = SecureRandom()

    /**
     * Generates a cryptographically random URL-safe token of at least [MIN_SHARE_TOKEN_LENGTH] characters.
     * Uses bitmask `& 0x3F` over a 64-char URL-safe alphabet for zero modulo bias across all API levels.
     */
    fun generateShareToken(length: Int = DEFAULT_SHARE_TOKEN_LENGTH): String {
        val targetLength = length.coerceAtLeast(MIN_SHARE_TOKEN_LENGTH)
        val bytes = ByteArray(targetLength)
        secureRandom.nextBytes(bytes)
        val sb = StringBuilder(targetLength)
        for (b in bytes) {
            sb.append(URL_SAFE_CHARSET[b.toInt() and 0x3F])
        }
        return sb.toString()
    }

    fun isValidShareToken(token: String?): Boolean {
        val trimmed = token?.trim().orEmpty()
        return trimmed.length >= MIN_SHARE_TOKEN_LENGTH &&
            trimmed.all { it in URL_SAFE_CHARSET }
    }

    /**
     * Extracts a valid Customer Khata share token from a scanned QR text or URL
     * (e.g. "https://kmvs-49221.web.app/khata/?t=<token>" or raw token).
     */
    fun extractShareTokenFromQr(rawQr: String?): String? {
        val clean = rawQr?.trim().orEmpty()
        if (clean.isEmpty()) return null
        if (isValidShareToken(clean)) return clean

        val queryIdx = clean.indexOf('?')
        if (queryIdx >= 0 && queryIdx + 1 < clean.length) {
            val query = clean.substring(queryIdx + 1).substringBefore('#')
            for (pair in query.split('&')) {
                val eqIdx = pair.indexOf('=')
                if (eqIdx > 0) {
                    val key = pair.substring(0, eqIdx).trim().lowercase(Locale.US)
                    val value = pair.substring(eqIdx + 1).trim()
                    if ((key == "t" || key == "token") && isValidShareToken(value)) {
                        return value
                    }
                }
            }
        }
        return null
    }

    fun buildWebKhataUrl(
        shareToken: String,
        baseUrl: String = DEFAULT_KHATA_WEB_BASE_URL
    ): String {
        val cleanToken = shareToken.trim()
        val trimmedBase = baseUrl.trim()
        if (trimmedBase.isBlank() || trimmedBase == DEFAULT_KHATA_WEB_BASE_URL || trimmedBase.trimEnd('/') == WEB_BASE_URL) {
            return WEB_BASE_URL + "/khata/?t=" + cleanToken
        }
        val cleanBase = trimmedBase.trimEnd('/')
        return "$cleanBase/?t=$cleanToken"
    }

    fun buildBilingualShareMessage(
        storeNameEn: String,
        storeNameBn: String,
        customerName: String,
        balance: Double,
        shareUrl: String
    ): String {
        val enStore = storeNameEn.trim().ifBlank { "Kali Mata Variety Store" }
        val bnStore = storeNameBn.trim().ifBlank { "কালীমাতা ভ্যারাইটি স্টোর" }
        val safeCustomer = customerName.trim().ifBlank { "Customer" }
        val formattedBalance = String.format(Locale.US, "%.2f", balance)

        return buildString {
            append("$bnStore — $safeCustomer\n")
            append("বর্তমান বকেয়া (Due): ₹$formattedBalance\n")
            append("আপনার ডিজিটাল খাতা দেখুন ও পেমেন্ট করুন:\n")
            append("$shareUrl\n\n")
            append("$enStore: View your live Digital Khata for $safeCustomer (Due ₹$formattedBalance) at the link above.")
        }
    }

    fun isCustomerLedgerEntry(entry: LedgerEntry): Boolean {
        return entry.partyId.isNotBlank() &&
            (entry.partyType.equals("CUSTOMER", ignoreCase = true) || entry.partyType.isBlank())
    }

    fun buildShareLinkCreateMap(
        customerId: String,
        customerName: String,
        createdAtValue: Any
    ): Map<String, Any> = mapOf(
        "customerId" to customerId,
        "customerName" to customerName,
        "active" to true,
        "revoked" to false,
        "createdAt" to createdAtValue
    )

    fun buildShareLinkNameUpdateMap(
        customerId: String,
        customerName: String,
        updatedAtValue: Any
    ): Map<String, Any> = mapOf(
        "customerId" to customerId,
        "customerName" to customerName,
        "active" to true,
        "revoked" to false,
        "updatedAt" to updatedAtValue
    )

    fun buildShareLinkRevokeMap(revokedAtValue: Any): Map<String, Any> = mapOf(
        "revoked" to true,
        "active" to false,
        "status" to "revoked",
        "revokedAt" to revokedAtValue
    )

    fun isClaimPending(status: String?): Boolean {
        val clean = status?.trim().orEmpty()
        return clean.isEmpty() || clean.equals("pending", ignoreCase = true)
    }

    fun isClaimApproved(status: String?): Boolean {
        val clean = status?.trim()?.lowercase(Locale.US).orEmpty()
        return clean == "approved" || clean == "confirmed"
    }

    fun isClaimRejected(status: String?): Boolean {
        return status?.trim().equals("rejected", ignoreCase = true)
    }

    fun resolveClaimCustomerId(
        fieldCustomerId: String?,
        parentDocId: String?,
        parentCollectionId: String?
    ): String {
        val direct = fieldCustomerId?.trim().orEmpty()
        if (direct.isNotBlank()) return direct
        val parent = parentDocId?.trim().orEmpty()
        if (parent.isNotBlank() && (parentCollectionId.isNullOrBlank() || parentCollectionId == "customers")) {
            return parent
        }
        return ""
    }

    fun extractClaimAmount(data: Map<String, Any?>): Double {
        val primary = (data["claimedAmount"] as? Number)?.toDouble()
        if (primary != null) return primary
        val webField = (data["amount"] as? Number)?.toDouble()
        if (webField != null) return webField
        return data["amount"]?.toString()?.toDoubleOrNull()
            ?: data["claimedAmount"]?.toString()?.toDoubleOrNull()
            ?: 0.0
    }

    fun extractClaimScreenshot(data: Map<String, Any?>): String {
        val legacy = data["screenshotData"]?.toString()?.trim().orEmpty()
        if (legacy.isNotBlank()) return legacy
        return data["screenshot"]?.toString()?.trim().orEmpty()
    }

    fun shouldGenerateShareToken(customer: Customer, regenerate: Boolean): Boolean {
        return regenerate || customer.shareToken.isBlank()
    }

    private val VALID_FIRESTORE_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_@.+:#\\- ]+$")
    private val INVALID_FIRESTORE_DOC_ID_CHAR_REGEX = Regex("[^a-zA-Z0-9_@.+:#\\- ]")

    /**
     * Ensures a Firestore document ID satisfies `isValidDocId(id)` in `firestore.rules`
     * (`^[a-zA-Z0-9_@.+:#\- ]+$`, 1..maxLen chars). Standard UUIDs and alphanumeric IDs
     * are returned unchanged so existing mirror documents merge idempotently.
     */
    fun sanitizeFirestoreDocId(
        rawId: String?,
        fallbackPrefix: String = "entry",
        maxLen: Int = 160
    ): String {
        val safeMax = maxLen.coerceIn(1, 256)
        val trimmed = rawId?.trim().orEmpty()
        if (trimmed.isNotEmpty() && trimmed.length <= safeMax && VALID_FIRESTORE_DOC_ID_REGEX.matches(trimmed)) {
            return trimmed
        }
        val cleaned = INVALID_FIRESTORE_DOC_ID_CHAR_REGEX.replace(trimmed, "_")
            .trim()
            .take(safeMax)
            .trim()
        if (cleaned.isNotEmpty() && VALID_FIRESTORE_DOC_ID_REGEX.matches(cleaned)) {
            return cleaned
        }
        val hashSuffix = trimmed.hashCode().toUInt().toString(16)
        return "${fallbackPrefix}_$hashSuffix".take(safeMax)
    }

    private fun safeRoundedMoney(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return KhataEntryDetailsHelper.roundMoney(value)
    }

    /**
     * Builds a sanitized `khata_accounts/{uid}` summary payload guaranteed to satisfy
     * `isValidKhataAccountSummary(data)` in `firestore.rules`.
     */
    fun sanitizePrivateKhataSummaryMap(
        customer: Customer,
        updatedAtValue: Any
    ): Map<String, Any> {
        val roundedBalance = safeRoundedMoney(customer.balance)
        val roundedLimit = safeRoundedMoney(customer.creditLimit.coerceAtLeast(0.0))
        val availableCredit = safeRoundedMoney((roundedLimit - roundedBalance).coerceAtLeast(0.0))
        return mapOf(
            "customerId" to customer.id.trim().take(160),
            "displayName" to customer.name.trim().ifBlank { "Customer" }.take(200),
            "balance" to roundedBalance,
            "creditLimit" to roundedLimit,
            "availableCredit" to availableCredit,
            "updatedAt" to updatedAtValue
        )
    }

    /**
     * Builds a `(safeEntryDocId, sanitizedPayload)` pair for `khata_accounts/{uid}/entries/{entryId}`
     * guaranteed to satisfy `isValidDocId(entryId)` and `isValidKhataAccountEntry(data)`.
     */
    fun sanitizePrivateKhataEntryMap(
        entry: LedgerEntry,
        mirrorDetails: KhataMirrorDetails?,
        updatedAtValue: Any
    ): Pair<String, Map<String, Any>> {
        val safeEntryId = sanitizeFirestoreDocId(entry.id, fallbackPrefix = "entry", maxLen = 160)
        val map = linkedMapOf<String, Any>(
            "id" to safeEntryId,
            "type" to entry.type.trim().ifBlank { "DEBIT" }.take(64),
            "amount" to safeRoundedMoney(entry.amount),
            "datetime" to entry.datetime,
            "note" to entry.note.take(2000),
            "referenceId" to entry.referenceId.trim().take(160),
            "updatedAt" to updatedAtValue
        )
        val cleanDueDate = entry.dueDate.trim().take(64)
        if (cleanDueDate.isNotBlank()) {
            map["dueDate"] = cleanDueDate
        }
        mirrorDetails?.takeIf { it.hasAnyDetail }?.toFirestoreFieldsMap()?.let { extra ->
            map.putAll(extra)
        }
        return safeEntryId to map
    }
}
