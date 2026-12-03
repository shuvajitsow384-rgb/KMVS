package com.example.util

import com.example.data.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineCatalogPublisherTest {

    private fun sampleRichProduct(
        id: String = "prod_1",
        isOnlineVisible: Boolean = true,
        currentStock: Double = 24.0
    ): Product = Product(
        id = id,
        nameEn = "Saheb Bidi",
        nameBn = "সাহেব বিড়ি",
        category = "Tobacco",
        unitType = "piece",
        costPrice = 7.5,
        sellingPrice = 10.0,
        currentStock = currentStock,
        lowStockThreshold = 5.0,
        barcode = "8901234567890",
        secondaryUnitType = "packet",
        secondaryUnitRatio = 20.0,
        imageUri = "https://cdn.example.com/images/bidi.jpg",
        expiryDate = "2027-12-31",
        wholesalePrice = 8.25,
        wholesaleMinQty = 10.0,
        piecesPerBox = 0,
        boxPrice = 183.0,
        boxMrp = 200.0,
        mrp = 12.0,
        barcodeVariantsJson = """[{"name":"Mint","barcode":"VAR-999","costPrice":8.0,"sellingPrice":11.0}]""",
        isOnlineVisible = isOnlineVisible,
        onlineMinOrderQty = 2.0,
        onlineMaxOrderQty = 40.0,
        bulkUnitType = "",
        bulkQuantity = 0.0,
        bulkPrice = 0.0,
        needsSync = true
    )

    @Test
    fun toPublicCatalogMap_containsOnlyAllowedFieldsAndNeverLeaksSensitiveData() {
        val product = sampleRichProduct()
        val map = OnlineCatalogPublisher.toPublicCatalogMap(
            product = product,
            updatedAtValue = "SERVER_TS"
        )

        // Strictly allowlisted keys only
        assertTrue(
            "Found unexpected keys: ${map.keys - OnlineCatalogPublisher.ALLOWED_FIELDS}",
            map.keys.all { it in OnlineCatalogPublisher.ALLOWED_FIELDS }
        )

        // Forbidden cost/supplier/profit/batch/barcode-variant keys must NEVER be present
        for (forbidden in OnlineCatalogPublisher.FORBIDDEN_FIELDS) {
            assertFalse("Forbidden key leaked: $forbidden", map.containsKey(forbidden))
        }

        // Verify expected values
        assertEquals("prod_1", map["id"])
        assertEquals("Saheb Bidi", map["nameEn"])
        assertEquals("সাহেব বিড়ি", map["nameBn"])
        assertEquals("Tobacco", map["category"])
        assertEquals("piece", map["unit"])
        assertEquals(10.0, map["price"] as Double, 0.001)
        assertEquals(12.0, map["mrp"] as Double, 0.001)
        assertEquals("https://cdn.example.com/images/bidi.jpg", map["imageUrl"])
        assertEquals(true, map["inStock"])
        assertEquals(24.0, map["availableQty"] as Double, 0.001)
        assertEquals(2.0, map["minOrderQty"] as Double, 0.001)
        assertEquals(40.0, map["maxOrderQty"] as Double, 0.001)
        assertEquals(true, map["visible"])
        assertEquals("tobacco|saheb bidi|prod_1", map["sortKey"])
        assertEquals("SERVER_TS", map["updatedAt"])

        // Ensure no serialized variant/cost values crept into strings
        val serialized = map.toString()
        assertFalse(serialized.contains("VAR-999"))
        assertFalse(serialized.contains("8901234567890"))
        assertFalse(serialized.contains("2027-12-31"))
    }

    @Test
    fun computeVisible_andCatalogMap_respectToggleActiveAndDeleted() {
        val visibleProduct = sampleRichProduct(isOnlineVisible = true)
        val hiddenToggleProduct = sampleRichProduct(isOnlineVisible = false)

        assertTrue(OnlineCatalogPublisher.computeVisible(visibleProduct, isActive = true, isDeleted = false))
        assertFalse(OnlineCatalogPublisher.computeVisible(hiddenToggleProduct, isActive = true, isDeleted = false))
        assertFalse(OnlineCatalogPublisher.computeVisible(visibleProduct, isActive = false, isDeleted = false))
        assertFalse(OnlineCatalogPublisher.computeVisible(visibleProduct, isActive = true, isDeleted = true))

        val hiddenMap = OnlineCatalogPublisher.toPublicCatalogMap(hiddenToggleProduct, "TS")
        assertEquals(false, hiddenMap["visible"])

        val deletedMap = OnlineCatalogPublisher.toPublicCatalogMap(visibleProduct, "TS", isDeleted = true)
        assertEquals(false, deletedMap["visible"])
    }

    @Test
    fun extractPacks_mapsSecondaryBoxAndBulkTiersWithoutDuplicates() {
        // Case 1: secondary packet reusing boxPrice when piecesPerBox == 0
        val secondaryOnly = sampleRichProduct()
        val packs1 = OnlineCatalogPublisher.extractPacks(secondaryOnly)
        assertEquals(1, packs1.size)
        assertEquals("packet", packs1[0]["unit"])
        assertEquals(20.0, packs1[0]["qty"] as Double, 0.001)
        assertEquals(183.0, packs1[0]["price"] as Double, 0.001)

        // Case 2: secondary + explicit box + bulk all configured
        val multiTier = sampleRichProduct().copy(
            sellingPrice = 10.0,
            secondaryUnitType = "half_box",
            secondaryUnitRatio = 6.0,
            piecesPerBox = 12,
            boxPrice = 110.0,
            bulkUnitType = "carton",
            bulkQuantity = 48.0,
            bulkPrice = 420.0
        )
        val packs2 = OnlineCatalogPublisher.extractPacks(multiTier)
        assertEquals(3, packs2.size)
        assertEquals(mapOf("unit" to "half_box", "qty" to 6.0, "price" to 60.0), packs2[0])
        assertEquals(mapOf("unit" to "box", "qty" to 12.0, "price" to 110.0), packs2[1])
        assertEquals(mapOf("unit" to "carton", "qty" to 48.0, "price" to 420.0), packs2[2])

        // Case 3: duplicate unit names & base unit ignored; empty packs omits "packs" key
        val plain = sampleRichProduct().copy(
            secondaryUnitType = "piece",
            secondaryUnitRatio = 5.0,
            piecesPerBox = 0,
            boxPrice = 0.0,
            bulkUnitType = "",
            bulkQuantity = 0.0,
            bulkPrice = 0.0
        )
        assertTrue(OnlineCatalogPublisher.extractPacks(plain).isEmpty())
        val plainMap = OnlineCatalogPublisher.toPublicCatalogMap(plain, "TS")
        assertNull(plainMap["packs"])
    }

    @Test
    fun sanitizeHttpsImageUrl_allowsOnlyRealHttpsUrls() {
        assertEquals(
            "https://storage.googleapis.com/bucket/item.png?v=1",
            OnlineCatalogPublisher.sanitizeHttpsImageUrl("  https://storage.googleapis.com/bucket/item.png?v=1  ")
        )
        assertEquals("", OnlineCatalogPublisher.sanitizeHttpsImageUrl("http://insecure.example.com/a.jpg"))
        assertEquals("", OnlineCatalogPublisher.sanitizeHttpsImageUrl("data:image/jpeg;base64,/9j/4AAQ"))
        assertEquals("", OnlineCatalogPublisher.sanitizeHttpsImageUrl("content://media/external/images/media/42"))
        assertEquals("", OnlineCatalogPublisher.sanitizeHttpsImageUrl("file:///sdcard/photo.jpg"))
        assertEquals("", OnlineCatalogPublisher.sanitizeHttpsImageUrl("https://"))
        assertEquals("", OnlineCatalogPublisher.sanitizeHttpsImageUrl("https://has space.com/a.jpg"))
        assertEquals("", OnlineCatalogPublisher.sanitizeHttpsImageUrl(""))
    }

    @Test
    fun stockAndOrderLimits_areNormalizedSafely() {
        val zeroStock = sampleRichProduct(currentStock = -3.0).copy(
            onlineMinOrderQty = 0.0,
            onlineMaxOrderQty = 0.0
        )
        val map = OnlineCatalogPublisher.toPublicCatalogMap(zeroStock, "TS")
        assertEquals(false, map["inStock"])
        assertEquals(0.0, map["availableQty"] as Double, 0.001)
        assertEquals(1.0, map["minOrderQty"] as Double, 0.001)
        assertEquals(50.0, map["maxOrderQty"] as Double, 0.001)

        val minExceedsMax = sampleRichProduct(currentStock = 5.0).copy(
            onlineMinOrderQty = 10.0,
            onlineMaxOrderQty = 4.0
        )
        val coercedMap = OnlineCatalogPublisher.toPublicCatalogMap(minExceedsMax, "TS")
        assertEquals(10.0, coercedMap["minOrderQty"] as Double, 0.001)
        assertEquals(10.0, coercedMap["maxOrderQty"] as Double, 0.001)
    }

    @Test
    fun shouldSyncStockToCatalog_respects10MinuteThrottleAndInStockFlip() {
        val baseTime = 1_700_000_000_000L
        val lastSynced = mutableMapOf<String, Long>()

        // Never synced -> sync now
        assertTrue(
            OnlineCatalogPublisher.shouldSyncStockToCatalog("p1", 10.0, 9.0, baseTime, lastSynced)
        )
        lastSynced["p1"] = baseTime

        // Same inStock (true -> true) within 10 minutes -> skip write
        assertFalse(
            OnlineCatalogPublisher.shouldSyncStockToCatalog("p1", 9.0, 8.0, baseTime + 5_000L, lastSynced)
        )
        assertFalse(
            OnlineCatalogPublisher.shouldSyncStockToCatalog("p1", 8.0, 1.0, baseTime + 599_999L, lastSynced)
        )

        // Same inStock at/after 10 minutes -> sync allowed
        assertTrue(
            OnlineCatalogPublisher.shouldSyncStockToCatalog("p1", 1.0, 0.5, baseTime + 600_000L, lastSynced)
        )

        // inStock flip (true -> false) 1 second after sync -> sync immediately
        assertTrue(
            OnlineCatalogPublisher.shouldSyncStockToCatalog("p1", 0.5, 0.0, baseTime + 1_000L, lastSynced)
        )

        // inStock flip (false -> true) 1 second after sync -> sync immediately
        assertTrue(
            OnlineCatalogPublisher.shouldSyncStockToCatalog("p1", 0.0, 12.0, baseTime + 1_000L, lastSynced)
        )
    }

    @Test
    fun classifyProductMutation_ignoresCostOrVariantEditsAndDetectsPriceOrToggleEdits() {
        val original = sampleRichProduct()

        // Create
        assertEquals(CatalogMutationType.FULL_METADATA, OnlineCatalogPublisher.classifyProductMutation(null, original))

        // Internal-only changes (costPrice, wholesalePrice, barcode, barcodeVariantsJson) -> NONE
        val costOnly = original.copy(
            costPrice = 99.0,
            wholesalePrice = 88.0,
            barcode = "1111111111111",
            barcodeVariantsJson = "[]"
        )
        assertEquals(CatalogMutationType.NONE, OnlineCatalogPublisher.classifyProductMutation(original, costOnly))

        // Stock only -> STOCK_ONLY
        val stockOnly = original.copy(currentStock = 18.0)
        assertEquals(CatalogMutationType.STOCK_ONLY, OnlineCatalogPublisher.classifyProductMutation(original, stockOnly))

        // Price, MRP, toggle, or pack tier edit -> FULL_METADATA
        assertEquals(
            CatalogMutationType.FULL_METADATA,
            OnlineCatalogPublisher.classifyProductMutation(original, original.copy(sellingPrice = 11.0))
        )
        assertEquals(
            CatalogMutationType.FULL_METADATA,
            OnlineCatalogPublisher.classifyProductMutation(original, original.copy(isOnlineVisible = false))
        )
        assertEquals(
            CatalogMutationType.FULL_METADATA,
            OnlineCatalogPublisher.classifyProductMutation(original, original.copy(bulkUnitType = "box", bulkQuantity = 10.0, bulkPrice = 90.0))
        )
    }

    @Test
    fun batchChunking_visibleCount_andResultToastFormatting() {
        val items = (1..850).map { i ->
            sampleRichProduct(id = "p_$i", isOnlineVisible = i % 2 == 0)
        }
        val chunks = OnlineCatalogPublisher.chunkProductsForBatch(items)
        assertEquals(3, chunks.size)
        assertEquals(400, chunks[0].size)
        assertEquals(400, chunks[1].size)
        assertEquals(50, chunks[2].size)

        assertEquals(425, OnlineCatalogPublisher.countVisibleProducts(items))
        assertEquals("Published 11 products", OnlineCatalogPublisher.formatPublishResultMessage(11, isBn = false))
        assertEquals("Published 1 product", OnlineCatalogPublisher.formatPublishResultMessage(1, isBn = false))
        assertEquals("11টি পণ্য প্রকাশ করা হয়েছে", OnlineCatalogPublisher.formatPublishResultMessage(11, isBn = true))
    }

    @Test
    fun sanitizePublicImageUrl_allowsHttpsAndCompressedRasterDataUrlsAndBlocksUnsafeSchemes() {
        val jpegData = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQ=="
        val pngData = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUg=="
        val webpData = "data:image/webp;base64,UklGRh4AAABXRUJQ"

        assertEquals(
            "https://cdn.example.com/item.webp",
            OnlineCatalogPublisher.sanitizePublicImageUrl("  https://cdn.example.com/item.webp ")
        )
        assertEquals(jpegData, OnlineCatalogPublisher.sanitizePublicImageUrl("  $jpegData \n "))
        assertEquals(pngData, OnlineCatalogPublisher.sanitizePublicImageUrl(pngData))
        assertEquals(webpData, OnlineCatalogPublisher.sanitizePublicImageUrl(webpData))

        // Strictly reject SVG, javascript, http, local URIs, and oversized inline payloads
        assertEquals("", OnlineCatalogPublisher.sanitizePublicImageUrl("data:image/svg+xml;base64,PHN2Zz48L3N2Zz4="))
        assertEquals("", OnlineCatalogPublisher.sanitizePublicImageUrl("javascript:alert(1)"))
        assertEquals("", OnlineCatalogPublisher.sanitizePublicImageUrl("http://example.com/a.jpg"))
        assertEquals("", OnlineCatalogPublisher.sanitizePublicImageUrl("content://media/external/images/media/42"))
        assertEquals("", OnlineCatalogPublisher.sanitizePublicImageUrl("file:///sdcard/photo.jpg"))

        val oversized = "data:image/jpeg;base64," + "A".repeat(OnlineCatalogPublisher.MAX_INLINE_IMAGE_CHARS)
        assertEquals("", OnlineCatalogPublisher.sanitizePublicImageUrl(oversized))

        // Verify toPublicCatalogMap and classifyProductMutation preserve and track compressed app photos
        val withPhoto = sampleRichProduct().copy(imageUri = jpegData)
        val catalogMap = OnlineCatalogPublisher.toPublicCatalogMap(withPhoto, "TS")
        assertEquals(jpegData, catalogMap["imageUrl"])

        val noPhoto = sampleRichProduct().copy(imageUri = "")
        assertEquals(
            CatalogMutationType.FULL_METADATA,
            OnlineCatalogPublisher.classifyProductMutation(noPhoto, withPhoto)
        )
    }

    @Test
    fun chunkProductsForBatch_splitsByByteBudgetForPhotoRichCatalogs() {
        val photoPayload = "data:image/jpeg;base64," + "A".repeat(100_000)
        val photoProducts = (1..10).map { i ->
            sampleRichProduct(id = "photo_$i").copy(imageUri = photoPayload)
        }
        // Budget 250_000 bytes -> ~2 products per batch (each ~101 KB)
        val chunks = OnlineCatalogPublisher.chunkProductsForBatch(
            products = photoProducts,
            batchSize = 400,
            maxPayloadBytes = 250_000
        )
        assertEquals(5, chunks.size)
        assertTrue(chunks.all { it.size == 2 })
    }

    @Test
    fun sanitizePublicImageUrl_normalizesMimeParamsUrlSafeBase64AndRawRasterPayloads() {
        val withParams = "data:image/jpg;charset=utf-8;base64,/9j_4AAQ-SkZ"
        assertEquals(
            "data:image/jpeg;base64,/9j/4AAQ+SkZ",
            OnlineCatalogPublisher.sanitizePublicImageUrl(withParams)
        )

        val rawJpeg = "/9j/" + "A".repeat(70)
        assertEquals(
            "data:image/jpeg;base64,$rawJpeg",
            OnlineCatalogPublisher.sanitizePublicImageUrl(rawJpeg)
        )

        val rawPng = "iVBOR" + "B".repeat(70)
        assertEquals(
            "data:image/png;base64,$rawPng",
            OnlineCatalogPublisher.sanitizePublicImageUrl(rawPng)
        )
    }

    @Test
    fun photoCounters_andPublishResultWithPhotosMessage_reportSyncedAndFailedCounts() {
        val readyHttps = sampleRichProduct(id = "p1").copy(imageUri = "https://cdn.example.com/1.jpg")
        val readyData = sampleRichProduct(id = "p2").copy(imageUri = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQ==")
        val localContent = sampleRichProduct(id = "p3").copy(imageUri = "content://media/external/images/media/99")
        val noPhoto = sampleRichProduct(id = "p4").copy(imageUri = "")

        val list = listOf(readyHttps, readyData, localContent, noPhoto)
        assertEquals(3, OnlineCatalogPublisher.countProductsWithPhotos(list))
        assertEquals(2, OnlineCatalogPublisher.countWebReadyPhotos(list))
        assertEquals(1, OnlineCatalogPublisher.countPhotosNeedingUpgrade(list))

        val okSummary = PublishCatalogResult(
            publishedCount = 4,
            visibleCount = 4,
            hiddenCount = 0,
            batchesCommitted = 1,
            publishedAtMs = 1_700_000_000_000L,
            photosSyncedCount = 3,
            photosUpgradedCount = 1,
            photosFailedCount = 0
        )
        assertEquals(
            "Published 4 products • 3 with photos",
            OnlineCatalogPublisher.formatPublishResultWithPhotosMessage(okSummary, isBn = false)
        )

        val warnSummary = okSummary.copy(photosSyncedCount = 2, photosFailedCount = 1)
        assertEquals(
            "Published 4 products • 2 with photos (1 unreadable local)",
            OnlineCatalogPublisher.formatPublishResultWithPhotosMessage(warnSummary, isBn = false)
        )
        assertEquals(
            "4টি পণ্য প্রকাশ করা হয়েছে • 2টি ছবি সিঙ্ক (1টি অপাঠ্য)",
            OnlineCatalogPublisher.formatPublishResultWithPhotosMessage(warnSummary, isBn = true)
        )
    }

    @Test
    fun findHiddenProductNames_andCloudVerifiedToast_reportDiagnosticsCorrectly() {
        val visible = sampleRichProduct(id = "p1", isOnlineVisible = true).copy(nameEn = "Amul Milk")
        val hiddenEn = sampleRichProduct(id = "p2", isOnlineVisible = false).copy(nameEn = "Nihar", nameBn = "নিহার")
        val hiddenBnOnly = sampleRichProduct(id = "p3", isOnlineVisible = false).copy(nameEn = "", nameBn = "সরিষার তেল")

        val hiddenNames = OnlineCatalogPublisher.findHiddenProductNames(listOf(visible, hiddenEn, hiddenBnOnly))
        assertEquals(listOf("Nihar", "সরিষার তেল"), hiddenNames)

        val verified = PublishCatalogResult(
            publishedCount = 12,
            visibleCount = 12,
            hiddenCount = 0,
            batchesCommitted = 1,
            publishedAtMs = 1_700_000_000_000L,
            photosSyncedCount = 4,
            photosFailedCount = 0,
            cloudVerified = true,
            cloudTotalCount = 12,
            cloudVisibleCount = 12,
            cloudPhotoCount = 4
        )
        assertEquals(
            "Cloud live: 12 visible • 4 photos",
            OnlineCatalogPublisher.formatCloudVerifiedToastMessage(verified, isBn = false)
        )
        assertEquals(
            "ক্লাউডে যাচাইকৃত: 12টি দৃশ্যমান • 4টি ছবি লাইভ",
            OnlineCatalogPublisher.formatCloudVerifiedToastMessage(verified, isBn = true)
        )

        val verifiedWithUnreadable = verified.copy(photosFailedCount = 1)
        assertEquals(
            "Cloud live: 12 visible • 4 photos (1 unreadable)",
            OnlineCatalogPublisher.formatCloudVerifiedToastMessage(verifiedWithUnreadable, isBn = false)
        )
    }
}
