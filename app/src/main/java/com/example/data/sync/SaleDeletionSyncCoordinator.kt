package com.example.data.sync

import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.util.LedgerCalculator
import com.example.util.LoyaltyCouponCalculator
import com.example.util.PosCartLogic
import com.example.util.StoreWipePolicy

data class LocalSaleDeletionOutcome(
    val sale: Sale,
    val itemIds: List<String>,
    val ledgerEntryIds: List<String>,
    val restoredProducts: List<Product>,
    val stockChanges: List<Triple<String, Double, Double>>,
    val updatedCustomer: Customer?,
    val deletedAtMs: Long,
    val loyaltyReversalTx: LoyaltyTransaction? = null
)

data class SaleDeleteFlushResult(
    val confirmedIds: List<String> = emptyList(),
    val failedSaleId: String? = null,
    val failure: Throwable? = null
)

data class RemoteSalesReconcileResult(
    val upsertedCount: Int = 0,
    val removedViaSyncIds: Set<String> = emptySet(),
    val prunedViaSyncIds: List<String> = emptyList()
)

interface SaleDeletionLocalStore {
    suspend fun getActiveSale(saleId: String): Sale?
    suspend fun getSaleIncludingDeleted(saleId: String): Sale?
    suspend fun getItemsForSaleIncludingDeleted(saleId: String): List<SaleItem>
    suspend fun getLedgerEntriesByReferenceId(saleId: String): List<LedgerEntry>
    suspend fun getLedgerEntriesForParty(partyId: String): List<LedgerEntry>
    suspend fun getProductById(productId: String): Product?
    suspend fun getCustomerById(customerId: String): Customer?
    suspend fun getDeletedSalesNeedingSync(): List<Sale>
    suspend fun getDeletedSaleIds(): Set<String>
    suspend fun getSyncedNonHeldSaleIds(windowStartMs: Long?): List<String>
    suspend fun getCompletedSalesNeedingSyncIds(): Set<String>
    suspend fun getHeldSaleIds(): Set<String>
    suspend fun getAllSaleItems(): List<SaleItem>
    suspend fun upsertProduct(product: Product)
    suspend fun upsertCustomer(customer: Customer)
    suspend fun deleteLedgerEntriesByReferenceId(saleId: String)
    suspend fun softDeleteSale(saleId: String, deletedAt: Long)
    suspend fun insertSalesFromSync(sales: List<Sale>)
    suspend fun deleteSaleFromSync(saleId: String)
    suspend fun deleteSalesByIdsFromSync(saleIds: List<String>)
    suspend fun deleteItemsForSaleFromSync(saleId: String)
    suspend fun deleteSaleItemsByIdsFromSync(itemIds: List<String>)
    suspend fun insertLoyaltyTransaction(tx: LoyaltyTransaction) {}
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

interface SaleDeletionCloudGateway {
    suspend fun deleteSaleRemote(
        saleId: String,
        itemIds: List<String>,
        ledgerEntryIds: List<String>,
        customerId: String,
        updatedCustomer: Customer?,
        publicBillToken: String,
        isHeld: Boolean
    ): Result<Unit>
}

/**
 * Shared state machine for soft-deleting sales locally, reversing stock & customer Khata
 * balances, confirming deletion in Firestore before purging local tombstones, and applying
 * remote REMOVED / isDeleted=true snapshots via FromSync DAO methods without re-uploading.
 */
object SaleDeletionSyncCoordinator {

    /**
     * Atomically marks [saleId] as soft-deleted (`isDeleted = true, deletedAt = deletedAtMs, needsSync = true`)
     * while reversing product stock and customer Khata balances for completed sales.
     *
     * Returns null if the sale does not exist or is already soft-deleted (prevents double reversal).
     */
    suspend fun softDeleteLocallyAndReverse(
        local: SaleDeletionLocalStore,
        saleId: String,
        deletedAtMs: Long = System.currentTimeMillis()
    ): LocalSaleDeletionOutcome? {
        val cleanId = saleId.trim()
        if (cleanId.isBlank()) return null

        return local.runInTransaction {
            val sale = local.getActiveSale(cleanId) ?: return@runInTransaction null
            val items = local.getItemsForSaleIncludingDeleted(cleanId)
            val linkedLedgerEntries = local.getLedgerEntriesByReferenceId(cleanId)

            val restoredProducts = mutableListOf<Product>()
            val stockChanges = mutableListOf<Triple<String, Double, Double>>()
            var updatedCustomer: Customer? = null
            var loyaltyReversalTx: LoyaltyTransaction? = null

            val wasCompletedSale = !sale.isHeld && !sale.paymentMode.equals("HOLD", ignoreCase = true)
            if (wasCompletedSale) {
                // 1. Restore product stock in base units (aggregate per product to avoid stale reads)
                val restoreByProductId = linkedMapOf<String, Double>()
                for (item in items) {
                    if (item.productId.isBlank()) continue
                    val prod = local.getProductById(item.productId) ?: continue
                    val restoreBaseQty = item.quantity * PosCartLogic.toBaseMultiplier(
                        prod,
                        item.unitType,
                        item.variantBarcode
                    )
                    if (restoreBaseQty > 0.0) {
                        restoreByProductId[prod.id] = (restoreByProductId[prod.id] ?: 0.0) + restoreBaseQty
                    }
                }
                for ((productId, totalRestoreQty) in restoreByProductId) {
                    val prod = local.getProductById(productId) ?: continue
                    val newStock = (prod.currentStock + totalRestoreQty).coerceAtLeast(0.0)
                    val updatedProd = prod.copy(
                        currentStock = newStock,
                        lowStockDismissed = com.example.util.LowStockAlertPolicy.resolveDismissedAfterStockOrThreshold(
                            existingDismissed = prod.lowStockDismissed,
                            newStock = newStock,
                            threshold = prod.lowStockThreshold
                        ),
                        needsSync = true
                    )
                    local.upsertProduct(updatedProd)
                    restoredProducts.add(updatedProd)
                    stockChanges.add(Triple(prod.id, prod.currentStock, newStock))
                }

                // 2. Delete linked ledger entries & recalculate customer Khata balance
                if (linkedLedgerEntries.isNotEmpty()) {
                    local.deleteLedgerEntriesByReferenceId(cleanId)
                }
                if (sale.customerId.isNotBlank() &&
                    (sale.dueAmount > 0.0 || sale.khataDeposit > 0.0 || linkedLedgerEntries.isNotEmpty())
                ) {
                    val customer = local.getCustomerById(sale.customerId)
                    if (customer != null) {
                        val remainingEntries = local.getLedgerEntriesForParty(customer.id)
                        val recalculatedBalance = if (remainingEntries.isNotEmpty() || linkedLedgerEntries.isNotEmpty()) {
                            LedgerCalculator.calculateCustomerBalance(customer.id, remainingEntries)
                        } else {
                            (customer.balance - sale.dueAmount + sale.khataDeposit).coerceAtLeast(0.0)
                        }
                        val updatedCust = customer.copy(
                            balance = recalculatedBalance,
                            needsSync = true
                        )
                        local.upsertCustomer(updatedCust)
                        updatedCustomer = updatedCust
                    }
                }

                // 2b. Reverse customer loyalty points if earned or redeemed on this sale
                if (sale.customerId.isNotBlank() &&
                    (sale.loyaltyPointsEarned > 0.001 || sale.loyaltyPointsRedeemed > 0.001)
                ) {
                    val baseCustomer = updatedCustomer ?: local.getCustomerById(sale.customerId)
                    if (baseCustomer != null) {
                        val reversal = LoyaltyCouponCalculator.computeSaleDeletionLoyaltyReversal(sale, baseCustomer)
                        val updatedCust = baseCustomer.copy(
                            loyaltyPoints = reversal.updatedLoyaltyBalance,
                            lifetimeLoyaltyPoints = reversal.updatedLifetimePoints,
                            needsSync = true
                        )
                        local.upsertCustomer(updatedCust)
                        updatedCustomer = updatedCust

                        if (kotlin.math.abs(reversal.deltaApplied) > 0.001) {
                            val tx = LoyaltyTransaction(
                                id = java.util.UUID.randomUUID().toString(),
                                customerId = updatedCust.id,
                                customerName = updatedCust.name,
                                saleId = cleanId,
                                type = LoyaltyCouponCalculator.TYPE_REVERSE,
                                pointsDelta = reversal.deltaApplied,
                                rupeeValue = sale.loyaltyDiscountAmount,
                                datetime = deletedAtMs,
                                note = "Reversal for deleted bill ${com.example.util.BengaliReceiptTranslator.formatBillNumber(cleanId)}",
                                staffId = sale.staffId,
                                staffName = sale.staffName,
                                updatedAt = deletedAtMs,
                                isDeleted = false,
                                deletedAt = 0L,
                                needsSync = true
                            )
                            local.insertLoyaltyTransaction(tx)
                            loyaltyReversalTx = tx
                        }
                    }
                }
            } else if (linkedLedgerEntries.isNotEmpty()) {
                local.deleteLedgerEntriesByReferenceId(cleanId)
            }

            // 3. Soft-delete locally (tombstone queued with needsSync = true; never hard-delete yet)
            local.softDeleteSale(cleanId, deletedAtMs)

            LocalSaleDeletionOutcome(
                sale = sale.copy(isDeleted = true, deletedAt = deletedAtMs, needsSync = true),
                itemIds = items.map { it.id },
                ledgerEntryIds = linkedLedgerEntries.map { it.id },
                restoredProducts = restoredProducts,
                stockChanges = stockChanges,
                updatedCustomer = updatedCustomer,
                deletedAtMs = deletedAtMs,
                loyaltyReversalTx = loyaltyReversalTx
            )
        }
    }

    /**
     * Deletes a soft-deleted sale in Firestore and purges the local tombstone + items
     * ONLY after Firestore confirms success.
     */
    suspend fun pushSoftDeletedSaleAndConfirm(
        local: SaleDeletionLocalStore,
        cloud: SaleDeletionCloudGateway,
        sale: Sale,
        precomputedItemIds: List<String>? = null,
        precomputedLedgerIds: List<String>? = null,
        precomputedUpdatedCustomer: Customer? = null
    ): Result<Unit> {
        val itemIds = precomputedItemIds ?: local.getItemsForSaleIncludingDeleted(sale.id).map { it.id }
        val ledgerIds = precomputedLedgerIds ?: emptyList()
        val updatedCustomer = precomputedUpdatedCustomer ?: if (sale.customerId.isNotBlank()) {
            local.getCustomerById(sale.customerId)
        } else {
            null
        }
        val wasHeld = sale.isHeld || sale.paymentMode.equals("HOLD", ignoreCase = true)

        val remoteResult = cloud.deleteSaleRemote(
            saleId = sale.id,
            itemIds = itemIds,
            ledgerEntryIds = ledgerIds,
            customerId = sale.customerId,
            updatedCustomer = updatedCustomer,
            publicBillToken = sale.publicBillToken,
            isHeld = wasHeld
        )

        if (remoteResult.isSuccess) {
            local.runInTransaction {
                local.deleteSaleFromSync(sale.id)
                local.deleteItemsForSaleFromSync(sale.id)
                if (updatedCustomer != null) {
                    val latestCustomer = local.getCustomerById(updatedCustomer.id)
                    if (latestCustomer != null &&
                        latestCustomer.needsSync &&
                        kotlin.math.abs(latestCustomer.balance - updatedCustomer.balance) < 0.0001
                    ) {
                        local.upsertCustomer(latestCustomer.copy(needsSync = false))
                    }
                }
            }
        }
        return remoteResult
    }

    /**
     * Flushes all locally soft-deleted sales (`isDeleted = 1 AND needsSync = 1`) to Firestore.
     * Any confirmed deletion is purged locally via FromSync methods; any failed deletion stays queued.
     */
    suspend fun flushPendingDeletedSales(
        local: SaleDeletionLocalStore,
        cloud: SaleDeletionCloudGateway,
        canContinue: () -> Boolean = { true },
        onDeletedConfirmed: suspend (Sale) -> Unit = {}
    ): SaleDeleteFlushResult {
        val pendingDeleted = local.getDeletedSalesNeedingSync()
        if (pendingDeleted.isEmpty()) return SaleDeleteFlushResult()

        val confirmed = mutableListOf<String>()
        for (deletedSale in pendingDeleted) {
            if (!canContinue()) break
            val res = pushSoftDeletedSaleAndConfirm(
                local = local,
                cloud = cloud,
                sale = deletedSale
            )
            if (res.isSuccess) {
                confirmed.add(deletedSale.id)
                onDeletedConfirmed(deletedSale)
            } else {
                return SaleDeleteFlushResult(
                    confirmedIds = confirmed,
                    failedSaleId = deletedSale.id,
                    failure = res.exceptionOrNull()
                )
            }
        }
        return SaleDeleteFlushResult(confirmedIds = confirmed)
    }

    /**
     * Reconciles a remote sales snapshot (from live listener or server fetch) into local Room:
     * - Removes every sale in [removedSaleIds] (`DocumentChange.Type.REMOVED`), [softDeletedSaleIds],
     *   or any remote sale with `isDeleted == true`, strictly via FromSync DAO methods (zero re-upload).
     * - Never resurrects a locally soft-deleted tombstone (`local.isDeleted && local.needsSync`).
     * - Upserts active remote sales with `needsSync = false`.
     * - Prunes synced local sales absent from an authoritative server snapshot via FromSync DAO methods.
     */
    suspend fun reconcileRemoteSalesSnapshot(
        local: SaleDeletionLocalStore,
        activeRemoteSales: List<Sale>,
        removedSaleIds: Set<String> = emptySet(),
        softDeletedSaleIds: Set<String> = emptySet(),
        isFromCache: Boolean,
        windowStartMs: Long? = null,
        allowPrune: Boolean = true,
        extraDeletedGuardIds: Set<String> = emptySet(),
        onRemoteDeleteConfirmed: suspend (String) -> Unit = {}
    ): RemoteSalesReconcileResult {
        val remoteDeletedIds = linkedSetOf<String>()
        remoteDeletedIds.addAll(removedSaleIds)
        remoteDeletedIds.addAll(softDeletedSaleIds)
        for (sale in activeRemoteSales) {
            if (sale.isDeleted) {
                remoteDeletedIds.add(sale.id)
            }
        }

        val removedViaSync = linkedSetOf<String>()
        for (deletedId in remoteDeletedIds) {
            val cleanId = deletedId.trim()
            if (cleanId.isBlank()) continue
            val localRow = local.getSaleIncludingDeleted(cleanId)
            // Keep our own unconfirmed offline soft-delete tombstone until server confirms
            if (localRow != null && localRow.isDeleted && localRow.needsSync && isFromCache) {
                continue
            }
            if (localRow != null) {
                local.runInTransaction {
                    local.deleteSaleFromSync(cleanId)
                    local.deleteItemsForSaleFromSync(cleanId)
                }
                removedViaSync.add(cleanId)
            } else {
                // Clean up any orphaned items for this sale without touching needsSync
                local.deleteItemsForSaleFromSync(cleanId)
            }
            if (!isFromCache) {
                onRemoteDeleteConfirmed(cleanId)
            }
        }

        val localDeletedIds = local.getDeletedSaleIds()
        val blockedIds = extraDeletedGuardIds + localDeletedIds + remoteDeletedIds
        val toInsert = mutableListOf<Sale>()

        for (remote in activeRemoteSales) {
            if (remote.isDeleted) continue
            if (remote.id in blockedIds) continue
            val localRow = local.getSaleIncludingDeleted(remote.id)
            if (localRow != null && (localRow.needsSync || localRow.isDeleted)) {
                // Local pending write or local pending soft-delete wins until pushed
                continue
            }
            val candidate = remote.copy(
                isDeleted = false,
                deletedAt = 0L,
                needsSync = false
            )
            if (localRow != candidate) {
                toInsert.add(candidate)
            }
        }

        if (toInsert.isNotEmpty()) {
            local.insertSalesFromSync(toInsert)
        }

        val prunedViaSync = mutableListOf<String>()
        if (!isFromCache && allowPrune) {
            val activeRemoteIds = activeRemoteSales.asSequence()
                .filter { !it.isDeleted }
                .map { it.id }
                .filter { it !in blockedIds }
                .toSet()
            val syncedCandidates = local.getSyncedNonHeldSaleIds(windowStartMs)
            val toPrune = StoreWipePolicy.computeSyncedIdsToPrune(
                syncedLocalIds = syncedCandidates,
                remoteIds = activeRemoteIds
            )
            if (toPrune.isNotEmpty()) {
                toPrune.chunked(200).forEach { chunk ->
                    local.deleteSalesByIdsFromSync(chunk)
                }
                toPrune.forEach { prunedId ->
                    local.deleteItemsForSaleFromSync(prunedId)
                }
                prunedViaSync.addAll(toPrune)
            }

            if (windowStartMs == null) {
                val pendingSaleIds = local.getCompletedSalesNeedingSyncIds()
                val heldSaleIds = local.getHeldSaleIds()
                val keepSaleIds = activeRemoteIds + pendingSaleIds + heldSaleIds + localDeletedIds
                val orphanSaleItemIds = local.getAllSaleItems()
                    .filter { it.saleId !in keepSaleIds }
                    .map { it.id }
                if (orphanSaleItemIds.isNotEmpty()) {
                    orphanSaleItemIds.chunked(200).forEach { chunk ->
                        local.deleteSaleItemsByIdsFromSync(chunk)
                    }
                }
            }
        }

        return RemoteSalesReconcileResult(
            upsertedCount = toInsert.size,
            removedViaSyncIds = removedViaSync,
            prunedViaSyncIds = prunedViaSync
        )
    }
}
