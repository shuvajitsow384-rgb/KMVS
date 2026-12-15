package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size as AndroidSize
import android.view.Surface
import android.view.View
import androidx.camera.core.Camera
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Refresh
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
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.appColors
import com.example.util.BarcodeAnalyzer
import com.example.util.BarcodeScannerEngine
import com.example.util.BarcodeScannerWarmup
import com.example.util.DecodedBarcodeResult
import com.example.util.ScannerTelemetry
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class ViewfinderFlashState {
    NONE,
    SUCCESS,
    WARNING,
    ERROR
}

private const val TAP_FOCUS_AUTO_CANCEL_SECONDS = 3L

private class ActiveCameraHolder {
    val isActive = AtomicBoolean(true)
    val isClosedOnce = AtomicBoolean(false)
    val isResourcesReleased = AtomicBoolean(false)
    val inFlightTasks = AtomicInteger(0)
    @Volatile var cameraProvider: ProcessCameraProvider? = null
    @Volatile var cameraControl: CameraControl? = null
    @Volatile var cameraInfo: CameraInfo? = null
    @Volatile var preview: Preview? = null
    @Volatile var imageAnalysis: ImageAnalysis? = null
    @Volatile var analyzer: BarcodeAnalyzer? = null
}

/**
 * Resolves the primary camera selector for [requestedLensFacing] and falls back cleanly
 * when the requested lens is unavailable on the device.
 */
internal fun resolveCameraSelectorWithFallback(
    cameraProvider: ProcessCameraProvider,
    requestedLensFacing: Int
): CameraSelector {
    val primary = if (requestedLensFacing == CameraSelector.LENS_FACING_FRONT) {
        CameraSelector.DEFAULT_FRONT_CAMERA
    } else {
        CameraSelector.DEFAULT_BACK_CAMERA
    }
    if (runCatching { cameraProvider.hasCamera(primary) }.getOrDefault(false)) {
        return primary
    }
    val opposite = if (requestedLensFacing == CameraSelector.LENS_FACING_FRONT) {
        CameraSelector.DEFAULT_BACK_CAMERA
    } else {
        CameraSelector.DEFAULT_FRONT_CAMERA
    }
    if (runCatching { cameraProvider.hasCamera(opposite) }.getOrDefault(false)) {
        return opposite
    }
    return cameraProvider.availableCameraInfos.firstOrNull()?.cameraSelector ?: primary
}

/**
 * Binds Preview + ImageAnalysis matching the classic POS scanner configuration:
 * - Both use setTargetResolution(Size(1280, 720))
 * - STRATEGY_KEEP_ONLY_LATEST backpressure
 * - unbindAll() before binding
 * - Camera-selector fallback
 * - Default CameraX continuous autofocus and default zoom (no zoom calls)
 */
@Suppress("DEPRECATION")
internal fun bindCameraUseCases(
    cameraProvider: ProcessCameraProvider,
    lifecycleOwner: LifecycleOwner,
    previewView: PreviewView,
    requestedLensFacing: Int,
    cameraExecutor: ExecutorService,
    analyzer: BarcodeAnalyzer,
    displayRotation: Int
): Triple<Camera, Preview, ImageAnalysis> {
    val targetSize = AndroidSize(
        BarcodeScannerEngine.TARGET_ANALYSIS_WIDTH,
        BarcodeScannerEngine.TARGET_ANALYSIS_HEIGHT
    )

    val preview = Preview.Builder()
        .setTargetResolution(targetSize)
        .setTargetRotation(displayRotation)
        .build()
        .also { it.surfaceProvider = previewView.surfaceProvider }

    val imageAnalysis = ImageAnalysis.Builder()
        .setTargetResolution(targetSize)
        .setTargetRotation(displayRotation)
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()
        .also { it.setAnalyzer(cameraExecutor, analyzer) }

    cameraProvider.unbindAll()

    val selector = resolveCameraSelectorWithFallback(cameraProvider, requestedLensFacing)
    val camera = try {
        cameraProvider.bindToLifecycle(
            lifecycleOwner,
            selector,
            preview,
            imageAnalysis
        )
    } catch (primaryError: Exception) {
        val fallbackSelector = cameraProvider.availableCameraInfos
            .firstOrNull { info -> info.cameraSelector != selector }
            ?.cameraSelector ?: throw primaryError
        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(
            lifecycleOwner,
            fallbackSelector,
            preview,
            imageAnalysis
        )
    }

    return Triple(camera, preview, imageAnalysis)
}

/**
 * Reusable CameraX + ML Kit barcode viewfinder matching the classic working camera & decoder layer:
 * - `PreviewView.ImplementationMode.COMPATIBLE` and `PreviewView.ScaleType.FILL_CENTER`
 * - Preview & ImageAnalysis at 1280x720, `STRATEGY_KEEP_ONLY_LATEST`, `unbindAll()` before binding
 * - Full-frame ML Kit 1D-only decoding with `imageInfo.rotationDegrees` and 1500 ms dedup
 * - CameraX default continuous autofocus + tap-to-focus (AF + AE, 3-second auto-cancel)
 * - Default camera zoom (all zoom controls/calls removed)
 */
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
    isClosing: Boolean = false,
    showDiagnostics: Boolean = false,
    onTelemetryUpdate: ((ScannerTelemetry) -> Unit)? = null,
    onBarcodeDecoded: (DecodedBarcodeResult) -> Unit,
    modifier: Modifier = Modifier,
    bottomOverlayContent: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val viewfinderGold = Color(0xFFF59E0B)
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDecoded by rememberUpdatedState(onBarcodeDecoded)
    val currentOnTelemetry by rememberUpdatedState(onTelemetryUpdate)
    val currentTorchDesired by rememberUpdatedState(isTorchOn)
    val currentShowDiagnostics by rememberUpdatedState(showDiagnostics)
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val holder = remember { ActiveCameraHolder() }
    val cameraExecutor = remember { BarcodeScannerWarmup.getOrCreateExecutor() }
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
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isLowLight by remember { mutableStateOf(false) }
    var cameraErrorMessage by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }
    var latestTelemetry by remember { mutableStateOf(ScannerTelemetry()) }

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

    fun triggerTapToFocus(x: Float, y: Float) {
        if (!holder.isActive.get() || previewView.width <= 0 || previewView.height <= 0) return
        val ctrl = holder.cameraControl ?: cameraControl ?: return
        tapFocusOffset = Offset(x, y)
        lastTapFocusTime = System.currentTimeMillis()
        try {
            val point = previewView.meteringPointFactory.createPoint(x, y)
            val action = FocusMeteringAction.Builder(
                point,
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
            )
                .setAutoCancelDuration(TAP_FOCUS_AUTO_CANCEL_SECONDS, TimeUnit.SECONDS)
                .build()
            ctrl.startFocusAndMetering(action)
        } catch (t: Throwable) {
            Log.e("BarcodeScanner", "CameraControl.startFocusAndMetering failed", t)
        }
    }

    // Reused pre-warmed ML Kit scanner client (1D retail/logistics formats only)
    val barcodeScanner = remember {
        BarcodeScannerWarmup.getOrCreateScanner()
    }

    fun releaseExecutorAndMlKitIfIdle() {
        if (holder.isActive.get()) return
        if (holder.inFlightTasks.get() > 0) return
        if (!holder.isResourcesReleased.compareAndSet(false, true)) return
        // Shared executor and ML Kit 1D client stay warm in BarcodeScannerWarmup for instant re-open.
        holder.analyzer?.resetSessionState()
    }

    val analyzer = remember(barcodeScanner, mainExecutor) {
        BarcodeAnalyzer(
            scanner = barcodeScanner,
            callbackExecutor = mainExecutor,
            isActive = { holder.isActive.get() && isLifecycleResumed },
            onLowLightChanged = { dark ->
                if (holder.isActive.get()) {
                    isLowLight = dark
                }
            },
            onInFlightStarted = {
                holder.inFlightTasks.incrementAndGet()
            },
            onInFlightFinished = {
                val remaining = holder.inFlightTasks.decrementAndGet().coerceAtLeast(0)
                if (!holder.isActive.get() && remaining == 0) {
                    releaseExecutorAndMlKitIfIdle()
                }
            },
            onTelemetry = { telemetry ->
                if (holder.isActive.get()) {
                    if (currentShowDiagnostics || currentOnTelemetry != null) {
                        latestTelemetry = telemetry
                    }
                    currentOnTelemetry?.invoke(telemetry)
                }
            },
            onBarcodeDecoded = { result ->
                if (holder.isActive.get() && isLifecycleResumed) {
                    currentOnDecoded(result)
                }
            }
        ).also { holder.analyzer = it }
    }

    fun unbindCameraSafely() {
        try {
            mainHandler.removeCallbacksAndMessages(null)
        } catch (t: Throwable) {
            Log.e("ScannerClose", "Error clearing mainHandler callbacks on pause", t)
        }
        val analysis = holder.imageAnalysis
        holder.imageAnalysis = null
        if (analysis != null) {
            try {
                analysis.clearAnalyzer()
            } catch (t: Throwable) {
                Log.e("ScannerClose", "Error clearing ImageAnalysis analyzer on pause", t)
            }
        }
        val provider = holder.cameraProvider
        if (provider != null) {
            try {
                provider.unbindAll()
            } catch (t: Throwable) {
                Log.e("ScannerClose", "Error unbinding CameraProvider on pause", t)
            }
        }
        holder.preview = null
        holder.cameraControl = null
        holder.cameraInfo = null
        cameraControl = null
    }

    fun closeScannerOnce() {
        holder.isActive.set(false)
        if (!holder.isClosedOnce.compareAndSet(false, true)) return

        try {
            mainHandler.removeCallbacksAndMessages(null)
        } catch (t: Throwable) {
            Log.e("ScannerClose", "Error removing mainHandler callbacks during close", t)
        }

        val analysis = holder.imageAnalysis
        holder.imageAnalysis = null
        holder.preview = null
        if (analysis != null) {
            try {
                analysis.clearAnalyzer()
            } catch (t: Throwable) {
                Log.e("ScannerClose", "Error clearing ImageAnalysis analyzer during close", t)
            }
        }

        val provider = holder.cameraProvider
        holder.cameraProvider = null
        if (provider != null) {
            try {
                provider.unbindAll()
            } catch (t: Throwable) {
                Log.e("ScannerClose", "Error unbinding CameraProvider during close", t)
            }
        }

        holder.cameraControl = null
        holder.cameraInfo = null
        cameraControl = null

        releaseExecutorAndMlKitIfIdle()
    }

    if (isClosing) {
        holder.isActive.set(false)
    }

    LaunchedEffect(isClosing) {
        if (isClosing) {
            closeScannerOnce()
        }
    }

    // Bind ONLY while resumed; release immediately in onPause / onStop
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (!holder.isClosedOnce.get()) {
                        isLifecycleResumed = true
                    }
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isLifecycleResumed = false
                    unbindCameraSafely()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unbindCameraSafely()
        }
    }

    // Sync torch whenever user toggles torch button or default torch changes
    LaunchedEffect(isTorchOn, cameraControl, hasFlashUnit) {
        if (!holder.isActive.get()) return@LaunchedEffect
        val ctrl = cameraControl ?: return@LaunchedEffect
        if (hasFlashUnit) {
            try {
                ctrl.enableTorch(isTorchOn)
            } catch (t: Throwable) {
                Log.e("ScannerClose", "CameraControl.enableTorch failed", t)
            }
        }
    }

    // Keep Preview & ImageAnalysis targetRotation synced if orientation changes while open
    DisposableEffect(previewView) {
        val listener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            if (!holder.isActive.get()) return@OnLayoutChangeListener
            val rot = view.display?.rotation ?: return@OnLayoutChangeListener
            val prev = holder.preview
            if (prev != null) {
                try {
                    if (prev.targetRotation != rot) {
                        prev.targetRotation = rot
                    }
                } catch (t: Throwable) {
                    Log.e("ScannerClose", "Failed to update Preview targetRotation", t)
                }
            }
            val analysis = holder.imageAnalysis ?: return@OnLayoutChangeListener
            try {
                if (analysis.targetRotation != rot) {
                    analysis.targetRotation = rot
                }
            } catch (t: Throwable) {
                Log.e("ScannerClose", "Failed to update ImageAnalysis targetRotation", t)
            }
        }
        previewView.addOnLayoutChangeListener(listener)
        onDispose { previewView.removeOnLayoutChangeListener(listener) }
    }

    // Bind CameraX whenever visible, lens changes, or user taps Retry
    LaunchedEffect(isLifecycleResumed, lensFacing, retryCounter, lifecycleOwner) {
        if (!holder.isActive.get()) return@LaunchedEffect
        if (!isLifecycleResumed) {
            unbindCameraSafely()
            return@LaunchedEffect
        }
        cameraErrorMessage = null
        isLowLight = false
        analyzer.resetSessionState()
        latestTelemetry = ScannerTelemetry()

        fun bindWithProvider(cameraProvider: ProcessCameraProvider) {
            if (!holder.isActive.get() || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                return
            }
            holder.cameraProvider = cameraProvider

            val hasFront = BarcodeScannerWarmup.cachedHasFrontCamera ?: runCatching {
                cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            }.getOrDefault(false).also {
                BarcodeScannerWarmup.cachedHasFrontCamera = it
            }
            onHasFrontCameraChanged(hasFront)

            val displayRotation = previewView.display?.rotation ?: Surface.ROTATION_0

            try {
                val (camera, preview, imageAnalysis) = bindCameraUseCases(
                    cameraProvider = cameraProvider,
                    lifecycleOwner = lifecycleOwner,
                    previewView = previewView,
                    requestedLensFacing = lensFacing,
                    cameraExecutor = cameraExecutor,
                    analyzer = analyzer,
                    displayRotation = displayRotation
                )
                holder.preview = preview
                holder.imageAnalysis = imageAnalysis
                holder.cameraControl = camera.cameraControl
                holder.cameraInfo = camera.cameraInfo
                cameraControl = camera.cameraControl

                val flashAvailable = camera.cameraInfo.hasFlashUnit()
                hasFlashUnit = flashAvailable
                onHasFlashUnitChanged(flashAvailable)

                if (flashAvailable) {
                    camera.cameraControl.enableTorch(currentTorchDesired)
                } else if (currentTorchDesired) {
                    onTorchStateChanged(false)
                }
            } catch (e: Exception) {
                Log.e("ScannerClose", "Camera binding failed", e)
                unbindCameraSafely()
                cameraErrorMessage = if (isBn) {
                    "ক্যামেরা ব্যস্ত বা অনুপলব্ধ। আবার চেষ্টা করুন।"
                } else {
                    "Camera is busy or unavailable (${e.localizedMessage ?: "error"}). Tap Retry."
                }
            }
        }

        val warmProvider = BarcodeScannerWarmup.cachedCameraProvider
        if (warmProvider != null) {
            bindWithProvider(warmProvider)
        } else {
            val cameraProviderFuture = BarcodeScannerWarmup.getCameraProviderFuture(context)
            cameraProviderFuture.addListener({
                if (!holder.isActive.get() || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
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
                bindWithProvider(cameraProvider)
            }, mainExecutor)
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
            closeScannerOnce()
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black)
            .pointerInput(cameraControl, previewView) {
                detectTapGestures { offset ->
                    triggerTapToFocus(offset.x, offset.y)
                }
            }
            .testTag("scanner_camera_viewfinder")
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Centered visual viewfinder guide + laser scanning line + animated tap-focus ring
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

            // Dim outside the centered visual frame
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

        // Top Focus button (runs tap-to-focus AF+AE at center of preview with 3s auto-cancel)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xAA0F172A),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable {
                        if (previewView.width > 0 && previewView.height > 0) {
                            triggerTapToFocus(
                                x = previewView.width / 2f,
                                y = previewView.height / 2f
                            )
                        }
                    }
                    .testTag("scanner_refocus_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = if (isBn) "ফোকাস" else "Focus",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isBn) "ফোকাস" else "Focus",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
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
                .padding(top = 54.dp)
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

        // Hidden diagnostic overlay (OFF by default; toggled via long-press on scanner title)
        if (showDiagnostics && cameraErrorMessage == null) {
            val resText = if (latestTelemetry.analysisWidth > 0) {
                "${latestTelemetry.analysisWidth}x${latestTelemetry.analysisHeight}"
            } else {
                "--"
            }
            val fpsText = String.format(Locale.US, "%.1f", latestTelemetry.fps)
            val decodeText = latestTelemetry.decodeTimeMs?.let { "${it} ms" } ?: "--"
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xCC0F172A),
                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.65f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 10.dp, top = 54.dp)
                    .testTag("scanner_diagnostics_overlay")
            ) {
                Text(
                    text = "$resText • FPS: $fpsText • $decodeText",
                    color = Color(0xFFBAE6FD),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        // Bottom overlay slot (scan feedback banners / hints)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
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
