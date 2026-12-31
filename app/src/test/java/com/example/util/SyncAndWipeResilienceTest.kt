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
    fun `classify detects PERMISSION_DENIED cleanly without generic account replacement`() {
        val rawMsg = "PERMISSION_DENIED: Missing or insufficient permissions on products/p123."
        val result = FirestoreSyncErrorHelper.classifyMessage(rawMsg)
        assertFalse(result.isQuotaOrServerError)
        assertEquals("PERMISSION_DENIED", result.titleEn)
        assertEquals(rawMsg, result.messageEn)
        assertFalse(result.messageEn.contains("Your current account does not have permission", ignoreCase = true))
    }

    @Test
    fun `buildRawErrorDetails and DataSyncManager capture error code collection complete message and time`() {
        val fsEx = com.google.firebase.firestore.FirebaseFirestoreException(
            "PERMISSION_DENIED: Missing or insufficient permissions for projects/kmvs-49221/databases/db/documents/products/p9",
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val details = FirestoreSyncErrorHelper.buildRawErrorDetails(
            error = fsEx,
            fallbackMessage = "Write rejected",
            collectionName = "products",
            operation = "batch_commit",
            timestampMs = 1_700_000_000_000L
        )
        assertEquals("PERMISSION_DENIED", details.errorCode)
        assertEquals("products", details.collectionName)
        assertTrue(details.fullMessage.contains("Missing or insufficient permissions"))
        assertTrue(details.timestampMs == 1_700_000_000_000L)

        val clipboard = details.formatClipboardText(projectId = "kmvs-49221", databaseId = "custom-db")
        assertTrue(clipboard.contains("Error Code: PERMISSION_DENIED"))
        assertTrue(clipboard.contains("Collection: products"))
        assertTrue(clipboard.contains("Time: ${details.formattedTime()}"))
        assertTrue(clipboard.contains("Message: ${details.fullMessage}"))

        DataSyncManager.recordError(
            errorMsg = details.fullMessage,
            error = fsEx,
            collectionName = "products",
            operation = "batch_commit"
        )
        val captured = DataSyncManager.lastErrorDetails.value
        assertEquals("PERMISSION_DENIED", captured?.errorCode)
        assertEquals("products", captured?.collectionName)
        assertTrue(captured?.fullMessage?.contains("products/p9") == true)
        assertTrue((captured?.timestampMs ?: 0L) > 0L)
        assertTrue(DataSyncManager.lastError.value?.contains("PERMISSION_DENIED") == true)
        assertFalse(DataSyncManager.lastError.value.orEmpty().contains("Your current account does not have permission", ignoreCase = true))

        DataSyncManager.clearError()
        assertNull(DataSyncManager.lastErrorDetails.value)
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
    fun `FirestoreProvider isolates wipe epoch keys and formats (default) Spark badge cleanly`() {
        val namedDbId = "legacy-named-db-id"

        assertEquals(namedDbId, com.example.data.firestore.FirestoreProvider.normalizeDatabaseId("  $namedDbId  "))
        assertEquals("(default)", com.example.data.firestore.FirestoreProvider.normalizeDatabaseId(""))
        assertEquals("(default)", com.example.data.firestore.FirestoreProvider.normalizeDatabaseId(null))

        val namedLabel = com.example.data.firestore.FirestoreProvider.formatDatabaseBadgeLabel(namedDbId)
        assertTrue(namedLabel.startsWith("Named DB"))
        assertTrue(namedLabel.contains("d-db-id"))
        assertEquals("(default) • Spark", com.example.data.firestore.FirestoreProvider.formatDatabaseBadgeLabel("(default)"))

        val defaultKey = com.example.data.firestore.FirestoreProvider.wipeEpochPrefsKey("(default)")
        val namedKey = com.example.data.firestore.FirestoreProvider.wipeEpochPrefsKey(namedDbId)
        assertFalse(defaultKey == namedKey)
        assertTrue(namedKey.contains(namedDbId))

        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        // Simulate existing install moving from named DB to (default): must flag migration without wiping
        assertTrue(com.example.ui.screens.StorePreferences.ensureActiveDatabaseBinding(context, namedDbId))
        assertFalse(com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context))
        assertTrue(com.example.ui.screens.StorePreferences.ensureActiveDatabaseBinding(context, "(default)"))
        assertTrue(com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context))
        assertFalse(com.example.ui.screens.StorePreferences.isDefaultDbMigrationPrepared(context))

        val progress = com.example.data.repository.StoreRepository.DefaultDbMigrationProgress(
            isMigrationPending = true,
            isMigrationCompleted = false,
            isUploading = true,
            totalRecords = 100,
            remainingRecords = 25,
            uploadedRecords = 75
        )
        assertEquals(0.75f, progress.fraction, 0.001f)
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

    @Test
    fun `switching to default keeps userStarted false preflight untested and never auto-marks`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val namedDbId = "legacy-named-db-id"
        com.example.ui.screens.StorePreferences.ensureActiveDatabaseBinding(context, namedDbId)
        assertTrue(com.example.ui.screens.StorePreferences.ensureActiveDatabaseBinding(context, "(default)"))

        assertTrue(com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context))
        assertFalse(com.example.ui.screens.StorePreferences.isDefaultDbMigrationUserStarted(context))
        assertFalse(com.example.ui.screens.StorePreferences.isDefaultDbMigrationPrepared(context))
        assertFalse(com.example.ui.screens.StorePreferences.isDefaultDbPreflightTested(context))
        assertFalse(com.example.ui.screens.StorePreferences.isDefaultDbPreflightPassed(context))
        assertFalse(com.example.ui.screens.StorePreferences.isDefaultDbPreflightBillingBlocked(context))
    }

    @Test
    fun `PhoneOldRecordGuard blocks pre-existing phone IDs but allows tablet or newly created phone records`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        PhoneOldRecordGuard.clearSnapshot(context)
        PhoneOldRecordGuard.resetCacheForTest()
        try {
            DeviceRoleHelper.setIsTabletOverrideForTest(false)
            assertTrue(
                PhoneOldRecordGuard.saveSnapshotIfAbsent(
                    context = context,
                    idsByTable = mapOf(
                        "products" to setOf("old-prod-1", "old-prod-2"),
                        "sales" to setOf("old-sale-1")
                    ),
                    capturedAtMs = 1_700_000_000_000L
                )
            )
            // Saving a second time is a no-op once snapshot exists
            assertFalse(
                PhoneOldRecordGuard.saveSnapshotIfAbsent(
                    context = context,
                    idsByTable = mapOf("products" to setOf("brand-new-id")),
                    capturedAtMs = 1_700_000_005_000L
                )
            )

            assertTrue(PhoneOldRecordGuard.isOldRecordBlocked(context, "products", "old-prod-1"))
            assertTrue(PhoneOldRecordGuard.isOldRecordBlocked(context, "sales", "old-sale-1"))
            assertFalse(PhoneOldRecordGuard.isOldRecordBlocked(context, "products", "new-prod-after-switch"))

            // On tablet, PhoneOldRecordGuard never blocks
            DeviceRoleHelper.setIsTabletOverrideForTest(true)
            assertFalse(PhoneOldRecordGuard.isOldRecordBlocked(context, "products", "old-prod-1"))
        } finally {
            DeviceRoleHelper.setIsTabletOverrideForTest(null)
            PhoneOldRecordGuard.clearSnapshot(context)
            PhoneOldRecordGuard.resetCacheForTest()
        }
    }

    @Test
    fun `DefaultDbPreflightResult detects billing-required errors accurately`() {
        assertTrue(
            com.example.data.firestore.DefaultDbPreflightResult.isBillingErrorMessage(
                "FAILED_PRECONDITION",
                "This project requires upgrade to Blaze plan or Cloud Billing enabled."
            )
        )
        assertTrue(
            com.example.data.firestore.DefaultDbPreflightResult.isBillingErrorMessage(
                "PERMISSION_DENIED",
                "Cloud Firestore API requires a paid billing account."
            )
        )
        assertTrue(
            com.example.data.firestore.DefaultDbPreflightResult.isBillingErrorMessage(
                "ABORTED",
                "Project is not linked to a billing account or payment method is delinquent."
            )
        )
        assertFalse(
            com.example.data.firestore.DefaultDbPreflightResult.isBillingErrorMessage(
                "PERMISSION_DENIED",
                "Missing or insufficient permissions."
            )
        )
        assertFalse(
            com.example.data.firestore.DefaultDbPreflightResult.isBillingErrorMessage(
                "RESOURCE_EXHAUSTED",
                "Quota exceeded."
            )
        )
    }

    @Test
    fun `FullLocalDatabaseExporter exports all 30 Room tables and settings without setting needsSync`() =
        kotlinx.coroutines.runBlocking {
            val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            val db = androidx.room.Room.inMemoryDatabaseBuilder(
                context,
                com.example.data.database.AppDatabase::class.java
            ).allowMainThreadQueries().build()
            try {
                DeviceRoleHelper.setIsTabletOverrideForTest(false)
                db.productDao().insertProduct(
                    com.example.data.model.Product(
                        id = "exp-p1",
                        nameEn = "Mustard Oil 1L",
                        sellingPrice = 165.0,
                        costPrice = 145.0,
                        currentStock = 12.0,
                        needsSync = false
                    )
                )
                db.customerDao().insertCustomer(
                    com.example.data.model.Customer(
                        id = "exp-c1",
                        name = "Suman",
                        phone = "9876543210",
                        balance = 50.0,
                        needsSync = false
                    )
                )
                db.supplierDao().insertSupplier(
                    com.example.data.model.Supplier(
                        id = "exp-sup1",
                        name = "Poltu",
                        phone = "9123456789",
                        balance = 0.0,
                        needsSync = false
                    )
                )
                db.saleDao().insertSale(
                    com.example.data.model.Sale(
                        id = "exp-s1",
                        datetime = 1_700_000_000_000L,
                        totalAmount = 165.0,
                        finalAmount = 165.0,
                        needsSync = false
                    )
                )

                val baos = java.io.ByteArrayOutputStream()
                val summary = FullLocalDatabaseExporter.exportToStream(
                    context = context,
                    database = db,
                    outputStream = baos,
                    storeName = "Kali Mata Vandar"
                )

                assertEquals(30, summary.tableCount)
                assertEquals(4, summary.totalRecords)
                assertEquals(1, summary.tableCounts["products"])
                assertEquals(1, summary.tableCounts["customers"])
                assertEquals(1, summary.tableCounts["suppliers"])
                assertEquals(1, summary.tableCounts["sales"])

                val json = org.json.JSONObject(baos.toString(Charsets.UTF_8.name()))
                assertEquals(3, json.getInt("formatVersion"))
                assertEquals("FULL_LOCAL_DATABASE", json.getString("exportType"))
                assertEquals("Kali Mata Vandar", json.getString("storeName"))
                assertEquals("Phone", json.getString("deviceRole"))
                assertTrue(json.has("storeSettings"))
                assertTrue(json.has("voiceAliases"))
                val dbCounts = json.getJSONObject("databaseCounts")
                assertEquals(30, dbCounts.length())
                assertEquals(1, json.getJSONArray("products").length())
                assertEquals(0, json.getJSONArray("employeeAttendances").length())
                assertTrue(json.has("cashBalances"))
                assertTrue(json.has("shop2Charges"))
                summary.tableCounts.keys.forEach { tableKey ->
                    assertTrue("Missing table $tableKey in databaseCounts", dbCounts.has(tableKey))
                }

                // Verify exporting did NOT mutate any local needsSync flags
                assertFalse(db.productDao().getProductById("exp-p1")!!.needsSync)
                assertFalse(db.customerDao().getCustomerById("exp-c1")!!.needsSync)
                assertFalse(db.supplierDao().getSupplierById("exp-sup1")!!.needsSync)
                assertFalse(db.saleDao().getSaleById("exp-s1")!!.needsSync)
            } finally {
                DeviceRoleHelper.setIsTabletOverrideForTest(null)
                db.close()
            }
        }
}

