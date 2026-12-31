package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.utils.LedgerCalculator
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class SupplierPeriodTotals(
    val totalCreditAdded: Double,
    val totalPaymentsMade: Double,
    val entryCount: Int,
    val totalRefundsFromSupplier: Double = 0.0
)

data class SupplierPurchaseSummary(
    val billCount: Int,
    val totalPurchasedAmount: Double,
    val totalPaidOnBills: Double,
    val totalDueOnBills: Double,
    val totalItemsCount: Int
)

data class SupplierPurchaseBillBreakdown(
    val billNumber: String,
    val supplierName: String,
    val goodsSubtotal: Double,
    val extraCharges: Double,
    val discount: Double,
    val billTotal: Double,
    val paidNow: Double,
    val paidMode: String,
    val dueAdded: Double
)

data class ClearedBillAllocation(
    val purchaseId: String,
    val billNumber: String,
    val appliedAmount: Double,
    val isFullyCleared: Boolean
)

data class StandaloneSupplierPaymentDetails(
    val paymentMode: String,
    val note: String,
    val clearedBills: List<ClearedBillAllocation>
)

/**
 * Pure Kotlin helper for Supplier Khata & History:
 * - Matches purchases by supplier ID or case-insensitive supplier name fallback (so the number on
 *   "X Bills & Items" on the card always matches the exact bills shown in the dialog).
 * - Filters supplier ledger entries and computes period totals while keeping running balances exact.
 * - Resolves purchase bill details and standalone payment details for expandable supplier ledger rows.
 * - Generates clean bilingual plain-text Supplier Statements for WhatsApp / SMS sharing.
 */
object SupplierKhataHelper {

    fun matchesSupplierPurchase(supplier: Supplier, purchase: Purchase): Boolean {
        if (supplier.id.isNotBlank() && purchase.supplierId == supplier.id) {
            return true
        }
        val cleanSupplierName = supplier.name.trim()
        val cleanPurchaseSupplier = purchase.supplierName.trim()
        return cleanSupplierName.isNotEmpty() &&
            cleanSupplierName.equals(cleanPurchaseSupplier, ignoreCase = true)
    }

    fun filterPurchasesForSupplier(
        supplier: Supplier,
        purchases: List<Purchase>
    ): List<Purchase> {
        return purchases
            .filter { matchesSupplierPurchase(supplier, it) }
            .sortedWith(compareByDescending<Purchase> { it.datetime }.thenByDescending { it.id })
    }

    fun matchesSupplierLedgerEntry(supplier: Supplier, entry: LedgerEntry): Boolean {
        if (entry.isDeleted) return false
        val isSupplierParty = entry.partyType.equals("SUPPLIER", ignoreCase = true) || entry.partyType.isBlank()
        if (!isSupplierParty) return false
        if (supplier.id.isNotBlank() && entry.partyId == supplier.id) return true
        val cleanName = supplier.name.trim()
        return entry.partyId.isBlank() &&
            cleanName.isNotEmpty() &&
            entry.partyName.trim().equals(cleanName, ignoreCase = true)
    }

    fun filterLedgerEntriesForSupplier(
        supplier: Supplier,
        allLedgerEntries: List<LedgerEntry>
    ): List<LedgerEntry> {
        return LedgerCalculator.sortForDisplayDescending(
            allLedgerEntries.filter { matchesSupplierLedgerEntry(supplier, it) }
        )
    }

    /**
     * Single source of truth for a supplier's live balance across list cards,
     * detail sheet, To Pay summary, Pending/Settled counts, and filters.
     * Always computes from active (non-deleted) ledger entries matching this supplier,
     * falling back to the rounded stored balance only when no ledger entries exist.
     */
    fun computeLiveSupplierBalance(
        supplier: Supplier,
        allLedgerEntries: List<LedgerEntry>
    ): Double {
        val matchedEntries = allLedgerEntries.filter { matchesSupplierLedgerEntry(supplier, it) }
        return if (matchedEntries.isNotEmpty()) {
            LedgerCalculator.calculateSupplierBalanceForEntries(matchedEntries)
        } else {
            LedgerCalculator.roundMoney(supplier.balance)
        }
    }

    /**
     * Computes live balances for all suppliers in a single pass over [allLedgerEntries]
     * using the exact same matching and replay rules as [computeLiveSupplierBalance].
     */
    fun computeLiveSupplierBalances(
        suppliers: List<Supplier>,
        allLedgerEntries: List<LedgerEntry>
    ): Map<String, Double> {
        val byPartyId = HashMap<String, MutableList<LedgerEntry>>()
        val byBlankIdName = HashMap<String, MutableList<LedgerEntry>>()
        for (entry in allLedgerEntries) {
            if (entry.isDeleted) continue
            val isSupplierParty = entry.partyType.equals("SUPPLIER", ignoreCase = true) || entry.partyType.isBlank()
            if (!isSupplierParty) continue
            if (entry.partyId.isNotBlank()) {
                byPartyId.getOrPut(entry.partyId) { mutableListOf() }.add(entry)
            } else {
                val cleanName = entry.partyName.trim().lowercase(Locale.US)
                if (cleanName.isNotEmpty()) {
                    byBlankIdName.getOrPut(cleanName) { mutableListOf() }.add(entry)
                }
            }
        }
        return suppliers.associate { supplier ->
            val idEntries = if (supplier.id.isNotBlank()) byPartyId[supplier.id].orEmpty() else emptyList()
            val nameEntries = byBlankIdName[supplier.name.trim().lowercase(Locale.US)].orEmpty()
            val matchedEntries = when {
                idEntries.isEmpty() -> nameEntries
                nameEntries.isEmpty() -> idEntries
                else -> idEntries + nameEntries
            }
            val balance = if (matchedEntries.isNotEmpty()) {
                LedgerCalculator.calculateSupplierBalanceForEntries(matchedEntries)
            } else {
                LedgerCalculator.roundMoney(supplier.balance)
            }
            supplier.id to balance
        }
    }

    /**
     * Formats a supplier balance so negative values display as "Advance ₹X" instead of "₹-X".
     */
    fun formatSupplierBalanceDisplay(balance: Double): String {
        val rounded = LedgerCalculator.roundMoney(balance)
        return if (rounded < 0.0) {
            "Advance ₹${LedgerCalculator.formatMoney(-rounded)}"
        } else {
            "₹${LedgerCalculator.formatMoney(rounded)}"
        }
    }

    fun filterEntriesByDateRange(
        entries: List<LedgerEntry>,
        dateFilter: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<LedgerEntry> {
        if (dateFilter == "All Time") return entries

        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis

        val (startMillis, endMillis) = when (dateFilter) {
            "Today" -> startOfToday to (startOfToday + 24L * 60 * 60 * 1000 - 1)
            "Yesterday" -> (startOfToday - 24L * 60 * 60 * 1000) to (startOfToday - 1)
            "Last 7 Days" -> (startOfToday - 6L * 24 * 60 * 60 * 1000) to Long.MAX_VALUE
            "This Month" -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.timeInMillis to Long.MAX_VALUE
            }
            else -> Long.MIN_VALUE to Long.MAX_VALUE
        }

        return entries.filter { it.datetime in startMillis..endMillis }
    }

    fun isSupplierDueIncrease(entry: LedgerEntry): Boolean {
        return LedgerCalculator.supplierEntryDelta(entry) > 0.0
    }

    fun isSupplierRefundEntry(entry: LedgerEntry): Boolean {
        return entry.type.trim().equals("SUPPLIER_REFUND", ignoreCase = true)
    }

    fun isLinkedAtomicSupplierRefund(entry: LedgerEntry): Boolean {
        return isSupplierRefundEntry(entry) &&
            entry.referenceId.trim().startsWith("SUP_REF_", ignoreCase = true)
    }

    fun isBalanceOnlyLinkedOldRefund(entry: LedgerEntry): Boolean {
        return isSupplierRefundEntry(entry) &&
            entry.referenceId.trim().startsWith("SUP_REF_LINKED_", ignoreCase = true)
    }

    fun refundPocketLabel(cashSource: String, isBn: Boolean): String {
        return when (cashSource.trim().uppercase(Locale.ROOT)) {
            "DRAWER" -> if (isBn) "নগদ (ড্রয়ার)" else "Cash (Drawer)"
            "RESERVE" -> if (isBn) "নগদ (রিজার্ভ)" else "Cash (Reserve)"
            "BANK" -> if (isBn) "UPI / ব্যাংক" else "UPI / Bank"
            else -> if (isBn) "নগদ (ড্রয়ার)" else "Cash (Drawer)"
        }
    }

    fun computePeriodTotals(entries: List<LedgerEntry>): SupplierPeriodTotals {
        var creditAdded = LedgerCalculator.toMoneyBigDecimal(0.0)
        var paymentsMade = LedgerCalculator.toMoneyBigDecimal(0.0)
        var refundsFromSupplier = LedgerCalculator.toMoneyBigDecimal(0.0)
        for (entry in entries) {
            if (isSupplierRefundEntry(entry)) {
                val refundAmt = LedgerCalculator.roundMoney(kotlin.math.abs(entry.amount))
                if (refundAmt > 0.0) {
                    refundsFromSupplier = refundsFromSupplier.add(LedgerCalculator.toMoneyBigDecimal(refundAmt))
                }
                continue
            }
            val delta = LedgerCalculator.supplierEntryDelta(entry)
            if (delta > 0.0) {
                creditAdded = creditAdded.add(LedgerCalculator.toMoneyBigDecimal(delta))
            } else if (delta < 0.0) {
                paymentsMade = paymentsMade.add(LedgerCalculator.toMoneyBigDecimal(-delta))
            }
        }
        return SupplierPeriodTotals(
            totalCreditAdded = LedgerCalculator.roundMoney(creditAdded.toDouble()),
            totalPaymentsMade = LedgerCalculator.roundMoney(paymentsMade.toDouble()),
            entryCount = entries.size,
            totalRefundsFromSupplier = LedgerCalculator.roundMoney(refundsFromSupplier.toDouble())
        )
    }

    fun computePurchaseSummary(
        supplierPurchases: List<Purchase>,
        itemsByPurchaseId: Map<String, List<PurchaseItem>>
    ): SupplierPurchaseSummary {
        var totalAmount = LedgerCalculator.toMoneyBigDecimal(0.0)
        var totalPaid = LedgerCalculator.toMoneyBigDecimal(0.0)
        var totalDue = LedgerCalculator.toMoneyBigDecimal(0.0)
        var totalItems = 0
        for (p in supplierPurchases) {
            totalAmount = totalAmount.add(LedgerCalculator.toMoneyBigDecimal(p.totalAmount))
            val paid = if (p.amountPaid > 0.0) {
                p.amountPaid
            } else if (p.dueAmount <= 0.0 && !p.paymentMode.equals("CREDIT", ignoreCase = true)) {
                p.totalAmount
            } else {
                (p.totalAmount - p.dueAmount).coerceAtLeast(0.0)
            }
            val due = if (p.dueAmount > 0.0) {
                p.dueAmount
            } else if (p.paymentMode.equals("CREDIT", ignoreCase = true) && p.amountPaid <= 0.0) {
                p.totalAmount
            } else {
                0.0
            }
            totalPaid = totalPaid.add(LedgerCalculator.toMoneyBigDecimal(paid))
            totalDue = totalDue.add(LedgerCalculator.toMoneyBigDecimal(due))
            totalItems += itemsByPurchaseId[p.id]?.size ?: 0
        }
        return SupplierPurchaseSummary(
            billCount = supplierPurchases.size,
            totalPurchasedAmount = LedgerCalculator.roundMoney(totalAmount.toDouble()),
            totalPaidOnBills = LedgerCalculator.roundMoney(totalPaid.toDouble()),
            totalDueOnBills = LedgerCalculator.roundMoney(totalDue.toDouble()),
            totalItemsCount = totalItems
        )
    }

    fun buildShareStatementText(
        supplier: Supplier,
        liveBalance: Double,
        supplierEntries: List<LedgerEntry>,
        supplierPurchases: List<Purchase>,
        isBn: Boolean = false,
        storeName: String = "Kali Mata Variety Store"
    ): String {
        val periodTotals = computePeriodTotals(supplierEntries)
        val totalPurchaseValue = LedgerCalculator.roundMoney(
            supplierPurchases.fold(LedgerCalculator.toMoneyBigDecimal(0.0)) { acc, p ->
                acc.add(LedgerCalculator.toMoneyBigDecimal(p.totalAmount))
            }.toDouble()
        )
        val roundedLiveBalance = LedgerCalculator.roundMoney(liveBalance)
        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.US)

        return buildString {
            if (isBn) {
                appendLine("📒 $storeName — মহাজন হিসাব বিবরণী")
                appendLine("মহাজন: ${supplier.name}")
                if (supplier.phone.isNotBlank()) appendLine("ফোন: ${supplier.phone}")
                if (supplier.gstin.isNotBlank()) appendLine("GSTIN: ${supplier.gstin}")
                appendLine("────────────────────────")
                when {
                    roundedLiveBalance > 0.0 -> appendLine("বর্তমান বাকি (Payable Due): ₹${LedgerCalculator.formatMoney(roundedLiveBalance)}")
                    roundedLiveBalance < 0.0 -> appendLine("অগ্রিম জমা (Advance Paid): ₹${LedgerCalculator.formatMoney(-roundedLiveBalance)}")
                    else -> appendLine("বর্তমান ব্যালেন্স: ₹0.00 (পরিশোধিত)")
                }
                appendLine("মোট ক্রয় বিল: ${supplierPurchases.size}টি (₹${LedgerCalculator.formatMoney(totalPurchaseValue)})")
                appendLine("মোট বাকি যোগ: ₹${LedgerCalculator.formatMoney(periodTotals.totalCreditAdded)}")
                appendLine("মোট পরিশোধ: ₹${LedgerCalculator.formatMoney(periodTotals.totalPaymentsMade)}")
                if (periodTotals.totalRefundsFromSupplier > 0.005) {
                    appendLine("সাপ্লায়ার থেকে রিফান্ড: ₹${LedgerCalculator.formatMoney(periodTotals.totalRefundsFromSupplier)}")
                }
            } else {
                appendLine("📒 $storeName — Supplier Account Statement")
                appendLine("Supplier: ${supplier.name}")
                if (supplier.phone.isNotBlank()) appendLine("Phone: ${supplier.phone}")
                if (supplier.gstin.isNotBlank()) appendLine("GSTIN: ${supplier.gstin}")
                appendLine("────────────────────────")
                when {
                    roundedLiveBalance > 0.0 -> appendLine("Net Payable Balance: ₹${LedgerCalculator.formatMoney(roundedLiveBalance)} (Due)")
                    roundedLiveBalance < 0.0 -> appendLine("Net Payable Balance: ₹${LedgerCalculator.formatMoney(-roundedLiveBalance)} (Advance)")
                    else -> appendLine("Net Payable Balance: ₹0.00 (Settled)")
                }
                appendLine("Purchase Bills: ${supplierPurchases.size} (Total ₹${LedgerCalculator.formatMoney(totalPurchaseValue)})")
                appendLine("Total Credit / Billed: ₹${LedgerCalculator.formatMoney(periodTotals.totalCreditAdded)}")
                appendLine("Total Paid: ₹${LedgerCalculator.formatMoney(periodTotals.totalPaymentsMade)}")
                if (periodTotals.totalRefundsFromSupplier > 0.005) {
                    appendLine("Refund from Supplier: ₹${LedgerCalculator.formatMoney(periodTotals.totalRefundsFromSupplier)}")
                }
            }

            val recentEntries = LedgerCalculator.sortForDisplayDescending(supplierEntries).take(5)
            if (recentEntries.isNotEmpty()) {
                appendLine("────────────────────────")
                appendLine(if (isBn) "সাম্প্রতিক লেনদেন:" else "Recent Transactions:")
                for (entry in recentEntries) {
                    val isRefund = isSupplierRefundEntry(entry)
                    val isDue = isSupplierDueIncrease(entry)
                    val sign = if (isDue) "+" else "-"
                    val label = when {
                        isRefund -> {
                            val pocket = refundPocketLabel(entry.cashSource, isBn)
                            if (isBn) "সাপ্লায়ার থেকে রিফান্ড ($pocket)" else "Refund from Supplier ($pocket)"
                        }
                        isDue -> if (isBn) "বাকি/বিল" else "Credit/Bill"
                        else -> if (isBn) "পরিশোধ" else "Paid"
                    }
                    val dateStr = dateFormat.format(Date(entry.datetime))
                    val noteSuffix = entry.note.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""
                    appendLine("• $dateStr: $label $sign₹${LedgerCalculator.formatMoney(entry.amount)}$noteSuffix")
                }
            }
        }.trim()
    }

    private val BILL_HASH_REGEX = Regex("""#([A-Za-z0-9_-]{4,36})""")
    private val PAID_VIA_REGEX = Regex("""via\s+([^,()]+)""", RegexOption.IGNORE_CASE)
    private val TRAILING_PAREN_MODE_REGEX = Regex("""\(([^()]{2,40})\)\s*$""")
    private val OPENING_TYPES = setOf("OPENING_BALANCE", "INITIAL_DUE", "OPENING_DUE", "OPENING_CREDIT")

    fun formatBillNumber(purchaseId: String): String {
        val clean = purchaseId.trim()
        return if (clean.isBlank()) "Bill" else "Bill #${clean.takeLast(6).uppercase(Locale.US)}"
    }

    /**
     * Formats per-unit purchase cost with up to 9 decimal places and no trailing zeros
     * (never scientific notation). Examples: 12.0 -> "12", 12.50 -> "12.5", 14.123456789 -> "14.123456789".
     */
    fun formatUnitCost(cost: Double): String {
        if (!cost.isFinite() || cost <= 0.0) return "0"
        val rounded = BigDecimal.valueOf(cost).setScale(9, RoundingMode.HALF_UP)
        if (rounded.compareTo(BigDecimal.ZERO) == 0) return "0"
        return rounded.stripTrailingZeros().toPlainString()
    }

    /**
     * Display-only formatter for purchase unit prices with exactly 2 decimals
     * (e.g., 4.166666666 -> "4.17", 12.0 -> "12.00") without altering stored precision.
     */
    fun formatUnitCostDisplay(cost: Double): String {
        if (!cost.isFinite() || cost <= 0.0) return "0.00"
        return LedgerCalculator.formatMoney(cost)
    }

    /**
     * Formats quantity with optional unit cleanly without trailing ".0" on whole numbers
     * (e.g., "12 pcs", "2.5 kg", "500 g", or "12" when unit is unknown).
     */
    fun formatPurchaseQuantity(quantity: Double, unitType: String = ""): String {
        return KhataEntryDetailsHelper.formatQuantityWithUnit(quantity, unitType)
    }

    /**
     * Links a supplier ledger row (either PURCHASE_CREDIT or the purchase-time PAYMENT_MADE row)
     * to its existing Purchase bill without any extra DB lookup.
     * Standalone "Pay Dues" entries (referenceId starting with "SUP_PAY_") and Opening Balance rows
     * return null so they are shown as standalone payments or non-bill entries.
     */
    fun findLinkedPurchaseForEntry(
        entry: LedgerEntry,
        supplierPurchases: List<Purchase>
    ): Purchase? {
        if (supplierPurchases.isEmpty()) return null
        val normType = entry.type.trim().uppercase(Locale.US)
        if (normType in OPENING_TYPES) return null

        val ref = entry.referenceId.trim()
        if (ref.startsWith("SUP_PAY_", ignoreCase = true) ||
            ref.startsWith("SUP_REF_", ignoreCase = true)
        ) {
            return null
        }

        if (ref.isNotBlank()) {
            supplierPurchases.firstOrNull { it.id == ref }?.let { return it }
            supplierPurchases.firstOrNull { it.id.equals(ref, ignoreCase = true) }?.let { return it }
        }

        val noteHash = BILL_HASH_REGEX.find(entry.note)?.groupValues?.getOrNull(1)?.trim()
        if (!noteHash.isNullOrBlank()) {
            supplierPurchases.firstOrNull {
                it.id.equals(noteHash, ignoreCase = true) ||
                    it.id.endsWith(noteHash, ignoreCase = true)
            }?.let { return it }
        }

        return null
    }

    /**
     * Extracts a readable payment mode from a supplier ledger note (e.g.,
     * "Purchase Invoice #a96f72, Paid via CASH" -> "CASH",
     * "Payment made via UPI" -> "UPI",
     * "Settled old dues (Bank Transfer)" -> "Bank Transfer").
     */
    fun extractPaymentModeFromNote(note: String): String {
        val trimmed = note.trim()
        if (trimmed.isBlank()) return ""

        SupplierPaymentModeHelper.extractSplitDisplayOrNull(trimmed)?.let { return it }

        val viaMatch = PAID_VIA_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!viaMatch.isNullOrBlank()) {
            return viaMatch.trimEnd('.', ';', ')').trim()
        }

        val parenMatch = TRAILING_PAREN_MODE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!parenMatch.isNullOrBlank() &&
            !parenMatch.equals("Bill Total", ignoreCase = true) &&
            !parenMatch.equals("Credit", ignoreCase = true) &&
            !parenMatch.startsWith("Purchase Invoice", ignoreCase = true)
        ) {
            return parenMatch
        }

        val lower = trimmed.lowercase(Locale.US)
        return when {
            "upi" in lower || "gpay" in lower || "phonepe" in lower -> "UPI"
            "bank" in lower || "neft" in lower || "rtgs" in lower || "imps" in lower -> "Bank Transfer"
            "cheque" in lower || "check" in lower -> "Cheque"
            "card" in lower -> "Card"
            "cash" in lower -> "CASH"
            else -> ""
        }
    }

    /**
     * Builds the complete display breakdown for an existing Purchase bill using its Purchase + PurchaseItems.
     * Derives extra charges (freight/delivery) when bill total > items subtotal, or discount when bill total < items subtotal.
     */
    fun computePurchaseBillBreakdown(
        purchase: Purchase,
        items: List<PurchaseItem>,
        fallbackSupplierName: String,
        entryNote: String = ""
    ): SupplierPurchaseBillBreakdown {
        val billTotal = LedgerCalculator.roundMoney(purchase.totalAmount.coerceAtLeast(0.0))
        val goodsSubtotal = if (items.isNotEmpty()) {
            LedgerCalculator.roundMoney(
                items.sumOf { item ->
                    if (item.subtotal > 0.0) item.subtotal else item.quantity * item.unitCost
                }
            )
        } else {
            billTotal
        }

        val diff = if (items.isNotEmpty()) LedgerCalculator.roundMoney(billTotal - goodsSubtotal) else 0.0
        val extraCharges = if (diff > 0.005) diff else 0.0
        val discount = if (diff < -0.005) LedgerCalculator.roundMoney(-diff) else 0.0

        val paidNow = LedgerCalculator.roundMoney(
            when {
                purchase.amountPaid > 0.0 -> purchase.amountPaid
                purchase.dueAmount <= 0.0 && !purchase.paymentMode.equals("CREDIT", ignoreCase = true) -> billTotal
                else -> (billTotal - purchase.dueAmount).coerceAtLeast(0.0)
            }
        )
        val dueAdded = LedgerCalculator.roundMoney(
            when {
                purchase.dueAmount > 0.0 -> purchase.dueAmount
                purchase.paymentMode.equals("CREDIT", ignoreCase = true) && purchase.amountPaid <= 0.0 -> billTotal
                else -> (billTotal - paidNow).coerceAtLeast(0.0)
            }
        )

        val rawResolvedMode = listOf(
            purchase.paidVia.trim(),
            extractPaymentModeFromNote(entryNote),
            purchase.paymentMode.trim().takeUnless { it.equals("CREDIT", ignoreCase = true) }.orEmpty()
        ).firstOrNull { it.isNotBlank() && !it.equals("CREDIT", ignoreCase = true) }
            ?: if (paidNow > 0.0) "CASH" else ""
        val resolvedMode = SupplierPaymentModeHelper.extractSplitDisplayOrNull(rawResolvedMode) ?: rawResolvedMode

        return SupplierPurchaseBillBreakdown(
            billNumber = formatBillNumber(purchase.id),
            supplierName = purchase.supplierName.trim().ifBlank { fallbackSupplierName.trim() },
            goodsSubtotal = goodsSubtotal,
            extraCharges = extraCharges,
            discount = discount,
            billTotal = billTotal,
            paidNow = paidNow,
            paidMode = resolvedMode,
            dueAdded = dueAdded
        )
    }

    /**
     * Deterministically resolves which earlier unpaid purchase bills were cleared (fully or partially)
     * by each standalone "Pay Dues" payment entry (display-only, zero DB writes).
     * First honors explicit #billId references in the payment note, then applies FIFO across earlier
     * unpaid purchase bills (purchase.datetime <= payment.datetime).
     */
    fun resolveClearedBillsByPaymentEntryId(
        supplierPurchases: List<Purchase>,
        supplierEntries: List<LedgerEntry>
    ): Map<String, List<ClearedBillAllocation>> {
        if (supplierPurchases.isEmpty() || supplierEntries.isEmpty()) return emptyMap()

        val orderedPurchases = supplierPurchases.sortedWith(
            compareBy<Purchase> { it.datetime }.thenBy { it.id }
        )
        val remainingDueByPurchaseId = linkedMapOf<String, Double>()
        for (p in orderedPurchases) {
            val initialDue = LedgerCalculator.roundMoney(
                when {
                    p.dueAmount > 0.0 -> p.dueAmount
                    p.paymentMode.equals("CREDIT", ignoreCase = true) && p.amountPaid <= 0.0 -> p.totalAmount
                    else -> 0.0
                }
            )
            if (initialDue > 0.005) {
                remainingDueByPurchaseId[p.id] = initialDue
            }
        }
        if (remainingDueByPurchaseId.isEmpty()) return emptyMap()

        val purchaseById = orderedPurchases.associateBy { it.id }
        val standalonePayments = supplierEntries
            .filter { entry ->
                !isSupplierDueIncrease(entry) &&
                    findLinkedPurchaseForEntry(entry, supplierPurchases) == null
            }
            .sortedWith(compareBy<LedgerEntry> { it.datetime }.thenBy { it.id })

        val result = mutableMapOf<String, List<ClearedBillAllocation>>()

        for (payment in standalonePayments) {
            var remainingPayment = LedgerCalculator.roundMoney(payment.amount.coerceAtLeast(0.0))
            if (remainingPayment <= 0.005) continue

            val allocations = mutableListOf<ClearedBillAllocation>()

            // 1. Honor explicit #shortId bill references in payment note
            val explicitRefs = BILL_HASH_REGEX.findAll(payment.note)
                .map { it.groupValues[1].trim() }
                .filter { it.isNotBlank() }
                .toList()

            if (explicitRefs.isNotEmpty()) {
                for (shortId in explicitRefs) {
                    if (remainingPayment <= 0.005) break
                    val matchedPurchase = orderedPurchases.firstOrNull { p ->
                        (remainingDueByPurchaseId[p.id] ?: 0.0) > 0.005 &&
                            (p.id.equals(shortId, ignoreCase = true) || p.id.endsWith(shortId, ignoreCase = true))
                    } ?: continue

                    val currentDue = remainingDueByPurchaseId[matchedPurchase.id] ?: 0.0
                    val applied = LedgerCalculator.roundMoney(minOf(remainingPayment, currentDue))
                    if (applied > 0.005) {
                        val afterDue = LedgerCalculator.roundMoney((currentDue - applied).coerceAtLeast(0.0))
                        remainingDueByPurchaseId[matchedPurchase.id] = afterDue
                        remainingPayment = LedgerCalculator.roundMoney((remainingPayment - applied).coerceAtLeast(0.0))
                        allocations.add(
                            ClearedBillAllocation(
                                purchaseId = matchedPurchase.id,
                                billNumber = formatBillNumber(matchedPurchase.id),
                                appliedAmount = applied,
                                isFullyCleared = afterDue <= 0.005
                            )
                        )
                    }
                }
            }

            // 2. Apply remaining payment FIFO across earlier unpaid purchase bills
            if (remainingPayment > 0.005) {
                for ((purchaseId, currentDue) in remainingDueByPurchaseId.entries.toList()) {
                    if (remainingPayment <= 0.005) break
                    if (currentDue <= 0.005) continue
                    val purchase = purchaseById[purchaseId] ?: continue
                    if (purchase.datetime > payment.datetime) continue

                    val applied = LedgerCalculator.roundMoney(minOf(remainingPayment, currentDue))
                    if (applied > 0.005) {
                        val afterDue = LedgerCalculator.roundMoney((currentDue - applied).coerceAtLeast(0.0))
                        remainingDueByPurchaseId[purchaseId] = afterDue
                        remainingPayment = LedgerCalculator.roundMoney((remainingPayment - applied).coerceAtLeast(0.0))
                        allocations.add(
                            ClearedBillAllocation(
                                purchaseId = purchaseId,
                                billNumber = formatBillNumber(purchaseId),
                                appliedAmount = applied,
                                isFullyCleared = afterDue <= 0.005
                            )
                        )
                    }
                }
            }

            if (allocations.isNotEmpty()) {
                result[payment.id] = allocations
            }
        }

        return result
    }

    fun buildStandalonePaymentDetails(
        entry: LedgerEntry,
        clearedBills: List<ClearedBillAllocation>
    ): StandaloneSupplierPaymentDetails {
        return StandaloneSupplierPaymentDetails(
            paymentMode = extractPaymentModeFromNote(entry.note),
            note = entry.note.trim(),
            clearedBills = clearedBills
        )
    }
}
