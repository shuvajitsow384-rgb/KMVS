package com.example.util

import android.content.Context
import android.graphics.ImageFormat
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.camera.core.ImageProxy
import com.example.data.model.Product
import com.example.ui.model.CartItem
import com.example.ui.screens.StorePreferences
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.google.mlkit.vision.barcode.common.Barcode
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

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

data class PixelCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
}

data class CroppedNv21Frame(
    val nv21: ByteArray,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int
)

data class DecodedBarcodeResult(
    val rawValue: String,
    val format: Int,
    val formatName: String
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
 * Pure scanner utilities: restricted ML Kit formats, centered ROI cropping,
 * low-light luminance detection, 1.5s same-code debouncing, POS scan resolution,
 * and exact-barcode-first search ranking.
 */
object BarcodeScannerEngine {

    const val SAME_BARCODE_DEBOUNCE_MS = 1200L
    const val IDLE_REFOCUS_INTERVAL_MS = 2000L
    const val GLARE_HINT_DELAY_MS = 3000L
    const val TARGET_ANALYSIS_WIDTH = 1280
    const val TARGET_ANALYSIS_HEIGHT = 720
    const val MAX_AUTO_ZOOM_RATIO = 1.8f

    const val LOW_LIGHT_ENTER_LUMA = 52.0
    const val LOW_LIGHT_EXIT_LUMA = 68.0
    const val LOW_LIGHT_CONFIRM_FRAMES = 3

    // Camera2 CameraMetadata.CONTROL_AF_MODE_* constants (kept pure-JVM safe for unit tests)
    const val AF_MODE_OFF = 0
    const val AF_MODE_AUTO = 1
    const val AF_MODE_MACRO = 2
    const val AF_MODE_CONTINUOUS_VIDEO = 3
    const val AF_MODE_CONTINUOUS_PICTURE = 4

    const val DEFAULT_CLOSE_UP_ZOOM_RATIO = 1.6f
    const val LONG_MIN_FOCUS_CLOSE_UP_ZOOM_RATIO = 1.8f
    const val MAX_CLOSE_UP_ZOOM_RATIO = 2.2f
    const val BLUR_SHARPNESS_THRESHOLD = 8.5
    const val BLUR_CONFIRM_FRAMES = 3
    const val AUTO_REFOCUS_COOLDOWN_MS = 3500L

    /**
     * Supported 1D product barcode formats only (QR and all other 2D formats are disabled).
     */
    val SUPPORTED_MLKIT_FORMATS: IntArray = intArrayOf(
        Barcode.FORMAT_EAN_13,
        Barcode.FORMAT_EAN_8,
        Barcode.FORMAT_UPC_A,
        Barcode.FORMAT_UPC_E,
        Barcode.FORMAT_CODE_128,
        Barcode.FORMAT_CODE_39,
        Barcode.FORMAT_ITF
    )

    /**
     * Picks the best hardware-supported 30 fps AE target range from Camera2
     * `CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES` so low light does not throttle the camera
     * down to ~7 fps and starve continuous autofocus.
     *
     * Priority:
     * 1. Exact fixed [30, 30] if supported
     * 2. Variable range whose upper bound is 30 with the highest lower bound (e.g. [24, 30] or [15, 30])
     * 3. Any range containing 30 (lower <= 30 <= upper) with highest lower bound and lowest upper bound
     * 4. Range with upper closest to 30
     */
    fun selectOptimalTargetFpsRange(availableRanges: List<Pair<Int, Int>>?): Pair<Int, Int>? {
        if (availableRanges.isNullOrEmpty()) return null
        val valid = availableRanges.filter { (minFps, maxFps) -> minFps > 0 && maxFps >= minFps }
        if (valid.isEmpty()) return null

        // 1. Fixed 30 fps
        valid.firstOrNull { (minFps, maxFps) -> minFps == 30 && maxFps == 30 }?.let { return it }

        // 2. Upper == 30 with highest lower bound (keeps frame rate high in indoor lighting)
        val upper30 = valid.filter { (_, maxFps) -> maxFps == 30 }
        if (upper30.isNotEmpty()) {
            return upper30.maxByOrNull { (minFps, _) -> minFps }
        }

        // 3. Contains 30 (e.g. [15, 60] or [24, 60]) — prefer highest lower, then smallest upper
        val containing30 = valid.filter { (minFps, maxFps) -> minFps <= 30 && maxFps >= 30 }
        if (containing30.isNotEmpty()) {
            return containing30.sortedWith(
                compareByDescending<Pair<Int, Int>> { it.first }.thenBy { it.second }
            ).first()
        }

        // 4. Fallback: highest upper bound closest to 30
        return valid.minWithOrNull(
            compareBy<Pair<Int, Int>> { abs(it.second - 30) }.thenByDescending { it.first }
        )
    }

    /**
     * Centered scan frame in upright preview coordinates (78% width x 42% height, centered).
     */
    val DEFAULT_CENTERED_ROI = NormalizedScanRect(
        left = 0.11f,
        top = 0.29f,
        right = 0.89f,
        bottom = 0.71f
    )

    /**
     * Slightly padded center crop around [DEFAULT_CENTERED_ROI] (retained for compatibility helpers).
     */
    val ANALYSIS_CROP_ROI = NormalizedScanRect(
        left = 0.06f,
        top = 0.18f,
        right = 0.94f,
        bottom = 0.82f
    )

    fun isSupportedFormat(format: Int, includeQrCode: Boolean = false): Boolean {
        if (includeQrCode && format == Barcode.FORMAT_QR_CODE) return true
        return format in SUPPORTED_MLKIT_FORMATS
    }

    fun buildScannerOptions(
        zoomCallback: ZoomSuggestionOptions.ZoomCallback? = null,
        maxZoomRatio: Float = MAX_AUTO_ZOOM_RATIO,
        includeQrCode: Boolean = false
    ): BarcodeScannerOptions {
        val builder = BarcodeScannerOptions.Builder()
        if (includeQrCode) {
            builder.setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_ITF,
                Barcode.FORMAT_QR_CODE
            )
        } else {
            builder.setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_ITF
            )
        }
        if (zoomCallback != null) {
            builder.setZoomSuggestionOptions(
                ZoomSuggestionOptions.Builder(zoomCallback)
                    .setMaxSupportedZoomRatio(maxZoomRatio.coerceAtLeast(1.0f))
                    .build()
            )
        }
        return builder.build()
    }

    fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_EAN_8 -> "EAN-8"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_UPC_E -> "UPC-E"
        Barcode.FORMAT_CODE_128 -> "Code 128"
        Barcode.FORMAT_CODE_39 -> "Code 39"
        Barcode.FORMAT_ITF -> "ITF"
        Barcode.FORMAT_QR_CODE -> "QR Code"
        else -> "Unknown ($format)"
    }

    /**
     * Maps an upright normalized ROI rectangle back into raw camera sensor buffer coordinates,
     * aligned to even pixel boundaries for YUV 4:2:0 chroma subsampling.
     */
    fun computeSensorCropRect(
        sensorWidth: Int,
        sensorHeight: Int,
        rotationDegrees: Int,
        roi: NormalizedScanRect = DEFAULT_CENTERED_ROI
    ): PixelCropRect {
        if (sensorWidth <= 0 || sensorHeight <= 0) {
            return PixelCropRect(0, 0, 0, 0)
        }
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        val (sLeftF, sTopF, sRightF, sBottomF) = when (normalizedRot) {
            // Sensor rotated 90 deg CW to become upright: upright (u, v) -> sensor (x = v, y = 1 - u)
            90 -> floatArrayOf(roi.top, 1f - roi.right, roi.bottom, 1f - roi.left)
            // Sensor rotated 180 deg: upright (u, v) -> sensor (x = 1 - u, y = 1 - v)
            180 -> floatArrayOf(1f - roi.right, 1f - roi.bottom, 1f - roi.left, 1f - roi.top)
            // Sensor rotated 270 deg CW: upright (u, v) -> sensor (x = 1 - v, y = u)
            270 -> floatArrayOf(1f - roi.bottom, roi.left, 1f - roi.top, roi.right)
            else -> floatArrayOf(roi.left, roi.top, roi.right, roi.bottom)
        }

        val rawLeft = (sLeftF.coerceIn(0f, 1f) * sensorWidth).toInt()
        val rawTop = (sTopF.coerceIn(0f, 1f) * sensorHeight).toInt()
        val rawRight = (sRightF.coerceIn(0f, 1f) * sensorWidth).toInt()
        val rawBottom = (sBottomF.coerceIn(0f, 1f) * sensorHeight).toInt()

        // Align to even pixel coordinates for YUV_420_888 chroma planes
        val left = (rawLeft and 1.inv()).coerceIn(0, (sensorWidth - 2).coerceAtLeast(0))
        val top = (rawTop and 1.inv()).coerceIn(0, (sensorHeight - 2).coerceAtLeast(0))
        val right = ((rawRight + 1) and 1.inv()).coerceIn(left + 2, sensorWidth)
        val bottom = ((rawBottom + 1) and 1.inv()).coerceIn(top + 2, sensorHeight)

        val width = ((right - left) and 1.inv()).coerceAtLeast(2)
        val height = ((bottom - top) and 1.inv()).coerceAtLeast(2)
        return PixelCropRect(left = left, top = top, width = width, height = height)
    }

    /**
     * Checks whether a barcode bounding box center falls inside the upright centered ROI.
     */
    fun isBoundingBoxInsideRoi(
        boxLeft: Int,
        boxTop: Int,
        boxRight: Int,
        boxBottom: Int,
        imageWidth: Int,
        imageHeight: Int,
        roi: NormalizedScanRect = DEFAULT_CENTERED_ROI
    ): Boolean {
        if (imageWidth <= 0 || imageHeight <= 0) return false
        val centerX = (boxLeft + boxRight) * 0.5f / imageWidth.toFloat()
        val centerY = (boxTop + boxBottom) * 0.5f / imageHeight.toFloat()
        return centerX in roi.left..roi.right && centerY in roi.top..roi.bottom
    }

    /**
     * Extracts a centered cropped NV21 frame directly from a CameraX YUV_420_888 [ImageProxy]
     * so ML Kit processes ONLY pixels inside the visible scan frame.
     */
    fun extractCroppedNv21(
        imageProxy: ImageProxy,
        roi: NormalizedScanRect = ANALYSIS_CROP_ROI,
        reuseBuffer: ByteArray? = null
    ): CroppedNv21Frame? {
        if (imageProxy.format != ImageFormat.YUV_420_888 || imageProxy.planes.size < 3) {
            return null
        }
        val crop = computeSensorCropRect(
            sensorWidth = imageProxy.width,
            sensorHeight = imageProxy.height,
            rotationDegrees = imageProxy.imageInfo.rotationDegrees,
            roi = roi
        )
        if (crop.width < 16 || crop.height < 16) return null

        val yPlane = imageProxy.planes[0]
        val uPlane = imageProxy.planes[1]
        val vPlane = imageProxy.planes[2]

        val nv21 = extractCroppedNv21Bytes(
            yBuffer = yPlane.buffer.duplicate(),
            yRowStride = yPlane.rowStride,
            yPixelStride = yPlane.pixelStride,
            uBuffer = uPlane.buffer.duplicate(),
            uRowStride = uPlane.rowStride,
            uPixelStride = uPlane.pixelStride,
            vBuffer = vPlane.buffer.duplicate(),
            vRowStride = vPlane.rowStride,
            vPixelStride = vPlane.pixelStride,
            crop = crop,
            reuseBuffer = reuseBuffer
        ) ?: return null

        return CroppedNv21Frame(
            nv21 = nv21,
            width = crop.width,
            height = crop.height,
            rotationDegrees = imageProxy.imageInfo.rotationDegrees
        )
    }

    /**
     * Pure JVM-testable YUV_420_888 -> cropped NV21 extractor.
     */
    fun extractCroppedNv21Bytes(
        yBuffer: ByteBuffer,
        yRowStride: Int,
        yPixelStride: Int,
        uBuffer: ByteBuffer,
        uRowStride: Int,
        uPixelStride: Int,
        vBuffer: ByteBuffer,
        vRowStride: Int,
        vPixelStride: Int,
        crop: PixelCropRect,
        reuseBuffer: ByteArray? = null
    ): ByteArray? {
        val cropW = crop.width
        val cropH = crop.height
        if (cropW <= 0 || cropH <= 0 || cropW % 2 != 0 || cropH % 2 != 0) return null

        val yLimit = yBuffer.limit()
        val uLimit = uBuffer.limit()
        val vLimit = vBuffer.limit()
        val neededSize = cropW * cropH * 3 / 2
        val out = if (reuseBuffer != null && reuseBuffer.size == neededSize) {
            reuseBuffer
        } else {
            ByteArray(neededSize)
        }

        // Copy Y plane
        var dstPos = 0
        if (yPixelStride == 1) {
            for (row in 0 until cropH) {
                val srcStart = (crop.top + row) * yRowStride + crop.left
                if (srcStart < 0 || srcStart + cropW > yLimit) return null
                yBuffer.position(srcStart)
                yBuffer.get(out, dstPos, cropW)
                dstPos += cropW
            }
        } else {
            for (row in 0 until cropH) {
                val rowBase = (crop.top + row) * yRowStride
                for (col in 0 until cropW) {
                    val idx = rowBase + (crop.left + col) * yPixelStride
                    if (idx < 0 || idx >= yLimit) return null
                    out[dstPos++] = yBuffer.get(idx)
                }
            }
        }

        // Copy interleaved VU plane (NV21 order: V then U)
        val uvCropTop = crop.top / 2
        val uvCropLeft = crop.left / 2
        val uvHeight = cropH / 2
        val uvWidth = cropW / 2

        for (row in 0 until uvHeight) {
            val vRowBase = (uvCropTop + row) * vRowStride
            val uRowBase = (uvCropTop + row) * uRowStride
            for (col in 0 until uvWidth) {
                val vIdx = vRowBase + (uvCropLeft + col) * vPixelStride
                val uIdx = uRowBase + (uvCropLeft + col) * uPixelStride
                if (vIdx < 0 || vIdx >= vLimit || uIdx < 0 || uIdx >= uLimit) return null
                out[dstPos++] = vBuffer.get(vIdx)
                out[dstPos++] = uBuffer.get(uIdx)
            }
        }
        return out
    }

    /**
     * Computes fast subsampled average luma (0..255) from a Y-plane or NV21 buffer.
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
     * Converts Camera2 `LENS_INFO_MINIMUM_FOCUS_DISTANCE` (in diopters, 1/m) into a practical
     * minimum scanning distance in centimeters (with a small optical margin).
     * Returns `null` for fixed-focus (`<= 0f`) or uncalibrated cameras.
     */
    fun resolveMinFocusDistanceCm(minFocusDiopters: Float?): Int? {
        if (minFocusDiopters == null || !minFocusDiopters.isFinite() || minFocusDiopters <= 0f) {
            return null
        }
        val physicalCm = ceil(100.0 / minFocusDiopters.toDouble()).toInt()
        return (physicalCm + 3).coerceIn(8, 45)
    }

    /**
     * Determines whether the camera hardware actually supports autofocus (vs fixed-focus lenses
     * common on some front or budget tablet cameras).
     */
    fun isAutofocusCapable(
        availableAfModes: IntArray?,
        minFocusDiopters: Float?
    ): Boolean {
        if (minFocusDiopters != null && minFocusDiopters.isFinite() && minFocusDiopters == 0f) {
            return false
        }
        if (availableAfModes == null || availableAfModes.isEmpty()) {
            return true
        }
        return availableAfModes.any { mode ->
            mode == AF_MODE_CONTINUOUS_PICTURE ||
                mode == AF_MODE_CONTINUOUS_VIDEO ||
                mode == AF_MODE_AUTO ||
                mode == AF_MODE_MACRO
        }
    }

    /**
     * Picks the best continuous AF mode supported by hardware (prefers CONTINUOUS_PICTURE,
     * falling back to CONTINUOUS_VIDEO). Never returns one-shot MACRO which stalls focus.
     */
    fun selectPreferredContinuousAfMode(availableAfModes: IntArray?): Int? {
        if (availableAfModes == null || availableAfModes.isEmpty()) return null
        return when {
            availableAfModes.contains(AF_MODE_CONTINUOUS_PICTURE) -> AF_MODE_CONTINUOUS_PICTURE
            availableAfModes.contains(AF_MODE_CONTINUOUS_VIDEO) -> AF_MODE_CONTINUOUS_VIDEO
            else -> null
        }
    }

    /**
     * Computes the recommended close-up zoom ratio so small barcodes fill the scan box while
     * the user holds the packet comfortably outside the camera's physical minimum focus distance.
     */
    fun computeCloseUpZoomRatio(
        minZoomRatio: Float,
        maxZoomRatio: Float,
        minFocusDistanceCm: Int?
    ): Float {
        val safeMin = minZoomRatio.coerceAtLeast(1.0f)
        val safeMax = maxZoomRatio.coerceAtLeast(safeMin)
        val desired = if (minFocusDistanceCm != null && minFocusDistanceCm >= 16) {
            LONG_MIN_FOCUS_CLOSE_UP_ZOOM_RATIO
        } else {
            DEFAULT_CLOSE_UP_ZOOM_RATIO
        }
        val cap = safeMax.coerceAtMost(MAX_CLOSE_UP_ZOOM_RATIO).coerceAtLeast(safeMin)
        return desired.coerceIn(safeMin, cap)
    }

    /**
     * Formats hardware-calibrated scanning distance guidance in English or Bengali.
     */
    fun formatRecommendedDistanceRange(
        minFocusDistanceCm: Int?,
        isCloseUpMode: Boolean,
        isFixedFocus: Boolean,
        isBn: Boolean
    ): String {
        val (lowCm, highCm) = when {
            isFixedFocus -> 20 to 26
            minFocusDistanceCm != null -> {
                val low = minFocusDistanceCm.coerceAtLeast(10)
                low to (low + 7)
            }
            isCloseUpMode -> 15 to 22
            else -> 14 to 22
        }
        return if (isBn) "$lowCm–$highCm সেমি" else "$lowCm–$highCm cm"
    }

    /**
     * Computes a fast subsampled mean gradient sharpness score inside the centered barcode ROI
     * from a Y-plane ByteBuffer. Higher values indicate crisper edges (sharp focus); low values
     * (< [BLUR_SHARPNESS_THRESHOLD]) indicate out-of-focus blur or blank background.
     */
    fun computeCenterSharpness(
        yBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        rotationDegrees: Int = 0,
        roi: NormalizedScanRect = DEFAULT_CENTERED_ROI,
        step: Int = 6
    ): Double {
        if (width < 16 || height < 16 || rowStride <= 0 || pixelStride <= 0) return 0.0
        val crop = computeSensorCropRect(width, height, rotationDegrees, roi)
        val safeStep = step.coerceAtLeast(1)
        val endX = (crop.right - safeStep).coerceAtMost(width - 1 - safeStep)
        val endY = (crop.bottom - safeStep).coerceAtMost(height - 1 - safeStep)
        if (endX <= crop.left || endY <= crop.top) return 0.0

        val dup = yBuffer.duplicate()
        val limit = dup.limit()
        var gradientSum = 0L
        var samples = 0L

        var y = crop.top
        while (y < endY) {
            val rowBase = y * rowStride
            val nextRowBase = (y + safeStep) * rowStride
            var x = crop.left
            while (x < endX) {
                val idx = rowBase + x * pixelStride
                val rightIdx = rowBase + (x + safeStep) * pixelStride
                val downIdx = nextRowBase + x * pixelStride
                if (idx >= 0 && rightIdx < limit && downIdx < limit) {
                    val p = dup.get(idx).toInt() and 0xFF
                    val pr = dup.get(rightIdx).toInt() and 0xFF
                    val pd = dup.get(downIdx).toInt() and 0xFF
                    gradientSum += abs(p - pr) + abs(p - pd)
                    samples++
                }
                x += safeStep
            }
            y += safeStep
        }
        return if (samples > 0L) gradientSum.toDouble() / samples.toDouble() else 0.0
    }

    /**
     * Pure ByteArray convenience overload for JVM unit testing of center-ROI sharpness.
     */
    fun computeCenterSharpness(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int = 0,
        roi: NormalizedScanRect = DEFAULT_CENTERED_ROI,
        step: Int = 4
    ): Double {
        if (width <= 0 || height <= 0 || yBytes.size < width * height) return 0.0
        return computeCenterSharpness(
            yBuffer = ByteBuffer.wrap(yBytes),
            width = width,
            height = height,
            rowStride = width,
            pixelStride = 1,
            rotationDegrees = rotationDegrees,
            roi = roi,
            step = step
        )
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
 * Debouncer for continuous POS scanning:
 * - Ignores the SAME barcode for [sameCodeCooldownMs] (1.5 seconds).
 * - Accepts any DIFFERENT barcode immediately with zero artificial delay.
 */
class ScanDebouncer(
    private val sameCodeCooldownMs: Long = BarcodeScannerEngine.SAME_BARCODE_DEBOUNCE_MS
) {
    private var lastCode: String = ""
    private var lastAcceptedAtMs: Long = 0L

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
 * Smart blur / AF-stall watchdog for barcode scanning.
 *
 * Triggers a gentle center AF nudge ONLY when:
 * - Multiple consecutive samples inside the scan ROI measure low sharpness (blurry),
 * - No barcode was decoded recently (grace window),
 * - The user did not just manually tap to focus / change mode (grace window),
 * - The cooldown since the previous auto-nudge has elapsed, AND
 * - The camera isn't just sitting idle staring at an unchanged blank surface (capped retries
 *   until scene luminance shifts).
 */
class FocusStallDetector(
    private val blurSharpnessThreshold: Double = BarcodeScannerEngine.BLUR_SHARPNESS_THRESHOLD,
    private val confirmBlurryFrames: Int = BarcodeScannerEngine.BLUR_CONFIRM_FRAMES,
    private val nudgeCooldownMs: Long = BarcodeScannerEngine.AUTO_REFOCUS_COOLDOWN_MS,
    private val postDecodeGraceMs: Long = 1800L,
    private val manualInteractionGraceMs: Long = 2800L,
    private val maxConsecutiveNudgesWithoutSceneChange: Int = 2,
    private val sceneChangeLumaDelta: Double = 10.0
) {
    private var consecutiveBlurryFrames = 0
    private var consecutiveNudges = 0
    private var lastNudgeMs = 0L
    private var lastDecodeMs = 0L
    private var lastManualInteractionMs = 0L
    private var lastNudgeSceneLuma: Double? = null

    fun onSample(sharpness: Double, averageLuma: Double, nowMs: Long): Boolean {
        // Detect if a new object entered the scene since the last stalled nudge
        val refLuma = lastNudgeSceneLuma
        if (refLuma != null && abs(averageLuma - refLuma) >= sceneChangeLumaDelta) {
            consecutiveNudges = 0
            lastNudgeSceneLuma = null
        }

        if (sharpness >= blurSharpnessThreshold) {
            consecutiveBlurryFrames = 0
            consecutiveNudges = 0
            lastNudgeSceneLuma = null
            return false
        }

        // Respect grace periods after successful decode, manual tap/mode toggle, or recent auto-nudge
        if (lastDecodeMs > 0L && (nowMs - lastDecodeMs) < postDecodeGraceMs) {
            consecutiveBlurryFrames = 0
            return false
        }
        if (lastManualInteractionMs > 0L && (nowMs - lastManualInteractionMs) < manualInteractionGraceMs) {
            consecutiveBlurryFrames = 0
            return false
        }
        if (lastNudgeMs > 0L && (nowMs - lastNudgeMs) < nudgeCooldownMs) {
            consecutiveBlurryFrames = 0
            return false
        }
        if (consecutiveNudges >= maxConsecutiveNudgesWithoutSceneChange) {
            consecutiveBlurryFrames = 0
            return false
        }

        consecutiveBlurryFrames++
        if (consecutiveBlurryFrames < confirmBlurryFrames) {
            return false
        }

        consecutiveBlurryFrames = 0
        consecutiveNudges++
        lastNudgeMs = nowMs
        lastNudgeSceneLuma = averageLuma
        return true
    }

    fun onBarcodeDecoded(nowMs: Long) {
        lastDecodeMs = nowMs
        consecutiveBlurryFrames = 0
        consecutiveNudges = 0
        lastNudgeSceneLuma = null
    }

    fun onManualFocusOrModeChange(nowMs: Long) {
        lastManualInteractionMs = nowMs
        consecutiveBlurryFrames = 0
        consecutiveNudges = 0
        lastNudgeSceneLuma = null
    }

    fun reset() {
        consecutiveBlurryFrames = 0
        consecutiveNudges = 0
        lastNudgeMs = 0L
        lastDecodeMs = 0L
        lastManualInteractionMs = 0L
        lastNudgeSceneLuma = null
    }
}

/**
 * Filters and ranks POS catalog search results so an exact barcode match (primary or variant)
 * always appears first, followed by partial barcode matches and name matches.
 */
object PosSearchHelper {

    fun filterAndRankProducts(
        products: List<Product>,
        searchQuery: String,
        selectedCategory: String
    ): List<Product> {
        val query = searchQuery.trim()
        val categoryFiltered = products.filter { product ->
            selectedCategory == "All Items" || product.category.equals(selectedCategory, ignoreCase = true)
        }
        if (query.isEmpty()) return categoryFiltered

        return categoryFiltered
            .mapIndexedNotNull { index, product ->
                val rank = computeMatchRank(product, query) ?: return@mapIndexedNotNull null
                Triple(rank, index, product)
            }
            .sortedWith(compareBy<Triple<Int, Int, Product>> { it.first }.thenBy { it.second })
            .map { it.third }
    }

    internal fun computeMatchRank(product: Product, query: String): Int? {
        val primaryBarcode = product.barcode.trim()
        val variantBarcodes = ProductFormValidator.extractVariantBarcodes(product.barcodeVariantsJson)

        // Rank 0: exact primary or variant barcode match
        if (primaryBarcode.equals(query, ignoreCase = true) ||
            variantBarcodes.any { it.equals(query, ignoreCase = true) }
        ) {
            return 0
        }
        // Rank 1: barcode prefix match
        if (primaryBarcode.startsWith(query, ignoreCase = true) ||
            variantBarcodes.any { it.startsWith(query, ignoreCase = true) }
        ) {
            return 1
        }
        // Rank 2: barcode contains match
        if (primaryBarcode.contains(query, ignoreCase = true) ||
            variantBarcodes.any { it.contains(query, ignoreCase = true) }
        ) {
            return 2
        }
        // Rank 3: product name match (EN or BN)
        if (product.nameEn.contains(query, ignoreCase = true) ||
            product.nameBn.contains(query, ignoreCase = true)
        ) {
            return 3
        }
        return null
    }
}
