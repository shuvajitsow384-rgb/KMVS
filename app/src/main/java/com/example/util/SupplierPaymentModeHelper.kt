package com.example.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

data class SplitPaymentBreakdown(
    val totalPaid: Double,
    val cashAmount: Double,
    val upiAmount: Double,
    val isCashExceedingTotal: Boolean,
    val isSplitBlank: Boolean
)

/**
 * Pure Kotlin domain helper for Supplier Cash / UPI / Split (Cash + UPI) payments.
 *
 * Encodes Split payments in a backward-compatible format without schema migrations:
 *   `SPLIT [Cash ₹500 + UPI ₹300]`
 * and parses both bracketed `[Cash ₹X + UPI ₹Y]` and parenthesized `(Cash: ₹X, UPI: ₹Y)` formats.
 *
 * Daily Galla rule:
 * - CASH -> full payment deducted from Galla
 * - UPI / BANK / CHEQUE / CREDIT -> ₹0 deducted from Galla
 * - SPLIT -> ONLY the Cash portion deducted from Galla
 */
object SupplierPaymentModeHelper {

    const val MODE_CASH = "CASH"
    const val MODE_UPI = "UPI"
    const val MODE_SPLIT = "SPLIT"
    const val MODE_BANK = "BANK"
    const val MODE_BANK_TRANSFER = "BANK TRANSFER"
    const val MODE_CHEQUE = "CHEQUE"
    const val MODE_CREDIT = "CREDIT"

    private const val EPSILON = 0.005

    private val SPLIT_CASH_REGEX = Regex(
        """cash\s*:?\s*₹?\s*([0-9]+(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val SPLIT_UPI_REGEX = Regex(
        """upi\s*:?\s*₹?\s*([0-9]+(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val FULL_SPLIT_BLOCK_REGEX = Regex(
        """SPLIT\s*(?:\[[^\]]*\]|\([^)]*\))?""",
        RegexOption.IGNORE_CASE
    )

    fun round2(value: Double): Double {
        if (!value.isFinite() || value <= 0.0) return 0.0
        return BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()
    }

    fun formatCompactRupees(value: Double): String {
        val safe = round2(value)
        val bd = BigDecimal.valueOf(safe).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0") "0" else plain
    }

    fun computeSplitFromCash(
        totalPaid: Double,
        cashInput: String
    ): SplitPaymentBreakdown {
        val safeTotal = round2(totalPaid.coerceAtLeast(0.0))
        val trimmed = cashInput.trim()
        val parsedCash = PurchaseBillHelper.parseDecimalOrNull(trimmed)?.let(::round2)
        if (parsedCash == null) {
            return SplitPaymentBreakdown(
                totalPaid = safeTotal,
                cashAmount = 0.0,
                upiAmount = safeTotal,
                isCashExceedingTotal = false,
                isSplitBlank = trimmed.isEmpty()
            )
        }
        val exceeds = parsedCash > safeTotal + EPSILON
        val effectiveCash = parsedCash.coerceIn(0.0, safeTotal)
        val remainingUpi = round2((safeTotal - effectiveCash).coerceAtLeast(0.0))
        return SplitPaymentBreakdown(
            totalPaid = safeTotal,
            cashAmount = effectiveCash,
            upiAmount = remainingUpi,
            isCashExceedingTotal = exceeds,
            isSplitBlank = false
        )
    }

    fun normalizeCanonicalMode(rawMode: String?): String {
        val trimmed = rawMode?.trim().orEmpty()
        if (trimmed.isBlank()) return MODE_CASH
        val upper = trimmed.uppercase(Locale.ROOT)
        return when {
            isSplitText(trimmed) -> MODE_SPLIT
            upper == MODE_CASH || upper == "COD" -> MODE_CASH
            upper == MODE_UPI -> MODE_UPI
            upper == MODE_BANK || upper == MODE_BANK_TRANSFER -> upper
            upper == MODE_CHEQUE || upper == "CHECK" -> MODE_CHEQUE
            upper == MODE_CREDIT -> MODE_CREDIT
            else -> upper
        }
    }

    fun isSplitText(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        val upper = trimmed.uppercase(Locale.ROOT)
        if (upper == MODE_SPLIT || upper.startsWith("SPLIT ") || upper.startsWith("SPLIT[") || upper.startsWith("SPLIT(")) {
            return true
        }
        return SPLIT_CASH_REGEX.containsMatchIn(trimmed) && SPLIT_UPI_REGEX.containsMatchIn(trimmed)
    }

    fun formatPaidViaStorage(
        selectedMode: String,
        totalPaid: Double,
        cashAmount: Double
    ): String {
        val canonical = normalizeCanonicalMode(selectedMode)
        if (canonical != MODE_SPLIT) return canonical
        val safeTotal = round2(totalPaid.coerceAtLeast(0.0))
        val safeCash = round2(cashAmount.coerceIn(0.0, safeTotal))
        val safeUpi = round2((safeTotal - safeCash).coerceAtLeast(0.0))
        return "$MODE_SPLIT [Cash ₹${formatCompactRupees(safeCash)} + UPI ₹${formatCompactRupees(safeUpi)}]"
    }

    /**
     * Extracts (cashAmount, upiAmount) if [rawModeOrNote] describes a Split payment.
     * Returns null for non-split modes.
     */
    fun parseSplitAmounts(
        rawModeOrNote: String?,
        totalPaid: Double
    ): Pair<Double, Double>? {
        val trimmed = rawModeOrNote?.trim().orEmpty()
        if (trimmed.isBlank() || !isSplitText(trimmed)) return null

        val safeTotal = round2(totalPaid.coerceAtLeast(0.0))
        val parsedCash = SPLIT_CASH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let(::round2)
        val parsedUpi = SPLIT_UPI_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let(::round2)

        return when {
            parsedCash != null -> {
                val cash = if (safeTotal > EPSILON) parsedCash.coerceIn(0.0, safeTotal) else parsedCash.coerceAtLeast(0.0)
                val upi = parsedUpi?.let {
                    if (safeTotal > EPSILON) round2((safeTotal - cash).coerceAtLeast(0.0)) else it.coerceAtLeast(0.0)
                } ?: round2((safeTotal - cash).coerceAtLeast(0.0))
                cash to upi
            }
            parsedUpi != null -> {
                val upi = if (safeTotal > EPSILON) parsedUpi.coerceIn(0.0, safeTotal) else parsedUpi.coerceAtLeast(0.0)
                val cash = round2((safeTotal - upi).coerceAtLeast(0.0))
                cash to upi
            }
            else -> null
        }
    }

    /**
     * Resolves the exact supplier cash outflow amount for Daily Galla.
     * Returns `null` if the mode is NOT a split mode (caller should apply standard non-split resolution),
     * or the exact cash rupee amount (which can be 0.0 if split had ₹0 cash) when it IS a split mode.
     */
    fun resolveSplitCashAmountOrNull(
        totalPaid: Double,
        vararg modeOrNoteCandidates: String?
    ): Double? {
        for (candidate in modeOrNoteCandidates) {
            if (isSplitText(candidate)) {
                val parsed = parseSplitAmounts(candidate, totalPaid)
                return parsed?.first ?: 0.0
            }
        }
        return null
    }

    fun extractCashPayout(
        paidVia: String?,
        totalPaid: Double
    ): Double {
        val safeTotal = round2(totalPaid.coerceAtLeast(0.0))
        if (safeTotal <= EPSILON) return 0.0
        val canonical = normalizeCanonicalMode(paidVia)
        return when (canonical) {
            MODE_CASH -> safeTotal
            MODE_SPLIT -> parseSplitAmounts(paidVia, safeTotal)?.first ?: 0.0
            else -> 0.0
        }
    }

    /**
     * Extracts a clean payment mode string from a supplier ledger note or purchase mode/paidVia,
     * preserving full Split Cash + UPI details when present.
     */
    fun extractSplitTagFromText(text: String?): String? {
        val trimmed = text?.trim().orEmpty()
        if (!isSplitText(trimmed)) return null
        val parsed = parseSplitAmounts(trimmed, 0.0)
        if (parsed != null) {
            return "$MODE_SPLIT [Cash ₹${formatCompactRupees(parsed.first)} + UPI ₹${formatCompactRupees(parsed.second)}]"
        }
        return FULL_SPLIT_BLOCK_REGEX.find(trimmed)?.value?.trim() ?: MODE_SPLIT
    }

    fun extractSplitDisplayOrNull(raw: String?, isBn: Boolean = false): String? {
        val trimmed = raw?.trim().orEmpty()
        if (!isSplitText(trimmed)) return null
        val parsed = parseSplitAmounts(trimmed, 0.0)
        return if (parsed != null) {
            val cashStr = formatCompactRupees(parsed.first)
            val upiStr = formatCompactRupees(parsed.second)
            if (isBn) "স্প্লিট: নগদ ₹$cashStr + UPI ₹$upiStr" else "Split: Cash ₹$cashStr + UPI ₹$upiStr"
        } else {
            if (isBn) "স্প্লিট (নগদ + UPI)" else "Split (Cash + UPI)"
        }
    }

    fun formatDisplayLabel(
        rawModeOrNote: String?,
        isBn: Boolean = false
    ): String {
        val trimmed = rawModeOrNote?.trim().orEmpty()
        if (trimmed.isBlank()) return ""
        val parsedSplit = parseSplitAmounts(trimmed, 0.0)
        if (parsedSplit != null) {
            val cashStr = formatCompactRupees(parsedSplit.first)
            val upiStr = formatCompactRupees(parsedSplit.second)
            return if (isBn) {
                "স্প্লিট (নগদ ₹$cashStr + UPI ₹$upiStr)"
            } else {
                "Split (Cash ₹$cashStr + UPI ₹$upiStr)"
            }
        }
        return when (normalizeCanonicalMode(trimmed)) {
            MODE_SPLIT -> if (isBn) "স্প্লিট (নগদ + UPI)" else "Split (Cash + UPI)"
            MODE_CASH -> if (isBn) "নগদ (CASH)" else "CASH"
            MODE_UPI -> "UPI"
            MODE_BANK, MODE_BANK_TRANSFER -> if (isBn) "ব্যাংক (Bank)" else "Bank Transfer"
            MODE_CHEQUE -> if (isBn) "চেক (Cheque)" else "Cheque"
            MODE_CREDIT -> if (isBn) "বাকি (CREDIT)" else "CREDIT"
            else -> trimmed
        }
    }

    fun formatPurchasePaymentSummary(
        paymentMode: String,
        paidVia: String,
        amountPaid: Double,
        dueAmount: Double,
        isBn: Boolean = false
    ): String {
        val cleanPaidVia = paidVia.trim()
        val cleanPaymentMode = paymentMode.trim()
        val effectivePaidMode = cleanPaidVia.ifBlank {
            cleanPaymentMode.takeUnless { it.equals(MODE_CREDIT, ignoreCase = true) }.orEmpty()
        }
        val paidLabel = if (effectivePaidMode.isNotBlank()) {
            formatDisplayLabel(effectivePaidMode, isBn)
        } else {
            formatDisplayLabel(cleanPaymentMode, isBn)
        }
        return when {
            dueAmount > EPSILON && amountPaid > EPSILON -> {
                if (isBn) "বাকি + পরিশোধ ($paidLabel)" else "Partial Credit • Paid via $paidLabel"
            }
            dueAmount > EPSILON -> formatDisplayLabel(MODE_CREDIT, isBn)
            else -> paidLabel.ifBlank { formatDisplayLabel(MODE_CASH, isBn) }
        }
    }

    data class LedgerPaymentEditInfo(
        val selectedMode: String,
        val splitCashInput: String,
        val cleanMemo: String
    )

    private val LEDGER_MODE_TAG_REGEX = Regex(
        """(?:\s*[•\-–—]\s*|\s*\(\s*|\s+)(?:Payment\s+made\s+via|Paid\s+via)\s+(?:SPLIT\s*(?:\[[^\]]*\]|\([^)]*\))?|[A-Za-z ]+)\s*\)?""",
        RegexOption.IGNORE_CASE
    )
    private val STANDALONE_PAYMENT_MADE_REGEX = Regex(
        """^Payment\s+made\s+via\s+(?:SPLIT\s*(?:\[[^\]]*\]|\([^)]*\))?|[A-Za-z ]+)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_MODE_PAREN_REGEX = Regex(
        """\s*\(\s*(CASH|UPI|BANK|BANK\s+TRANSFER|CHEQUE|CHECK|SPLIT\s*(?:\[[^\]]*\]|\([^)]*\))?)\s*\)\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun extractPaidViaFromLedgerNote(
        note: String,
        totalPaid: Double,
        fallbackMode: String = MODE_CASH
    ): String {
        val trimmed = note.trim()
        if (trimmed.isBlank()) {
            return normalizeCanonicalMode(fallbackMode).takeUnless { it == MODE_CREDIT } ?: MODE_CASH
        }
        val parsedSplit = parseSplitAmounts(trimmed, totalPaid)
        if (parsedSplit != null) {
            return formatPaidViaStorage(MODE_SPLIT, totalPaid, parsedSplit.first)
        }
        if (isSplitText(trimmed)) {
            return formatPaidViaStorage(MODE_SPLIT, totalPaid, 0.0)
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        return when {
            "paid via bank" in lower || "via bank" in lower || "(bank" in lower || "bank transfer" in lower || "neft" in lower || "rtgs" in lower || "imps" in lower -> MODE_BANK
            "paid via upi" in lower || "via upi" in lower || "(upi" in lower || "gpay" in lower || "phonepe" in lower || "paytm" in lower || "bhim" in lower -> MODE_UPI
            "paid via cheque" in lower || "cheque" in lower -> MODE_CHEQUE
            "paid via cash" in lower || "via cash" in lower || "(cash" in lower -> MODE_CASH
            "upi" in lower -> MODE_UPI
            "bank" in lower -> MODE_BANK
            "cash" in lower -> MODE_CASH
            else -> normalizeCanonicalMode(fallbackMode).takeUnless { it == MODE_CREDIT } ?: MODE_CASH
        }
    }

    fun parseLedgerPaymentForEdit(
        note: String,
        totalPaid: Double,
        fallbackMode: String = MODE_CASH
    ): LedgerPaymentEditInfo {
        val trimmed = note.trim()
        val parsedSplit = parseSplitAmounts(trimmed, totalPaid)
        val detectedMode = when {
            parsedSplit != null || isSplitText(trimmed) -> MODE_SPLIT
            else -> {
                val extracted = extractPaidViaFromLedgerNote(trimmed, totalPaid, fallbackMode)
                when (normalizeCanonicalMode(extracted)) {
                    MODE_UPI -> MODE_UPI
                    MODE_BANK, MODE_BANK_TRANSFER -> MODE_BANK
                    MODE_SPLIT -> MODE_SPLIT
                    else -> MODE_CASH
                }
            }
        }
        val splitCashStr = parsedSplit?.let { formatCompactRupees(it.first) }.orEmpty()

        val stripped = when {
            STANDALONE_PAYMENT_MADE_REGEX.matches(trimmed) -> ""
            else -> trimmed
                .replace(LEDGER_MODE_TAG_REGEX, "")
                .replace(TRAILING_MODE_PAREN_REGEX, "")
                .trim()
                .trimEnd('•', '-', ',', ';')
                .trim()
        }

        return LedgerPaymentEditInfo(
            selectedMode = detectedMode,
            splitCashInput = splitCashStr,
            cleanMemo = stripped
        )
    }

    fun buildLedgerNoteWithPaymentMode(
        rawMemo: String,
        isDueIncrease: Boolean,
        selectedMode: String,
        totalAmount: Double,
        cashAmount: Double
    ): String {
        val cleanMemo = rawMemo.trim()
        if (isDueIncrease) {
            return cleanMemo.ifBlank { "Purchase Credit / Due Added" }
        }
        val storageMode = formatPaidViaStorage(
            selectedMode = selectedMode,
            totalPaid = totalAmount,
            cashAmount = cashAmount
        )
        // Strip any old auto-appended mode tag before re-attaching the newly chosen mode
        val baseMemo = if (STANDALONE_PAYMENT_MADE_REGEX.matches(cleanMemo)) {
            ""
        } else {
            cleanMemo
                .replace(LEDGER_MODE_TAG_REGEX, "")
                .replace(TRAILING_MODE_PAREN_REGEX, "")
                .trim()
                .trimEnd('•', '-', ',', ';')
                .trim()
        }
        return if (baseMemo.isBlank()) {
            "Payment made via $storageMode"
        } else {
            "$baseMemo (Paid via $storageMode)"
        }
    }
}
