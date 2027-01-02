package com.example.data.sync

/**
 * Pure Kotlin reconciliation rules for Products and ProductBatches sync between
 * guarded companion phones and the authoritative cloud database:
 * - Never overwrites from Firestore local cache or over a pending local soft-delete.
 * - Always updates clean already-synced local rows (`!localNeedsSync`).
 * - When [allowOverwriteStaleGuarded] is enabled on an authoritative server snapshot,
 *   automatically refreshes stuck pre-migration guarded rows (`localNeedsSync && isBlockedByPhoneGuard`)
 *   so they can never remain permanently deadlocked (blocked from both upload and pull).
 * - Preserves genuine unblocked new phone edits (`localNeedsSync && !isBlockedByPhoneGuard`).
 */
object StockSyncReconciler {

    fun shouldOverwriteStockRowFromServer(
        localNeedsSync: Boolean,
        localIsDeleted: Boolean,
        isFromCache: Boolean,
        isBlockedByPhoneGuard: Boolean,
        allowOverwriteStaleGuarded: Boolean
    ): Boolean {
        if (isFromCache || localIsDeleted) return false
        if (!localNeedsSync) return true
        return allowOverwriteStaleGuarded && isBlockedByPhoneGuard
    }
}
