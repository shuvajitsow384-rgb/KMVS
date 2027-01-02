package com.example.util

import com.example.data.model.LedgerEntry
import com.example.utils.LedgerBalanceSnapshot
import com.example.utils.LedgerCalculator
import java.util.Locale

sealed class KhataHistoryDisplayItem {
    abstract val itemKey: String
    abstract val partyId: String
    abstract val partyName: String
    abstract val datetime: Long
    abstract val balanceSnapshot: LedgerBalanceSnapshot?

    data class SingleEntry(
        val entry: LedgerEntry,
        override val balanceSnapshot: LedgerBalanceSnapshot?
    ) : KhataHistoryDisplayItem() {
        override val itemKey: String = "ledger_${entry.id}"
        override val partyId: String = entry.partyId
        override val partyName: String = entry.partyName
        override val datetime: Long = entry.datetime
    }

    data class PairedSupplierPurchaseBill(
        val purchaseId: String,
        val creditEntry: LedgerEntry,
        val paymentEntry: LedgerEntry,
        val invoiceLabel: String,
        val paidViaLabel: String,
        val billTotal: Double,
        val paidAmount: Double,
        val netDelta: Double,
        override val partyId: String,
        override val partyName: String,
        override val datetime: Long,
        override val balanceSnapshot: LedgerBalanceSnapshot?
    ) : KhataHistoryDisplayItem() {
        override val itemKey: String = "paired_purch_${partyId}_${purchaseId}"
    }
}

/**
 * Combines 1-to-1 paired double-entry supplier purchase bill records (`PURCHASE_CREDIT` +
 * `PAYMENT_MADE` sharing the same purchase ID) into a single clean transaction card for the
 * global Khata History feed so full-cash purchases and bill+payment transactions do not show
 * confusing intermediate balances across two stacked cards.
 */
object KhataHistoryGroupingHelper {

    private val PAID_VIA_REGEX = Regex("""\(Paid via ([^)]+)\)""", RegexOption.IGNORE_CASE)

    fun extractPurchaseId(entry: LedgerEntry): String? {
        if (!KhataUtils.isSupplierParty(entry)) return null
        val ref = entry.referenceId.trim()
        if (
            ref.isNotEmpty() &&
            !ref.equals("OPENING", ignoreCase = true) &&
            !ref.startsWith("SUP_PAY_", ignoreCase = true) &&
            !ref.startsWith("SUP_REF_", ignoreCase = true) &&
            !ref.startsWith("CUST_PAY_", ignoreCase = true)
        ) {
            return ref
        }
        return when {
            entry.id.startsWith("purch_credit_") -> entry.id.removePrefix("purch_credit_").takeIf { it.isNotBlank() }
            entry.id.startsWith("purch_pay_") -> entry.id.removePrefix("purch_pay_").takeIf { it.isNotBlank() }
            else -> null
        }
    }

    private fun pairKey(entry: LedgerEntry): String? {
        val purchaseId = extractPurchaseId(entry) ?: return null
        val partyKey = entry.partyId.ifBlank { entry.partyName.trim().lowercase(Locale.US) }
        return "$partyKey|$purchaseId"
    }

    private fun extractInvoiceLabel(creditEntry: LedgerEntry, purchaseId: String): String {
        val note = creditEntry.note.trim()
        if (note.isNotBlank()) {
            val cleaned = note.replace(Regex("""\s*\(Bill Total\)\s*$""", RegexOption.IGNORE_CASE), "").trim()
            if (cleaned.isNotBlank()) return cleaned
        }
        return "Purchase Invoice #${purchaseId.takeLast(6)}"
    }

    private fun extractPaidViaLabel(paymentEntry: LedgerEntry): String {
        val note = paymentEntry.note.trim()
        val match = PAID_VIA_REGEX.find(note)
        if (match != null) {
            return match.groupValues[1].trim().ifBlank { "CASH" }
        }
        return "CASH"
    }

    fun buildDisplayItems(
        sortedEntries: List<LedgerEntry>,
        runningBalancesByEntryId: Map<String, LedgerBalanceSnapshot>
    ): List<KhataHistoryDisplayItem> {
        if (sortedEntries.isEmpty()) return emptyList()

        val creditsByKey = HashMap<String, MutableList<LedgerEntry>>()
        val paymentsByKey = HashMap<String, MutableList<LedgerEntry>>()

        for (entry in sortedEntries) {
            val key = pairKey(entry) ?: continue
            val delta = LedgerCalculator.supplierEntryDelta(entry)
            when {
                delta > 0.0 -> creditsByKey.getOrPut(key) { mutableListOf() }.add(entry)
                delta < 0.0 -> paymentsByKey.getOrPut(key) { mutableListOf() }.add(entry)
            }
        }

        val validPairsByKey = HashMap<String, Pair<LedgerEntry, LedgerEntry>>()
        for ((key, credits) in creditsByKey) {
            val payments = paymentsByKey[key] ?: continue
            if (credits.size == 1 && payments.size == 1) {
                validPairsByKey[key] = credits.first() to payments.first()
            }
        }

        val emittedPairKeys = HashSet<String>()
        val result = ArrayList<KhataHistoryDisplayItem>(sortedEntries.size)

        for (entry in sortedEntries) {
            val key = pairKey(entry)
            val pair = if (key != null) validPairsByKey[key] else null
            if (key != null && pair != null) {
                if (emittedPairKeys.add(key)) {
                    val (creditEntry, paymentEntry) = pair
                    val purchaseId = extractPurchaseId(creditEntry) ?: creditEntry.id
                    val billTotal = LedgerCalculator.roundMoney(creditEntry.amount)
                    val paidAmount = LedgerCalculator.roundMoney(paymentEntry.amount)
                    val netDelta = LedgerCalculator.roundMoney(billTotal - paidAmount)
                    val creditSnap = runningBalancesByEntryId[creditEntry.id]
                    val paymentSnap = runningBalancesByEntryId[paymentEntry.id]
                    val combinedSnapshot = when {
                        creditSnap != null && paymentSnap != null -> LedgerBalanceSnapshot(
                            balanceBefore = creditSnap.balanceBefore,
                            balanceAfter = paymentSnap.balanceAfter
                        )
                        paymentSnap != null -> paymentSnap
                        else -> creditSnap
                    }
                    val partyName = creditEntry.partyName.ifBlank { paymentEntry.partyName }
                    val partyId = creditEntry.partyId.ifBlank { paymentEntry.partyId }
                    result.add(
                        KhataHistoryDisplayItem.PairedSupplierPurchaseBill(
                            purchaseId = purchaseId,
                            creditEntry = creditEntry,
                            paymentEntry = paymentEntry,
                            invoiceLabel = extractInvoiceLabel(creditEntry, purchaseId),
                            paidViaLabel = extractPaidViaLabel(paymentEntry),
                            billTotal = billTotal,
                            paidAmount = paidAmount,
                            netDelta = netDelta,
                            partyId = partyId,
                            partyName = partyName,
                            datetime = creditEntry.datetime,
                            balanceSnapshot = combinedSnapshot
                        )
                    )
                }
            } else {
                result.add(
                    KhataHistoryDisplayItem.SingleEntry(
                        entry = entry,
                        balanceSnapshot = runningBalancesByEntryId[entry.id]
                    )
                )
            }
        }

        return result
    }
}
