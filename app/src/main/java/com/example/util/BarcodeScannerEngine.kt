package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.data.model.Product
import com.example.ui.model.CartItem
import com.example.ui.screens.StorePreferences
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

data class ScannerSettings(
    val beepEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true,
    val continuousModeEnabled: Boolean = true,
    val defaultTorchEnabled: Boolean = false,
    val externalScannerEnabled: Boolean = true
) {
    companion object {
        fun load(context: Context): ScannerSettings = ScannerSettings(
            beepEnabled = StorePreferences.isScannerBeepEnabled(context),
            vibrateEnabled = StorePreferences.isScannerVibrateEnabled(context),
            continuousModeEnabled = StorePreferences.isScannerContinuousModeEnabled(context),
            defaultTorchEnabled = StorePreferences.isScannerDefaultTorchEnabled(context),
            externalScannerEnabled = StorePreferences.isExternalScannerEnabled(context)
        )
    }
}

data class NormalizedScanRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

data class DecodedBarcodeResult(
    val rawValue: String,
    val format: Int,
    val formatName: String,
    val decodeTimeMs: Long = 0L
)

data class ScannerTelemetry(
    val analysisWidth: Int = 0,
    val analysisHeight: Int = 0,
    val fps: Float = 0f,
    val decodeTimeMs: Long? = null,
    val lastRawValue: String = "",
    val lastFormatName: String = "",
    val rotationDegrees: Int = 0
)

sealed class PosScanResolution {
    data class AddedToCart(
        val barcode: String,
        val product: Product,
        val displayName: String,
        val cartItem: CartItem,
        val priceText: String,
        val totalCartItems: Int,
        val cartTotal: Double
    ) : PosScanResolution()

    data class OutOfStock(
        val barcode: String,
        val product: Product,
        val displayName: String,
        val availableText: String
    ) : PosScanResolution()

    data class NotFound(
        val barcode: String
    ) : PosScanResolution()
}

/**
 * Core 1D barcode scanner engine:
 * - ML Kit 1D retail/logistics formats ONLY (no QR or any 2D format)
 * - 1500 ms same-barcode debounce
 * - Full-frame rotation-aware decoding
 * - POS catalog lookup, cart resolution, and haptic/audio feedback
 */
object BarcodeScannerEngine {

    const val SAME_BARCODE_DEBOUNCE_MS = 1500L
    const val MIN_ABSENT_GAP_MS = 450L
    const val TARGET_ANALYSIS_WIDTH = 1280
    const val TARGET_ANALYSIS_HEIGHT = 720

    const val LOW_LIGHT_ENTER_LUMA = 52.0
    const val LOW_LIGHT_EXIT_LUMA = 68.0
    const val LOW_LIGHT_CONFIRM_FRAMES = 3

    /**
     * Supported 1D barcode formats ONLY (no QR or any 2D format).
     */
    val SUPPORTED_MLKIT_FORMATS: IntArray = intArrayOf(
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

    /**
     * Centered visual viewfinder frame (used only to draw the UI reticle; decoding runs full-frame).
     */
    val DEFAULT_CENTERED_ROI = NormalizedScanRect(
        left = 0.11f,
        top = 0.29f,
        right = 0.89f,
        bottom = 0.71f
    )

    fun isSupportedFormat(format: Int): Boolean = format in SUPPORTED_MLKIT_FORMATS

    fun buildScannerOptions(): BarcodeScannerOptions =
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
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
            .build()

    fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_EAN_8 -> "EAN-8"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_UPC_E -> "UPC-E"
        Barcode.FORMAT_CODE_128 -> "Code 128"
        Barcode.FORMAT_CODE_39 -> "Code 39"
        Barcode.FORMAT_CODE_93 -> "Code 93"
        Barcode.FORMAT_CODABAR -> "Codabar"
        Barcode.FORMAT_ITF -> "ITF"
        else -> "Unknown ($format)"
    }

    /**
     * Filters decoded barcode candidates so ONLY supported 1D formats with non-blank raw values
     * are accepted. QR codes and all 2D formats are strictly ignored.
     */
    fun selectSupportedBarcode(
        candidates: List<Pair<String?, Int>>,
        decodeTimeMs: Long = 0L
    ): DecodedBarcodeResult? {
        for ((raw, format) in candidates) {
            val trimmed = raw?.trim()
            if (!trimmed.isNullOrBlank() && isSupportedFormat(format)) {
                return DecodedBarcodeResult(
                    rawValue = trimmed,
                    format = format,
                    formatName = formatName(format),
                    decodeTimeMs = decodeTimeMs
                )
            }
        }
        return null
    }

    /**
     * Produces a canonical duplicate-suppression key so equivalent encodings of the same physical
     * barcode (specifically 12-digit UPC-A and its leading-zero 13-digit EAN-13 representation)
     * cannot trigger a double scan across consecutive frames.
     */
    fun canonicalBarcodeKey(rawValue: String, format: Int): String {
        val clean = rawValue.trim()
        if (clean.isEmpty()) return ""
        if (format == Barcode.FORMAT_EAN_13 &&
            clean.length == 13 &&
            clean[0] == '0' &&
            clean.all { it.isDigit() }
        ) {
            return "UPC_EAN:${clean.substring(1)}"
        }
        if (format == Barcode.FORMAT_UPC_A &&
            clean.length == 12 &&
            clean.all { it.isDigit() }
        ) {
            return "UPC_EAN:$clean"
        }
        return clean
    }

    /**
     * Normalizes CameraX `imageInfo.rotationDegrees` into a valid ML Kit rotation value
     * (0, 90, 180, or 270).
     */
    fun normalizeRotationDegrees(rotationDegrees: Int): Int {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        return when (normalized) {
            0, 90, 180, 270 -> normalized
            else -> (((normalized + 45) / 90) * 90) % 360
        }
    }

    /**
     * Computes fast subsampled average luma (0..255) from a Y-plane ByteArray.
     */
    fun computeAverageLuma(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        step: Int = 8
    ): Double {
        if (width <= 0 || height <= 0 || yBytes.size < width * height) return 128.0
        val safeStep = step.coerceAtLeast(1)
        var sum = 0L
        var count = 0L
        var y = 0
        while (y < height) {
            val rowOffset = y * width
            var x = 0
            while (x < width) {
                sum += (yBytes[rowOffset + x].toInt() and 0xFF)
                count++
                x += safeStep
            }
            y += safeStep
        }
        return if (count > 0L) sum.toDouble() / count.toDouble() else 128.0
    }

    /**
     * Computes fast subsampled average luma directly from a Y-plane ByteBuffer.
     */
    fun computeAverageLuma(
        yBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        step: Int = 12
    ): Double {
        if (width <= 0 || height <= 0) return 128.0
        val dup = yBuffer.duplicate()
        val limit = dup.limit()
        val safeStep = step.coerceAtLeast(1)
        var sum = 0L
        var count = 0L
        var y = 0
        while (y < height) {
            val rowBase = y * rowStride
            var x = 0
            while (x < width) {
                val idx = rowBase + x * pixelStride
                if (idx in 0 until limit) {
                    sum += (dup.get(idx).toInt() and 0xFF)
                    count++
                }
                x += safeStep
            }
            y += safeStep
        }
        return if (count > 0L) sum.toDouble() / count.toDouble() else 128.0
    }

    /**
     * Fast read-only pre-check to determine whether a scanned 1D barcode will add to cart
     * (true -> success beep) or fail/out-of-stock (false -> nack tone), allowing immediate
     * feedback before UI state mutations.
     */
    fun previewPosScanIsSuccess(
        products: List<Product>,
        cartItems: List<CartItem>,
        scannedCode: String
    ): Boolean {
        val cleanCode = scannedCode.trim()
        if (cleanCode.isEmpty()) return false
        val match = HardwareScannerManager.findProductByBarcode(products, cleanCode) ?: return false
        val product = match.product
        val resolvedUnit = if (match.variantBarcode.isBlank()) {
            PosCartLogic.resolveQuickAddUnit(product)
        } else {
            match.unitType
        }
        val addBaseUnits = PosCartLogic.toBaseMultiplier(product, resolvedUnit, match.variantBarcode)
        val existingBaseUnits = cartItems
            .asSequence()
            .filter { it.product.id == product.id && !PosCartLogic.isFreeGiftLine(it) }
            .sumOf { it.quantity * PosCartLogic.toBaseMultiplier(product, it.unitType, it.variantBarcode) }
        val availableStock = product.currentStock.coerceAtLeast(0.0)
        return availableStock > 1e-6 && (existingBaseUnits + addBaseUnits) <= availableStock + 1e-6
    }

    /**
     * Resolves a scanned product barcode in POS mode:
     * - Checks exact product barcode (primary, variant, or bulk pack barcode).
     * - Blocks out-of-stock products without adding them to the cart.
     * - Adds +1 of the matched unit (or pack/box variant unit) using existing PosCartLogic.
     */
    fun resolveAndAddPosScan(
        products: List<Product>,
        cartItems: MutableList<CartItem>,
        scannedBarcode: String,
        isGlobalWholesaleMode: Boolean,
        isBn: Boolean
    ): PosScanResolution {
        val cleanCode = scannedBarcode.trim()
        if (cleanCode.isEmpty()) return PosScanResolution.NotFound("")

        val match = HardwareScannerManager.findProductByBarcode(products, cleanCode)
            ?: return PosScanResolution.NotFound(cleanCode)

        val product = match.product
        val displayName = if (isBn && product.nameBn.isNotBlank()) {
            product.nameBn
        } else {
            product.nameEn.ifBlank { product.nameBn }
        }

        val resolvedUnit = if (match.variantBarcode.isBlank()) {
            PosCartLogic.resolveQuickAddUnit(product)
        } else {
            match.unitType
        }

        val addBaseUnits = PosCartLogic.toBaseMultiplier(product, resolvedUnit, match.variantBarcode)
        val existingBaseUnits = cartItems
            .asSequence()
            .filter { it.product.id == product.id && !PosCartLogic.isFreeGiftLine(it) }
            .sumOf { it.quantity * PosCartLogic.toBaseMultiplier(product, it.unitType, it.variantBarcode) }
        val availableStock = product.currentStock.coerceAtLeast(0.0)

        if (availableStock <= 1e-6 || (existingBaseUnits + addBaseUnits) > availableStock + 1e-6) {
            val baseUnit = product.unitType.ifBlank { "piece" }
            val availText = "${PosCartLogic.formatCleanNumber(availableStock)} $baseUnit"
            return PosScanResolution.OutOfStock(
                barcode = cleanCode,
                product = product,
                displayName = displayName,
                availableText = availText
            )
        }

        val updatedItem = PosCartLogic.addOrMergeItem(
            cartItems = cartItems,
            product = product,
            unitType = resolvedUnit,
            quantity = 1.0,
            variantUnitPrice = if (match.variantBarcode.isNotBlank()) match.unitPrice else null,
            costPriceOverride = match.costPrice,
            mrpOverride = match.mrp,
            variantBarcode = match.variantBarcode,
            isGlobalWholesaleMode = isGlobalWholesaleMode
        )
        val cartTotal = BillDiscountCalculator.round2(cartItems.sumOf { it.subtotal })

        return PosScanResolution.AddedToCart(
            barcode = match.variantBarcode.ifBlank { product.barcode.ifBlank { cleanCode } },
            product = product,
            displayName = displayName,
            cartItem = updatedItem,
            priceText = "₹${String.format(Locale.US, "%.2f", updatedItem.unitPrice)}/${updatedItem.unitType}",
            totalCartItems = cartItems.size,
            cartTotal = cartTotal
        )
    }

    /**
     * Plays scanner beep and/or short haptic vibration respecting user Scanner Settings.
     */
    fun playFeedback(
        context: Context,
        toneGenerator: ToneGenerator?,
        isSuccess: Boolean,
        beepEnabled: Boolean = StorePreferences.isScannerBeepEnabled(context),
        vibrateEnabled: Boolean = StorePreferences.isScannerVibrateEnabled(context)
    ) {
        if (beepEnabled) {
            try {
                if (isSuccess) {
                    toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
                } else {
                    toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 200)
                }
            } catch (_: Exception) {
                // Ignore audio errors
            }
        }
        if (vibrateEnabled) {
            vibrateShort(context, durationMs = if (isSuccess) 75L else 160L)
        }
    }

    fun vibrateShort(context: Context, durationMs: Long = 75L) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs)
                }
            }
        } catch (_: Exception) {
            // Ignore vibration errors
        }
    }
}

/**
 * Full-frame ML Kit barcode analyzer matching the classic POS scanner:
 * - Decodes FULL camera frame using `imageInfo.rotationDegrees` (no ROI cropping)
 * - Accepts ONLY 1D formats (EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, Codabar, ITF)
 * - Ignores the same barcode for 1500 ms
 */
class BarcodeAnalyzer(
    private val scanner: BarcodeScanner? = null,
    private val callbackExecutor: Executor,
    private val debouncer: ScanDebouncer = ScanDebouncer(BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS),
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val isActive: () -> Boolean = { true },
    private val onLowLightChanged: ((Boolean) -> Unit)? = null,
    private val onInFlightStarted: (() -> Unit)? = null,
    private val onInFlightFinished: (() -> Unit)? = null,
    private val onTelemetry: ((ScannerTelemetry) -> Unit)? = null,
    private val onBarcodeDecoded: (DecodedBarcodeResult) -> Unit
) : ImageAnalysis.Analyzer {

    private val activeScanner: BarcodeScanner by lazy {
        scanner ?: BarcodeScanning.getClient(BarcodeScannerEngine.buildScannerOptions())
    }

    private val frameGuard = ContinuousFrameGuard(
        sameCodeCooldownMs = BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS,
        minAbsentGapMs = BarcodeScannerEngine.MIN_ABSENT_GAP_MS
    )
    private val isFrameInFlight = AtomicBoolean(false)
    private val lowLightDetector = LowLightDetector()
    private var lastLowLight: Boolean = false
    private var lastLumaCheckMs: Long = 0L
    private var fpsWindowStartMs: Long = 0L
    private var fpsFrameCount: Int = 0
    @Volatile private var currentFps: Float = 0f
    @Volatile private var lastRawValue: String = ""
    @Volatile private var lastFormatName: String = ""
    @Volatile private var lastDecodeTimeMs: Long? = null

    fun resetSessionState() {
        isFrameInFlight.set(false)
        debouncer.reset()
        frameGuard.reset()
        lowLightDetector.reset()
        lastLowLight = false
        lastLumaCheckMs = 0L
        fpsWindowStartMs = 0L
        fpsFrameCount = 0
        currentFps = 0f
        lastRawValue = ""
        lastFormatName = ""
        lastDecodeTimeMs = null
    }

    /**
     * Pure-JVM helper to process decoded `(rawValue, format)` candidates through format filtering
     * and 1500 ms duplicate suppression.
     */
    fun filterAndAcceptCandidates(
        candidates: List<Pair<String?, Int>>,
        decodeTimeMs: Long = 0L
    ): DecodedBarcodeResult? {
        val result = BarcodeScannerEngine.selectSupportedBarcode(
            candidates = candidates,
            decodeTimeMs = decodeTimeMs
        ) ?: return null
        if (!debouncer.shouldAccept(result.rawValue, wallClockMs())) {
            return null
        }
        return result
    }

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(imageProxy: ImageProxy) {
        val proxyClosed = AtomicBoolean(false)
        fun closeProxyOnce() {
            if (proxyClosed.compareAndSet(false, true)) {
                try {
                    imageProxy.close()
                } catch (t: Throwable) {
                    Log.e("ScannerClose", "Error closing ImageProxy", t)
                }
            }
        }

        if (!isActive()) {
            closeProxyOnce()
            return
        }

        if (!isFrameInFlight.compareAndSet(false, true)) {
            closeProxyOnce()
            return
        }

        fun releaseInFlightSlot() {
            isFrameInFlight.set(false)
            closeProxyOnce()
        }

        try {
            val nowWall = wallClockMs()
            val nowElapsed = elapsedClockMs()
            val frameWidth = imageProxy.width
            val frameHeight = imageProxy.height
            val rotationDegrees = BarcodeScannerEngine.normalizeRotationDegrees(
                imageProxy.imageInfo.rotationDegrees
            )

            // FPS measurement
            if (fpsWindowStartMs == 0L) {
                fpsWindowStartMs = nowElapsed
            }
            fpsFrameCount++
            val fpsElapsed = nowElapsed - fpsWindowStartMs
            if (fpsElapsed >= 500L) {
                currentFps = (fpsFrameCount * 1000f) / fpsElapsed.toFloat()
                fpsWindowStartMs = nowElapsed
                fpsFrameCount = 0
            }

            // Optional low-light luma sampling for flashlight suggestion
            if (onLowLightChanged != null && nowWall - lastLumaCheckMs >= 350L && imageProxy.planes.isNotEmpty()) {
                lastLumaCheckMs = nowWall
                val yPlane = imageProxy.planes[0]
                val avgLuma = BarcodeScannerEngine.computeAverageLuma(
                    yBuffer = yPlane.buffer,
                    width = frameWidth,
                    height = frameHeight,
                    rowStride = yPlane.rowStride,
                    pixelStride = yPlane.pixelStride
                )
                val dark = lowLightDetector.onSample(avgLuma)
                if (dark != lastLowLight && isActive()) {
                    lastLowLight = dark
                    callbackExecutor.execute {
                        if (isActive()) {
                            onLowLightChanged.invoke(dark)
                        }
                    }
                }
            }

            val mediaImage = imageProxy.image
            if (mediaImage == null || !isActive()) {
                releaseInFlightSlot()
                return
            }

            // Full-frame InputImage with imageInfo.rotationDegrees (no cropping)
            val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)
            val decodeStartElapsed = elapsedClockMs()

            onInFlightStarted?.invoke()
            if (!isActive()) {
                releaseInFlightSlot()
                onInFlightFinished?.invoke()
                return
            }

            activeScanner.process(inputImage)
                .addOnSuccessListener(callbackExecutor) { barcodes ->
                    if (!isActive()) return@addOnSuccessListener
                    val completionElapsed = elapsedClockMs()
                    val decodeElapsed = (completionElapsed - decodeStartElapsed).coerceAtLeast(0L)
                    lastDecodeTimeMs = decodeElapsed
                    val candidates = barcodes.map { it.rawValue to it.format }
                    val accepted = frameGuard.processFrame(
                        candidates = candidates,
                        nowElapsedMs = completionElapsed,
                        decodeTimeMs = decodeElapsed
                    )
                    if (accepted != null) {
                        lastRawValue = accepted.rawValue
                        lastFormatName = accepted.formatName
                        onBarcodeDecoded(accepted)
                    }
                    onTelemetry?.invoke(
                        ScannerTelemetry(
                            analysisWidth = frameWidth,
                            analysisHeight = frameHeight,
                            fps = currentFps,
                            decodeTimeMs = decodeElapsed,
                            lastRawValue = lastRawValue,
                            lastFormatName = lastFormatName,
                            rotationDegrees = rotationDegrees
                        )
                    )
                }
                .addOnFailureListener(callbackExecutor) { e ->
                    if (isActive()) {
                        Log.e("BarcodeAnalyzer", "ML Kit barcode process failed", e)
                    }
                }
                .addOnCompleteListener(callbackExecutor) {
                    releaseInFlightSlot()
                    onInFlightFinished?.invoke()
                }
        } catch (t: Throwable) {
            Log.e("BarcodeAnalyzer", "Analyzer frame error", t)
            releaseInFlightSlot()
        }
    }
}

/**
 * Per-code continuous-frame anti-double-scan guard for live camera streams:
 * 1) Filters strictly to supported 1D formats (ignores QR & all 2D formats).
 * 2) Tracks cooldown & frame presence independently per canonical barcode key (`UPC-A` <-> `0`-prefixed
 *    `EAN-13`), so spurious 1-frame noise or another barcode in view never resets an active cooldown.
 * 3) Requires BOTH [sameCodeCooldownMs] (1500 ms) AND an absent gap >= [minAbsentGapMs] (450 ms)
 *    before the exact same barcode can fire again, eliminating stationary double-scans while allowing
 *    different barcodes to scan immediately with zero delay.
 */
class ContinuousFrameGuard(
    private val sameCodeCooldownMs: Long = BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS,
    private val minAbsentGapMs: Long = BarcodeScannerEngine.MIN_ABSENT_GAP_MS
) {
    private data class CodeTrackState(
        var lastSeenAtMs: Long,
        var lastAcceptedAtMs: Long,
        var hasLeftFrameSinceAccept: Boolean
    )

    private val tracked = HashMap<String, CodeTrackState>()

    @Synchronized
    fun processFrame(
        candidates: List<Pair<String?, Int>>,
        nowElapsedMs: Long,
        decodeTimeMs: Long = 0L
    ): DecodedBarcodeResult? {
        if (candidates.isEmpty()) return null

        val validCandidates = ArrayList<Pair<String, DecodedBarcodeResult>>(candidates.size)
        val seenKeysThisFrame = HashSet<String>(candidates.size)

        for ((raw, format) in candidates) {
            val trimmed = raw?.trim()
            if (trimmed.isNullOrBlank() || !BarcodeScannerEngine.isSupportedFormat(format)) {
                continue
            }
            val key = BarcodeScannerEngine.canonicalBarcodeKey(trimmed, format)
            if (key.isEmpty()) continue

            if (seenKeysThisFrame.add(key)) {
                val existing = tracked[key]
                if (existing != null) {
                    if ((nowElapsedMs - existing.lastSeenAtMs) >= minAbsentGapMs) {
                        existing.hasLeftFrameSinceAccept = true
                    }
                    existing.lastSeenAtMs = nowElapsedMs
                }
            }

            validCandidates.add(
                key to DecodedBarcodeResult(
                    rawValue = trimmed,
                    format = format,
                    formatName = BarcodeScannerEngine.formatName(format),
                    decodeTimeMs = decodeTimeMs
                )
            )
        }

        if (validCandidates.isEmpty()) return null

        // Prune stale entries older than 30s if map grows
        if (tracked.size > 64) {
            val cutoff = nowElapsedMs - 30_000L
            tracked.entries.removeAll { it.value.lastSeenAtMs < cutoff }
        }

        for ((key, result) in validCandidates) {
            val existing = tracked[key]
            if (existing == null) {
                tracked[key] = CodeTrackState(
                    lastSeenAtMs = nowElapsedMs,
                    lastAcceptedAtMs = nowElapsedMs,
                    hasLeftFrameSinceAccept = false
                )
                return result
            }
            val cooldownPassed = (nowElapsedMs - existing.lastAcceptedAtMs) >= sameCodeCooldownMs
            if (cooldownPassed && existing.hasLeftFrameSinceAccept) {
                existing.lastAcceptedAtMs = nowElapsedMs
                existing.hasLeftFrameSinceAccept = false
                return result
            }
        }

        return null
    }

    @Synchronized
    fun reset() {
        tracked.clear()
    }
}

/**
 * Debouncer for continuous POS scanning:
 * - Ignores the SAME barcode for [sameCodeCooldownMs] (1500 ms).
 * - Accepts any DIFFERENT barcode immediately with zero artificial delay.
 */
class ScanDebouncer(
    private val sameCodeCooldownMs: Long = BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS
) {
    private var lastCode: String = ""
    private var lastAcceptedAtMs: Long = 0L

    @Synchronized
    fun shouldAccept(code: String, nowMs: Long): Boolean {
        val clean = code.trim()
        if (clean.isEmpty()) return false
        if (clean == lastCode && (nowMs - lastAcceptedAtMs) < sameCodeCooldownMs) {
            return false
        }
        lastCode = clean
        lastAcceptedAtMs = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        lastCode = ""
        lastAcceptedAtMs = 0L
    }
}

/**
 * Hysteresis detector for low-light conditions so the flashlight hint does not flicker.
 */
class LowLightDetector(
    private val enterThreshold: Double = BarcodeScannerEngine.LOW_LIGHT_ENTER_LUMA,
    private val exitThreshold: Double = BarcodeScannerEngine.LOW_LIGHT_EXIT_LUMA,
    private val confirmFrames: Int = BarcodeScannerEngine.LOW_LIGHT_CONFIRM_FRAMES
) {
    private var consecutiveDarkFrames = 0
    var isLowLight: Boolean = false
        private set

    fun onSample(averageLuma: Double): Boolean {
        if (!isLowLight) {
            if (averageLuma < enterThreshold) {
                consecutiveDarkFrames++
                if (consecutiveDarkFrames >= confirmFrames) {
                    isLowLight = true
                }
            } else {
                consecutiveDarkFrames = 0
            }
        } else {
            if (averageLuma > exitThreshold) {
                isLowLight = false
                consecutiveDarkFrames = 0
            }
        }
        return isLowLight
    }

    fun reset() {
        consecutiveDarkFrames = 0
        isLowLight = false
    }
}

/**
 * Filters and ranks POS catalog search results so an exact barcode match (primary or variant)
 * always appears first, followed by barcode matches, then BN/EN name and price matches sorted
 * by most sold first.
 */
object PosSearchHelper {

    const val CATEGORY_FREQUENT = "Frequent"
    const val CATEGORY_PINNED = "Pinned"
    const val CATEGORY_ALL = "All Items"

    fun filterAndRankProducts(
        products: List<Product>,
        searchQuery: String,
        selectedCategory: String,
        pinnedProductIds: Set<String> = emptySet(),
        soldQtyByProductId: Map<String, Double> = emptyMap()
    ): List<Product> {
        val query = searchQuery.trim()
        val categoryFiltered = when {
            selectedCategory.equals(CATEGORY_PINNED, ignoreCase = true) -> {
                products.filter { it.id in pinnedProductIds }
            }
            selectedCategory.equals(CATEGORY_FREQUENT, ignoreCase = true) -> {
                val hasSalesData = soldQtyByProductId.values.any { it > 0.0 }
                if (hasSalesData) {
                    products
                        .filter { (soldQtyByProductId[it.id] ?: 0.0) > 0.0 }
                        .sortedByDescending { soldQtyByProductId[it.keyOrId] ?: 0.0 }
                } else {
                    products
                }
            }
            selectedCategory.equals(CATEGORY_ALL, ignoreCase = true) -> products
            else -> products.filter { it.category.equals(selectedCategory, ignoreCase = true) }
        }
        if (query.isEmpty()) return categoryFiltered

        val numericQuery = parseNumericPriceQuery(query)
        return categoryFiltered
            .mapIndexedNotNull { index, product ->
                val rank = computeMatchRank(product, query, numericQuery) ?: return@mapIndexedNotNull null
                val soldQty = soldQtyByProductId[product.id] ?: 0.0
                SearchScoredProduct(
                    rank = rank,
                    soldQty = soldQty,
                    originalIndex = index,
                    product = product
                )
            }
            .sortedWith(
                compareBy<SearchScoredProduct> { it.rank }
                    .thenByDescending { it.soldQty }
                    .thenBy { it.originalIndex }
            )
            .map { it.product }
    }

    private val Product.keyOrId: String get() = id

    private data class SearchScoredProduct(
        val rank: Int,
        val soldQty: Double,
        val originalIndex: Int,
        val product: Product
    )

    internal fun parseNumericPriceQuery(query: String): Double? {
        val stripped = query
            .trim()
            .removePrefix("₹")
            .removePrefix("Rs.")
            .removePrefix("Rs")
            .removePrefix("rs.")
            .removePrefix("rs")
            .trim()
        if (stripped.isEmpty()) return null
        val parsed = stripped.toDoubleOrNull() ?: return null
        return parsed.takeIf { it.isFinite() && it > 0.0 }
    }

    internal fun computeMatchRank(
        product: Product,
        query: String,
        numericPriceQuery: Double? = parseNumericPriceQuery(query)
    ): Int? {
        val primaryBarcode = product.barcode.trim()
        val parsedVariants = ProductVariantParser.parseRawJson(product.barcodeVariantsJson)
        val variantBarcodes = parsedVariants.mapNotNull { it.barcode.trim().ifBlank { null } }

        // Rank 0: exact primary or variant barcode match
        if (primaryBarcode.equals(query, ignoreCase = true) ||
            variantBarcodes.any { it.equals(query, ignoreCase = true) }
        ) {
            return 0
        }
        // Rank 1: barcode prefix match (or long barcode contains match)
        if (primaryBarcode.startsWith(query, ignoreCase = true) ||
            variantBarcodes.any { it.startsWith(query, ignoreCase = true) }
        ) {
            return 1
        }
        if (query.length >= 5 && (
                primaryBarcode.contains(query, ignoreCase = true) ||
                    variantBarcodes.any { it.contains(query, ignoreCase = true) }
                )
        ) {
            return 2
        }

        // Rank 3: BN/EN name match, price match, or short barcode contains match
        if (product.nameEn.contains(query, ignoreCase = true) ||
            product.nameBn.contains(query, ignoreCase = true)
        ) {
            return 3
        }
        if (numericPriceQuery != null && matchesProductPrice(product, parsedVariants, numericPriceQuery)) {
            return 3
        }
        if (primaryBarcode.contains(query, ignoreCase = true) ||
            variantBarcodes.any { it.contains(query, ignoreCase = true) }
        ) {
            return 3
        }
        return null
    }

    private fun matchesProductPrice(
        product: Product,
        parsedVariants: List<ProductVariantRecord>,
        targetPrice: Double
    ): Boolean {
        fun closeTo(value: Double): Boolean = value > 0.0 && kotlin.math.abs(value - targetPrice) < 1e-4
        if (closeTo(product.sellingPrice) ||
            closeTo(product.wholesalePrice) ||
            closeTo(product.boxPrice) ||
            closeTo(product.bulkPrice)
        ) {
            return true
        }
        return parsedVariants.any { closeTo(it.unitPrice) }
    }
}
