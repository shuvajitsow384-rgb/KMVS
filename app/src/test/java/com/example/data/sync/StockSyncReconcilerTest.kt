package com.example.data.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockSyncReconcilerTest {

    @Test
    fun `stuck guarded product or batch auto-refreshes from authoritative server`() {
        assertTrue(
            StockSyncReconciler.shouldOverwriteStockRowFromServer(
                localNeedsSync = true,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = true,
                allowOverwriteStaleGuarded = true
            )
        )
    }

    @Test
    fun `genuine unblocked new phone edit is never overwritten`() {
        assertFalse(
            StockSyncReconciler.shouldOverwriteStockRowFromServer(
                localNeedsSync = true,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = false,
                allowOverwriteStaleGuarded = true
            )
        )
    }

    @Test
    fun `guarded row stays protected when flag disabled or snapshot is from cache`() {
        assertFalse(
            StockSyncReconciler.shouldOverwriteStockRowFromServer(
                localNeedsSync = true,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = true,
                allowOverwriteStaleGuarded = false
            )
        )
        assertFalse(
            StockSyncReconciler.shouldOverwriteStockRowFromServer(
                localNeedsSync = true,
                localIsDeleted = false,
                isFromCache = true,
                isBlockedByPhoneGuard = true,
                allowOverwriteStaleGuarded = true
            )
        )
        assertFalse(
            StockSyncReconciler.shouldOverwriteStockRowFromServer(
                localNeedsSync = false,
                localIsDeleted = false,
                isFromCache = true,
                isBlockedByPhoneGuard = false,
                allowOverwriteStaleGuarded = true
            )
        )
    }

    @Test
    fun `pending local soft delete is never overwritten and clean synced row always updates`() {
        assertFalse(
            StockSyncReconciler.shouldOverwriteStockRowFromServer(
                localNeedsSync = false,
                localIsDeleted = true,
                isFromCache = false,
                isBlockedByPhoneGuard = false,
                allowOverwriteStaleGuarded = true
            )
        )
        assertTrue(
            StockSyncReconciler.shouldOverwriteStockRowFromServer(
                localNeedsSync = false,
                localIsDeleted = false,
                isFromCache = false,
                isBlockedByPhoneGuard = false,
                allowOverwriteStaleGuarded = false
            )
        )
    }
}
