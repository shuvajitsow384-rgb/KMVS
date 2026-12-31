package com.example.data.sync

/**
 * Pure Kotlin policy & math for incremental `updatedAt > lastSyncTimestamp` Firestore sync,
 * first-install initial seeding, clock-skew-safe watermark advancement, and 30-day live sales bounds.
 */
object IncrementalSyncWatermarkLogic {

    const val THIRTY_DAYS_MS: Long = 30L * 24L * 60L * 60L * 1000L
    const val WINDOW_REANCHOR_INTERVAL_MS: Long = 24L * 60L * 60L * 1000L
    const val CLOCK_SKEW_GRACE_MS: Long = 60_000L
    const val INCREMENTAL_LOOKBACK_MS: Long = 2L * 60L * 1000L
    const val FUTURE_WATERMARK_TOLERANCE_MS: Long = 60_000L

    enum class SyncCollection(val firestoreName: String, val isSalesBounded: Boolean = false) {
        PRODUCTS("products"),
        PRODUCT_BATCHES("product_batches"),
        CUSTOMERS("customers"),
        SUPPLIERS("suppliers"),
        LEDGER_ENTRIES("ledger_entries"),
        SALES("sales", isSalesBounded = true),
        CASH_REGISTER_CLOSINGS("cash_register_closings"),
        CASH_DRAWER_MOVEMENTS("cash_drawer_movements"),
        EXPENSES("expenses"),
        PURCHASES("purchases"),
        SALE_RETURNS("sales_returns"),
        STOCK_OUT_ENTRIES("stock_out_entries"),
        REWARD_COUPONS("reward_coupons"),
        LOYALTY_TRANSACTIONS("loyalty_transactions"),
        STOCK_TRANSFERS("stock_transfers"),
        SHOP2_PAYMENTS("shop2_payments"),
        SHOP2_SHORTAGES("shop2_shortages"),
        SHOP2_CHARGES("shop2_charges"),
        EMPLOYEES("employees"),
        EMPLOYEE_ATTENDANCE("employee_attendance"),
        EMPLOYEE_SALARY_DUES("employee_salary_dues"),
        EMPLOYEE_SALARY_PAYMENTS("employee_salary_payments"),
        EMPLOYEE_ADVANCES("employee_advances")
    }

    data class IncrementalQueryPlan(
        val collection: SyncCollection,
        val requiresInitialSeed: Boolean,
        val initialSeedSinceMs: Long?,
        val storedWatermarkMs: Long
    )

    /**
     * Computes a stable 30-day cutoff aligned to midnight UTC/epoch-day boundary so Firestore's
     * persistent local cache sees the exact same query signature across sessions within the same day.
     */
    fun computeDayAlignedWindowStartMs(
        nowMs: Long = System.currentTimeMillis(),
        windowMs: Long = THIRTY_DAYS_MS
    ): Long {
        val raw = (nowMs - windowMs).coerceAtLeast(0L)
        val dayMs = 24L * 60L * 60L * 1000L
        return (raw / dayMs) * dayMs
    }

    fun resolveAnchoredWindowStartMs(
        storedAnchorMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        windowMs: Long = THIRTY_DAYS_MS
    ): Pair<Long, Boolean> {
        if (storedAnchorMs <= 0L) {
            return computeDayAlignedWindowStartMs(nowMs, windowMs) to true
        }
        val currentTarget = computeDayAlignedWindowStartMs(nowMs, windowMs)
        val drift = currentTarget - storedAnchorMs
        return if (drift >= WINDOW_REANCHOR_INTERVAL_MS || storedAnchorMs > nowMs) {
            currentTarget to true
        } else {
            storedAnchorMs to false
        }
    }

    fun buildQueryPlan(
        collection: SyncCollection,
        storedWatermarkMs: Long,
        initialSeedDone: Boolean,
        anchoredSalesWindowStartMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): IncrementalQueryPlan {
        val seedDone = initialSeedDone && storedWatermarkMs > 0L
        val windowStart = if (collection.isSalesBounded) {
            resolveAnchoredWindowStartMs(anchoredSalesWindowStartMs, nowMs).first
        } else {
            null
        }
        return IncrementalQueryPlan(
            collection = collection,
            requiresInitialSeed = !seedDone,
            initialSeedSinceMs = windowStart,
            storedWatermarkMs = if (seedDone) storedWatermarkMs else 0L
        )
    }

    /**
     * Computes the initial watermark after a first-install seed fetch completes.
     * Uses the highest observed `updatedAt` from fetched docs when available; otherwise anchors
     * slightly before [seedStartedAtMs] to avoid missing concurrent writes due to device clock skew.
     */
    fun computeSeedWatermark(
        seedStartedAtMs: Long,
        observedUpdatedAtMs: Iterable<Long>
    ): Long {
        val maxObserved = observedUpdatedAtMs.filter { it > 0L }.maxOrNull()
        val fallback = (seedStartedAtMs - CLOCK_SKEW_GRACE_MS).coerceAtLeast(1L)
        return (maxObserved ?: fallback).coerceAtLeast(1L)
    }

    fun isFutureSkewedWatermark(
        storedWatermarkMs: Long,
        serverNowMs: Long,
        toleranceMs: Long = FUTURE_WATERMARK_TOLERANCE_MS
    ): Boolean {
        return storedWatermarkMs > 0L &&
            serverNowMs > 0L &&
            storedWatermarkMs > (serverNowMs + toleranceMs)
    }

    fun computeIncrementalQueryAfterMs(
        storedWatermarkMs: Long,
        serverNowMs: Long,
        lookbackMs: Long = INCREMENTAL_LOOKBACK_MS,
        toleranceMs: Long = FUTURE_WATERMARK_TOLERANCE_MS
    ): Long {
        if (storedWatermarkMs <= 0L) return 0L
        val safeAnchor = if (isFutureSkewedWatermark(storedWatermarkMs, serverNowMs, toleranceMs)) {
            serverNowMs
        } else {
            storedWatermarkMs
        }
        return (safeAnchor - lookbackMs).coerceAtLeast(0L)
    }

    fun computeRepairedWatermark(
        serverNowMs: Long,
        observedUpdatedAtMs: Iterable<Long>,
        toleranceMs: Long = FUTURE_WATERMARK_TOLERANCE_MS
    ): Long {
        val upperBound = if (serverNowMs > 0L) serverNowMs + toleranceMs else Long.MAX_VALUE
        val maxSafe = observedUpdatedAtMs
            .filter { it in 1L..upperBound }
            .maxOrNull()
        val fallback = (serverNowMs - CLOCK_SKEW_GRACE_MS).coerceAtLeast(1L)
        return (maxSafe ?: fallback).coerceAtLeast(1L)
    }

    /**
     * Monotonically advances the saved watermark ONLY using server-confirmed document timestamps
     * (never jumping past remote devices' clock-skewed writes when [serverNowMs] is known).
     */
    fun advanceWatermark(
        currentWatermarkMs: Long,
        observedUpdatedAtMs: Iterable<Long>,
        serverNowMs: Long? = null,
        toleranceMs: Long = FUTURE_WATERMARK_TOLERANCE_MS
    ): Long {
        val upperBound = if (serverNowMs != null && serverNowMs > 0L) {
            serverNowMs + toleranceMs
        } else {
            Long.MAX_VALUE
        }
        val maxObserved = observedUpdatedAtMs
            .filter { it in 1L..upperBound }
            .maxOrNull() ?: 0L
        return maxOf(currentWatermarkMs, maxObserved)
    }
}
