package com.example.data.sync

import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.util.BillPhotoHelper
import kotlin.math.abs

sealed class PurchaseItemsSyncAction {
    data object SkipLocalPending : PurchaseItemsSyncAction()
    data object KeepExisting : PurchaseItemsSyncAction()
    data class ReplaceItems(val items: List<PurchaseItem>) : PurchaseItemsSyncAction()
}

/**
 * Pure Kotlin helper for syncing supplier Purchase bills and their embedded PurchaseItem lines
 * without extra Firestore reads or destructive overwrites of existing local items.
 */
object PurchaseSyncMergeHelper {

    fun purchaseToFirestoreMap(
        purchase: Purchase,
        items: List<PurchaseItem> = emptyList(),
        updatedAtMs: Long = CloudClockSyncHelper.nextWriteTimestampMs()
    ): Map<String, Any?> {
        val base = linkedMapOf<String, Any?>(
            "id" to purchase.id,
            "datetime" to purchase.datetime,
            "supplierId" to purchase.supplierId,
            "supplierName" to purchase.supplierName,
            "totalAmount" to purchase.totalAmount,
            "amountPaid" to purchase.amountPaid,
            "paidVia" to purchase.paidVia,
            "dueAmount" to purchase.dueAmount,
            "previousBalance" to purchase.previousBalance,
            "paymentMode" to purchase.paymentMode,
            "notes" to purchase.notes,
            "billPhotos" to BillPhotoHelper.decodePhotosFromJson(purchase.billPhotosJson),
            "cashPocket" to purchase.cashPocket,
            "updatedAt" to updatedAtMs
        )
        // Only write "items" when non-empty so partial merge writes (like ledger payment updates)
        // never wipe an already-embedded items array in Firestore.
        if (items.isNotEmpty()) {
            base["items"] = items.take(200).map { purchaseItemToFirestoreMap(it, purchase.id) }
        }
        return base
    }

    fun purchaseItemToFirestoreMap(
        item: PurchaseItem,
        fallbackPurchaseId: String = ""
    ): Map<String, Any?> = mapOf(
        "id" to item.id,
        "purchaseId" to item.purchaseId.ifBlank { fallbackPurchaseId },
        "productId" to item.productId,
        "productName" to item.productName,
        "quantity" to item.quantity,
        "unitCost" to item.unitCost,
        "subtotal" to item.subtotal,
        "batchNumber" to item.batchNumber,
        "expiryDate" to item.expiryDate
    )

    fun planPurchaseItemsSyncForIncomingPurchase(
        localPurchase: Purchase?,
        localItems: List<PurchaseItem>,
        embeddedItems: List<PurchaseItem>
    ): PurchaseItemsSyncAction {
        if (localPurchase != null && localPurchase.needsSync) {
            return PurchaseItemsSyncAction.SkipLocalPending
        }
        // Incoming bill with missing or empty items must NEVER delete local items.
        if (embeddedItems.isEmpty()) {
            return PurchaseItemsSyncAction.KeepExisting
        }
        if (arePurchaseItemListsEquivalent(localItems, embeddedItems)) {
            return PurchaseItemsSyncAction.KeepExisting
        }
        return PurchaseItemsSyncAction.ReplaceItems(embeddedItems)
    }

    fun arePurchaseItemListsEquivalent(
        localItems: List<PurchaseItem>,
        incomingItems: List<PurchaseItem>
    ): Boolean {
        if (localItems.size != incomingItems.size) return false
        val localSorted = localItems.sortedBy { it.id }
        val incomingSorted = incomingItems.sortedBy { it.id }
        return localSorted.indices.all { idx ->
            val a = localSorted[idx]
            val b = incomingSorted[idx]
            a.id == b.id &&
                a.purchaseId == b.purchaseId &&
                a.productId == b.productId &&
                a.productName == b.productName &&
                abs(a.quantity - b.quantity) < 1e-9 &&
                abs(a.unitCost - b.unitCost) < 1e-9 &&
                abs(a.subtotal - b.subtotal) < 1e-6 &&
                a.batchNumber == b.batchNumber &&
                a.expiryDate == b.expiryDate
        }
    }

    /**
     * Marks ONLY already-synced local purchases that have local PurchaseItem rows as needsSync = true
     * for the one-time embedded-items re-upload migration. Never touches stock, balances, or ledgers.
     */
    fun selectExistingPurchasesForOneTimeEmbedMigration(
        allPurchases: List<Purchase>,
        allPurchaseItems: List<PurchaseItem>
    ): List<Purchase> {
        val purchaseIdsWithItems = allPurchaseItems
            .mapNotNull { it.purchaseId.trim().takeIf(String::isNotBlank) }
            .toSet()
        if (purchaseIdsWithItems.isEmpty()) return emptyList()
        return allPurchases
            .filter { !it.needsSync && it.id in purchaseIdsWithItems }
            .map { it.copy(needsSync = true) }
    }

    /**
     * Returns sorted distinct purchase IDs referenced by active supplier ledger entries
     * (either via `referenceId` or `purch_credit_` / `purch_pay_` IDs) that are missing
     * from [existingPurchaseIds]. Skips soft-deleted entries, opening balances, and
     * standalone `SUP_PAY_*` / `SUP_REF_*` references.
     */
    fun findMissingPurchaseIdsForSupplierLedgers(
        ledgerEntries: List<com.example.data.model.LedgerEntry>,
        existingPurchaseIds: Set<String>
    ): List<String> {
        val missing = linkedSetOf<String>()
        for (entry in ledgerEntries) {
            if (entry.isDeleted) continue
            val isSupplier = entry.partyType.equals("SUPPLIER", ignoreCase = true)
            if (!isSupplier) continue
            val purchaseId = com.example.util.KhataHistoryGroupingHelper.extractPurchaseId(entry)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: continue
            if (purchaseId !in existingPurchaseIds) {
                missing.add(purchaseId)
            }
        }
        return missing.toList().sorted()
    }
}
