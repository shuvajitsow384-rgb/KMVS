package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class KhataMirrorItem(
    val n: String,
    val nb: String = "",
    val q: String,
    val r: Double,
    val a: Double
) {
    fun toFirestoreMap(): Map<String, Any> {
        val map = linkedMapOf<String, Any>(
            "n" to n,
            "q" to q,
            "r" to r,
            "a" to a
        )
        if (nb.isNotBlank() && !nb.equals(n, ignoreCase = true)) {
            map["nb"] = nb
        }
        return map
    }
}

data class KhataMirrorDetails(
    val items: List<KhataMirrorItem> = emptyList(),
    val subtotal: Double? = null,
    val discount: Double? = null,
    val total: Double? = null,
    val paidNow: Double? = null,
    val dueAdded: Double? = null,
    val paymentMode: String = "",
    val billNo: String = ""
) {
    val hasAnyDetail: Boolean
        get() = items.isNotEmpty() ||
            subtotal != null ||
            discount != null ||
            total != null ||
            paidNow != null ||
            dueAdded != null ||
            paymentMode.isNotBlank() ||
            billNo.isNotBlank()

    fun toFirestoreFieldsMap(): Map<String, Any> {
        val map = linkedMapOf<String, Any>()
        if (items.isNotEmpty()) {
            map["items"] = items
                .take(KhataEntryDetailsHelper.MAX_MIRROR_ITEMS)
                .map { it.toFirestoreMap() }
        }
        subtotal?.let { map["subtotal"] = KhataEntryDetailsHelper.roundMoney(it) }
        discount?.let { map["discount"] = KhataEntryDetailsHelper.roundMoney(it) }
        total?.let { map["total"] = KhataEntryDetailsHelper.roundMoney(it) }
        paidNow?.let { map["paidNow"] = KhataEntryDetailsHelper.roundMoney(it) }
        dueAdded?.let { map["dueAdded"] = KhataEntryDetailsHelper.roundMoney(it) }
        if (paymentMode.isNotBlank()) {
            map["paymentMode"] = paymentMode.trim().take(80)
        }
        if (billNo.isNotBlank()) {
            map["billNo"] = billNo.trim().take(64)
        }
        return map
    }
}

data class KhataItemsBackfillProgress(
    val eligibleTotal: Int = 0,
    val completedCount: Int = 0,
    val remainingCount: Int = 0,
    val lastBatchWrites: Int = 0,
    val lastBatchEntries: Int = 0,
    val lastRunAtMs: Long = 0L,
    val isRunning: Boolean = false,
    val lastError: String? = null
) {
    val isComplete: Boolean
        get() = eligibleTotal == 0 || remainingCount <= 0
}

/**
 * Pure helper for:
 * 1. Formatting item quantities (clean whole numbers, sub-1 kg -> g, sub-1 L -> ml) and 2-decimal money
 *    consistently across Android View Items and customer web Khata pages.
 * 2. Building privacy-safe compact mirror payloads for `customers/{id}/public_ledger/{entryId}`
 *    and `khata_accounts/{uid}/entries/{entryId}` using existing Sale + SaleItem data.
 *    Never includes costPrice, profit, margin, staff names, or internal IDs.
 */
object KhataEntryDetailsHelper {

    const val MAX_MIRROR_ITEMS = 60

    private val PAYMENT_TYPES = setOf(
        "PAYMENT_RECEIVED",
        "PAYMENT",
        "RETURN_REFUND",
        "CREDIT_REDUCED",
        "REFUND"
    )

    private val DEBIT_TYPES = setOf(
        "SALE_CREDIT",
        "CREDIT_GIVEN",
        "CREDIT",
        "DEBIT",
        "REPLACEMENT_DUE",
        "DUE",
        "OPENING_BALANCE",
        "INITIAL_DUE",
        "OPENING_DUE",
        "OPENING_CREDIT",
        "INTEREST",
        "INTEREST_ACCRUED",
        "INTEREST_CHARGED"
    )

    private val ONLINE_ORDER_NO_REGEX = Regex("""Online\s+order\s+(#[A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val HASH_BILL_NO_REGEX = Regex("""#([A-Za-z0-9_-]{4,24})""")
    private val PAYMENT_VIA_REGEX = Regex("""via\s+([^()]+)$""", RegexOption.IGNORE_CASE)
    private val TRAILING_PAREN_REGEX = Regex("""\(([^()]{2,40})\)\s*$""")

    fun roundMoney(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return (value * 100.0).roundToLong() / 100.0
    }

    fun formatMoney2(value: Double): String {
        return String.format(Locale.US, "%.2f", roundMoney(value))
    }

    fun formatCleanNumber(value: Double): String {
        if (!value.isFinite()) return "0"
        val rounded = (value * 1000.0).roundToLong() / 1000.0
        val whole = rounded.roundToLong()
        if (abs(rounded - whole.toDouble()) < 1e-6) {
            return whole.toString()
        }
        val formatted = String.format(Locale.US, "%.3f", rounded)
            .trimEnd('0')
            .trimEnd('.')
        return if (formatted == "-0" || formatted.isBlank()) "0" else formatted
    }

    /**
     * Formats quantity + unit cleanly without trailing ".0" for whole numbers,
     * and converts fractional kg (< 1) to grams and fractional L (< 1) to ml.
     * Examples:
     * - (0.5, "kg") -> "500 g"
     * - (1.0, "piece") -> "1 piece"
     * - (3.0, "pcs") -> "3 pcs"
     * - (2.5, "kg") -> "2.5 kg"
     * - (0.25, "L") -> "250 ml"
     */
    fun formatQuantityWithUnit(quantity: Double, unitType: String): String {
        val safeQty = if (quantity.isFinite() && quantity >= 0.0) quantity else 0.0
        val cleanUnit = unitType.trim()
        val unitLower = cleanUnit.lowercase(Locale.ROOT)

        if (safeQty > 0.0 && safeQty < 1.0) {
            when (unitLower) {
                "kg", "kgs", "kilogram", "kilograms" -> {
                    val grams = safeQty * 1000.0
                    return "${formatCleanNumber(grams)} g"
                }
                "l", "ltr", "ltrs", "litre", "litres", "liter", "liters" -> {
                    val ml = safeQty * 1000.0
                    return "${formatCleanNumber(ml)} ml"
                }
            }
        }

        val qtyText = formatCleanNumber(safeQty)
        return if (cleanUnit.isBlank()) qtyText else "$qtyText $cleanUnit"
    }

    /**
     * Formats a single SaleItem line for the Android CustomerLedgerDialog ("View Items" & "Bills & Orders").
     * Example: "• Mustard Oil — 500 g × ₹140.00 = ₹70.00"
     */
    fun formatAppItemLine(item: SaleItem, isBn: Boolean): String {
        val name = if (isBn && item.productNameBn.isNotBlank()) {
            item.productNameBn.trim()
        } else {
            item.productNameEn.trim().ifBlank { item.productNameBn.trim() }.ifBlank { "Item" }
        }
        val qtyText = formatQuantityWithUnit(item.quantity, item.unitType)
        val rateText = formatMoney2(item.unitPrice)
        val lineAmount = if (item.subtotal > 0.0) item.subtotal else item.quantity * item.unitPrice
        val amtText = formatMoney2(lineAmount)
        return "• $name — $qtyText × ₹$rateText = ₹$amtText"
    }

    fun isPaymentLedgerEntry(entry: LedgerEntry): Boolean {
        val normType = entry.type.trim().uppercase(Locale.ROOT)
        if (normType in PAYMENT_TYPES) return true
        if (normType == "CREDIT" && (entry.note.contains("return", ignoreCase = true) || entry.note.contains("refund", ignoreCase = true))) {
            return true
        }
        if (normType in DEBIT_TYPES) return false
        return !(entry.note.contains("credit", ignoreCase = true) ||
            entry.note.contains("due", ignoreCase = true) ||
            entry.note.contains("opening", ignoreCase = true))
    }

    fun resolveBillNo(
        sale: Sale? = null,
        entryNote: String = "",
        onlineOrderNumber: String = ""
    ): String {
        val cleanOnline = onlineOrderNumber.trim().removePrefix("#")
        if (cleanOnline.isNotBlank()) return "#$cleanOnline"

        val noteOnline = ONLINE_ORDER_NO_REGEX.find(sale?.notes.orEmpty())?.groupValues?.getOrNull(1)
            ?: ONLINE_ORDER_NO_REGEX.find(entryNote)?.groupValues?.getOrNull(1)
        if (!noteOnline.isNullOrBlank()) return noteOnline

        if (sale != null && sale.id.isNotBlank()) {
            return BengaliReceiptTranslator.formatBillNumber(sale.id)
        }
        val noteHash = HASH_BILL_NO_REGEX.find(entryNote)?.value
        if (!noteHash.isNullOrBlank()) return noteHash
        return ""
    }

    fun buildForSale(
        sale: Sale,
        items: List<SaleItem>,
        entry: LedgerEntry? = null,
        configuredPaymentModes: List<PaymentModeOption> = emptyList(),
        onlineOrderNumber: String = ""
    ): KhataMirrorDetails {
        val cappedItems = items.take(MAX_MIRROR_ITEMS).map { item ->
            val enName = item.productNameEn.trim().ifBlank { item.productNameBn.trim() }.ifBlank { "Item" }.take(120)
            val bnName = item.productNameBn.trim().take(120)
            val lineAmt = if (item.subtotal > 0.0) item.subtotal else item.quantity * item.unitPrice
            KhataMirrorItem(
                n = enName,
                nb = if (bnName.isNotBlank() && !bnName.equals(enName, ignoreCase = true)) bnName else "",
                q = formatQuantityWithUnit(item.quantity, item.unitType).take(40),
                r = roundMoney(item.unitPrice),
                a = roundMoney(lineAmt)
            )
        }

        val itemsSum = items.sumOf { if (it.subtotal > 0.0) it.subtotal else it.quantity * it.unitPrice }
        val subtotal = roundMoney(if (sale.totalAmount > 0.0) sale.totalAmount else itemsSum)
        val discount = roundMoney(sale.discount.coerceAtLeast(0.0))
        val total = roundMoney(
            if (sale.finalAmount > 0.0) sale.finalAmount else (subtotal - discount).coerceAtLeast(0.0)
        )
        val paidNow = roundMoney(sale.receivedAmount.coerceAtLeast(0.0))
        val dueAdded = roundMoney(
            when {
                sale.dueAmount > 0.005 -> sale.dueAmount
                entry != null && !isPaymentLedgerEntry(entry) -> entry.amount.coerceAtLeast(0.0)
                else -> (total - paidNow).coerceAtLeast(0.0)
            }
        )
        val modeLabel = PaymentModeRegistry.resolveDisplayLabel(
            rawMode = sale.paymentMode,
            isBn = false,
            configuredModes = configuredPaymentModes
        )
        val billNo = resolveBillNo(
            sale = sale,
            entryNote = entry?.note.orEmpty(),
            onlineOrderNumber = onlineOrderNumber
        )

        return KhataMirrorDetails(
            items = cappedItems,
            subtotal = subtotal,
            discount = discount,
            total = total,
            paidNow = paidNow,
            dueAdded = dueAdded,
            paymentMode = modeLabel,
            billNo = billNo
        )
    }

    fun buildForPayment(
        entry: LedgerEntry,
        rawPaymentMode: String = "",
        linkedSale: Sale? = null,
        configuredPaymentModes: List<PaymentModeOption> = emptyList()
    ): KhataMirrorDetails {
        val inferredRawMode = rawPaymentMode.trim().ifBlank {
            extractPaymentModeFromNote(entry.note)
        }
        val modeLabel = if (inferredRawMode.isNotBlank()) {
            PaymentModeRegistry.resolveDisplayLabel(
                rawMode = inferredRawMode,
                isBn = false,
                configuredModes = configuredPaymentModes
            )
        } else {
            ""
        }
        val billNo = resolveBillNo(
            sale = linkedSale,
            entryNote = entry.note
        )
        return KhataMirrorDetails(
            items = emptyList(),
            paidNow = roundMoney(entry.amount.coerceAtLeast(0.0)),
            paymentMode = modeLabel,
            billNo = billNo
        )
    }

    fun buildForEntry(
        entry: LedgerEntry,
        linkedSale: Sale?,
        saleItems: List<SaleItem>,
        configuredPaymentModes: List<PaymentModeOption> = emptyList(),
        rawPaymentMode: String = "",
        onlineOrderNumber: String = ""
    ): KhataMirrorDetails? {
        if (isPaymentLedgerEntry(entry)) {
            val details = buildForPayment(
                entry = entry,
                rawPaymentMode = rawPaymentMode.ifBlank { linkedSale?.paymentMode.orEmpty() },
                linkedSale = linkedSale,
                configuredPaymentModes = configuredPaymentModes
            )
            return details.takeIf { it.hasAnyDetail }
        }
        if (linkedSale != null) {
            return buildForSale(
                sale = linkedSale,
                items = saleItems,
                entry = entry,
                configuredPaymentModes = configuredPaymentModes,
                onlineOrderNumber = onlineOrderNumber
            )
        }
        // Manual credit entry without a linked Sale: keep just its note (no items array)
        return null
    }

    private fun extractPaymentModeFromNote(note: String): String {
        val trimmed = note.trim()
        if (trimmed.isBlank()) return ""
        val viaMatch = PAYMENT_VIA_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!viaMatch.isNullOrBlank()) return viaMatch
        if (trimmed.startsWith("Claim #", ignoreCase = true) || trimmed.contains("UPI", ignoreCase = true)) {
            return PaymentModeRegistry.ID_UPI
        }
        val parenMatch = TRAILING_PAREN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!parenMatch.isNullOrBlank() &&
            !parenMatch.equals("Credit", ignoreCase = true) &&
            !parenMatch.contains("claim", ignoreCase = true)
        ) {
            return parenMatch
        }
        return ""
    }
}
