package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class QuotaSyncAndDiagnosticsTest {

    // -------------------------------------------------------------------------
    // QuotaResetCalculator: strict hard-quota vs transient network separation
    // -------------------------------------------------------------------------

    @Test
    fun isHardQuotaExhaustedError_detectsSparkQuotaAndIgnoresTransientNetworkDrops() {
        assertTrue(QuotaResetCalculator.isHardQuotaExhaustedError("RESOURCE_EXHAUSTED: Quota limit exceeded."))
        assertTrue(QuotaResetCalculator.isHardQuotaExhaustedError("Quota exceeded for Firestore daily usage limit"))
        assertTrue(QuotaResetCalculator.isHardQuotaExhaustedError("HTTP 429 Too Many Requests"))
        assertTrue(QuotaResetCalculator.isHardQuotaExhaustedError("Daily read/write limit reached"))

        // Brief Wi-Fi blips / server unavailable must NOT trigger a full-day quota pause
        assertFalse(QuotaResetCalculator.isHardQuotaExhaustedError("UNAVAILABLE: Unable to resolve host firestore.googleapis.com"))
        assertFalse(QuotaResetCalculator.isHardQuotaExhaustedError("Failed to get documents from server"))
        assertFalse(QuotaResetCalculator.isHardQuotaExhaustedError("PERMISSION_DENIED: Missing or insufficient permissions"))
        assertFalse(QuotaResetCalculator.isHardQuotaExhaustedError(null))
        assertFalse(QuotaResetCalculator.isHardQuotaExhaustedError(""))
    }

    // -------------------------------------------------------------------------
    // QuotaBudgetEngine: circuit breaker, daily billing rollover & resume
    // -------------------------------------------------------------------------

    @Test
    fun tripQuotaPause_pausesUntilNextPacificMidnightAndAutoClearsAfterReset() {
        val pacific = TimeZone.getTimeZone("America/Los_Angeles")
        val beforeMidnight = Calendar.getInstance(pacific).apply {
            set(2026, Calendar.DECEMBER, 1, 22, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val initial = QuotaCircuitState()
        val paused = QuotaBudgetEngine.tripQuotaPause(
            state = initial,
            rawError = "RESOURCE_EXHAUSTED: Quota limit exceeded.",
            nowMillis = beforeMidnight
        )

        assertTrue(paused.isQuotaPaused)
        assertTrue(paused.pausedUntilMillis > beforeMidnight)
        assertEquals("2026-12-01", paused.billingDayKey)
        assertNotNull(paused.lastQuotaError)

        // Still paused 1 minute before Pacific midnight
        val stillBefore = paused.pausedUntilMillis - 60_000L
        val checkedBefore = QuotaBudgetEngine.normalizeForNow(paused, stillBefore)
        assertTrue(checkedBefore.isQuotaPaused)

        // Automatically clears once Pacific midnight reset passes
        val afterReset = paused.pausedUntilMillis + 1_000L
        val checkedAfter = QuotaBudgetEngine.normalizeForNow(paused, afterReset)
        assertFalse(checkedAfter.isQuotaPaused)
        assertEquals(0L, checkedAfter.pausedUntilMillis)
        assertNull(checkedAfter.lastQuotaError)
        assertEquals("2026-12-02", checkedAfter.billingDayKey)
    }

    @Test
    fun recordWrites_accumulatesUnboundedWithinDayAndResetsOnNewPacificBillingDay() {
        val pacific = TimeZone.getTimeZone("America/Los_Angeles")
        val day1 = Calendar.getInstance(pacific).apply {
            set(2026, Calendar.DECEMBER, 1, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val day2 = Calendar.getInstance(pacific).apply {
            set(2026, Calendar.DECEMBER, 2, 0, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals(Int.MAX_VALUE, QuotaBudgetEngine.DEFAULT_DAILY_BACKGROUND_WRITE_BUDGET)

        var state = QuotaCircuitState()
        state = QuotaBudgetEngine.recordWrites(state, 5_500, day1)
        state = QuotaBudgetEngine.recordWrites(state, 2_500, day1)
        assertEquals(8_000, state.dailyBackgroundWritesUsed)
        assertEquals(Int.MAX_VALUE, state.remainingDailyBackgroundWrites)
        assertFalse(state.isDailyBudgetReached)

        // Day rolls over in America/Los_Angeles -> fresh telemetry counter
        val nextDayState = QuotaBudgetEngine.normalizeForNow(state, day2)
        assertEquals(0, nextDayState.dailyBackgroundWritesUsed)
        assertEquals(Int.MAX_VALUE, nextDayState.remainingDailyBackgroundWrites)
    }

    @Test
    fun buildScopeKey_separatesDefaultDatabaseFromNamedDatabase() {
        val defaultScope = QuotaBudgetEngine.buildScopeKey("kmvs-49221", "(default)")
        val namedScope = QuotaBudgetEngine.buildScopeKey("kmvs-49221", "ai-studio-android-kalimata-37ec5cbc")
        assertEquals("kmvs-49221|(default)", defaultScope)
        assertTrue(defaultScope != namedScope)
    }

    @Test
    fun clearQuotaPause_resumesImmediatelyWithoutResettingDailyUsage() {
        val now = 1_796_175_000_000L
        val used = QuotaBudgetEngine.recordWrites(QuotaCircuitState(), 450, now)
        val paused = QuotaBudgetEngine.tripQuotaPause(used, "RESOURCE_EXHAUSTED", now)
        assertTrue(paused.isQuotaPaused)

        val resumed = QuotaBudgetEngine.clearQuotaPause(paused, now)
        assertFalse(resumed.isQuotaPaused)
        assertEquals(0L, resumed.pausedUntilMillis)
        assertNull(resumed.lastQuotaError)
        assertEquals(450, resumed.dailyBackgroundWritesUsed)
    }

    // -------------------------------------------------------------------------
    // QuotaBudgetEngine: round-robin interleaving & paced batch chunking
    // -------------------------------------------------------------------------

    @Test
    fun interleaveRoundRobin_advancesAllCollectionsTogetherInSmallSlices() {
        val products = (1..20).map { "P$it" }
        val batches = (1..25).map { "B$it" }
        val customers = (1..5).map { "C$it" }
        val sales = (1..50).map { "S$it" }

        val interleaved = QuotaBudgetEngine.interleaveRoundRobin(
            buckets = listOf(products, batches, customers, sales),
            slicePerBucket = 10
        )

        assertEquals(100, interleaved.size)
        // First 35 items must contain round-1 slices from all 4 collections
        val firstRound = interleaved.take(35)
        assertTrue(firstRound.any { it.startsWith("P") })
        assertTrue(firstRound.any { it.startsWith("B") })
        assertTrue(firstRound.any { it.startsWith("C") })
        assertTrue(firstRound.any { it.startsWith("S") })
        // Round 1 order: P1..P10, B1..B10, C1..C5, S1..S10
        assertEquals("P1", interleaved[0])
        assertEquals("B1", interleaved[10])
        assertEquals("C1", interleaved[20])
        assertEquals("S1", interleaved[25])
    }

    @Test
    fun chunkWithWriteBudget_usesPacedDefaultsAndHonorsOptionalBoundsCleanly() {
        val items100 = (1..100).toList()
        val (pacedChunks, pacedTruncated) = QuotaBudgetEngine.chunkWithWriteBudget(
            items = items100,
            opsOf = { 1 },
            bytesOf = { 2_048 }
        )
        assertFalse("Unbounded migration batching should not truncate on client count", pacedTruncated)
        assertEquals(3, pacedChunks.size)
        assertEquals(TransferBatchPolicy.PACED_BATCH_MAX_OPS, pacedChunks[0].size)
        assertEquals(TransferBatchPolicy.PACED_BATCH_MAX_OPS, pacedChunks[1].size)
        assertEquals(100 - (2 * TransferBatchPolicy.PACED_BATCH_MAX_OPS), pacedChunks[2].size)

        val items = (1..500).map { idx -> idx }
        val (chunks, truncated) = QuotaBudgetEngine.chunkWithWriteBudget(
            items = items,
            remainingWriteBudget = 135,
            opsOf = { 1 },
            bytesOf = { 2_048 },
            maxOpsPerBatch = 60,
            maxBytesPerBatch = 350_000
        )

        assertTrue(truncated)
        assertEquals(3, chunks.size)
        assertEquals(60, chunks[0].size)
        assertEquals(60, chunks[1].size)
        assertEquals(15, chunks[2].size)
        assertEquals(135, chunks.sumOf { it.size })

        // Zero explicit budget returns empty with truncated=true
        val (emptyChunks, emptyTruncated) = QuotaBudgetEngine.chunkWithWriteBudget(
            items = items,
            remainingWriteBudget = 0
        )
        assertTrue(emptyChunks.isEmpty())
        assertTrue(emptyTruncated)
    }

    // -------------------------------------------------------------------------
    // CloudDiagnosticsEvaluator: accurate 4-way comparison & quota guidance
    // -------------------------------------------------------------------------

    @Test
    fun evaluator_reportsLocalAwaitingUploadForTabletMismatchScenario() {
        // Exact real-world tablet state from user screenshot:
        // Cloud: 428 products, 0 batches, 0 customers, 0 sales
        // Local: 481 products, 818 batches, 47 customers, 3442 sales
        val diag = CloudServerDiagnostics(
            projectId = "kmvs-49221",
            databaseId = "(default)",
            cloudProducts = 428,
            cloudBatches = 0,
            cloudCustomers = 0,
            cloudSales = 0,
            localProducts = 481,
            localBatches = 818,
            localCustomers = 47,
            localSales = 3442
        )

        val guidance = CloudDiagnosticsEvaluator.evaluate(diag)
        assertEquals(CloudDiagnosticGuidanceKind.LOCAL_AWAITING_UPLOAD, guidance.kind)
        assertTrue(guidance.messageEn.contains("Products"))
        assertTrue(guidance.messageEn.contains("Batches"))
        assertTrue(guidance.messageEn.contains("Customers"))
        assertTrue(guidance.messageEn.contains("POS Bills"))
        assertTrue(diag.databaseConsoleNote(false).contains("(default)"))
        assertTrue(diag.databaseConsoleNote(false).contains("kmvs-49221"))
    }

    @Test
    fun evaluator_reportsBothSidesDifferWhenLocalAndCloudEachHaveExtras() {
        val diag = CloudServerDiagnostics(
            projectId = "amar-dukan-test",
            cloudProducts = 428,
            cloudBatches = 900,
            cloudCustomers = 47,
            cloudSales = 3442,
            localProducts = 481,
            localBatches = 818,
            localCustomers = 47,
            localSales = 3442
        )

        val guidance = CloudDiagnosticsEvaluator.evaluate(diag)
        assertEquals(CloudDiagnosticGuidanceKind.BOTH_SIDES_DIFFER, guidance.kind)
    }

    @Test
    fun evaluator_reportsCloudHasItemsReadyToPullEvenWhenProductsMatch() {
        val diag = CloudServerDiagnostics(
            projectId = "amar-dukan-test",
            cloudProducts = 481,
            cloudBatches = 818,
            cloudCustomers = 47,
            cloudSales = 3442,
            localProducts = 481,
            localBatches = 100,
            localCustomers = 47,
            localSales = 50
        )

        val guidance = CloudDiagnosticsEvaluator.evaluate(diag)
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_HAS_ITEMS_READY_TO_PULL, guidance.kind)
    }

    @Test
    fun evaluator_reportsInSyncOnlyWhenAllFourCountsMatch() {
        val diag = CloudServerDiagnostics(
            projectId = "amar-dukan-test",
            cloudProducts = 481,
            cloudBatches = 818,
            cloudCustomers = 47,
            cloudSales = 3442,
            localProducts = 481,
            localBatches = 818,
            localCustomers = 47,
            localSales = 3442
        )

        val guidance = CloudDiagnosticsEvaluator.evaluate(diag)
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_AND_LOCAL_IN_SYNC, guidance.kind)
    }

    @Test
    fun evaluator_reportsCloudQuotaPausedWhenCircuitBreakerActiveOrQuotaError() {
        val pausedDiag = CloudServerDiagnostics(
            projectId = "amar-dukan-test",
            isQuotaPaused = true,
            quotaPausedUntilMs = System.currentTimeMillis() + 3_600_000L
        )
        val guidance1 = CloudDiagnosticsEvaluator.evaluate(pausedDiag)
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_QUOTA_PAUSED, guidance1.kind)
        assertTrue(guidance1.messageEn.contains("Backup JSON"))

        val errorDiag = CloudServerDiagnostics(
            projectId = "amar-dukan-test",
            errorMessage = "RESOURCE_EXHAUSTED: Quota limit exceeded.",
            rawServerError = "RESOURCE_EXHAUSTED: Quota limit exceeded."
        )
        val guidance2 = CloudDiagnosticsEvaluator.evaluate(errorDiag)
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_QUOTA_PAUSED, guidance2.kind)
    }

    // -------------------------------------------------------------------------
    // DataSyncManager: self-healing error clearing on Cloud Check & local reset
    // -------------------------------------------------------------------------

    @Test
    fun dataSyncManager_clearsStaleErrorWhenCloudCheckSucceeds() {
        com.example.data.sync.DataSyncManager.recordError("Timed out waiting for 10000 ms")
        assertEquals(com.example.data.sync.SyncStatus.ERROR, com.example.data.sync.DataSyncManager.syncStatus.value)
        assertNotNull(com.example.data.sync.DataSyncManager.lastError.value)

        com.example.data.sync.DataSyncManager.recordCloudReachable("Connected to Firebase Cloud (452 products, 10 bills)")
        assertEquals(com.example.data.sync.SyncStatus.LIVE_ACTIVE, com.example.data.sync.DataSyncManager.syncStatus.value)
        assertNull(com.example.data.sync.DataSyncManager.lastError.value)
        assertFalse(com.example.data.sync.DataSyncManager.isServingFromCache.value)
    }

    @Test
    fun dataSyncManager_clearsStaleErrorOnLocalResetCacheOnlyWhenRequested() {
        com.example.data.sync.DataSyncManager.recordError("Previous cloud delete timeout")
        assertEquals(com.example.data.sync.SyncStatus.ERROR, com.example.data.sync.DataSyncManager.syncStatus.value)

        com.example.data.sync.DataSyncManager.recordCacheOnly(
            message = "Cleared local phone data (0 items). Cloud data untouched.",
            clearError = true
        )
        assertEquals(com.example.data.sync.SyncStatus.OFFLINE, com.example.data.sync.DataSyncManager.syncStatus.value)
        assertNull(com.example.data.sync.DataSyncManager.lastError.value)
        assertTrue(com.example.data.sync.DataSyncManager.isServingFromCache.value)
    }
}
