package com.example.util

import com.example.data.model.Sale
import com.example.data.model.SaleItem
import java.net.URI
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale

data class HostingProjectAlignment(
    val isAligned: Boolean,
    val appProjectId: String,
    val hostingProjectId: String,
    val hostingBaseUrl: String,
    val warningMessageEn: String = "",
    val warningMessageBn: String = ""
)

/**
 * Pure Kotlin/JVM-safe helper for:
 * - Generating 48-char cryptographically secure random tokens for `public_bills/{token}`
 * - Building strictly customer-safe `public_bills/{token}` Firestore documents
 *   (NO customer phone, NO staff name/id, NO cost prices)
 * - Normalizing Indian phone numbers and building `https://wa.me/91<phone>?text=...` links
 * - Checking alignment between the app's Firebase project and the public hosting site
 */
object PublicBillHelper {

    const val COLLECTION_PUBLIC_BILLS = "public_bills"
    const val PUBLIC_BILL_TOKEN_LENGTH = 48
    const val DEFAULT_HOSTING_BASE_URL = KhataLinkHelper.WEB_BASE_URL

    private val TOKEN_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray()
    private val secureRandom = SecureRandom()

    /**
     * Generates a cryptographically strong 48-character URL-safe token matching the
     * `shareLinks` token generation pattern.
     */
    fun generatePublicBillToken(length: Int = PUBLIC_BILL_TOKEN_LENGTH): String {
        val safeLen = length.coerceAtLeast(PUBLIC_BILL_TOKEN_LENGTH)
        val bytes = ByteArray(safeLen)
        secureRandom.nextBytes(bytes)
        return buildString(safeLen) {
            for (b in bytes) {
                append(TOKEN_ALPHABET[b.toInt() and 0x3F])
            }
        }
    }

    /**
     * Builds the customer-facing read-only bill URL hosted on the same Firebase project.
     */
    fun buildPublicBillUrl(
        token: String,
        baseUrl: String = DEFAULT_HOSTING_BASE_URL
    ): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        return "$cleanBase/bill/?t=${token.trim()}"
    }

    /**
     * Builds the strictly minimal Firestore payload for `public_bills/{token}`.
     *
     * Privacy & security guarantees:
     * - Stores ONLY: storeName, billNo, date, items (name, qty, unit, unitPrice, subtotal),
     *   subtotalPaise, discountPaise, deliveryChargePaise, roundOffPaise, totalPaise,
     *   paidPaise, duePaise, active, revoked, createdAt.
     * - NEVER includes customerPhone, customerId, staffName, staffId, approvedBy,
     *   discountReason, costPrice, or totalCost.
     */
    fun buildPublicBillDocumentMap(
        storeName: String,
        billNo: String,
        sale: Sale,
        items: List<SaleItem>,
        createdAtValue: Any
    ): Map<String, Any?> {
        val subtotalPaise = CompleteOrderCheckoutLogic.rupeesToPaise(sale.totalAmount).coerceAtLeast(0L)
        val discountPaise = if (sale.discountPaise > 0L) {
            sale.discountPaise
        } else {
            CompleteOrderCheckoutLogic.rupeesToPaise(sale.discount).coerceAtLeast(0L)
        }
        val deliveryChargePaise = sale.deliveryChargePaise.coerceAtLeast(0L)
        val roundOffPaise = sale.roundOffPaise
        val totalPaise = CompleteOrderCheckoutLogic.rupeesToPaise(sale.finalAmount).coerceAtLeast(0L)
        val duePaise = CompleteOrderCheckoutLogic.rupeesToPaise(sale.dueAmount).coerceAtLeast(0L)
        val paidPaise = when {
            duePaise > 0L -> (totalPaise - duePaise).coerceAtLeast(0L)
            sale.receivedAmount > 0.005 -> minOf(
                CompleteOrderCheckoutLogic.rupeesToPaise(sale.receivedAmount).coerceAtLeast(0L),
                totalPaise
            )
            else -> totalPaise
        }

        val safeItems = items.map { item ->
            val unitPricePaise = CompleteOrderCheckoutLogic.rupeesToPaise(item.unitPrice).coerceAtLeast(0L)
            val lineSubPaise = CompleteOrderCheckoutLogic.rupeesToPaise(
                if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
            ).coerceAtLeast(0L)
            linkedMapOf<String, Any>(
                "name" to item.productNameEn.ifBlank { item.productNameBn }.ifBlank { "Item" },
                "qty" to item.quantity,
                "unit" to item.unitType.ifBlank { "piece" },
                "unitPricePaise" to unitPricePaise,
                "subtotalPaise" to lineSubPaise,
                "unitPrice" to CompleteOrderCheckoutLogic.paiseToRupees(unitPricePaise),
                "subtotal" to CompleteOrderCheckoutLogic.paiseToRupees(lineSubPaise)
            )
        }

        return linkedMapOf(
            "storeName" to storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
            "billNo" to billNo.trim().ifBlank { BengaliReceiptTranslator.formatBillNumber(sale.id) },
            "date" to sale.datetime,
            "items" to safeItems,
            "subtotalPaise" to subtotalPaise,
            "discountPaise" to discountPaise,
            "deliveryChargePaise" to deliveryChargePaise,
            "roundOffPaise" to roundOffPaise,
            "totalPaise" to totalPaise,
            "paidPaise" to paidPaise,
            "duePaise" to duePaise,
            "subtotal" to CompleteOrderCheckoutLogic.paiseToRupees(subtotalPaise),
            "discount" to CompleteOrderCheckoutLogic.paiseToRupees(discountPaise),
            "deliveryCharge" to CompleteOrderCheckoutLogic.paiseToRupees(deliveryChargePaise),
            "total" to CompleteOrderCheckoutLogic.paiseToRupees(totalPaise),
            "paid" to CompleteOrderCheckoutLogic.paiseToRupees(paidPaise),
            "due" to CompleteOrderCheckoutLogic.paiseToRupees(duePaise),
            "active" to true,
            "revoked" to false,
            "createdAt" to createdAtValue
        )
    }

    /**
     * Normalizes an Indian phone number to `91XXXXXXXXXX` (12 digits) for `https://wa.me/91<phone>`.
     * Accepts 10-digit numbers (`9876543210`), `0`-prefixed (`09876543210`), `91`-prefixed
     * (`919876543210`), `+91`-prefixed (`+91 98765-43210`), and `0091`-prefixed forms.
     * Returns `null` if blank, contains letters, or is not a valid 10-digit Indian mobile number.
     */
    fun normalizeIndianWhatsappPhone(rawPhone: String?): String? {
        val raw = rawPhone?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (raw.any { it.isLetter() }) return null

        val digits = raw.filter { it.isDigit() }
        val tenDigits = when {
            digits.length == 10 -> digits
            digits.length == 11 && digits.startsWith("0") -> digits.substring(1)
            digits.length == 12 && digits.startsWith("91") -> digits.substring(2)
            digits.length == 14 && digits.startsWith("0091") -> digits.substring(4)
            else -> return null
        }

        if (tenDigits.length != 10) return null
        if (tenDigits.all { it == tenDigits[0] }) return null
        if (tenDigits.first() !in '6'..'9') return null
        return "91$tenDigits"
    }

    /**
     * Builds the prefilled bilingual (English + Bengali) WhatsApp message containing
     * store name, bill number, total, paid/due summary, and the public read-only bill link.
     */
    fun buildBilingualBillMessage(
        storeNameEn: String,
        storeNameBn: String,
        billNo: String,
        totalPaise: Long,
        paidPaise: Long,
        duePaise: Long,
        billUrl: String
    ): String {
        val cleanEn = storeNameEn.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        val cleanBn = storeNameBn.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_BN }
        val cleanBillNo = billNo.trim()
        val totalStr = CompleteOrderCheckoutLogic.formatPaiseRupee(totalPaise.coerceAtLeast(0L))
        val paidStr = CompleteOrderCheckoutLogic.formatPaiseRupee(paidPaise.coerceAtLeast(0L))
        val dueStr = CompleteOrderCheckoutLogic.formatPaiseRupee(duePaise.coerceAtLeast(0L))

        val statusEn = when {
            duePaise > 0L && paidPaise > 0L -> "Paid: $paidStr | Due: $dueStr"
            duePaise > 0L -> "Due (Khata): $dueStr"
            else -> "Paid: $paidStr"
        }
        val statusBn = when {
            duePaise > 0L && paidPaise > 0L -> "জমা: $paidStr | বাকি: $dueStr"
            duePaise > 0L -> "বাকি (খাতা): $dueStr"
            else -> "পরিশোধিত: $paidStr"
        }

        return buildString {
            appendLine("$cleanEn ($cleanBn)")
            appendLine("Bill $cleanBillNo | Total: $totalStr")
            appendLine(statusEn)
            appendLine("বিল $cleanBillNo | মোট: $totalStr | $statusBn")
            append("View your digital bill / ডিজিটাল বিল দেখুন: $billUrl")
        }
    }

    /**
     * Builds the `https://wa.me/91<phone>?text=<encoded>` URL.
     * Returns `null` when [rawPhone] is missing or invalid so callers can offer the Copy Link fallback.
     */
    fun buildWhatsAppBillUri(rawPhone: String?, message: String): String? {
        val normalized = normalizeIndianWhatsappPhone(rawPhone) ?: return null
        val encoded = URLEncoder.encode(message, "UTF-8").replace("+", "%20")
        return "https://wa.me/$normalized?text=$encoded"
    }

    /**
     * Extracts the Firebase project ID from a default Firebase Hosting URL
     * (`https://<projectId>.web.app` or `https://<projectId>.firebaseapp.com`).
     */
    fun extractHostingProjectId(baseUrl: String = DEFAULT_HOSTING_BASE_URL): String? {
        val host = try {
            URI(baseUrl.trim()).host?.lowercase(Locale.ROOT)
        } catch (_: Exception) {
            null
        } ?: return null
        return when {
            host.endsWith(".web.app") -> host.removeSuffix(".web.app").substringBefore('.').ifBlank { null }
            host.endsWith(".firebaseapp.com") -> host.removeSuffix(".firebaseapp.com").substringBefore('.').ifBlank { null }
            else -> null
        }
    }

    /**
     * Verifies that the app's configured Firebase project matches the public hosting site project.
     */
    fun checkProjectAlignment(
        appProjectId: String?,
        hostingBaseUrl: String = DEFAULT_HOSTING_BASE_URL
    ): HostingProjectAlignment {
        val appId = appProjectId?.trim().orEmpty()
        val hostId = extractHostingProjectId(hostingBaseUrl).orEmpty()
        if (appId.isBlank() || hostId.isBlank()) {
            return HostingProjectAlignment(
                isAligned = true,
                appProjectId = appId,
                hostingProjectId = hostId,
                hostingBaseUrl = hostingBaseUrl
            )
        }
        val aligned = appId.equals(hostId, ignoreCase = true)
        return if (aligned) {
            HostingProjectAlignment(
                isAligned = true,
                appProjectId = appId,
                hostingProjectId = hostId,
                hostingBaseUrl = hostingBaseUrl
            )
        } else {
            HostingProjectAlignment(
                isAligned = false,
                appProjectId = appId,
                hostingProjectId = hostId,
                hostingBaseUrl = hostingBaseUrl,
                warningMessageEn = "Public bill site ($hostId) and app Firebase project ($appId) do not match. Shared WhatsApp bill links will not load until both use the same project.",
                warningMessageBn = "পাবলিক বিল সাইট ($hostId) এবং অ্যাপের Firebase প্রজেক্ট ($appId) আলাদা। একই প্রজেক্ট না হলে WhatsApp বিল লিংক খুলবে না।"
            )
        }
    }
}
