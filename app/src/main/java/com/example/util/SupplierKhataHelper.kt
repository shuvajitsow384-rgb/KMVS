package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class SupplierPeriodTotals(
    val totalCreditAdded: Double,
    val totalPaymentsMade: Double,
    val entryCount: Int
)

data class SupplierPurchaseSummary(
    val billCount: Int,
    val totalPurchasedAmount: Double,
    val totalPaidOnBills: Double,
    val totalDueOnBills: Double,
    val totalItemsCount: Int
)

/**
 * Pure Kotlin helper for Supplier Khata & History:
 * - Matches purchases by supplier ID or case-insensitive supplier name fallback (so the number on
 *   "X Bills & Items" on the card always matches the exact bills shown in the dialog).
 * - Filters supplier ledger entries and computes period totals while keeping running balances exact.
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
        return allLedgerEntries
            .filter { matchesSupplierLedgerEntry(supplier, it) }
            .sortedWith(compareByDescending<LedgerEntry> { it.datetime }.thenByDescending { it.id })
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

    fun computePeriodTotals(entries: List<LedgerEntry>): SupplierPeriodTotals {
        var creditAdded = 0.0
        var paymentsMade = 0.0
        for (entry in entries) {
            val delta = LedgerCalculator.supplierEntryDelta(entry)
            if (delta > 0.0) {
                creditAdded += delta
            } else if (delta < 0.0) {
                paymentsMade += -delta
            }
        }
        return SupplierPeriodTotals(
            totalCreditAdded = creditAdded,
            totalPaymentsMade = paymentsMade,
            entryCount = entries.size
        )
    }

    fun computePurchaseSummary(
        supplierPurchases: List<Purchase>,
        itemsByPurchaseId: Map<String, List<PurchaseItem>>
    ): SupplierPurchaseSummary {
        var totalAmount = 0.0
        var totalPaid = 0.0
        var totalDue = 0.0
        var totalItems = 0
        for (p in supplierPurchases) {
            totalAmount += p.totalAmount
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
            totalPaid += paid
            totalDue += due
            totalItems += itemsByPurchaseId[p.id]?.size ?: 0
        }
        return SupplierPurchaseSummary(
            billCount = supplierPurchases.size,
            totalPurchasedAmount = totalAmount,
            totalPaidOnBills = totalPaid,
            totalDueOnBills = totalDue,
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
        val totalPurchaseValue = supplierPurchases.sumOf { it.totalAmount }
        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.US)

        return buildString {
            if (isBn) {
                appendLine("📒 $storeName — মহাজন হিসাব বিবরণী")
                appendLine("মহাজন: ${supplier.name}")
                if (supplier.phone.isNotBlank()) appendLine("ফোন: ${supplier.phone}")
                if (supplier.gstin.isNotBlank()) appendLine("GSTIN: ${supplier.gstin}")
                appendLine("────────────────────────")
                when {
                    liveBalance > 0.0 -> appendLine("বর্তমান বাকি (Payable Due): ₹${String.format(Locale.US, "%.2f", liveBalance)}")
                    liveBalance < 0.0 -> appendLine("অগ্রিম জমা (Advance Paid): ₹${String.format(Locale.US, "%.2f", -liveBalance)}")
                    else -> appendLine("বর্তমান ব্যালেন্স: ₹0.00 (পরিশোধিত)")
                }
                appendLine("মোট ক্রয় বিল: ${supplierPurchases.size}টি (₹${String.format(Locale.US, "%.2f", totalPurchaseValue)})")
                appendLine("মোট বাকি যোগ: ₹${String.format(Locale.US, "%.2f", periodTotals.totalCreditAdded)}")
                appendLine("মোট পরিশোধ: ₹${String.format(Locale.US, "%.2f", periodTotals.totalPaymentsMade)}")
            } else {
                appendLine("📒 $storeName — Supplier Account Statement")
                appendLine("Supplier: ${supplier.name}")
                if (supplier.phone.isNotBlank()) appendLine("Phone: ${supplier.phone}")
                if (supplier.gstin.isNotBlank()) appendLine("GSTIN: ${supplier.gstin}")
                appendLine("────────────────────────")
                when {
                    liveBalance > 0.0 -> appendLine("Net Payable Balance: ₹${String.format(Locale.US, "%.2f", liveBalance)} (Due)")
                    liveBalance < 0.0 -> appendLine("Net Payable Balance: ₹${String.format(Locale.US, "%.2f", -liveBalance)} (Advance)")
                    else -> appendLine("Net Payable Balance: ₹0.00 (Settled)")
                }
                appendLine("Purchase Bills: ${supplierPurchases.size} (Total ₹${String.format(Locale.US, "%.2f", totalPurchaseValue)})")
                appendLine("Total Credit / Billed: ₹${String.format(Locale.US, "%.2f", periodTotals.totalCreditAdded)}")
                appendLine("Total Paid: ₹${String.format(Locale.US, "%.2f", periodTotals.totalPaymentsMade)}")
            }

            val recentEntries = supplierEntries.take(5)
            if (recentEntries.isNotEmpty()) {
                appendLine("────────────────────────")
                appendLine(if (isBn) "সাম্প্রতিক লেনদেন:" else "Recent Transactions:")
                for (entry in recentEntries) {
                    val isDue = isSupplierDueIncrease(entry)
                    val sign = if (isDue) "+" else "-"
                    val label = if (isDue) {
                        if (isBn) "বাকি/বিল" else "Credit/Bill"
                    } else {
                        if (isBn) "পরিশোধ" else "Paid"
                    }
                    val dateStr = dateFormat.format(Date(entry.datetime))
                    val noteSuffix = entry.note.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""
                    appendLine("• $dateStr: $label $sign₹${String.format(Locale.US, "%.2f", entry.amount)}$noteSuffix")
                }
            }
        }.trim()
    }
}
