package com.example.util

import com.example.data.model.Product
import com.example.ui.model.CartItem
import com.google.mlkit.vision.barcode.common.Barcode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class BarcodeScannerEngineTest {

    @Test
    fun supportedFormatsContainOnlySevenOneDimensionalProductFormats() {
        val expected = setOf(
            Barcode.FORMAT_EAN_13,
            Barcode.FORMAT_EAN_8,
            Barcode.FORMAT_UPC_A,
            Barcode.FORMAT_UPC_E,
            Barcode.FORMAT_CODE_128,
            Barcode.FORMAT_CODE_39,
            Barcode.FORMAT_ITF
        )
        assertEquals(7, BarcodeScannerEngine.SUPPORTED_MLKIT_FORMATS.size)
        assertEquals(expected, BarcodeScannerEngine.SUPPORTED_MLKIT_FORMATS.toSet())

        expected.forEach { fmt ->
            assertTrue("Expected supported format $fmt", BarcodeScannerEngine.isSupportedFormat(fmt))
        }
        // Explicitly reject QR, 2D formats, Codabar, and FORMAT_ALL_FORMATS
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_ALL_FORMATS))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_QR_CODE))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_DATA_MATRIX))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_CODABAR))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_PDF417))
        assertFalse(BarcodeScannerEngine.isSupportedFormat(Barcode.FORMAT_AZTEC))

        assertEquals("EAN-13", BarcodeScannerEngine.formatName(Barcode.FORMAT_EAN_13))
        assertEquals("EAN-8", BarcodeScannerEngine.formatName(Barcode.FORMAT_EAN_8))
        assertEquals("UPC-A", BarcodeScannerEngine.formatName(Barcode.FORMAT_UPC_A))
        assertEquals("UPC-E", BarcodeScannerEngine.formatName(Barcode.FORMAT_UPC_E))
        assertEquals("Code 128", BarcodeScannerEngine.formatName(Barcode.FORMAT_CODE_128))
        assertEquals("Code 39", BarcodeScannerEngine.formatName(Barcode.FORMAT_CODE_39))
        assertEquals("ITF", BarcodeScannerEngine.formatName(Barcode.FORMAT_ITF))
    }

    @Test
    fun selectOptimalTargetFpsRangePrefers30FpsAndAvoidsLowFpsDrop() {
        // Prefers fixed [30, 30] when available
        assertEquals(
            30 to 30,
            BarcodeScannerEngine.selectOptimalTargetFpsRange(
                listOf(7 to 30, 15 to 30, 24 to 30, 30 to 30, 30 to 60)
            )
        )
        // Without fixed [30, 30], prefers highest lower bound with upper == 30 (e.g., [24, 30] over [7, 30])
        assertEquals(
            24 to 30,
            BarcodeScannerEngine.selectOptimalTargetFpsRange(
                listOf(7 to 30, 15 to 30, 24 to 30, 15 to 60)
            )
        )
        // Falls back cleanly when empty or null
        assertEquals(null, BarcodeScannerEngine.selectOptimalTargetFpsRange(emptyList()))
        assertEquals(null, BarcodeScannerEngine.selectOptimalTargetFpsRange(null))
    }

    @Test
    fun sensorCropRectMapsCenteredRoiAcrossAllRotationsWithEvenAlignment() {
        val roi = BarcodeScannerEngine.DEFAULT_CENTERED_ROI
        for (rotation in listOf(0, 90, 180, 270)) {
            val crop = BarcodeScannerEngine.computeSensorCropRect(
                sensorWidth = 1280,
                sensorHeight = 720,
                rotationDegrees = rotation,
                roi = roi
            )
            assertEquals("Even left for rot=$rotation", 0, crop.left % 2)
            assertEquals("Even top for rot=$rotation", 0, crop.top % 2)
            assertEquals("Even width for rot=$rotation", 0, crop.width % 2)
            assertEquals("Even height for rot=$rotation", 0, crop.height % 2)
            assertTrue("In bounds right for rot=$rotation", crop.right <= 1280)
            assertTrue("In bounds bottom for rot=$rotation", crop.bottom <= 720)
            assertTrue("Positive crop size for rot=$rotation", crop.width > 100 && crop.height > 100)
        }

        // At 0 degrees, width ~ 78% of 1280 (~998) and height ~ 42% of 720 (~302)
        val rot0 = BarcodeScannerEngine.computeSensorCropRect(1280, 720, 0, roi)
        assertTrue(rot0.width in 990..1010)
        assertTrue(rot0.height in 296..312)

        // At 90 degrees, sensor X maps to upright Y (42% of 1280 ~ 538), sensor Y maps to upright X (78% of 720 ~ 562)
        val rot90 = BarcodeScannerEngine.computeSensorCropRect(1280, 720, 90, roi)
        assertTrue(rot90.width in 530..548)
        assertTrue(rot90.height in 554..570)
    }

    @Test
    fun croppedNv21ExtractorProducesValidCroppedPlaneAndBoundingBoxFilterWorks() {
        val sensorW = 16
        val sensorH = 16
        val yBytes = ByteArray(sensorW * sensorH) { i -> (i % 250).toByte() }
        val uBytes = ByteArray((sensorW / 2) * (sensorH / 2)) { 0x44.toByte() }
        val vBytes = ByteArray((sensorW / 2) * (sensorH / 2)) { 0x77.toByte() }

        val crop = PixelCropRect(left = 4, top = 4, width = 8, height = 8)
        val nv21 = BarcodeScannerEngine.extractCroppedNv21Bytes(
            yBuffer = ByteBuffer.wrap(yBytes),
            yRowStride = sensorW,
            yPixelStride = 1,
            uBuffer = ByteBuffer.wrap(uBytes),
            uRowStride = sensorW / 2,
            uPixelStride = 1,
            vBuffer = ByteBuffer.wrap(vBytes),
            vRowStride = sensorW / 2,
            vPixelStride = 1,
            crop = crop
        )
        assertNotNull(nv21)
        assertEquals(8 * 8 * 3 / 2, nv21!!.size)
        // First pixel of crop is sensor (x=4, y=4) -> index 4*16+4 = 68
        assertEquals(68.toByte(), nv21[0])
        // First UV pair in NV21 is V (0x77) followed by U (0x44)
        assertEquals(0x77.toByte(), nv21[64])
        assertEquals(0x44.toByte(), nv21[65])

        // Centered ROI bounding box filter
        assertTrue(BarcodeScannerEngine.isBoundingBoxInsideRoi(400, 300, 600, 420, 1000, 720))
        assertFalse(BarcodeScannerEngine.isBoundingBoxInsideRoi(10, 10, 80, 60, 1000, 720))
        assertFalse(BarcodeScannerEngine.isBoundingBoxInsideRoi(400, 620, 600, 700, 1000, 720))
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
    fun debouncerIgnoresSameBarcodeFor1200MsAndAcceptsDifferentBarcodeImmediately() {
        assertEquals(1200L, BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS)
        val debouncer = ScanDebouncer(sameCodeCooldownMs = BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS)

        // First scan accepted
        assertTrue(debouncer.shouldAccept("8901234567890", 1000L))
        // Same barcode ignored at 100 ms and 1199 ms
        assertFalse(debouncer.shouldAccept("8901234567890", 1100L))
        assertFalse(debouncer.shouldAccept("8901234567890", 2199L))
        // Same barcode accepted again at 1200 ms
        assertTrue(debouncer.shouldAccept("8901234567890", 2200L))

        // Different barcode accepted IMMEDIATELY (even 0 ms later)
        assertTrue(debouncer.shouldAccept("8909876543210", 2200L))
        // And returning to first barcode immediately is also accepted
        assertTrue(debouncer.shouldAccept("8901234567890", 2201L))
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
    fun lensFocusCapabilityMinDistanceAndCloseUpZoomWorkAcrossPhoneAndTabletHardware() {
        // Standard tablet camera: 6.5 diopters (~15.4 cm physical -> 19 cm practical)
        assertEquals(19, BarcodeScannerEngine.resolveMinFocusDistanceCm(6.5f))
        // Close-focus phone camera: 10 diopters (10 cm physical -> 13 cm practical)
        assertEquals(13, BarcodeScannerEngine.resolveMinFocusDistanceCm(10.0f))
        // Fixed-focus camera (0 diopters) or unknown (null/NaN/negative) -> null
        assertEquals(null, BarcodeScannerEngine.resolveMinFocusDistanceCm(0f))
        assertEquals(null, BarcodeScannerEngine.resolveMinFocusDistanceCm(null))
        assertEquals(null, BarcodeScannerEngine.resolveMinFocusDistanceCm(-2f))

        // Autofocus capability detection
        assertFalse(
            BarcodeScannerEngine.isAutofocusCapable(
                availableAfModes = intArrayOf(BarcodeScannerEngine.AF_MODE_OFF),
                minFocusDiopters = 0f
            )
        )
        assertFalse(
            BarcodeScannerEngine.isAutofocusCapable(
                availableAfModes = intArrayOf(BarcodeScannerEngine.AF_MODE_CONTINUOUS_PICTURE),
                minFocusDiopters = 0f
            )
        )
        assertTrue(
            BarcodeScannerEngine.isAutofocusCapable(
                availableAfModes = intArrayOf(
                    BarcodeScannerEngine.AF_MODE_OFF,
                    BarcodeScannerEngine.AF_MODE_AUTO,
                    BarcodeScannerEngine.AF_MODE_MACRO,
                    BarcodeScannerEngine.AF_MODE_CONTINUOUS_PICTURE
                ),
                minFocusDiopters = 8.0f
            )
        )

        // Preferred continuous AF mode never chooses one-shot MACRO
        assertEquals(
            BarcodeScannerEngine.AF_MODE_CONTINUOUS_PICTURE,
            BarcodeScannerEngine.selectPreferredContinuousAfMode(
                intArrayOf(
                    BarcodeScannerEngine.AF_MODE_MACRO,
                    BarcodeScannerEngine.AF_MODE_CONTINUOUS_VIDEO,
                    BarcodeScannerEngine.AF_MODE_CONTINUOUS_PICTURE
                )
            )
        )
        assertEquals(
            BarcodeScannerEngine.AF_MODE_CONTINUOUS_VIDEO,
            BarcodeScannerEngine.selectPreferredContinuousAfMode(
                intArrayOf(
                    BarcodeScannerEngine.AF_MODE_MACRO,
                    BarcodeScannerEngine.AF_MODE_CONTINUOUS_VIDEO
                )
            )
        )
        assertEquals(
            null,
            BarcodeScannerEngine.selectPreferredContinuousAfMode(
                intArrayOf(BarcodeScannerEngine.AF_MODE_OFF, BarcodeScannerEngine.AF_MODE_MACRO)
            )
        )

        // Close-up zoom uses 1.8x on longer-focus tablets and 1.6x on standard cameras, clamped cleanly
        assertEquals(1.8f, BarcodeScannerEngine.computeCloseUpZoomRatio(1.0f, 3.0f, 19), 0.001f)
        assertEquals(1.6f, BarcodeScannerEngine.computeCloseUpZoomRatio(1.0f, 3.0f, 12), 0.001f)
        assertEquals(1.5f, BarcodeScannerEngine.computeCloseUpZoomRatio(1.0f, 1.5f, 19), 0.001f)

        // Hardware-calibrated distance label
        assertEquals(
            "19–26 cm",
            BarcodeScannerEngine.formatRecommendedDistanceRange(19, isCloseUpMode = true, isFixedFocus = false, isBn = false)
        )
        assertEquals(
            "20–26 cm",
            BarcodeScannerEngine.formatRecommendedDistanceRange(null, isCloseUpMode = false, isFixedFocus = true, isBn = false)
        )
    }

    @Test
    fun centerSharpnessDistinguishesCrispBarcodeStripesFromBlurryFrame() {
        val w = 120
        val h = 120
        val blurry = ByteArray(w * h) { 128.toByte() }
        val sharpBarcode = ByteArray(w * h) { idx ->
            val x = idx % w
            // High-contrast vertical stripes (like an in-focus barcode)
            if ((x / 4) % 2 == 0) 20.toByte() else 235.toByte()
        }

        val blurryScore = BarcodeScannerEngine.computeCenterSharpness(blurry, w, h, step = 4)
        val sharpScore = BarcodeScannerEngine.computeCenterSharpness(sharpBarcode, w, h, step = 4)

        assertTrue("Expected blurry score < 1.0, was $blurryScore", blurryScore < 1.0)
        assertTrue(
            "Expected sharp barcode score > threshold (${BarcodeScannerEngine.BLUR_SHARPNESS_THRESHOLD}), was $sharpScore",
            sharpScore > BarcodeScannerEngine.BLUR_SHARPNESS_THRESHOLD * 4.0
        )
    }

    @Test
    fun focusStallDetectorNudgesOnSustainedBlurRespectsCooldownAndStopsHuntingOnStaticScene() {
        val detector = FocusStallDetector(
            blurSharpnessThreshold = 8.5,
            confirmBlurryFrames = 3,
            nudgeCooldownMs = 3500L,
            postDecodeGraceMs = 1800L,
            manualInteractionGraceMs = 2800L,
            maxConsecutiveNudgesWithoutSceneChange = 2,
            sceneChangeLumaDelta = 10.0
        )

        // Sharp frames never trigger a nudge
        assertFalse(detector.onSample(sharpness = 22.0, averageLuma = 120.0, nowMs = 1000L))
        assertFalse(detector.onSample(sharpness = 18.0, averageLuma = 120.0, nowMs = 1350L))

        // 3 consecutive blurry frames trigger the 1st gentle AF nudge
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 120.0, nowMs = 2000L))
        assertFalse(detector.onSample(sharpness = 3.5, averageLuma = 120.0, nowMs = 2350L))
        assertTrue(detector.onSample(sharpness = 3.2, averageLuma = 120.0, nowMs = 2700L))

        // Cooldown suppresses nudges for 3500 ms
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 120.0, nowMs = 3100L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 120.0, nowMs = 3500L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 120.0, nowMs = 3900L))

        // After cooldown expires, 2nd nudge fires
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 120.0, nowMs = 6300L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 120.0, nowMs = 6650L))
        assertTrue(detector.onSample(sharpness = 3.0, averageLuma = 120.0, nowMs = 7000L))

        // Unchanged blank scene stops hunting after maxConsecutiveNudgesWithoutSceneChange (2)
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 121.0, nowMs = 11000L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 121.0, nowMs = 11350L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 121.0, nowMs = 11700L))

        // When a new product enters the scene (luma changes >= 10), watchdog re-arms and nudges cleanly
        assertFalse(detector.onSample(sharpness = 4.0, averageLuma = 155.0, nowMs = 12100L))
        assertFalse(detector.onSample(sharpness = 4.0, averageLuma = 155.0, nowMs = 12450L))
        assertTrue(detector.onSample(sharpness = 4.0, averageLuma = 155.0, nowMs = 12800L))

        // Manual tap-to-focus grants grace window
        detector.onManualFocusOrModeChange(13000L)
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 155.0, nowMs = 13500L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 155.0, nowMs = 14000L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 155.0, nowMs = 14500L))

        // Barcode decode grants grace window
        detector.onBarcodeDecoded(16000L)
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 155.0, nowMs = 16400L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 155.0, nowMs = 16800L))
        assertFalse(detector.onSample(sharpness = 3.0, averageLuma = 155.0, nowMs = 17200L))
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
}
