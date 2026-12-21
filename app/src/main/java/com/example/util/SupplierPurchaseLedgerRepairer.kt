package com.example.util

import com.example.data.model.LedgerEntry
import com.example.data.model.Purchase
import com.example.data.model.Supplier
import com.example.utils.LedgerCalculator
import kotlin.math.abs

data class SupplierPurchaseLedgerRepairPlan(
    val entriesToUpsert: List<LedgerEntry> = emptyList(),
    val entriesToDelete: List<LedgerEntry> = emptyList(),
    val updatedSuppliers: List<Supplier> = emptyList()
) {
    val hasChanges: Boolean
        get() = entriesToUpsert.isNotEmpty() || entriesToDelete.isNotEmpty() || updatedSuppliers.isNotEmpty()
}

/**
 * Pure Kotlin domain helper for Supplier Purchase Bill ledger accounting and
 * idempotent repair of historical broken purchase ledger records.
 *
 * Accounting contract (double-entry):
 * - Every supplier purchase bill posts a PURCHASE_CREDIT entry for the FULL bill amount
 *   (`purchase.totalAmount`) at `purchase.datetime`.
 * - If any payment was made on the bill (`purchase.amountPaid > 0`), it posts a single
 *   PAYMENT_MADE entry for `purchase.amountPaid` at `purchase.datetime + 1L` so running
 *   balances always apply the bill first and the payment immediately after.
 */
object SupplierPurchaseLedgerRepairer {

    private const val AMOUNT_EPSILON = 0.005
    private const val DUPLICATE_AMOUNT_TOLERANCE = 0.01
    private const val DUPLICATE_WINDOW_BEFORE_MS = 5_000L
    private const val DUPLICATE_WINDOW_AFTER_MS = 300_000L

    fun creditEntryIdForPurchase(purchaseId: String): String = "purch_credit_$purchaseId"
    fun paymentEntryIdForPurchase(purchaseId: String): String = "purch_pay_$purchaseId"

    /**
     * Builds the canonical double-entry ledger records for a newly recorded supplier purchase.
     */
    fun buildPurchaseLedgerEntries(
        purchase: Purchase,
        supplier: Supplier
    ): List<LedgerEntry> {
        val entries = mutableListOf<LedgerEntry>()
        val invoiceShort = purchase.id.takeLast(6)
        val totalRounded = LedgerCalculator.roundMoney(purchase.totalAmount)
        val paidRounded = LedgerCalculator.roundMoney(purchase.amountPaid)

        if (totalRounded > AMOUNT_EPSILON) {
            entries.add(
                LedgerEntry(
                    id = creditEntryIdForPurchase(purchase.id),
                    partyType = "SUPPLIER",
                    partyId = supplier.id,
                    partyName = supplier.name,
                    type = "PURCHASE_CREDIT",
                    amount = totalRounded,
                    datetime = purchase.datetime,
                    note = "Purchase Invoice #$invoiceShort (Bill Total)",
                    referenceId = purchase.id,
                    needsSync = true
                )
            )
        }

        if (paidRounded > AMOUNT_EPSILON) {
            val paidViaLabel = purchase.paidVia.ifBlank { purchase.paymentMode.ifBlank { "CASH" } }
            entries.add(
                LedgerEntry(
                    id = paymentEntryIdForPurchase(purchase.id),
                    partyType = "SUPPLIER",
                    partyId = supplier.id,
                    partyName = supplier.name,
                    type = "PAYMENT_MADE",
                    amount = paidRounded,
                    datetime = purchase.datetime + 1L,
                    note = "Purchase Invoice #$invoiceShort (Paid via $paidViaLabel)",
                    referenceId = purchase.id,
                    needsSync = true
                )
            )
        }

        return entries
    }

    /**
     * Inspects existing suppliers, purchases, and ledger entries to produce a safe,
     * deterministic, idempotent repair plan for historical corrupted purchase ledgers:
     * 1. Full-cash or overpaid purchases that logged PAYMENT_MADE without PURCHASE_CREDIT
     *    -> inserts the missing PURCHASE_CREDIT (for `totalAmount`) and orders payment after bill.
     * 2. Partially paid purchases that logged PURCHASE_CREDIT for `dueAmount` instead of `totalAmount`
     *    alongside PAYMENT_MADE -> upgrades PURCHASE_CREDIT amount to `totalAmount`.
     * 3. Duplicate extra `"Purchase Bill Payment (CASH)"` (`SUP_PAY_*`) entries fired right after
     *    a purchase's own `PAYMENT_MADE` -> removes the matched duplicate 1-to-1.
     * 4. Recalculates stored `Supplier.balance` for every affected supplier.
     */
    fun planRepair(
        suppliers: List<Supplier>,
        purchases: List<Purchase>,
        ledgerEntries: List<LedgerEntry>
    ): SupplierPurchaseLedgerRepairPlan {
        if (suppliers.isEmpty() || (purchases.isEmpty() && ledgerEntries.isEmpty())) {
            return SupplierPurchaseLedgerRepairPlan()
        }

        val suppliersById = suppliers.associateBy { it.id }
        val entriesById = ledgerEntries.associateBy { it.id }.toMutableMap()
        val upsertsById = linkedMapOf<String, LedgerEntry>()
        val deletedIds = linkedSetOf<String>()
        val entriesToDelete = mutableListOf<LedgerEntry>()
        val affectedSupplierIds = mutableSetOf<String>()

        fun isSupplierEntryFor(entry: LedgerEntry, supplierId: String): Boolean {
            return entry.partyId == supplierId &&
                (entry.partyType.equals("SUPPLIER", ignoreCase = true) || entry.partyType.isBlank())
        }

        val sortedPurchases = purchases.sortedBy { it.datetime }
        for (purchase in sortedPurchases) {
            if (purchase.supplierId.isBlank() || purchase.totalAmount <= AMOUNT_EPSILON) continue
            val supplier = suppliersById[purchase.supplierId] ?: continue

            val linkedEntries = entriesById.values.filter { entry ->
                entry.id !in deletedIds &&
                    entry.referenceId == purchase.id &&
                    isSupplierEntryFor(entry, supplier.id)
            }
            if (linkedEntries.isEmpty()) continue

            val creditEntries = linkedEntries.filter { LedgerCalculator.supplierEntryDelta(it) > 0.0 }
            val paymentEntries = linkedEntries.filter { LedgerCalculator.supplierEntryDelta(it) < 0.0 }
            val invoiceShort = purchase.id.takeLast(6)

            // Signature 1: Payment recorded for this purchase, but bill credit entry is missing
            if (creditEntries.isEmpty() && paymentEntries.isNotEmpty()) {
                val creditEntry = LedgerEntry(
                    id = creditEntryIdForPurchase(purchase.id),
                    partyType = "SUPPLIER",
                    partyId = supplier.id,
                    partyName = supplier.name,
                    type = "PURCHASE_CREDIT",
                    amount = purchase.totalAmount,
                    datetime = purchase.datetime,
                    note = "Purchase Invoice #$invoiceShort (Bill Total)",
                    referenceId = purchase.id,
                    needsSync = true
                )
                entriesById[creditEntry.id] = creditEntry
                upsertsById[creditEntry.id] = creditEntry
                affectedSupplierIds.add(supplier.id)

                for (pay in paymentEntries) {
                    if (pay.datetime <= purchase.datetime) {
                        val reorderedPay = pay.copy(
                            datetime = purchase.datetime + 1L,
                            needsSync = true
                        )
                        entriesById[reorderedPay.id] = reorderedPay
                        upsertsById[reorderedPay.id] = reorderedPay
                    }
                }
            }
            // Signature 2: Partial payment logged PURCHASE_CREDIT with dueAmount (< totalAmount) alongside PAYMENT_MADE
            else if (creditEntries.size == 1 && paymentEntries.isNotEmpty()) {
                val credit = creditEntries.first()
                val looksLikeLegacyDueOnlyCredit =
                    purchase.dueAmount > AMOUNT_EPSILON &&
                        purchase.dueAmount < purchase.totalAmount - AMOUNT_EPSILON &&
                        abs(credit.amount - purchase.dueAmount) <= DUPLICATE_AMOUNT_TOLERANCE &&
                        credit.note.contains("(Due)", ignoreCase = true)

                if (looksLikeLegacyDueOnlyCredit) {
                    val fixedCredit = credit.copy(
                        amount = purchase.totalAmount,
                        datetime = purchase.datetime,
                        note = "Purchase Invoice #$invoiceShort (Bill Total)",
                        needsSync = true
                    )
                    entriesById[fixedCredit.id] = fixedCredit
                    upsertsById[fixedCredit.id] = fixedCredit
                    affectedSupplierIds.add(supplier.id)

                    for (pay in paymentEntries) {
                        if (pay.datetime <= purchase.datetime) {
                            val reorderedPay = pay.copy(
                                datetime = purchase.datetime + 1L,
                                needsSync = true
                            )
                            entriesById[reorderedPay.id] = reorderedPay
                            upsertsById[reorderedPay.id] = reorderedPay
                        }
                    }
                }
            }

            // Signature 3: Duplicate extra `recordSupplierPayment("Purchase Bill Payment", "CASH")` fired after recordPurchase
            if (paymentEntries.isNotEmpty() && purchase.amountPaid > AMOUNT_EPSILON) {
                val minTime = purchase.datetime - DUPLICATE_WINDOW_BEFORE_MS
                val maxTime = purchase.datetime + DUPLICATE_WINDOW_AFTER_MS
                val duplicateCandidate = entriesById.values
                    .filter { candidate ->
                        candidate.id !in deletedIds &&
                            isSupplierEntryFor(candidate, supplier.id) &&
                            candidate.type.equals("PAYMENT_MADE", ignoreCase = true) &&
                            candidate.referenceId.startsWith("SUP_PAY_") &&
                            candidate.note.equals("Purchase Bill Payment (CASH)", ignoreCase = true) &&
                            abs(candidate.amount - purchase.amountPaid) <= DUPLICATE_AMOUNT_TOLERANCE &&
                            candidate.datetime in minTime..maxTime
                    }
                    .minByOrNull { abs(it.datetime - purchase.datetime) }

                if (duplicateCandidate != null) {
                    deletedIds.add(duplicateCandidate.id)
                    entriesToDelete.add(duplicateCandidate)
                    entriesById.remove(duplicateCandidate.id)
                    upsertsById.remove(duplicateCandidate.id)
                    affectedSupplierIds.add(supplier.id)
                }
            }
        }

        val postRepairEntries = entriesById.values.toList()
        val updatedSuppliers = mutableListOf<Supplier>()
        for (supplier in suppliers) {
            val supplierHasEntries = postRepairEntries.any { isSupplierEntryFor(it, supplier.id) }
            if (supplier.id !in affectedSupplierIds && !supplierHasEntries) continue
            val recalculatedBalance = LedgerCalculator.calculateSupplierBalance(supplier.id, postRepairEntries)
            if (abs(supplier.balance - recalculatedBalance) > AMOUNT_EPSILON) {
                updatedSuppliers.add(supplier.copy(balance = recalculatedBalance, needsSync = true))
            }
        }

        return SupplierPurchaseLedgerRepairPlan(
            entriesToUpsert = upsertsById.values.toList(),
            entriesToDelete = entriesToDelete,
            updatedSuppliers = updatedSuppliers
        )
    }
}
