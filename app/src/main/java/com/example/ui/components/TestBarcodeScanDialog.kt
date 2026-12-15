package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BarcodeScannerEngine
import com.example.util.HardwareScannerManager
import com.example.util.ScannerSettings
import com.example.util.ScannerTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private data class TestScanEntry(
    val value: String,
    val formatName: String,
    val source: String,
    val decodeTimeMs: Long? = null
)

/**
 * Settings -> Scanner Settings -> Scanner Test screen.
 * Displays live analysis resolution, FPS, decode time, last raw value, and barcode format
 * for both CameraX + ML Kit and USB/Bluetooth external scanners.
 */
@Composable
fun TestBarcodeScanDialog(
    isBn: Boolean,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findScannerActivity() }
    val isTablet = isTabletWidth()
    val settings = remember(context) { ScannerSettings.load(context) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasRequestedPermission by rememberSaveable { mutableStateOf(false) }
    var isPermanentlyDenied by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRequestedPermission = true
        hasCameraPermission = granted
        if (!granted) {
            val shouldShow = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
            } ?: false
            isPermanentlyDenied = !shouldShow
        } else {
            isPermanentlyDenied = false
        }
    }

    // Activate global HID scanner capture while Scanner Test screen is open
    DisposableEffect(lifecycleOwner) {
        HardwareScannerManager.setCaptureScreenActive("TEST_SCAN", true)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                hasCameraPermission = granted
                if (granted) isPermanentlyDenied = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            HardwareScannerManager.setCaptureScreenActive("TEST_SCAN", false)
        }
    }

    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    val effectiveLensFacing = if (isTablet) lensFacing else CameraSelector.LENS_FACING_BACK
    var hasFrontCamera by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isTorchOn by rememberSaveable { mutableStateOf(settings.defaultTorchEnabled) }
    var flashState by remember { mutableStateOf(ViewfinderFlashState.NONE) }
    var lastScanAt by remember { mutableLongStateOf(0L) }
    var telemetry by remember { mutableStateOf(ScannerTelemetry()) }

    val isScannerActive = remember { AtomicBoolean(true) }
    var isClosing by remember { mutableStateOf(false) }

    fun closeSafely() {
        isScannerActive.set(false)
        isClosing = true
        try {
            onDismissRequest()
        } catch (t: Throwable) {
            Log.e("ScannerClose", "Error closing TestBarcodeScanDialog", t)
        }
    }

    val history = remember { mutableStateListOf<TestScanEntry>() }
    var toneGenerator by remember { mutableStateOf<ToneGenerator?>(null) }
    LaunchedEffect(Unit) {
        val created = withContext(Dispatchers.IO) {
            runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 100) }.getOrNull()
        }
        if (isScannerActive.get()) {
            toneGenerator = created
        } else {
            runCatching { created?.release() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isScannerActive.set(false)
            try {
                toneGenerator?.release()
                toneGenerator = null
            } catch (t: Throwable) {
                Log.e("ScannerClose", "Error releasing TestBarcodeScanDialog ToneGenerator", t)
            }
        }
    }

    fun recordTestScan(value: String, formatName: String, source: String, decodeTimeMs: Long? = null) {
        if (!isScannerActive.get()) return
        history.add(0, TestScanEntry(value = value, formatName = formatName, source = source, decodeTimeMs = decodeTimeMs))
        if (history.size > 15) history.removeAt(history.lastIndex)
        flashState = ViewfinderFlashState.SUCCESS
        lastScanAt = System.currentTimeMillis()
        BarcodeScannerEngine.playFeedback(
            context = context,
            toneGenerator = toneGenerator,
            isSuccess = true,
            beepEnabled = settings.beepEnabled,
            vibrateEnabled = settings.vibrateEnabled
        )
    }

    LaunchedEffect(Unit) {
        HardwareScannerManager.scanEvents.collect { code ->
            if (isScannerActive.get()) {
                recordTestScan(code, "External HID", "USB/BT")
            }
        }
    }

    LaunchedEffect(lastScanAt) {
        if (lastScanAt > 0L) {
            delay(400L)
            flashState = ViewfinderFlashState.NONE
        }
    }

    Dialog(
        onDismissRequest = { closeSafely() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            if (!hasCameraPermission) {
                CameraPermissionRationaleCard(
                    isBn = isBn,
                    isPermanentlyDenied = isPermanentlyDenied,
                    hasRequestedBefore = hasRequestedPermission,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        runCatching { context.startActivity(intent) }
                    },
                    onCancel = { closeSafely() }
                )
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.96f)
                        .fillMaxHeight(0.92f)
                        .padding(vertical = 8.dp)
                        .testTag("test_scan_dialog"),
                    shape = RoundedCornerShape(24.dp),
                    color = appColors.background,
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    shadowElevation = 8.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                    ) {
                        // Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.bottomBarSelectedPill,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.QrCodeScanner,
                                            contentDescription = null,
                                            tint = appColors.navyPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (isBn) "স্ক্যানার টেস্ট" else "Scanner Test",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "রেজোলিউশন, FPS, ডিকোড সময়, মান ও ফরম্যাট"
                                        } else {
                                            "Resolution, FPS, decode time, raw value & format"
                                        },
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isTablet && hasFrontCamera) {
                                    Surface(
                                        shape = CircleShape,
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clickable {
                                                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                                    CameraSelector.LENS_FACING_FRONT
                                                } else {
                                                    CameraSelector.LENS_FACING_BACK
                                                }
                                            }
                                            .testTag("test_scan_switch_camera_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Cameraswitch,
                                                contentDescription = if (isBn) "ক্যামেরা পরিবর্তন" else "Switch Camera",
                                                tint = appColors.textPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (isTorchOn && hasFlashUnit) appColors.lightGoldTint else appColors.cardSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isTorchOn && hasFlashUnit) appColors.accentGold else appColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable(enabled = hasFlashUnit) { isTorchOn = !isTorchOn }
                                        .testTag("test_scan_torch_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isTorchOn && hasFlashUnit) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                            contentDescription = if (isBn) "ফ্ল্যাশলাইট" else "Flashlight",
                                            tint = when {
                                                !hasFlashUnit -> appColors.textMuted
                                                isTorchOn -> appColors.warningAccent
                                                else -> appColors.textPrimary
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { closeSafely() },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("test_scan_header_close_button")
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                        tint = appColors.textPrimary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            val isLandscapeSplit = maxWidth > maxHeight && maxWidth >= 520.dp

                            val viewfinder: @Composable (Modifier) -> Unit = { mod ->
                                BarcodeCameraViewfinder(
                                    lensFacing = effectiveLensFacing,
                                    isTorchOn = isTorchOn,
                                    onTorchStateChanged = { isTorchOn = it },
                                    onHasFlashUnitChanged = { hasFlashUnit = it },
                                    onHasFrontCameraChanged = { hasFrontCamera = it },
                                    flashState = flashState,
                                    isBn = isBn,
                                    isClosing = isClosing,
                                    onTelemetryUpdate = { updated ->
                                        if (isScannerActive.get()) {
                                            telemetry = updated
                                        }
                                    },
                                    onBarcodeDecoded = { decoded ->
                                        if (isScannerActive.get()) {
                                            recordTestScan(
                                                value = decoded.rawValue,
                                                formatName = decoded.formatName,
                                                source = "Camera",
                                                decodeTimeMs = decoded.decodeTimeMs
                                            )
                                        }
                                    },
                                    modifier = mod
                                )
                            }

                            val resultsPane: @Composable (Modifier) -> Unit = { mod ->
                                val latest = history.firstOrNull()
                                val resolutionText = if (telemetry.analysisWidth > 0 && telemetry.analysisHeight > 0) {
                                    "${telemetry.analysisWidth} × ${telemetry.analysisHeight}"
                                } else {
                                    "--"
                                }
                                val fpsText = if (telemetry.fps > 0f) {
                                    String.format(Locale.US, "%.1f fps", telemetry.fps)
                                } else {
                                    "--"
                                }
                                val decodeTimeText = (latest?.decodeTimeMs ?: telemetry.decodeTimeMs)?.let {
                                    "$it ms"
                                } ?: "--"
                                val lastRawValue = latest?.value ?: telemetry.lastRawValue.ifBlank { "--" }
                                val lastFormat = latest?.formatName ?: telemetry.lastFormatName.ifBlank { "--" }

                                Column(
                                    modifier = mod,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Live Telemetry Metrics Card (Resolution, FPS, Decode Time)
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("test_scan_telemetry_card")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TelemetryMetricColumn(
                                                label = if (isBn) "রেজোলিউশন" else "Resolution",
                                                value = resolutionText,
                                                valueTag = "test_scan_resolution_value",
                                                modifier = Modifier.weight(1.2f)
                                            )
                                            TelemetryMetricColumn(
                                                label = "FPS",
                                                value = fpsText,
                                                valueTag = "test_scan_fps_value",
                                                modifier = Modifier.weight(0.9f)
                                            )
                                            TelemetryMetricColumn(
                                                label = if (isBn) "ডিকোড" else "Decode Time",
                                                value = decodeTimeText,
                                                valueTag = "test_scan_decode_time_value",
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    // Last Raw Value & Format Card
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(
                                            1.5.dp,
                                            if (latest != null) appColors.successGreen else appColors.cardBorder
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("test_scan_latest_card")
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = if (isBn) "সর্বশেষ রা ভ্যালু" else "Last Raw Value",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.textSecondary
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (latest != null) appColors.lightGreenTint else appColors.bottomBarSelectedPill
                                                ) {
                                                    Text(
                                                        text = if (latest != null) {
                                                            "$lastFormat • ${latest.source}"
                                                        } else {
                                                            lastFormat
                                                        },
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (latest != null) appColors.successGreen else appColors.textSecondary,
                                                        modifier = Modifier
                                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                                            .testTag("test_scan_format_value")
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = if (latest != null || telemetry.lastRawValue.isNotBlank()) {
                                                    lastRawValue
                                                } else if (isBn) {
                                                    "যেকোনো 1D বারকোড স্ক্যান করুন (ক্যামেরা বা USB/BT)"
                                                } else {
                                                    "Point at any 1D barcode (camera or USB/BT)"
                                                },
                                                fontSize = if (latest != null) 16.sp else 12.5.sp,
                                                fontWeight = if (latest != null) FontWeight.ExtraBold else FontWeight.Normal,
                                                fontFamily = if (latest != null) FontFamily.Monospace else FontFamily.Default,
                                                color = if (latest != null) appColors.textPrimary else appColors.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.testTag("test_scan_raw_value")
                                            )
                                            if (latest != null) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                HorizontalDivider(color = appColors.cardBorder)
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(
                                                    text = if (isBn) "ফরম্যাট: $lastFormat" else "Format: $lastFormat",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = appColors.navyPrimary
                                                )
                                            }
                                        }
                                    }

                                    if (history.size > 1) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (isBn) "সাম্প্রতিক (${history.size})" else "Recent (${history.size})",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.textSecondary
                                            )
                                            TextButton(onClick = { history.clear() }) {
                                                Text(
                                                    if (isBn) "মুছুন" else "Clear",
                                                    fontSize = 11.5.sp,
                                                    color = appColors.infoAccent
                                                )
                                            }
                                        }
                                        LazyColumn(
                                            modifier = Modifier.weight(1f, fill = false),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            items(history.drop(1).take(5)) { entry ->
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = appColors.cardSurface,
                                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = entry.value,
                                                            fontSize = 12.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = appColors.textPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = entry.formatName,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = appColors.navyPrimary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Button(
                                        onClick = { closeSafely() },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = appColors.primaryButtonBg,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("test_scan_close_button")
                                    ) {
                                        Text(
                                            text = if (isBn) "বন্ধ করুন" else "Close",
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            if (isLandscapeSplit) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    viewfinder(Modifier.weight(1.35f).fillMaxHeight())
                                    resultsPane(Modifier.weight(1f).fillMaxHeight())
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    viewfinder(Modifier.weight(1f).fillMaxWidth())
                                    resultsPane(Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricColumn(
    label: String,
    value: String,
    valueTag: String,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = appColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = appColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(valueTag)
        )
    }
}
