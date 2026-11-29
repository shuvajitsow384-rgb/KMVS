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

    const val DEFAULT_KHATA_WEB_BASE_URL = "https://kalimatastore.web.app/khata/"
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

    fun buildWebKhataUrl(
        shareToken: String,
        baseUrl: String = DEFAULT_KHATA_WEB_BASE_URL
    ): String {
        val cleanBase = baseUrl.trim().ifBlank { DEFAULT_KHATA_WEB_BASE_URL }.trimEnd('/')
        return "$cleanBase/?t=${shareToken.trim()}"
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
        return entry.partyType.equals("CUSTOMER", ignoreCase = true) && entry.partyId.isNotBlank()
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
}
