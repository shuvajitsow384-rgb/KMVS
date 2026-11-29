package com.example.ui.components

import android.annotation.SuppressLint
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size as AndroidSize
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.appColors
import com.example.util.BarcodeScannerEngine
import com.example.util.DecodedBarcodeResult
import com.example.util.FocusStallDetector
import com.example.util.LowLightDetector
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class ViewfinderFlashState {
    NONE,
    SUCCESS,
    WARNING,
    ERROR
}

enum class FocusUiState {
    IDLE,
    FOCUSING,
    LOCKED,
    FAILED
}

private class ActiveCameraHolder {
    @Volatile var cameraProvider: ProcessCameraProvider? = null
    @Volatile var cameraControl: CameraControl? = null
    @Volatile var cameraInfo: CameraInfo? = null
    @Volatile var lastDetectionTimestamp: Long = 0L
    @Volatile var manualZoomUntilMs: Long = 0L
    @Volatile var isMacroMode: Boolean = false
    @Volatile var isAutofocusSupported: Boolean = true
    @Volatile var isFocusing: Boolean = false
    @Volatile var preCloseUpZoomRatio: Float = 1.0f
    @Volatile var lastLumaCheckMs: Long = 0L
}

/**
 * Reusable CameraX + ML Kit barcode viewfinder with:
 * - BACK camera default (strictly BACK on phones; switchable on tablets)
 * - 1920x1080 ResolutionSelector, STRATEGY_KEEP_ONLY_LATEST, background executor, safe ImageProxy.close()
 * - Restricted 7 barcode formats (EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, QR)
 * - Centered ROI frame cropping + visible reticle & animated scan line
 * - Continuous AF without periodic focus-reset hunting + tap-to-focus with live status feedback
 * - Hardware-aware Macro close-up mode toggle + minimum-distance guidance
 * - Pinch-to-zoom + 1x/1.5x/2x quick zoom pills + restrained 1.8x ML Kit auto-zoom cap
 * - Torch toggle + default torch + low-light hint
 * - Lifecycle release in onPause/onStop & safe camera-busy retry screen
 */
@OptIn(ExperimentalCamera2Interop::class)
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun BarcodeCameraViewfinder(
    lensFacing: Int,
    isTorchOn: Boolean,
    onTorchStateChanged: (Boolean) -> Unit,
    onHasFlashUnitChanged: (Boolean) -> Unit,
    onHasFrontCameraChanged: (Boolean) -> Unit,
    flashState: ViewfinderFlashState,
    isBn: Boolean,
    onBarcodeDecoded: (DecodedBarcodeResult) -> Unit,
    modifier: Modifier = Modifier,
    bottomOverlayContent: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val viewfinderGold = Color(0xFFF59E0B)
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDecoded by rememberUpdatedState(onBarcodeDecoded)
    val currentTorchDesired by rememberUpdatedState(isTorchOn)
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val holder = remember { ActiveCameraHolder() }
    val lowLightDetector = remember { LowLightDetector() }
    val focusStallDetector = remember { FocusStallDetector() }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    var isLifecycleResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var cameraControl by remember { mutableStateOf<CameraControl?>(null) }
    var cameraInfoState by remember { mutableStateOf<CameraInfo?>(null) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var currentZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var minZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var maxZoomRatio by remember { mutableFloatStateOf(4.0f) }
    var isMacroMode by remember { mutableStateOf(false) }
    var isAutofocusSupported by remember { mutableStateOf(true) }
    var minFocusDistanceCm by remember { mutableStateOf<Int?>(null) }
    var focusUiState by remember { mutableStateOf(FocusUiState.IDLE) }
    var focusSequence by remember { mutableIntStateOf(0) }
    var isLowLight by remember { mutableStateOf(false) }
    var cameraErrorMessage by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }

    // Tap-to-focus ring animation state
    var tapFocusOffset by remember { mutableStateOf<Offset?>(null) }
    var lastTapFocusTime by remember { mutableLongStateOf(0L) }
    val focusRingScale = remember { Animatable(1.35f) }
    val focusRingAlpha = remember { Animatable(0f) }

    // Animated horizontal scanning line
    val infiniteTransition = rememberInfiniteTransition(label = "scannerLaser")
    val scanLineProgress by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scanLineProgress"
    )

    val flashOverlayAlpha by animateFloatAsState(
        targetValue = if (flashState == ViewfinderFlashState.NONE) 0f else 0.34f,
        animationSpec = tween(durationMillis = 160),
        label = "flashOverlayAlpha"
    )

    fun centerRoiOffset(): Offset? {
        if (previewView.width <= 0 || previewView.height <= 0) return null
        val roi = BarcodeScannerEngine.DEFAULT_CENTERED_ROI
        val cx = previewView.width * ((roi.left + roi.right) * 0.5f)
        val cy = previewView.height * ((roi.top + roi.bottom) * 0.5f)
        return Offset(cx, cy)
    }

    fun applyZoom(targetRatio: Float, isManual: Boolean) {
        val ctrl = holder.cameraControl ?: cameraControl ?: return
        val clamped = targetRatio.coerceIn(minZoomRatio, maxZoomRatio)
        if (isManual) {
            holder.manualZoomUntilMs = System.currentTimeMillis() + 5000L
        }
        currentZoomRatio = clamped
        runCatching { ctrl.setZoomRatio(clamped) }
    }

    fun triggerFocusAtPoint(
        ctrl: CameraControl,
        info: CameraInfo?,
        x: Float,
        y: Float,
        afMeteringSize: Float = if (holder.isMacroMode) 0.16f else 0.20f,
        aeMeteringSize: Float = 0.34f,
        lockDurationMs: Long = 2000L,
        showStatusBadge: Boolean = true,
        isManualTrigger: Boolean = true
    ) {
        if (!holder.isAutofocusSupported || previewView.width <= 0 || previewView.height <= 0) return

        // Tight AF point right on the barcode + wider AE region so glossy packet glare does not destabilize AF
        val factory = previewView.meteringPointFactory
        val afPoint = factory.createPoint(x, y, afMeteringSize)
        val aePoint = factory.createPoint(x, y, aeMeteringSize)
        val dualAction = FocusMeteringAction.Builder(afPoint, FocusMeteringAction.FLAG_AF)
            .addPoint(aePoint, FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(lockDurationMs, TimeUnit.MILLISECONDS)
            .build()

        val action = if (info == null || info.isFocusMeteringSupported(dualAction)) {
            dualAction
        } else {
            val afOnlyAction = FocusMeteringAction.Builder(afPoint, FocusMeteringAction.FLAG_AF)
                .setAutoCancelDuration(lockDurationMs, TimeUnit.MILLISECONDS)
                .build()
            if (info.isFocusMeteringSupported(afOnlyAction)) afOnlyAction else return
        }

        if (isManualTrigger) {
            focusStallDetector.onManualFocusOrModeChange(System.currentTimeMillis())
        }

        val reqId = ++focusSequence
        holder.isFocusing = true
        if (showStatusBadge) {
            focusUiState = FocusUiState.FOCUSING
        }
        val future = runCatching { ctrl.startFocusAndMetering(action) }.getOrNull()
        if (future == null) {
            holder.isFocusing = false
            return
        }
        future.addListener({
            if (focusSequence == reqId) {
                holder.isFocusing = false
            }
            if (focusSequence != reqId) return@addListener
            val isSuccess = runCatching { future.get().isFocusSuccessful }.getOrDefault(false)
            if (showStatusBadge) {
                focusUiState = if (isSuccess) FocusUiState.LOCKED else FocusUiState.FAILED
            }
        }, mainExecutor)
    }

    /**
     * Toggles Close-Up mode WITHOUT overriding CameraX's continuous autofocus (`CONTROL_AF_MODE_CONTINUOUS_PICTURE`).
     * Switching Camera2 to one-shot `CONTROL_AF_MODE_MACRO` disables CAF and freezes focus on the background;
     * instead we combine continuous AF with optimal close-up zoom (~1.6x-1.8x) so small retail barcodes fill
     * the scan window while held comfortably outside the lens's physical minimum focus distance.
     */
    fun applyCloseUpMode(ctrl: CameraControl, info: CameraInfo?, closeUpEnabled: Boolean) {
        val wasCloseUp = holder.isMacroMode
        holder.isMacroMode = closeUpEnabled
        isMacroMode = closeUpEnabled
        focusStallDetector.onManualFocusOrModeChange(System.currentTimeMillis())

        if (closeUpEnabled) {
            if (!wasCloseUp) {
                holder.preCloseUpZoomRatio = currentZoomRatio
            }
            val closeUpZoom = BarcodeScannerEngine.computeCloseUpZoomRatio(
                minZoomRatio = minZoomRatio,
                maxZoomRatio = maxZoomRatio,
                minFocusDistanceCm = minFocusDistanceCm
            )
            applyZoom(closeUpZoom, isManual = true)
        } else {
            val restoreZoom = holder.preCloseUpZoomRatio.coerceIn(minZoomRatio, maxZoomRatio)
            applyZoom(restoreZoom, isManual = true)
            runCatching { ctrl.cancelFocusAndMetering() }
        }

        previewView.post {
            val center = centerRoiOffset() ?: return@post
            if (closeUpEnabled) {
                tapFocusOffset = center
                lastTapFocusTime = System.currentTimeMillis()
            }
            triggerFocusAtPoint(
                ctrl = ctrl,
                info = info,
                x = center.x,
                y = center.y,
                afMeteringSize = if (closeUpEnabled) 0.16f else 0.20f,
                lockDurationMs = if (closeUpEnabled) 2000L else 1500L,
                showStatusBadge = closeUpEnabled,
                isManualTrigger = true
            )
        }
    }

    val zoomCallback = remember {
        ZoomSuggestionOptions.ZoomCallback { suggestedRatio ->
            val ctrl = holder.cameraControl
            val info = holder.cameraInfo
            if (ctrl == null || info == null) {
                false
            } else if (holder.isMacroMode || System.currentTimeMillis() < holder.manualZoomUntilMs) {
                true
            } else {
                val zState = info.zoomState.value
                val minZ = zState?.minZoomRatio ?: 1.0f
                val maxZ = minOf(zState?.maxZoomRatio ?: BarcodeScannerEngine.MAX_AUTO_ZOOM_RATIO, BarcodeScannerEngine.MAX_AUTO_ZOOM_RATIO)
                val target = suggestedRatio.coerceIn(minZ, maxZ)
                val currentZ = zState?.zoomRatio ?: currentZoomRatio
                if (abs(target - currentZ) >= 0.12f) {
                    mainHandler.post {
                        runCatching { ctrl.setZoomRatio(target) }
                        currentZoomRatio = target
                    }
                }
                true
            }
        }
    }

    val barcodeScanner = remember {
        val options = BarcodeScannerEngine.buildScannerOptions(
            zoomCallback = zoomCallback,
            maxZoomRatio = BarcodeScannerEngine.MAX_AUTO_ZOOM_RATIO
        )
        BarcodeScanning.getClient(options)
    }

    fun releaseCameraNow() {
        holder.cameraControl = null
        holder.cameraInfo = null
        holder.isFocusing = false
        cameraControl = null
        cameraInfoState = null
        runCatching { holder.cameraProvider?.unbindAll() }
    }

    // Bind ONLY while resumed; release immediately in onPause / onStop
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isLifecycleResumed = true
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isLifecycleResumed = false
                    releaseCameraNow()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releaseCameraNow()
        }
    }

    // Sync torch whenever user toggles torch button or default torch changes
    LaunchedEffect(isTorchOn, cameraControl, hasFlashUnit) {
        val ctrl = cameraControl ?: return@LaunchedEffect
        if (hasFlashUnit) {
            runCatching { ctrl.enableTorch(isTorchOn) }
        }
    }

    // Bind CameraX whenever visible, lens changes, or user taps Retry
    LaunchedEffect(isLifecycleResumed, lensFacing, retryCounter, lifecycleOwner) {
        if (!isLifecycleResumed) {
            releaseCameraNow()
            return@LaunchedEffect
        }
        cameraErrorMessage = null
        lowLightDetector.reset()
        focusStallDetector.reset()
        isLowLight = false

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                return@addListener
            }
            val cameraProvider = try {
                cameraProviderFuture.get()
            } catch (e: Exception) {
                Log.e("BarcodeScanner", "Failed to acquire CameraProvider", e)
                cameraErrorMessage = if (isBn) {
                    "ক্যামেরা চালু করা যায়নি। অন্য অ্যাপ ক্যামেরা ব্যবহার করছে কিনা দেখুন।"
                } else {
                    "Camera is busy or unavailable. Close other camera apps and retry."
                }
                return@addListener
            }
            holder.cameraProvider = cameraProvider

            val hasFront = runCatching {
                cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            }.getOrDefault(false)
            onHasFrontCameraChanged(hasFront)

            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        AndroidSize(
                            BarcodeScannerEngine.MIN_ANALYSIS_WIDTH,
                            BarcodeScannerEngine.MIN_ANALYSIS_HEIGHT
                        ),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()

            val preview = Preview.Builder()
                .setResolutionSelector(resolutionSelector)
                .build()
                .also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(resolutionSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                try {
                    val now = System.currentTimeMillis()
                    // Periodically sample center luminance (low-light) & ROI sharpness (blur/AF-stall watchdog)
                    if (now - holder.lastLumaCheckMs >= 350L && imageProxy.planes.isNotEmpty()) {
                        holder.lastLumaCheckMs = now
                        val yPlane = imageProxy.planes[0]
                        val avgLuma = BarcodeScannerEngine.computeAverageLuma(
                            yBuffer = yPlane.buffer,
                            width = imageProxy.width,
                            height = imageProxy.height,
                            rowStride = yPlane.rowStride,
                            pixelStride = yPlane.pixelStride
                        )
                        val dark = lowLightDetector.onSample(avgLuma)
                        if (dark != isLowLight) {
                            mainHandler.post { isLowLight = dark }
                        }

                        if (holder.isAutofocusSupported && !holder.isFocusing) {
                            val sharpness = BarcodeScannerEngine.computeCenterSharpness(
                                yBuffer = yPlane.buffer,
                                width = imageProxy.width,
                                height = imageProxy.height,
                                rowStride = yPlane.rowStride,
                                pixelStride = yPlane.pixelStride,
                                rotationDegrees = imageProxy.imageInfo.rotationDegrees
                            )
                            if (focusStallDetector.onSample(sharpness, avgLuma, now)) {
                                mainHandler.post {
                                    val ctrl = holder.cameraControl ?: return@post
                                    val info = holder.cameraInfo
                                    val center = centerRoiOffset() ?: return@post
                                    triggerFocusAtPoint(
                                        ctrl = ctrl,
                                        info = info,
                                        x = center.x,
                                        y = center.y,
                                        afMeteringSize = if (holder.isMacroMode) 0.16f else 0.20f,
                                        lockDurationMs = 1400L,
                                        showStatusBadge = false,
                                        isManualTrigger = false
                                    )
                                }
                            }
                        }
                    }

                    // Crop analysis region to the centered scan frame
                    val croppedFrame = BarcodeScannerEngine.extractCroppedNv21(
                        imageProxy = imageProxy,
                        roi = BarcodeScannerEngine.DEFAULT_CENTERED_ROI
                    )

                    val inputImage: InputImage?
                    val usedCroppedRoi: Boolean
                    val uprightWidth: Int
                    val uprightHeight: Int
                    val rotation = imageProxy.imageInfo.rotationDegrees

                    if (croppedFrame != null) {
                        inputImage = InputImage.fromByteArray(
                            croppedFrame.nv21,
                            croppedFrame.width,
                            croppedFrame.height,
                            croppedFrame.rotationDegrees,
                            InputImage.IMAGE_FORMAT_NV21
                        )
                        usedCroppedRoi = true
                        val rotated = rotation == 90 || rotation == 270
                        uprightWidth = if (rotated) croppedFrame.height else croppedFrame.width
                        uprightHeight = if (rotated) croppedFrame.width else croppedFrame.height
                    } else {
                        val mediaImage = imageProxy.image
                        if (mediaImage != null) {
                            inputImage = InputImage.fromMediaImage(mediaImage, rotation)
                            usedCroppedRoi = false
                            val rotated = rotation == 90 || rotation == 270
                            uprightWidth = if (rotated) imageProxy.height else imageProxy.width
                            uprightHeight = if (rotated) imageProxy.width else imageProxy.height
                        } else {
                            inputImage = null
                            usedCroppedRoi = false
                            uprightWidth = 0
                            uprightHeight = 0
                        }
                    }

                    if (inputImage == null) {
                        imageProxy.close()
                        return@setAnalyzer
                    }

                    barcodeScanner.process(inputImage)
                        .addOnSuccessListener(mainExecutor) { barcodes ->
                            if (barcodes.isEmpty()) return@addOnSuccessListener
                            val match = barcodes.firstOrNull { barcode ->
                                val raw = barcode.rawValue?.trim()
                                if (raw.isNullOrBlank()) return@firstOrNull false
                                if (!BarcodeScannerEngine.isSupportedFormat(barcode.format)) return@firstOrNull false
                                if (usedCroppedRoi) {
                                    true
                                } else {
                                    val box = barcode.boundingBox ?: return@firstOrNull true
                                    BarcodeScannerEngine.isBoundingBoxInsideRoi(
                                        boxLeft = box.left,
                                        boxTop = box.top,
                                        boxRight = box.right,
                                        boxBottom = box.bottom,
                                        imageWidth = uprightWidth,
                                        imageHeight = uprightHeight
                                    )
                                }
                            }
                            if (match != null) {
                                val rawValue = match.rawValue?.trim().orEmpty()
                                if (rawValue.isNotBlank()) {
                                    val decodedAt = System.currentTimeMillis()
                                    holder.lastDetectionTimestamp = decodedAt
                                    focusStallDetector.onBarcodeDecoded(decodedAt)
                                    currentOnDecoded(
                                        DecodedBarcodeResult(
                                            rawValue = rawValue,
                                            format = match.format,
                                            formatName = BarcodeScannerEngine.formatName(match.format)
                                        )
                                    )
                                }
                            }
                        }
                        .addOnCompleteListener {
                            imageProxy.close()
                        }
                } catch (t: Throwable) {
                    Log.w("BarcodeScanner", "Analyzer frame error", t)
                    imageProxy.close()
                }
            }

            try {
                cameraProvider.unbindAll()
                val selector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageAnalysis
                )
                holder.cameraControl = camera.cameraControl
                holder.cameraInfo = camera.cameraInfo
                cameraControl = camera.cameraControl
                cameraInfoState = camera.cameraInfo

                val c2Info = runCatching { Camera2CameraInfo.from(camera.cameraInfo) }.getOrNull()
                val availableAfModes = runCatching {
                    c2Info?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
                }.getOrNull()
                val minFocusDiopters = runCatching {
                    c2Info?.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
                }.getOrNull()

                val afCapable = BarcodeScannerEngine.isAutofocusCapable(
                    availableAfModes = availableAfModes,
                    minFocusDiopters = minFocusDiopters
                )
                val resolvedMinFocusCm = BarcodeScannerEngine.resolveMinFocusDistanceCm(minFocusDiopters)
                holder.isAutofocusSupported = afCapable
                isAutofocusSupported = afCapable
                minFocusDistanceCm = resolvedMinFocusCm

                // Clear any stale Camera2 overrides so CameraX's native CONTINUOUS_PICTURE AF +
                // startFocusAndMetering pipeline works cleanly without getting stuck in one-shot MACRO.
                runCatching {
                    val c2Control = Camera2CameraControl.from(camera.cameraControl)
                    c2Control.clearCaptureRequestOptions()
                    val preferredContinuousMode =
                        BarcodeScannerEngine.selectPreferredContinuousAfMode(availableAfModes)
                    if (preferredContinuousMode == BarcodeScannerEngine.AF_MODE_CONTINUOUS_VIDEO) {
                        c2Control.setCaptureRequestOptions(
                            CaptureRequestOptions.Builder()
                                .setCaptureRequestOption(
                                    CaptureRequest.CONTROL_AF_MODE,
                                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                                )
                                .build()
                        )
                    }
                }

                val flashAvailable = camera.cameraInfo.hasFlashUnit()
                hasFlashUnit = flashAvailable
                onHasFlashUnitChanged(flashAvailable)

                val zoomState = camera.cameraInfo.zoomState.value
                minZoomRatio = zoomState?.minZoomRatio ?: 1.0f
                maxZoomRatio = minOf(zoomState?.maxZoomRatio ?: 4.0f, 3.0f)
                currentZoomRatio = if (holder.isMacroMode) {
                    BarcodeScannerEngine.computeCloseUpZoomRatio(
                        minZoomRatio = minZoomRatio,
                        maxZoomRatio = maxZoomRatio,
                        minFocusDistanceCm = resolvedMinFocusCm
                    )
                } else {
                    1.0f.coerceIn(minZoomRatio, maxZoomRatio)
                }
                camera.cameraControl.setZoomRatio(currentZoomRatio)

                if (flashAvailable) {
                    camera.cameraControl.enableTorch(currentTorchDesired)
                } else if (currentTorchDesired) {
                    onTorchStateChanged(false)
                }

                // Single startup center AF pass (short auto-cancel hands back cleanly to continuous AF)
                if (afCapable) {
                    previewView.post {
                        val center = centerRoiOffset() ?: return@post
                        triggerFocusAtPoint(
                            ctrl = camera.cameraControl,
                            info = camera.cameraInfo,
                            x = center.x,
                            y = center.y,
                            afMeteringSize = if (holder.isMacroMode) 0.16f else 0.20f,
                            lockDurationMs = 1800L,
                            showStatusBadge = false,
                            isManualTrigger = false
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("BarcodeScanner", "Camera binding failed", e)
                releaseCameraNow()
                cameraErrorMessage = if (isBn) {
                    "ক্যামেরা ব্যস্ত বা অনুপলব্ধ। আবার চেষ্টা করুন।"
                } else {
                    "Camera is busy or unavailable (${e.localizedMessage ?: "error"}). Tap Retry."
                }
            }
        }, mainExecutor)
    }

    // Auto-clear focus lock/retry badge cleanly after a short display window
    LaunchedEffect(focusUiState, focusSequence) {
        when (focusUiState) {
            FocusUiState.LOCKED -> {
                delay(2200L)
                focusUiState = FocusUiState.IDLE
            }
            FocusUiState.FAILED -> {
                delay(3800L)
                focusUiState = FocusUiState.IDLE
            }
            else -> Unit
        }
    }

    // Animate tap-to-focus ring cleanly
    LaunchedEffect(lastTapFocusTime) {
        if (lastTapFocusTime > 0L) {
            focusRingScale.snapTo(1.42f)
            focusRingAlpha.snapTo(1f)
            focusRingScale.animateTo(0.95f, animationSpec = tween(durationMillis = 180))
            focusRingScale.animateTo(1.0f, animationSpec = tween(durationMillis = 120))
            delay(450L)
            focusRingAlpha.animateTo(0f, animationSpec = tween(durationMillis = 220))
            tapFocusOffset = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            releaseCameraNow()
            runCatching { cameraExecutor.shutdown() }
            runCatching { barcodeScanner.close() }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black)
            .pointerInput(cameraControl, previewView, minZoomRatio, maxZoomRatio) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var wasMultiTouch = false
                    var movedTooFar = false
                    val downPos = down.position
                    val slop = viewConfiguration.touchSlop

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            wasMultiTouch = true
                            val zoomChange = event.calculateZoom()
                            if (abs(zoomChange - 1f) > 0.005f) {
                                applyZoom(currentZoomRatio * zoomChange, isManual = true)
                                event.changes.forEach { it.consume() }
                            }
                        } else if (!wasMultiTouch) {
                            val currentPos = pressed.first().position
                            if ((currentPos - downPos).getDistance() > slop) {
                                movedTooFar = true
                            }
                        }
                    }

                    if (!wasMultiTouch && !movedTooFar) {
                        val ctrl = cameraControl ?: return@awaitEachGesture
                        if (!holder.isAutofocusSupported) return@awaitEachGesture
                        tapFocusOffset = downPos
                        lastTapFocusTime = System.currentTimeMillis()
                        triggerFocusAtPoint(
                            ctrl = ctrl,
                            info = cameraInfoState,
                            x = downPos.x,
                            y = downPos.y,
                            afMeteringSize = if (isMacroMode) 0.16f else 0.20f,
                            lockDurationMs = 2000L,
                            showStatusBadge = true,
                            isManualTrigger = true
                        )
                    }
                }
            }
            .testTag("scanner_camera_viewfinder")
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Centered viewfinder frame + laser scanning line + animated tap-focus ring
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            val roi = BarcodeScannerEngine.DEFAULT_CENTERED_ROI
            val left = size.width * roi.left
            val top = size.height * roi.top
            val boxWidth = size.width * roi.width
            val boxHeight = size.height * roi.height

            // Dim outside the centered scan frame
            drawRect(color = Color(0x78000000), size = size)

            // Cut out clear centered scan window
            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(boxWidth, boxHeight),
                cornerRadius = CornerRadius(14.dp.toPx()),
                blendMode = BlendMode.Clear
            )

            // Green / Amber / Red flash tint inside viewfinder on scan event
            if (flashOverlayAlpha > 0.01f) {
                val tint = when (flashState) {
                    ViewfinderFlashState.SUCCESS -> Color(0xFF22C55E)
                    ViewfinderFlashState.WARNING -> Color(0xFFF59E0B)
                    ViewfinderFlashState.ERROR -> Color(0xFFEF4444)
                    ViewfinderFlashState.NONE -> Color.Transparent
                }
                drawRoundRect(
                    color = tint.copy(alpha = flashOverlayAlpha),
                    topLeft = Offset(left, top),
                    size = Size(boxWidth, boxHeight),
                    cornerRadius = CornerRadius(14.dp.toPx())
                )
            }

            val frameColor = when (flashState) {
                ViewfinderFlashState.SUCCESS -> Color(0xFF22C55E)
                ViewfinderFlashState.WARNING -> Color(0xFFF59E0B)
                ViewfinderFlashState.ERROR -> Color(0xFFEF4444)
                ViewfinderFlashState.NONE -> Color.White.copy(alpha = 0.85f)
            }
            val frameStroke = if (flashState == ViewfinderFlashState.NONE) 2.dp.toPx() else 3.5.dp.toPx()

            drawRoundRect(
                color = frameColor,
                topLeft = Offset(left, top),
                size = Size(boxWidth, boxHeight),
                cornerRadius = CornerRadius(14.dp.toPx()),
                style = Stroke(width = frameStroke)
            )

            // Accent corner brackets
            val cornerLen = 22.dp.toPx()
            val cornerThick = 3.5.dp.toPx()
            val bracketColor = if (flashState == ViewfinderFlashState.SUCCESS) Color(0xFF22C55E) else viewfinderGold

            drawRoundRect(bracketColor, Offset(left, top), Size(cornerLen, cornerThick), CornerRadius(3.dp.toPx()))
            drawRoundRect(bracketColor, Offset(left, top), Size(cornerThick, cornerLen), CornerRadius(3.dp.toPx()))

            drawRoundRect(bracketColor, Offset(left + boxWidth - cornerLen, top), Size(cornerLen, cornerThick), CornerRadius(3.dp.toPx()))
            drawRoundRect(bracketColor, Offset(left + boxWidth - cornerThick, top), Size(cornerThick, cornerLen), CornerRadius(3.dp.toPx()))

            drawRoundRect(bracketColor, Offset(left, top + boxHeight - cornerThick), Size(cornerLen, cornerThick), CornerRadius(3.dp.toPx()))
            drawRoundRect(bracketColor, Offset(left, top + boxHeight - cornerLen), Size(cornerThick, cornerLen), CornerRadius(3.dp.toPx()))

            drawRoundRect(bracketColor, Offset(left + boxWidth - cornerLen, top + boxHeight - cornerThick), Size(cornerLen, cornerThick), CornerRadius(3.dp.toPx()))
            drawRoundRect(bracketColor, Offset(left + boxWidth - cornerThick, top + boxHeight - cornerLen), Size(cornerThick, cornerLen), CornerRadius(3.dp.toPx()))

            // Animated scanning line inside frame
            val lineY = top + (boxHeight * scanLineProgress)
            drawLine(
                color = Color(0xFFEF4444),
                start = Offset(left + 12.dp.toPx(), lineY),
                end = Offset(left + boxWidth - 12.dp.toPx(), lineY),
                strokeWidth = 2.2.dp.toPx()
            )

            // Animated tap-to-focus ring
            tapFocusOffset?.let { pt ->
                val ringAlpha = focusRingAlpha.value.coerceIn(0f, 1f)
                if (ringAlpha > 0.01f) {
                    val radius = 26.dp.toPx() * focusRingScale.value
                    drawCircle(
                        color = viewfinderGold.copy(alpha = ringAlpha),
                        radius = radius,
                        center = pt,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = ringAlpha * 0.9f),
                        radius = 3.5.dp.toPx(),
                        center = pt
                    )
                }
            }
        }

        // Top controls inside viewfinder: 1x / 1.5x / 2x quick zoom pills + Macro toggle + Focus pill
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(1.0f, 1.5f, 2.0f).forEach { zoomTarget ->
                val enabled = zoomTarget <= maxZoomRatio + 0.05f || zoomTarget == 1.0f
                val isSelected = abs(currentZoomRatio - zoomTarget) < 0.22f
                val zoomLabel = if (zoomTarget % 1.0f == 0f) "${zoomTarget.toInt()}x" else "1.5x"
                Surface(
                    shape = CircleShape,
                    color = if (isSelected) viewfinderGold else Color(0xAA0F172A),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) Color.White else Color.White.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier
                        .clickable(enabled = enabled) {
                            applyZoom(zoomTarget, isManual = true)
                        }
                        .testTag("scanner_zoom_${zoomLabel}")
                ) {
                    Text(
                        text = zoomLabel,
                        color = when {
                            !enabled -> Color.White.copy(alpha = 0.35f)
                            isSelected -> Color(0xFF0F172A)
                            else -> Color.White
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            }

            // Close-Up Mode toggle pill (uses continuous AF + optimal close-up zoom)
            Surface(
                shape = CircleShape,
                color = if (isMacroMode) Color(0xFF16A34A) else Color(0xAA0F172A),
                border = BorderStroke(
                    1.dp,
                    if (isMacroMode) Color.White else Color.White.copy(alpha = 0.28f)
                ),
                modifier = Modifier
                    .clickable {
                        val ctrl = cameraControl ?: return@clickable
                        applyCloseUpMode(ctrl, cameraInfoState, !isMacroMode)
                    }
                    .testTag("scanner_macro_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusWeak,
                        contentDescription = if (isBn) "কাছের ফোকাস" else "Close-Up",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isBn) "কাছের" else "Close-Up",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Manual Center Focus pill (hidden/disabled only on fixed-focus lenses)
            if (isAutofocusSupported) {
                Surface(
                    shape = CircleShape,
                    color = when (focusUiState) {
                        FocusUiState.LOCKED -> Color(0xFF065F46)
                        FocusUiState.FAILED -> Color(0xFFB45309)
                        else -> Color(0xAA0F172A)
                    },
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .clickable {
                            val ctrl = cameraControl ?: return@clickable
                            val center = centerRoiOffset() ?: return@clickable
                            lastTapFocusTime = System.currentTimeMillis()
                            tapFocusOffset = center
                            triggerFocusAtPoint(
                                ctrl = ctrl,
                                info = cameraInfoState,
                                x = center.x,
                                y = center.y,
                                afMeteringSize = if (isMacroMode) 0.16f else 0.20f,
                                lockDurationMs = 2000L,
                                showStatusBadge = true,
                                isManualTrigger = true
                            )
                        }
                        .testTag("scanner_refocus_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CenterFocusStrong,
                            contentDescription = if (isBn) "ফোকাস" else "Focus",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isBn) "ফোকাস" else "Focus",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Live Focus Status / Hardware-Calibrated Close-Up Distance Tip Pill
        val distanceRangeLabel = BarcodeScannerEngine.formatRecommendedDistanceRange(
            minFocusDistanceCm = minFocusDistanceCm,
            isCloseUpMode = isMacroMode,
            isFixedFocus = !isAutofocusSupported,
            isBn = isBn
        )
        val zoomBadgeText = String.format(Locale.US, "%.1fx", currentZoomRatio)
        val showFocusStatusBanner =
            (!isAutofocusSupported || focusUiState != FocusUiState.IDLE || isMacroMode) &&
                cameraErrorMessage == null
        AnimatedVisibility(
            visible = showFocusStatusBanner,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 50.dp)
        ) {
            val (pillBg, pillTextColor, pillIcon, pillLabel) = when {
                !isAutofocusSupported -> QuadFocusBadge(
                    Color(0xCC0F172A),
                    Color(0xFFFDE68A),
                    Icons.Default.CenterFocusWeak,
                    if (isBn) {
                        "ফিক্সড ফোকাস • $distanceRangeLabel দূরে ধরুন"
                    } else {
                        "Fixed Focus • Hold $distanceRangeLabel away"
                    }
                )
                focusUiState == FocusUiState.FOCUSING -> QuadFocusBadge(
                    Color(0xD90F172A),
                    Color.White,
                    Icons.Default.CenterFocusStrong,
                    if (isBn) "ফোকাস হচ্ছে..." else "Focusing..."
                )
                focusUiState == FocusUiState.LOCKED -> QuadFocusBadge(
                    Color(0xE616A34A),
                    Color.White,
                    Icons.Default.CheckCircle,
                    if (isBn) "ফোকাস লক হয়েছে" else "Focused"
                )
                focusUiState == FocusUiState.FAILED -> QuadFocusBadge(
                    Color(0xE6F59E0B),
                    Color(0xFF0F172A),
                    Icons.Default.Warning,
                    if (isBn) {
                        "খুব কাছে? $distanceRangeLabel দূরে ধরে বারকোডে ট্যাপ করুন"
                    } else {
                        "Too close? Hold $distanceRangeLabel back & tap barcode"
                    }
                )
                else -> QuadFocusBadge(
                    Color(0xCC0F172A),
                    Color(0xFF86EFAC),
                    Icons.Default.CenterFocusWeak,
                    if (isBn) {
                        "কাছের মোড ($zoomBadgeText) • $distanceRangeLabel দূরে ধরুন"
                    } else {
                        "Close-Up ($zoomBadgeText) • Hold $distanceRangeLabel away"
                    }
                )
            }
            Surface(
                shape = CircleShape,
                color = pillBg,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                modifier = Modifier.testTag("scanner_focus_status_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = pillIcon,
                        contentDescription = null,
                        tint = pillTextColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = pillLabel,
                        color = pillTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Low-light hint pill (tapping turns on flashlight)
        AnimatedVisibility(
            visible = isLowLight && !isTorchOn && hasFlashUnit && cameraErrorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (showFocusStatusBanner) 86.dp else 52.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xE6F59E0B),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                modifier = Modifier
                    .clickable { onTorchStateChanged(true) }
                    .testTag("scanner_low_light_hint")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FlashOn,
                        contentDescription = null,
                        tint = Color(0xFF0F172A),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isBn) "আলো কম - ফ্ল্যাশলাইট ট্যাপ করুন" else "Low light - tap flashlight",
                        color = Color(0xFF0F172A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Bottom overlay slot (scan feedback banners / hints)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            bottomOverlayContent()
        }

        // Camera Busy / Unavailable Error Overlay with Retry button
        if (cameraErrorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xEE0F172A))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = cameraErrorMessage ?: "",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            cameraErrorMessage = null
                            retryCounter++
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("scanner_retry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "আবার চেষ্টা করুন" else "Retry Camera",
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

private data class QuadFocusBadge(
    val bg: Color,
    val textColor: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String
)
