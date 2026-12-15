package com.example.util

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Application-scoped pre-warmer and shared resource holder for CameraX + ML Kit 1D scanning.
 *
 * Pre-warms `ProcessCameraProvider`, the ML Kit 1D `BarcodeScanner` native detector, and a
 * reusable daemon analyzer executor WITHOUT opening any camera hardware or requiring camera
 * permissions ahead of time, cutting first-open and re-open latency down to camera surface startup.
 */
object BarcodeScannerWarmup {

    private val executorLock = Any()
    private val scannerLock = Any()
    private val providerLock = Any()

    @Volatile
    private var sharedExecutor: ExecutorService? = null

    @Volatile
    private var sharedScanner: BarcodeScanner? = null

    @Volatile
    private var cachedProviderFuture: ListenableFuture<ProcessCameraProvider>? = null

    @Volatile
    var cachedCameraProvider: ProcessCameraProvider? = null
        private set

    @Volatile
    var cachedHasFrontCamera: Boolean? = null

    private val hasWarmedMlKit = AtomicBoolean(false)

    fun getOrCreateExecutor(): ExecutorService {
        sharedExecutor?.takeIf { !it.isShutdown && !it.isTerminated }?.let { return it }
        synchronized(executorLock) {
            sharedExecutor?.takeIf { !it.isShutdown && !it.isTerminated }?.let { return it }
            return Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "BarcodeScannerAnalyzer").apply {
                    isDaemon = true
                    priority = Thread.NORM_PRIORITY
                }
            }.also { sharedExecutor = it }
        }
    }

    fun getOrCreateScanner(): BarcodeScanner {
        sharedScanner?.let { return it }
        synchronized(scannerLock) {
            sharedScanner?.let { return it }
            return BarcodeScanning.getClient(BarcodeScannerEngine.buildScannerOptions())
                .also { sharedScanner = it }
        }
    }

    fun getCameraProviderFuture(context: Context): ListenableFuture<ProcessCameraProvider> {
        val appContext = context.applicationContext ?: context
        cachedProviderFuture?.let { return it }
        synchronized(providerLock) {
            cachedProviderFuture?.let { return it }
            val future = ProcessCameraProvider.getInstance(appContext)
            cachedProviderFuture = future
            future.addListener({
                val provider = runCatching { future.get() }.getOrNull()
                if (provider != null) {
                    cachedCameraProvider = provider
                    if (cachedHasFrontCamera == null) {
                        cachedHasFrontCamera = runCatching {
                            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                        }.getOrDefault(false)
                    }
                } else {
                    synchronized(providerLock) {
                        if (cachedProviderFuture === future) {
                            cachedProviderFuture = null
                        }
                    }
                }
            }, ContextCompat.getMainExecutor(appContext))
            return future
        }
    }

    /**
     * Non-blocking background warm-up safe to invoke from POS / MainAppScreen entry:
     * 1) Acquires & caches `ProcessCameraProvider` (queries Camera2 metadata without opening hardware)
     * 2) Initializes the shared ML Kit 1D scanner and runs one tiny silent NV21 buffer on the
     *    analyzer thread so native Barhopper `.so` libs are loaded before user taps Scan.
     */
    fun warmUp(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching {
            getCameraProviderFuture(appContext)
        }.onFailure { t ->
            Log.d("BarcodeScannerWarmup", "CameraProvider warmup skipped: ${t.message}")
        }

        if (hasWarmedMlKit.compareAndSet(false, true)) {
            val executor = getOrCreateExecutor()
            executor.execute {
                runCatching {
                    val scanner = getOrCreateScanner()
                    val blankNv21 = ByteArray(64 * 64 * 3 / 2)
                    val dummyImage = InputImage.fromByteArray(
                        blankNv21,
                        64,
                        64,
                        0,
                        InputImage.IMAGE_FORMAT_NV21
                    )
                    scanner.process(dummyImage)
                }.onFailure { t ->
                    Log.d("BarcodeScannerWarmup", "ML Kit warmup skipped: ${t.message}")
                }
            }
        }
    }
}
