package com.example.util

import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncStatus
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncAndWipeResilienceTest {

    @Test
    fun `classify translates Source SERVER failure into friendly local-fallback guidance`() {
        val rawException = IllegalStateException(
            "Failed to get documents from server. (However, these documents may exist in the local cache. Run again without setting source to SERVER to retrieve the cached documents.)"
        )
        val result = FirestoreSyncErrorHelper.classify(rawException, nowMillis = 1_700_000_000_000L)

        assertTrue(result.isQuotaOrServerError)
        assertTrue(result.isOfflineOrUnreachable)
        assertTrue(result.canOfferLocalWipeFallback)
        assertFalse(result.messageEn.contains("setting source to SERVER"))
        assertTrue(result.messageEn.contains("Clear Phone Data Only"))
        assertTrue(result.messageEn.contains("Backup JSON"))
        assertTrue(result.messageBn.isNotBlank())
    }

    @Test
    fun `classify detects RESOURCE_EXHAUSTED quota limit with countdown`() {
        val rawException = RuntimeException("Status{code=RESOURCE_EXHAUSTED, description=Quota exceeded.}")
        val result = FirestoreSyncErrorHelper.classify(rawException, nowMillis = 1_700_000_000_000L)

        assertTrue(result.isQuotaOrServerError)
        assertFalse(result.isOfflineOrUnreachable)
        assertTrue(result.canOfferLocalWipeFallback)
        assertTrue(result.messageEn.contains("daily read/write limit", ignoreCase = true))
        assertTrue(result.messageEn.contains("Backup JSON"))
    }

    @Test
    fun `classify detects PERMISSION_DENIED cleanly`() {
        val result = FirestoreSyncErrorHelper.classifyMessage("PERMISSION_DENIED: Missing or insufficient permissions.")
        assertFalse(result.isQuotaOrServerError)
        assertTrue(result.canOfferLocalWipeFallback)
        assertTrue(result.messageEn.contains("permission", ignoreCase = true))
    }

    @Test
    fun `isCancellationError detects direct and wrapped StandaloneCoroutine cancellations`() {
        val direct = CancellationException("StandaloneCoroutine was cancelled")
        val wrapped = IllegalStateException("StandaloneCoroutine was cancelled", direct)

        assertTrue(FirestoreSyncErrorHelper.isCancellationError(direct))
        assertTrue(FirestoreSyncErrorHelper.isCancellationError(wrapped))
        assertTrue(FirestoreSyncErrorHelper.classify(wrapped).isCancellation)
        assertTrue(
            FirestoreSyncErrorHelper.classifyMessage("StandaloneCoroutine was cancelled StandaloneCoroutine was cancelled").isCancellation
        )
    }

    @Test
    fun `extractUniqueCauseSummary deduplicates identical nested messages`() {
        val inner = RuntimeException("Network timeout")
        val outer = IllegalStateException("Network timeout", inner)
        assertEquals("Network timeout", FirestoreSyncErrorHelper.extractUniqueCauseSummary(outer))
    }

    @Test
    fun `DataSyncManager ignores coroutine cancellations and preserves healthy sync state`() {
        DataSyncManager.recordSuccess("Synced 490 products from Firestore")
        assertEquals(SyncStatus.LIVE_ACTIVE, DataSyncManager.syncStatus.value)
        assertNull(DataSyncManager.lastError.value)

        DataSyncManager.recordError(
            errorMsg = "StandaloneCoroutine was cancelled StandaloneCoroutine was cancelled",
            error = CancellationException("StandaloneCoroutine was cancelled")
        )
        assertEquals(SyncStatus.LIVE_ACTIVE, DataSyncManager.syncStatus.value)
        assertNull(DataSyncManager.lastError.value)
    }

    @Test
    fun `DataSyncManager never stays LIVE_ACTIVE when serving cache or clearing error while cached`() {
        DataSyncManager.setStatus(SyncStatus.SYNCING)
        DataSyncManager.recordCacheOnly("Showing 11 cached products")

        assertEquals(SyncStatus.OFFLINE, DataSyncManager.syncStatus.value)
        assertTrue(DataSyncManager.isServingFromCache.value)

        DataSyncManager.recordError("Cloud server unreachable")
        assertEquals(SyncStatus.ERROR, DataSyncManager.syncStatus.value)
        assertTrue(DataSyncManager.isServingFromCache.value)

        DataSyncManager.clearError()
        assertEquals(SyncStatus.OFFLINE, DataSyncManager.syncStatus.value)
        assertNull(DataSyncManager.lastError.value)

        DataSyncManager.recordSuccess("Synced 490 products from Firestore")
        assertEquals(SyncStatus.LIVE_ACTIVE, DataSyncManager.syncStatus.value)
        assertFalse(DataSyncManager.isServingFromCache.value)
    }

    @Test
    fun `CloudDiagnosticsEvaluator guides user cleanly for pull empty unreachable and in-sync states`() {
        val pullNeeded = CloudDiagnosticsEvaluator.evaluate(
            CloudServerDiagnostics(
                projectId = "amar-dukan-test",
                cloudProducts = 490,
                localProducts = 0
            )
        )
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_HAS_ITEMS_READY_TO_PULL, pullNeeded.kind)
        assertTrue(pullNeeded.messageEn.contains("490"))
        assertTrue(pullNeeded.messageEn.contains("amar-dukan-test"))

        val emptyCloud = CloudDiagnosticsEvaluator.evaluate(
            CloudServerDiagnostics(
                projectId = "amar-dukan-test",
                cloudProducts = 0,
                localProducts = 0
            )
        )
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_EMPTY_NEEDS_RESTORE, emptyCloud.kind)
        assertTrue(emptyCloud.messageEn.contains("Restore Backup"))

        val unreachable = CloudDiagnosticsEvaluator.evaluate(
            CloudServerDiagnostics(
                projectId = "amar-dukan-test",
                errorMessage = "UNAVAILABLE: Unable to resolve host firestore.googleapis.com"
            )
        )
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_UNREACHABLE, unreachable.kind)

        val aligned = CloudDiagnosticsEvaluator.evaluate(
            CloudServerDiagnostics(
                projectId = "amar-dukan-test",
                cloudProducts = 490,
                localProducts = 490
            )
        )
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_AND_LOCAL_IN_SYNC, aligned.kind)
        assertTrue(aligned.messageEn.contains("490"))
    }

    @Test
    fun `FirestoreProvider isolates wipe epoch keys and formats AI Shared Quota badge cleanly`() {
        val enterpriseDbId = "ai-studio-android-kalimata-37ec5cbc-d58b-47ac-b0be-8abf5ccd71fe"

        assertEquals(enterpriseDbId, com.example.data.firestore.FirestoreProvider.normalizeDatabaseId("  $enterpriseDbId  "))
        assertEquals("(default)", com.example.data.firestore.FirestoreProvider.normalizeDatabaseId(""))
        assertEquals("(default)", com.example.data.firestore.FirestoreProvider.normalizeDatabaseId(null))

        val label = com.example.data.firestore.FirestoreProvider.formatDatabaseBadgeLabel(enterpriseDbId)
        assertTrue(label.startsWith("AI Shared Quota"))
        assertTrue(label.contains("ccd71fe"))
        assertEquals("(default)", com.example.data.firestore.FirestoreProvider.formatDatabaseBadgeLabel("(default)"))

        val defaultKey = com.example.data.firestore.FirestoreProvider.wipeEpochPrefsKey("(default)")
        val enterpriseKey = com.example.data.firestore.FirestoreProvider.wipeEpochPrefsKey(enterpriseDbId)
        assertFalse(defaultKey == enterpriseKey)
        assertTrue(enterpriseKey.contains(enterpriseDbId))

        val enterpriseGuidance = CloudDiagnosticsEvaluator.evaluate(
            CloudServerDiagnostics(
                projectId = "kmvs-49221",
                databaseId = enterpriseDbId,
                cloudProducts = 0,
                localProducts = 0
            )
        )
        assertEquals(CloudDiagnosticGuidanceKind.CLOUD_EMPTY_NEEDS_RESTORE, enterpriseGuidance.kind)
        assertTrue(enterpriseGuidance.messageEn.contains("AI Shared Quota"))
        assertTrue(enterpriseGuidance.messageEn.contains("Restore Backup"))
    }

    @Test
    fun `kmvs-49221 project ID and GZIP cloud snapshot plus V2 full backup restore round-trip`() {
        assertEquals("kmvs-49221", com.example.data.firestore.FirestoreProvider.DEFAULT_PROJECT_ID)

        val bundle = FullStoreTransferBundle(
            sourceLabel = "Kali Mata Vandar",
            formatVersion = 2,
            productCategories = listOf("Grocery", "Spices"),
            products = listOf(
                com.example.data.model.Product(
                    id = "p1",
                    nameEn = "Basmati Rice",
                    sellingPrice = 120.0,
                    costPrice = 100.0,
                    currentStock = 25.0
                )
            ),
            productBatches = listOf(
                com.example.data.model.ProductBatch(
                    id = "b1",
                    productId = "p1",
                    batchNumber = "LOT-1",
                    costPrice = 100.0,
                    sellingPrice = 120.0,
                    quantity = 25.0
                )
            ),
            customers = listOf(
                com.example.data.model.Customer(
                    id = "c1",
                    name = "Ramesh",
                    phone = "9876543210",
                    balance = 250.0
                )
            ),
            ledgerEntries = listOf(
                com.example.data.model.LedgerEntry(
                    id = "l1",
                    partyType = "CUSTOMER",
                    partyId = "c1",
                    partyName = "Ramesh",
                    type = "DEBIT",
                    amount = 250.0,
                    datetime = 1_700_000_000_000L
                )
            ),
            sales = listOf(
                com.example.data.model.Sale(
                    id = "s1",
                    datetime = 1_700_000_000_000L,
                    totalAmount = 240.0,
                    finalAmount = 240.0
                )
            ),
            saleItems = listOf(
                com.example.data.model.SaleItem(
                    id = "si1",
                    saleId = "s1",
                    productId = "p1",
                    productNameEn = "Basmati Rice",
                    unitType = "kg",
                    quantity = 2.0,
                    unitPrice = 120.0,
                    costPrice = 100.0,
                    subtotal = 240.0
                )
            )
        )

        val rawJson = BackupExporter.buildFullBackupV2Json("Kali Mata Vandar", bundle)
        val compressedChunks = BackupExporter.compressJsonToGzipBase64Chunks(rawJson)
        assertTrue(compressedChunks.isNotEmpty())
        val decompressedJson = BackupExporter.decompressGzipBase64ChunksToJson(compressedChunks)
        assertEquals(rawJson, decompressedJson)

        val restored = BackupExporter.parseBackupJson(decompressedJson).getOrThrow()
        assertEquals(1, restored.products.size)
        assertEquals(1, restored.productBatches.size)
        assertEquals(1, restored.customers.size)
        assertEquals(1, restored.ledgerEntries.size)
        assertEquals(1, restored.sales.size)
        assertEquals(1, restored.saleItems.size)
        assertEquals(listOf("Grocery", "Spices"), restored.productCategories)
    }
}

