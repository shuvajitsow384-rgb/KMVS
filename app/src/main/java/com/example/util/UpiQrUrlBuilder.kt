package com.example.util

import java.net.URLEncoder
import java.util.Locale
import kotlin.math.round

/**
 * Dynamic UPI QR deep-link builder (`buildBillCheckoutUpiPayUrl`).
 * Produces a compact NPCI UPI payment link containing ONLY:
 *   pa (VPA from store profile), pn (URL-encoded store name), am (2 decimals),
 *   cu=INR, tn (short note, e.g. "Bill 254E57").
 */
object UpiQrUrlBuilder {

    const val CURRENCY_INR = "INR"

    private val VPA_REGEX = Regex("^[A-Za-z0-9._-]{2,}@[A-Za-z0-9.-]{2,}$")

    /**
     * Known placeholder/example VPAs that must NEVER be printed on receipts.
     */
    private val PLACEHOLDER_VPAS = setOf(
        "kalimata.store@upi",
        "kalimata@upi",
        "yourupi@upi",
        "yourname@upi",
        "yourname@bank",
        "example@upi",
        "test@upi",
        "demo@upi",
        "placeholder@upi",
        "store@upi",
        "name@handle"
    )

    /**
     * Validates a UPI VPA: non-empty, `name@handle` format, and not a known placeholder.
     */
    fun isValidUpiVpa(vpa: String?): Boolean {
        val trimmed = vpa?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        if (trimmed.lowercase(Locale.ROOT) in PLACEHOLDER_VPAS) return false
        return VPA_REGEX.matches(trimmed)
    }

    /**
     * Returns the trimmed VPA if valid and non-placeholder, otherwise `""`.
     */
    fun sanitizeValidUpiVpa(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (isValidUpiVpa(trimmed)) trimmed else ""
    }

    /**
     * Builds the compact dynamic UPI payment URL for bill checkout and thermal receipt QR codes
     * using exact integer paise (no floating-point rounding drift).
     *
     * Contains ONLY: `pa`, `pn`, `am`, `cu=INR`, `tn`.
     * Returns null when [upiVpa] is blank, invalid, or a placeholder, or when [amountPaise] <= 0.
     */
    fun buildBillCheckoutUpiPayUrl(
        upiVpa: String,
        storeName: String,
        amountPaise: Long,
        billNo: String,
        isDuePayment: Boolean = false,
        customNote: String? = null
    ): String? {
        val cleanVpa = sanitizeValidUpiVpa(upiVpa)
        if (cleanVpa.isBlank()) return null
        if (amountPaise <= 0L) return null

        val cleanStoreName = storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }.take(50)
        val rawBillRef = billNo.trim().removePrefix("#").trim()
        val normalizedBillRef = rawBillRef.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "BILL" }.take(20)

        val note = customNote?.trim()?.takeIf { it.isNotBlank() }?.take(30)
            ?: "Bill $normalizedBillRef"

        val rupees = amountPaise / 100L
        val remPaise = amountPaise % 100L
        val formattedAmount = "$rupees.${remPaise.toString().padStart(2, '0')}"

        val queryParams = listOf(
            "pa" to cleanVpa,
            "pn" to encodeQueryValue(cleanStoreName),
            "am" to formattedAmount,
            "cu" to CURRENCY_INR,
            "tn" to encodeQueryValue(note)
        )

        return "upi://pay?" + queryParams.joinToString("&") { (k, v) -> "$k=$v" }
    }

    /**
     * Builds the compact dynamic UPI payment URL for bill checkout and thermal receipt QR codes.
     *
     * Contains ONLY: `pa`, `pn`, `am`, `cu=INR`, `tn`.
     * Returns null when [upiVpa] is blank, invalid, or a placeholder (never uses a hardcoded fallback VPA)
     * or when [amount] is <= 0.
     */
    fun buildBillCheckoutUpiPayUrl(
        upiVpa: String,
        storeName: String,
        amount: Double,
        billNo: String,
        isDuePayment: Boolean = false,
        customNote: String? = null
    ): String? {
        if (!amount.isFinite()) return null
        val amountPaise = round(amount * 100.0).toLong()
        return buildBillCheckoutUpiPayUrl(
            upiVpa = upiVpa,
            storeName = storeName,
            amountPaise = amountPaise,
            billNo = billNo,
            isDuePayment = isDuePayment,
            customNote = customNote
        )
    }

    private fun encodeQueryValue(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
