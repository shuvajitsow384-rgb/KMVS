package com.example.util

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.firestore.FirestoreDocMappers
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.PurchaseItem
import com.example.data.model.SaleItem
import com.example.data.model.StockOutEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProductRecoveryAndPhotoTest {

    @Test
    fun `firestore product mapper handles legacy aliases, nested name map, and currency strings`() {
        val data = mapOf<String, Any?>(
            "name" to mapOf("en" to "Aashirvaad Atta 5kg", "bn" to "আশীর্বাদ আটা"),
            "cat" to "Staples",
            "unit" to "bag",
            "purchasePrice" to "₹ 195.50",
            "salePrice" to "230.00",
            "qty" to "14",
            "sku" to "8901725123456"
        )

        val mapped = FirestoreDocMappers.mapToProduct("prod_legacy_1", data)
        assertNotNull(mapped)
        assertEquals("Aashirvaad Atta 5kg", mapped!!.nameEn)
        assertEquals("আশীর্বাদ আটা", mapped.nameBn)
        assertEquals("Staples", mapped.category)
        assertEquals("bag", mapped.unitType)
        assertEquals(195.5, mapped.costPrice, 0.001)
        assertEquals(230.0, mapped.sellingPrice, 0.001)
        assertEquals(14.0, mapped.currentStock, 0.001)
        assertEquals("8901725123456", mapped.barcode)
    }

    @Test
    fun `product recovery engine recovers blank names and zero stock and prices from catalog, batches, and bills`() {
        val blankFromCatalog = Product(
            id = "p_cat",
            nameEn = "",
            category = "Biscuits",
            unitType = "piece",
            costPrice = 0.0,
            sellingPrice = 0.0,
            currentStock = 0.0,
            barcode = "89012340001"
        )
        val blankFromBillsAndBatches = Product(
            id = "p_bill",
            nameEn = "",
            category = "Spices",
            unitType = "piece",
            costPrice = 0.0,
            sellingPrice = 0.0,
            currentStock = 0.0,
            barcode = "89012340002"
        )
        val boxFallbackOnly = Product(
            id = "p_box",
            nameEn = "",
            category = "Agarbatti",
            unitType = "packet",
            costPrice = 0.0,
            sellingPrice = 0.0,
            currentStock = 0.0,
            barcode = "890999888777",
            secondaryUnitType = "box",
            secondaryUnitRatio = 12.0,
            boxPrice = 180.0
        )

        val catalog = listOf(
            Product(
                id = "p_cat",
                nameEn = "Britannia Good Day",
                nameBn = "গুড ডে",
                category = "Biscuits",
                sellingPrice = 20.0,
                mrp = 20.0
            )
        )
        val batches = listOf(
            ProductBatch(id = "b1", productId = "p_cat", batchNumber = "B1", quantity = 10.0, costPrice = 15.0, sellingPrice = 20.0),
            ProductBatch(id = "b2", productId = "p_cat", batchNumber = "B2", quantity = 5.0, costPrice = 18.0, sellingPrice = 20.0),
            ProductBatch(id = "b3", productId = "p_bill", batchNumber = "SP-01", quantity = 24.0, costPrice = 0.0, sellingPrice = 0.0)
        )
        val purchases = listOf(
            PurchaseItem(id = "pi1", purchaseId = "pur1", productId = "p_bill", productName = "Sunrise Haldi 100g", quantity = 24.0, unitCost = 22.0, subtotal = 528.0)
        )
        val sales = listOf(
            SaleItem(id = "si1", saleId = "s1", productId = "p_bill", productNameEn = "Sunrise Turmeric Powder 100g", quantity = 2.0, unitPrice = 30.0, subtotal = 60.0)
        )
        val stockOuts = listOf(
            StockOutEntry(id = "so1", productId = "p_box", productName = "Mangaldeep Jasmine", quantity = 1.0, costPrice = 10.0)
        )

        val report = ProductRecoveryEngine.reconcileProducts(
            products = listOf(blankFromCatalog, blankFromBillsAndBatches, boxFallbackOnly),
            batches = batches,
            purchaseItems = purchases,
            saleItems = sales,
            stockOutEntries = stockOuts,
            publicCatalogEntries = catalog
        )

        assertEquals(3, report.repairedProductsCount)
        assertEquals(3, report.namesRecovered)
        assertEquals(2, report.stockRecovered)
        assertEquals(3, report.costsRecovered)
        assertEquals(3, report.pricesRecovered)

        val fixedCat = report.repairedProducts.first { it.id == "p_cat" }
        assertEquals("Britannia Good Day", fixedCat.nameEn)
        assertEquals(15.0, fixedCat.currentStock, 0.001)
        assertEquals(16.0, fixedCat.costPrice, 0.001) // weighted avg (10*15 + 5*18)/15 = 16.0
        assertEquals(20.0, fixedCat.sellingPrice, 0.001)

        val fixedBill = report.repairedProducts.first { it.id == "p_bill" }
        assertEquals("Sunrise Turmeric Powder 100g", fixedBill.nameEn)
        assertEquals(24.0, fixedBill.currentStock, 0.001)
        assertEquals(22.0, fixedBill.costPrice, 0.001)
        assertEquals(30.0, fixedBill.sellingPrice, 0.001)

        val fixedBox = report.repairedProducts.first { it.id == "p_box" }
        assertEquals("Mangaldeep Jasmine", fixedBox.nameEn)
        assertEquals(10.0, fixedBox.costPrice, 0.001)
        assertEquals(15.0, fixedBox.sellingPrice, 0.001) // 180 / 12 = 15.0
    }

    @Test
    fun `store merge keep-existing fills blank name and zero stock and price on matched products`() {
        val brokenExisting = Product(
            id = "prod_1",
            nameEn = "",
            unitType = "piece",
            costPrice = 0.0,
            sellingPrice = 0.0,
            currentStock = 0.0,
            barcode = "890000111222"
        )
        val incomingRepaired = Product(
            id = "prod_1",
            nameEn = "Tata Tea Gold 250g",
            unitType = "packet",
            costPrice = 95.0,
            sellingPrice = 115.0,
            currentStock = 18.0,
            barcode = "890000111222"
        )

        val plan = StoreMergeEngine.buildMergePlan(
            existing = ExistingStoreSnapshot(products = listOf(brokenExisting)),
            incoming = FullStoreTransferBundle(products = listOf(incomingRepaired)),
            policy = MergeConflictPolicy.KEEP_EXISTING
        )

        assertEquals(1, plan.summary.products.updated)
        val merged = plan.productsToUpsert.single()
        assertEquals("Tata Tea Gold 250g", merged.nameEn)
        assertEquals("packet", merged.unitType)
        assertEquals(95.0, merged.costPrice, 0.001)
        assertEquals(115.0, merged.sellingPrice, 0.001)
        assertEquals(18.0, merged.currentStock, 0.001)
    }

    @Test
    fun `photo compressor base64ToSampledBitmap downsamples oversized images and caches result safely`() {
        PhotoCompressor.clearMemoryCache()
        assertNull(PhotoCompressor.base64ToSampledBitmap("not_valid_base64!!!"))

        val src = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        src.compress(Bitmap.CompressFormat.JPEG, 80, out)
        src.recycle()
        val dataUri = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

        val thumb = PhotoCompressor.base64ToSampledBitmap(
            dataString = dataUri,
            maxDimensionPx = 256,
            preferRgb565 = true
        )
        assertNotNull(thumb)
        assertTrue(thumb!!.width in 1..256)
        assertTrue(thumb.height in 1..256)
        assertTrue(thumb.config == Bitmap.Config.RGB_565 || thumb.config == Bitmap.Config.ARGB_8888)

        val cached = PhotoCompressor.getCachedSampledBitmap(
            dataString = dataUri,
            maxDimensionPx = 256,
            preferRgb565 = true
        )
        assertNotNull(cached)
        assertTrue(cached === thumb)
    }

    @Test
    fun `photo compressor center-crops to 1 to 1 square up to 800px without upscaling and keeps JPEG under 120KB for public_catalog imageUrl`() {
        // 1. Larger rectangular image (1200x1600) -> center-cropped & resized to 800x800
        val largeRect = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
        val square800 = PhotoCompressor.centerCropAndResizeSquare(largeRect)
        assertEquals(800, square800.width)
        assertEquals(800, square800.height)

        val encodedLarge = PhotoCompressor.compressBitmapToBase64(largeRect)
        assertNotNull(encodedLarge)
        assertTrue(encodedLarge!!.startsWith("data:image/jpeg;base64,"))
        val rawBytes = Base64.decode(encodedLarge.substringAfter("base64,"), Base64.DEFAULT)
        assertTrue("Expected JPEG <= 120 KB, got ${rawBytes.size} bytes", rawBytes.size <= 120 * 1024)

        // Verify public_catalog uses the exact same data:image/jpeg;base64 string in imageUrl
        val product = Product(id = "p_img", nameEn = "Sharp Item", sellingPrice = 50.0, imageUri = encodedLarge)
        val catalogMap = OnlineCatalogPublisher.toPublicCatalogMap(product, "TS")
        assertEquals(encodedLarge, catalogMap["imageUrl"])

        square800.recycle()
        largeRect.recycle()

        // 2. Smaller rectangular image (400x600) -> center-cropped to 400x400, never upscaled
        val smallRect = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        val square400 = PhotoCompressor.centerCropAndResizeSquare(smallRect)
        assertEquals(400, square400.width)
        assertEquals(400, square400.height)
        square400.recycle()
        smallRect.recycle()
    }

    @Test
    fun `previewRecoverableCount ignores legitimately out-of-stock products without batches`() {
        val outOfStockHealthy = Product(
            id = "p_oos",
            nameEn = "Parle-G 100g",
            costPrice = 8.0,
            sellingPrice = 10.0,
            currentStock = 0.0
        )
        val inStockHealthy = Product(
            id = "p_ok",
            nameEn = "Maggi 70g",
            costPrice = 12.0,
            sellingPrice = 14.0,
            currentStock = 25.0
        )

        val count = ProductRecoveryEngine.previewRecoverableCount(
            products = listOf(outOfStockHealthy, inStockHealthy),
            batches = emptyList()
        )
        assertEquals(0, count)
    }

    @Test
    fun `missing cost and selling prices recover from MRP, bulk tiers, and margin fallback and drop count to zero`() {
        val missingCostOnly = Product(
            id = "p_no_cost",
            nameEn = "Tata Salt 1kg",
            costPrice = 0.0,
            sellingPrice = 28.0,
            currentStock = 10.0
        )
        val missingBothWithMrp = Product(
            id = "p_mrp_only",
            nameEn = "Lifebuoy Soap",
            costPrice = 0.0,
            sellingPrice = 0.0,
            mrp = 40.0,
            currentStock = 5.0
        )
        val missingBothWithBulk = Product(
            id = "p_bulk_only",
            nameEn = "Mustard Oil",
            costPrice = 0.0,
            sellingPrice = 0.0,
            bulkUnitType = "packet",
            bulkQuantity = 0.5,
            bulkPrice = 55.0,
            currentStock = 0.0
        )
        val missingSellingWithCost = Product(
            id = "p_cost_only",
            nameEn = "Chana Dal",
            costPrice = 80.0,
            sellingPrice = 0.0,
            currentStock = 4.0
        )
        val healthyOutOfStock = Product(
            id = "p_oos_ok",
            nameEn = "Sold Out Chips",
            costPrice = 15.0,
            sellingPrice = 20.0,
            currentStock = 0.0
        )

        val allProducts = listOf(
            missingCostOnly,
            missingBothWithMrp,
            missingBothWithBulk,
            missingSellingWithCost,
            healthyOutOfStock
        )

        assertEquals(4, ProductRecoveryEngine.previewRecoverableCount(allProducts, emptyList()))

        val report = ProductRecoveryEngine.reconcileProducts(
            products = allProducts,
            batches = emptyList(),
            purchaseItems = emptyList(),
            saleItems = emptyList(),
            markNeedsSync = false
        )

        assertEquals(4, report.repairedProductsCount)
        assertEquals(3, report.costsRecovered)
        assertEquals(3, report.pricesRecovered)

        val fixedNoCost = report.repairedProducts.first { it.id == "p_no_cost" }
        assertEquals(23.8, fixedNoCost.costPrice, 0.01) // 28 * 0.85

        val fixedMrp = report.repairedProducts.first { it.id == "p_mrp_only" }
        assertEquals(40.0, fixedMrp.sellingPrice, 0.01)
        assertEquals(34.0, fixedMrp.costPrice, 0.01) // 40 * 0.85

        val fixedBulk = report.repairedProducts.first { it.id == "p_bulk_only" }
        assertEquals(110.0, fixedBulk.sellingPrice, 0.01) // 55 / 0.5
        assertEquals(93.5, fixedBulk.costPrice, 0.01) // 110 * 0.85

        val fixedCostOnly = report.repairedProducts.first { it.id == "p_cost_only" }
        assertEquals(92.0, fixedCostOnly.sellingPrice, 0.01) // 80 * 1.15

        // Second pass after saving must yield 0 recoverable items (button hides cleanly)
        val repairedById = report.repairedProducts.associateBy { it.id }
        val afterSave = allProducts.map { repairedById[it.id] ?: it }
        assertEquals(0, ProductRecoveryEngine.previewRecoverableCount(afterSave, emptyList()))
    }

    @Test
    fun `dual product photo compression produces 1000px full image and 300px thumbnail preserving aspect ratio without upscaling`() {
        // 1. High-res rectangular source (2400x1800, 4:3)
        val highRes = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888)
        val dual = PhotoCompressor.compressBitmapToDualProductPhotos(highRes)
        assertNotNull(dual)
        assertEquals(1000, dual!!.fullWidth)
        assertEquals(750, dual.fullHeight)
        assertTrue(dual.fullBase64.startsWith("data:image/jpeg;base64,"))
        assertTrue(dual.thumbnailBase64.startsWith("data:image/jpeg;base64,"))
        assertTrue(dual.fullBase64.length <= PhotoCompressor.PRODUCT_FULL_MAX_CHARS)
        assertTrue(dual.thumbnailBase64.length <= PhotoCompressor.PRODUCT_THUMB_MAX_CHARS)

        val fullBytes = PhotoCompressor.decodeBase64ToBytes(dual.fullBase64)
        val thumbBytes = PhotoCompressor.decodeBase64ToBytes(dual.thumbnailBase64)
        assertNotNull(fullBytes)
        assertNotNull(thumbBytes)
        assertTrue(fullBytes!!.size <= PhotoCompressor.PRODUCT_FULL_MAX_BYTES)
        assertTrue(thumbBytes!!.size <= PhotoCompressor.PRODUCT_THUMB_MAX_BYTES)

        val progressiveThumb = PhotoCompressor.scaleBitmapProgressive(highRes, PhotoCompressor.PRODUCT_THUMB_MAX_DIMENSION_PX)
        assertEquals(300, progressiveThumb.width)
        assertEquals(225, progressiveThumb.height)
        progressiveThumb.recycle()
        highRes.recycle()

        // 2. Small source (240x180) must never upscale
        val smallSrc = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888)
        val smallDual = PhotoCompressor.compressBitmapToDualProductPhotos(smallSrc)
        assertNotNull(smallDual)
        assertEquals(240, smallDual!!.fullWidth)
        assertEquals(180, smallDual.fullHeight)
        smallSrc.recycle()
    }

    @Test
    fun `product full image store stages bytes without re-encoding and invalidates stale cache when thumbnail changes`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val src = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        val dual = PhotoCompressor.compressBitmapToDualProductPhotos(src)!!
        src.recycle()

        val stagedFile = ProductFullImageStore.stagePendingUpload(
            context = context,
            productId = "prod_dual_test_1",
            thumbUri = dual.thumbnailBase64,
            fullBase64 = dual.fullBase64,
            width = dual.fullWidth,
            height = dual.fullHeight
        )
        assertNotNull(stagedFile)
        assertTrue(stagedFile!!.exists() && stagedFile.length() > 0L)

        // Matching thumbnail returns cached full file
        val hit = ProductFullImageStore.getLocalFullImageFile(
            context = context,
            productId = "prod_dual_test_1",
            currentThumbUri = dual.thumbnailBase64
        )
        assertNotNull(hit)
        assertEquals(stagedFile.absolutePath, hit!!.absolutePath)

        // Pending upload payload preserves dimensions & stays within Firestore 1 MB budget
        val payload = ProductFullImageStore.readPendingUploadPayload(context, "prod_dual_test_1")
        assertNotNull(payload)
        assertEquals(1000, payload!!.width)
        assertEquals(750, payload.height)
        assertTrue(payload.fullImageData.length <= PhotoCompressor.PRODUCT_FULL_MAX_CHARS)

        ProductFullImageStore.markUploadComplete(context, "prod_dual_test_1")
        assertNull(ProductFullImageStore.readPendingUploadPayload(context, "prod_dual_test_1"))

        // If thumbnail changes on another device, stale local full-res cache auto-invalidates
        val missAfterReplace = ProductFullImageStore.getLocalFullImageFile(
            context = context,
            productId = "prod_dual_test_1",
            currentThumbUri = "data:image/jpeg;base64,DIFFERENT_THUMBNAIL_DATA_1234567890"
        )
        assertNull(missAfterReplace)

        ProductFullImageStore.removeLocalCacheOnly(context, "prod_dual_test_1")
    }

    @Test
    fun `inspectCandidates separates zero-stock batch mismatches and safe metadata fix preserves zero stock`() {
        val soldOutWithLeftoverBatch = Product(
            id = "p_soldout_stale",
            nameEn = "Bisk Farm Gold",
            costPrice = 18.0,
            sellingPrice = 22.0,
            currentStock = 0.0
        )
        val missingCostWithZeroStockAndBatch = Product(
            id = "p_both",
            nameEn = "Marie Biscuit",
            costPrice = 0.0,
            sellingPrice = 30.0,
            currentStock = 0.0
        )
        val batches = listOf(
            ProductBatch(id = "b_stale_1", productId = "p_soldout_stale", quantity = 10.0, costPrice = 18.0, sellingPrice = 22.0),
            ProductBatch(id = "b_stale_2", productId = "p_both", quantity = 5.0, costPrice = 24.0, sellingPrice = 30.0)
        )

        val inspection = ProductRecoveryEngine.inspectCandidates(
            products = listOf(soldOutWithLeftoverBatch, missingCostWithZeroStockAndBatch),
            batches = batches
        )
        assertEquals(2, inspection.activeCount)
        assertEquals(2, inspection.stockMismatchCount)
        assertEquals(1, inspection.safeFixableCount)

        val staleOnly = inspection.activeCandidates.first { it.productId == "p_soldout_stale" }
        assertTrue(staleOnly.hasZeroStockWithBatch)
        assertTrue(staleOnly.hasOnlyStockMismatch)
        assertEquals(10.0, staleOnly.activeBatchTotalQty, 0.001)
        // safeFixProduct must NOT restore batch stock onto a sold-out product
        assertEquals(0.0, staleOnly.safeFixProduct.currentStock, 0.001)
        // proposedProduct holds batch stock if user explicitly chooses Restore Stock
        assertEquals(10.0, staleOnly.proposedProduct.currentStock, 0.001)

        // Safe bulk repair leaves sold-out item at 0 stock while recovering cost on p_both
        val safeReport = ProductRecoveryEngine.reconcileProducts(
            products = listOf(soldOutWithLeftoverBatch, missingCostWithZeroStockAndBatch),
            batches = batches,
            purchaseItems = emptyList(),
            saleItems = emptyList(),
            markNeedsSync = false,
            includeStockFromBatches = false
        )
        assertEquals(1, safeReport.repairedProductsCount)
        assertEquals(0, safeReport.stockRecovered)
        assertEquals(1, safeReport.costsRecovered)
        val repairedBoth = safeReport.repairedProducts.single()
        assertEquals("p_both", repairedBoth.id)
        assertEquals(24.0, repairedBoth.costPrice, 0.01)
        assertEquals(0.0, repairedBoth.currentStock, 0.001)
    }

    @Test
    fun `dismissed candidates hide from active count until issue signature changes and persist in StorePreferences`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        com.example.ui.screens.StorePreferences.clearDismissedProductRecoveries(context)

        val soldOutProduct = Product(
            id = "p_dim_1",
            nameEn = "Coke 250ml",
            costPrice = 16.0,
            sellingPrice = 20.0,
            currentStock = 0.0
        )
        val batches = listOf(
            ProductBatch(id = "b_dim_1", productId = "p_dim_1", quantity = 4.0)
        )

        val initial = ProductRecoveryEngine.inspectCandidates(listOf(soldOutProduct), batches)
        assertEquals(1, initial.activeCount)
        assertEquals(0, initial.dismissedCount)
        val cand = initial.activeCandidates.single()

        // Persist dismissal
        val savedMap = com.example.ui.screens.StorePreferences.dismissProductRecovery(
            context,
            cand.productId,
            cand.issueSignature
        )
        assertEquals(cand.issueSignature, savedMap[cand.productId])

        val afterDismiss = ProductRecoveryEngine.inspectCandidates(
            products = listOf(soldOutProduct),
            batches = batches,
            dismissedSignatures = com.example.ui.screens.StorePreferences.getDismissedProductRecoveryMap(context)
        )
        assertEquals(0, afterDismiss.activeCount)
        assertEquals(1, afterDismiss.dismissedCount)
        assertEquals(0, ProductRecoveryEngine.previewRecoverableCount(
            products = listOf(soldOutProduct),
            batches = batches,
            dismissedSignatures = savedMap
        ))

        // If a brand-new issue appears (e.g. cost wiped to 0.0), signature changes and surfaces again
        val changedProduct = soldOutProduct.copy(costPrice = 0.0)
        val resurfaced = ProductRecoveryEngine.inspectCandidates(
            products = listOf(changedProduct),
            batches = batches,
            dismissedSignatures = savedMap
        )
        assertEquals(1, resurfaced.activeCount)

        // Undismiss restores back cleanly
        val afterUndismiss = com.example.ui.screens.StorePreferences.undismissProductRecovery(context, cand.productId)
        assertTrue(afterUndismiss.isEmpty())
        com.example.ui.screens.StorePreferences.clearDismissedProductRecoveries(context)
    }

    @Test
    fun `negligible floating point dust in batch quantity does not re-trigger endless recovery`() {
        val prod = Product(
            id = "p_dust",
            nameEn = "Sugar Loose",
            costPrice = 40.0,
            sellingPrice = 46.0,
            currentStock = 0.0
        )
        val dustBatches = listOf(
            ProductBatch(id = "b_dust_1", productId = "p_dust", quantity = 0.0001)
        )
        assertEquals(0, ProductRecoveryEngine.previewRecoverableCount(listOf(prod), dustBatches))
    }
}
