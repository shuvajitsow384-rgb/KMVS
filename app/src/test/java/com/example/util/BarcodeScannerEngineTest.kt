package com.example.util

import com.example.data.model.Product
import com.example.ui.model.CartItem
import com.google.mlkit.vision.barcode.common.Barcode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class BarcodeScannerEngineTest {

    @Test
    fun supportedFormatsContainOnlyNineOneDimensionalFormatsAndIgnoreQrAnd2D() {
        val expected = setOf(
            Barcode.FORMAT_EAN_13,
            Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_UPC_A,
            Barcode.FORMAT_UPC_E,
            Barcode.FORMAT_CODE_128,
            Barcode.FORMAT_CODE_39,
            Barcode.FORMAT_CODE_93,
            Barcode.FORMAT_CODABAR,
            Barcode.FORMAT_ITF
        )
        assertEquals(9, BarcodeScannerEngine.SUPPORTED_MLKIT_FORMATS.size)
        assertEquals(expected, BarcodeScannerEngine.SUPPORTED_MLKIT_FORMATS.toSet())

        expected.forEach { fmt ->
            assertTrue("Expected supported format $fmt", BarcodeScannerEngine.isSupportedFormat(fmt))
        }

        // Explicitly reject QR and all 2D / unsupported formats
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_ALL_FORMATS))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_QR_CODE))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_DATA_MATRIX))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_PDF417))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_AZTEC))

        assertEquals("EAN-13", BarcodeScannerEngine.formatName(Barcode.FORMAT_EAN_13))
        assertEquals("EAN-8", BarcodeScannerEngine.formatName(Barcode.FORMAT_EAN_8))
        assertEquals("UPC-A", BarcodeScannerEngine.formatName(Barcode.FORMAT_UPC_A))
        assertEquals("UPC-E", BarcodeScannerEngine.formatName(Barcode.FORMAT_UPC_E))
        assertEquals("Code 128", BarcodeScannerEngine.formatName(Barcode.FORMAT_CODE_128))
        assertEquals("Code 39", BarcodeScannerEngine.formatName(Barcode.FORMAT_CODE_39))
        assertEquals("Code 93", BarcodeScannerEngine.formatName(Barcode.FORMAT_CODE_93))
        assertEquals("Codabar", BarcodeScannerEngine.formatName(Barcode.FORMAT_CODABAR))
        assertEquals("ITF", BarcodeScannerEngine.formatName(Barcode.FORMAT_ITF))
    }

    @Test
    fun decoderResultFilterIgnoresQrAnd2DCodesAndAccepts1DBarcodes() {
        // Pure QR code is ignored
        assertNull(
            BarcodeScannerEngine.selectSupportedBarcode(
                listOf("https://kmvs.shop/order/123" to Barcode.FORMAT_QR_CODE)
            )
        )
        // Mixed 2D codes (QR + DataMatrix + PDF417 + Aztec) are all ignored
        assertNull(
            BarcodeScannerEngine.selectSupportedBarcode(
                listOf(
                    "QR-DATA" to Barcode.FORMAT_QR_CODE,
                    "DM-DATA" to Barcode.FORMAT_DATA_MATRIX,
                    "PDF-DATA" to Barcode.FORMAT_PDF417,
                    "AZ-DATA" to Barcode.FORMAT_AZTEC
                )
            )
        )

        // When QR appears first alongside a valid 1D barcode, QR is skipped and 1D barcode is returned
        val picked = BarcodeScannerEngine.selectSupportedBarcode(
            candidates = listOf(
                "https://kmvs.shop/qr" to Barcode.FORMAT_QR_CODE,
                "8901234567890" to Barcode.FORMAT_EAN_13
            ),
            decodeTimeMs = 12L
        )
        assertNotNull(picked)
        assertEquals("8901234567890", picked!!.rawValue)
        assertEquals(Barcode.FORMAT_EAN_13, picked.format)
        assertEquals("EAN-13", picked.formatName)
        assertEquals(12L, picked.decodeTimeMs)

        // Code 93 and Codabar are accepted as part of the 9 supported 1D formats
        val code93 = BarcodeScannerEngine.selectSupportedBarcode(listOf("ABC-123" to Barcode.FORMAT_CODE_93))
        assertEquals("Code 93", code93?.formatName)
        val codabar = BarcodeScannerEngine.selectSupportedBarcode(listOf("A12345B" to Barcode.FORMAT_CODABAR))
        assertEquals("Codabar", codabar?.formatName)
    }

    @Test
    fun analyzerFiltersQrAndDebouncesDuplicatesFor1500Ms() {
        var nowMs = 1000L
        val analyzer = BarcodeAnalyzer(
            callbackExecutor = Executor { it.run() },
            wallClockMs = { nowMs },
            onBarcodeDecoded = {}
        )

        // QR code ignored by analyzer candidate filter
        assertNull(
            analyzer.filterAndAcceptCandidates(
                listOf("https://example.com/qr" to Barcode.FORMAT_QR_CODE)
            )
        )

        // First valid 1D scan accepted
        val first = analyzer.filterAndAcceptCandidates(
            listOf("8901234567890" to Barcode.FORMAT_EAN_13),
            decodeTimeMs = 9L
        )
        assertNotNull(first)
        assertEquals("8901234567890", first!!.rawValue)

        // Same barcode ignored within 1500 ms
        nowMs = 2499L
        assertNull(
            analyzer.filterAndAcceptCandidates(
                listOf("8901234567890" to Barcode.FORMAT_EAN_13)
            )
        )

        // Same barcode accepted again once 1500 ms elapsed
        nowMs = 2500L
        assertNotNull(
            analyzer.filterAndAcceptCandidates(
                listOf("8901234567890" to Barcode.FORMAT_EAN_13)
            )
        )
    }

    @Test
    fun debouncerIgnoresSameBarcodeFor1500MsAndAcceptsDifferentBarcodeImmediately() {
        assertEquals(1500L, BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS)
        val debouncer = ScanDebouncer(sameCodeCooldownMs = BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS)

        // First scan accepted
        assertTrue(debouncer.shouldAccept("8901234567890", 1000L))
        // Same barcode ignored at 100 ms and 1499 ms
        assertFalse(debouncer.shouldAccept("8901234567890", 1100L))
        assertFalse(debouncer.shouldAccept("8901234567890", 2499L))
        // Same barcode accepted again at 1500 ms
        assertTrue(debouncer.shouldAccept("8901234567890", 2500L))

        // Different barcode accepted IMMEDIATELY (even 0 ms later)
        assertTrue(debouncer.shouldAccept("8909876543210", 2500L))
        // And returning to first barcode immediately is also accepted
        assertTrue(debouncer.shouldAccept("8901234567890", 2501L))
    }

    @Test
    fun rotationHandlingNormalizesAllOrientationsCleanly() {
        assertEquals(0, BarcodeScannerEngine.normalizeRotationDegrees(0))
        assertEquals(90, BarcodeScannerEngine.normalizeRotationDegrees(90))
        assertEquals(180, BarcodeScannerEngine.normalizeRotationDegrees(180))
        assertEquals(270, BarcodeScannerEngine.normalizeRotationDegrees(270))
        assertEquals(0, BarcodeScannerEngine.normalizeRotationDegrees(360))
        assertEquals(270, BarcodeScannerEngine.normalizeRotationDegrees(-90))
        assertEquals(90, BarcodeScannerEngine.normalizeRotationDegrees(450))
        assertEquals(180, BarcodeScannerEngine.normalizeRotationDegrees(-180))
    }

    @Test
    fun lowLightDetectorTriggersOnSustainedDarkFramesAndClearsOnBrightFrame() {
        val detector = LowLightDetector(enterThreshold = 52.0, exitThreshold = 68.0, confirmFrames = 3)
        val darkFrame = ByteArray(64 * 64) { 30.toByte() }
        val brightFrame = ByteArray(64 * 64) { 140.toByte() }

        val darkLuma = BarcodeScannerEngine.computeAverageLuma(darkFrame, 64, 64, step = 4)
        val brightLuma = BarcodeScannerEngine.computeAverageLuma(brightFrame, 64, 64, step = 4)
        assertEquals(30.0, darkLuma, 0.01)
        assertEquals(140.0, brightLuma, 0.01)

        // Requires 3 consecutive dark frames to avoid flicker
        assertFalse(detector.onSample(darkLuma))
        assertFalse(detector.onSample(darkLuma))
        assertTrue(detector.onSample(darkLuma))

        // Mid-grey (60) stays in low-light due to hysteresis
        assertTrue(detector.onSample(60.0))
        // Bright frame clears low-light hint
        assertFalse(detector.onSample(brightLuma))
    }

    @Test
    fun posScanResolutionHandlesMainBarcodeVariantPackOutOfStockAndUnknown() {
        val variantJson = """
            [
              {"name":"Box (12 pcs)","barcode":"8900000001112","unitPrice":110.0,"costPrice":90.0,"mrp":120.0}
            ]
        """.trimIndent()
        val soap = Product(
            id = "p_soap",
            nameEn = "Lux Soap",
            nameBn = "লাক্স সাবান",
            unitType = "piece",
            sellingPrice = 35.0,
            costPrice = 28.0,
            currentStock = 2.0,
            barcode = "8901030123456"
        )
        val biscuit = Product(
            id = "p_biscuit",
            nameEn = "Parle-G",
            unitType = "packet",
            sellingPrice = 10.0,
            costPrice = 8.0,
            currentStock = 20.0,
            barcode = "8900000001111",
            barcodeVariantsJson = variantJson
        )
        val emptyItem = Product(
            id = "p_empty",
            nameEn = "Out Of Stock Oil",
            unitType = "bottle",
            sellingPrice = 150.0,
            currentStock = 0.0,
            barcode = "8905555555555"
        )
        val catalog = listOf(soap, biscuit, emptyItem)
        val cart = mutableListOf<CartItem>()

        // 1. Main barcode adds +1 piece
        val res1 = BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8901030123456", false, false)
        assertTrue(res1 is PosScanResolution.AddedToCart)
        val added1 = res1 as PosScanResolution.AddedToCart
        assertEquals("Lux Soap", added1.displayName)
        assertEquals(1.0, added1.cartItem.quantity, 1e-6)
        assertEquals(35.0, added1.cartTotal, 1e-6)

        // 2. Pack/box variant barcode adds variant unit & price
        val resVariant = BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8900000001112", false, false)
        assertTrue(resVariant is PosScanResolution.AddedToCart)
        val addedVar = resVariant as PosScanResolution.AddedToCart
        assertEquals("Box (12 pcs)", addedVar.cartItem.unitType)
        assertEquals(110.0, addedVar.cartItem.unitPrice, 1e-6)
        assertEquals(145.0, addedVar.cartTotal, 1e-6)

        // 3. Out-of-stock product warns and does NOT add to cart
        val cartSizeBefore = cart.size
        val resOos = BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8905555555555", false, false)
        assertTrue(resOos is PosScanResolution.OutOfStock)
        assertEquals(cartSizeBefore, cart.size)

        // 4. Scanning soap a 2nd time succeeds (stock = 2), 3rd time blocks as OutOfStock
        assertTrue(BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8901030123456", false, false) is PosScanResolution.AddedToCart)
        assertTrue(BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8901030123456", false, false) is PosScanResolution.OutOfStock)
        assertEquals(2.0, cart.first { it.product.id == "p_soap" }.quantity, 1e-6)

        // 5. Unknown barcode returns NotFound with exact barcode
        val resMissing = BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "9999999999999", false, false)
        assertTrue(resMissing is PosScanResolution.NotFound)
        assertEquals("9999999999999", (resMissing as PosScanResolution.NotFound).barcode)
    }

    @Test
    fun hardwareKeyBurstParserCapturesFastBurstsIgnoresSlowTypingAndRespectsFocusGuard() {
        val parser = HardwareKeyBurstParser(maxInterCharMs = 50L, minBarcodeLength = 3, duplicateWindowMs = 350L)

        // Fast HID scanner burst (~15 ms per char) + Enter
        val code = "8901234567890"
        var t = 1000L
        for (ch in code) {
            parser.onChar(ch, t)
            t += 15L
        }
        val completed = parser.onTerminator(t)
        assertTrue(completed is KeyBurstResult.Completed)
        assertEquals(code, (completed as KeyBurstResult.Completed).barcode)

        // Normal human typing (~120 ms per char) + Enter must NOT trigger a barcode scan
        t = 5000L
        for (ch in "89012345") {
            assertEquals(KeyBurstResult.Ignored, parser.onChar(ch, t))
            t += 120L
        }
        assertEquals(KeyBurstResult.Ignored, parser.onTerminator(t))

        // Focus guard: allowed on POS when no other text field focused, blocked when another text field is focused
        HardwareScannerManager.isEnabled = true
        HardwareScannerManager.setCaptureScreenActive("POS", true)
        HardwareScannerManager.setOtherTextFieldFocused("CART_DISCOUNT", false)
        assertTrue(HardwareScannerManager.isCaptureAllowed(hasNativeEditTextFocus = false))

        HardwareScannerManager.setOtherTextFieldFocused("CART_DISCOUNT", true)
        assertFalse(HardwareScannerManager.isCaptureAllowed(hasNativeEditTextFocus = false))

        HardwareScannerManager.setOtherTextFieldFocused("CART_DISCOUNT", false)
        assertFalse(HardwareScannerManager.isCaptureAllowed(hasNativeEditTextFocus = true))

        HardwareScannerManager.setCaptureScreenActive("POS", false)
        assertFalse(HardwareScannerManager.isCaptureAllowed(hasNativeEditTextFocus = false))
    }

    @Test
    fun posSearchRanksExactPrimaryAndVariantBarcodeMatchFirst() {
        val nameMatch = Product(id = "p1", nameEn = "Item 890123", barcode = "111111")
        val partialBarcode = Product(id = "p2", nameEn = "Other", barcode = "890123999")
        val exactPrimary = Product(id = "p3", nameEn = "Exact Soap", barcode = "890123")
        val exactVariant = Product(
            id = "p4",
            nameEn = "Pack Biscuit",
            barcode = "222222",
            barcodeVariantsJson = """[{"name":"Pack","barcode":"777888","unitPrice":50.0}]"""
        )
        val nameMatchForVariant = Product(id = "p5", nameEn = "Item 777888", barcode = "333333")

        val rankedPrimary = PosSearchHelper.filterAndRankProducts(
            products = listOf(nameMatch, partialBarcode, exactPrimary),
            searchQuery = "890123",
            selectedCategory = "All Items"
        )
        assertEquals(listOf("p3", "p2", "p1"), rankedPrimary.map { it.id })

        val rankedVariant = PosSearchHelper.filterAndRankProducts(
            products = listOf(nameMatchForVariant, exactVariant),
            searchQuery = "777888",
            selectedCategory = "All Items"
        )
        assertEquals(listOf("p4", "p5"), rankedVariant.map { it.id })
    }

    @Test
    fun posScanMatchesExactProductBarcodeOnlyAndDoesNotMatchQrUrlsOrProductIds() {
        val oil = Product(
            id = "prod_oil_500",
            nameEn = "Mustard Oil 500ml",
            unitType = "bottle",
            sellingPrice = 95.0,
            currentStock = 10.0,
            barcode = "8901112223334"
        )
        val catalog = listOf(oil)
        val cart = mutableListOf<CartItem>()

        // Exact 1D product barcode matches
        assertTrue(BarcodeScannerEngine.previewPosScanIsSuccess(catalog, cart, "8901112223334"))
        assertTrue(
            BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "8901112223334", false, false)
                is PosScanResolution.AddedToCart
        )

        // QR URLs and raw product IDs are NOT matched as product barcodes
        assertFalse(BarcodeScannerEngine.previewPosScanIsSuccess(catalog, cart, "https://kmvs.shop/item?barcode=8901112223334"))
        assertFalse(BarcodeScannerEngine.previewPosScanIsSuccess(catalog, cart, "prod_oil_500"))
        assertTrue(
            BarcodeScannerEngine.resolveAndAddPosScan(catalog, cart, "https://kmvs.shop/item?barcode=8901112223334", false, false)
                is PosScanResolution.NotFound
        )
    }

    @Test
    fun continuousFrameGuardBlocksStationaryDoubleScanUntilRemovedAndRescanCooldownElapses() {
        val guard = ContinuousFrameGuard(sameCodeCooldownMs = 1500L, minAbsentGapMs = 450L)

        // First frame sees Mio Butter Day barcode -> accepted immediately
        val first = guard.processFrame(listOf("8901234567890" to Barcode.FORMAT_EAN_13), nowElapsedMs = 1000L)
        assertNotNull(first)
        assertEquals("8901234567890", first!!.rawValue)

        // Held stationary in front of camera every 100ms past 1500ms (even up to 3500ms):
        // must NOT double scan while still continuously visible
        for (t in 1100L..3500L step 100L) {
            assertNull(
                "Stationary barcode should not double scan at t=$t",
                guard.processFrame(listOf("8901234567890" to Barcode.FORMAT_EAN_13), nowElapsedMs = t)
            )
        }

        // Brief 300ms AF blur / hand twitch (< 450ms) does NOT reset presence either
        assertNull(
            guard.processFrame(listOf("8901234567890" to Barcode.FORMAT_EAN_13), nowElapsedMs = 3800L)
        )

        // Item actually leaves frame for 600ms (>= 450ms absent gap) then returns -> accepted
        val secondUnit = guard.processFrame(
            listOf("8901234567890" to Barcode.FORMAT_EAN_13),
            nowElapsedMs = 4400L
        )
        assertNotNull(secondUnit)
        assertEquals("8901234567890", secondUnit!!.rawValue)
    }

    @Test
    fun continuousFrameGuardPreventsPingPongNoiseAndUpcEanDoubleScans() {
        val guard = ContinuousFrameGuard(sameCodeCooldownMs = 1500L, minAbsentGapMs = 450L)

        // QR is ignored completely
        assertNull(guard.processFrame(listOf("https://example.com" to Barcode.FORMAT_QR_CODE), nowElapsedMs = 100L))

        // Frame 1: Item A as 12-digit UPC-A
        val scanA = guard.processFrame(listOf("012345678905" to Barcode.FORMAT_UPC_A), nowElapsedMs = 1000L)
        assertNotNull(scanA)

        // Frame 2 (33ms later): ML Kit reads same physical code as 0-prefixed 13-digit EAN-13 -> suppressed
        assertNull(
            guard.processFrame(listOf("0012345678905" to Barcode.FORMAT_EAN_13), nowElapsedMs = 1033L)
        )

        // Frame 3: Another barcode B appears briefly -> B accepted immediately with 0ms delay
        val scanB = guard.processFrame(listOf("8909876543210" to Barcode.FORMAT_EAN_13), nowElapsedMs = 1100L)
        assertNotNull(scanB)
        assertEquals("8909876543210", scanB!!.rawValue)

        // Frame 4 (50ms later): Item A re-appears inside its 1500ms cooldown -> still suppressed
        assertNull(
            guard.processFrame(listOf("012345678905" to Barcode.FORMAT_UPC_A), nowElapsedMs = 1150L)
        )
    }

    @Test
    fun posSearchMatchesNumericPriceQueriesAndSortsByMostSoldFirst() {
        val biscuit10 = Product(id = "p_b10", nameEn = "Marie Biscuit", sellingPrice = 10.0)
        val cake20LowSales = Product(id = "p_c20_low", nameEn = "Cup Cake", sellingPrice = 20.0)
        val chips20TopSales = Product(id = "p_ch20_top", nameEn = "Potato Chips", sellingPrice = 20.0)
        val soapVariant20 = Product(
            id = "p_var20",
            nameEn = "Mini Soap",
            sellingPrice = 35.0,
            barcodeVariantsJson = """[{"name":"Small","barcode":"123","unitPrice":20.0}]"""
        )

        val soldQty = mapOf(
            "p_ch20_top" to 85.0,
            "p_var20" to 30.0,
            "p_c20_low" to 4.0
        )

        val pricedAt20 = PosSearchHelper.filterAndRankProducts(
            products = listOf(biscuit10, cake20LowSales, soapVariant20, chips20TopSales),
            searchQuery = "20",
            selectedCategory = PosSearchHelper.CATEGORY_ALL,
            soldQtyByProductId = soldQty
        )
        assertEquals(listOf("p_ch20_top", "p_var20", "p_c20_low"), pricedAt20.map { it.id })

        val rupeePrefixQuery = PosSearchHelper.filterAndRankProducts(
            products = listOf(biscuit10, cake20LowSales, chips20TopSales),
            searchQuery = "₹20",
            selectedCategory = PosSearchHelper.CATEGORY_ALL,
            soldQtyByProductId = soldQty
        )
        assertEquals(listOf("p_ch20_top", "p_c20_low"), rupeePrefixQuery.map { it.id })
    }

    @Test
    fun posSearchSupportsFrequentAndPinnedCategories() {
        val p1 = Product(id = "p1", nameEn = "Tea", sellingPrice = 10.0, category = "Beverages")
        val p2 = Product(id = "p2", nameEn = "Sugar", sellingPrice = 44.0, category = "Staples")
        val p3 = Product(id = "p3", nameEn = "Salt", sellingPrice = 22.0, category = "Staples")

        val pinnedOnly = PosSearchHelper.filterAndRankProducts(
            products = listOf(p1, p2, p3),
            searchQuery = "",
            selectedCategory = PosSearchHelper.CATEGORY_PINNED,
            pinnedProductIds = setOf("p2")
        )
        assertEquals(listOf("p2"), pinnedOnly.map { it.id })

        val frequentSorted = PosSearchHelper.filterAndRankProducts(
            products = listOf(p1, p2, p3),
            searchQuery = "",
            selectedCategory = PosSearchHelper.CATEGORY_FREQUENT,
            soldQtyByProductId = mapOf("p3" to 40.0, "p1" to 12.0)
        )
        assertEquals(listOf("p3", "p1"), frequentSorted.map { it.id })
    }
}
