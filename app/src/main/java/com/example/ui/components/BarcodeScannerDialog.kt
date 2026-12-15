package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BarcodeScannerEngine
import com.example.util.HardwareScannerManager
import com.example.util.ScannerSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

sealed class BarcodeScanFeedback {
    data class Matched(
        val barcode: String,
        val productName: String,
        val priceText: String = "",
        val itemCartQty: Double = 1.0,
        val totalCartItems: Int = 0,
        val cartTotal: Double? = null,
        val customBadgeText: String? = null
    ) : BarcodeScanFeedback()

    data class OutOfStock(
        val barcode: String,
        val productName: String,
        val availableText: String = ""
    ) : BarcodeScanFeedback()

    data class NotFound(
        val barcode: String,
        val message: String = ""
    ) : BarcodeScanFeedback()

    data class RawScanned(
        val barcode: String,
        val formatName: String = ""
    ) : BarcodeScanFeedback()
}

@Composable
fun BarcodeScannerDialog(
    onDismissRequest: () -> Unit,
    onBarcodeScanned: (String) -> Unit
) {
    BarcodeScannerDialog(
        onDismissRequest = onDismissRequest,
        initialMultiScan = false,
        preCheckSuccessForBeep = { true },
        onScanWithFeedback = { code, _ ->
            onBarcodeScanned(code)
            BarcodeScanFeedback.RawScanned(code)
        }
    )
}

@Composable
fun BarcodeScannerDialog(
    onDismissRequest: () -> Unit,
    allowQrCode: Boolean = false,
    initialMultiScan: Boolean = true,
    onScanResult: (code: String, isMultiScan: Boolean) -> Unit
) {
    BarcodeScannerDialog(
        onDismissRequest = onDismissRequest,
        initialMultiScan = initialMultiScan,
        allowQrCode = allowQrCode,
        preCheckSuccessForBeep = { true },
        onScanWithFeedback = { code, isMulti ->
            onScanResult(code, isMulti)
            BarcodeScanFeedback.RawScanned(code)
        }
    )
}

@Composable
fun BarcodeScannerDialog(
    onDismissRequest: () -> Unit,
    initialMultiScan: Boolean = true,
    allowQrCode: Boolean = false,
    cartTotal: Double? = null,
    cartItemCount: Int = 0,
    onDoneToCart: (() -> Unit)? = null,
    onAddNewProduct: ((barcode: String) -> Unit)? = null,
    preCheckSuccessForBeep: ((code: String) -> Boolean)? = null,
    onScanWithFeedback: (code: String, isMultiScan: Boolean) -> BarcodeScanFeedback
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findScannerActivity() }
    val isBn = LanguageManager.isBengali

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
            val shouldShowRationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
            } ?: false
            isPermanentlyDenied = !shouldShowRationale
        } else {
            isPermanentlyDenied = false
        }
    }

    // Re-check camera permission whenever returning from Android App Settings
    DisposableEffect(lifecycleOwner) {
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
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var isClosing by remember { mutableStateOf(false) }
    val isScannerActive = remember { AtomicBoolean(true) }

    fun closeSafely(action: () -> Unit) {
        isScannerActive.set(false)
        isClosing = true
        try {
            action()
        } catch (t: Throwable) {
            Log.e("ScannerClose", "Error during BarcodeScannerDialog close callback", t)
        }
    }

    Dialog(
        onDismissRequest = { closeSafely(onDismissRequest) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            if (hasCameraPermission) {
                PosBarcodeScannerModalContent(
                    initialMultiScan = initialMultiScan,
                    cartTotal = cartTotal,
                    cartItemCount = cartItemCount,
                    isScannerActive = isScannerActive,
                    isClosing = isClosing,
                    onMarkClosing = { isClosing = true },
                    onDismissRequest = { closeSafely(onDismissRequest) },
                    onDoneToCart = { closeSafely(onDoneToCart ?: onDismissRequest) },
                    onAddNewProduct = onAddNewProduct?.let { callback ->
                        { unknownBarcode -> closeSafely { callback(unknownBarcode) } }
                    },
                    preCheckSuccessForBeep = preCheckSuccessForBeep,
                    onScanWithFeedback = onScanWithFeedback
                )
            } else {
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
                    onCancel = { closeSafely(onDismissRequest) }
                )
            }
        }
    }
}

@Composable
internal fun CameraPermissionRationaleCard(
    isBn: Boolean,
    isPermanentlyDenied: Boolean,
    hasRequestedBefore: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onCancel: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .padding(20.dp)
            .testTag("camera_permission_rationale_card"),
        shape = RoundedCornerShape(24.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = appColors.bottomBarSelectedPill,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        tint = appColors.navyPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = if (isBn) "ক্যামেরা অনুমতি প্রয়োজন" else "Camera Permission Needed",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isPermanentlyDenied) {
                    if (isBn) {
                        "ক্যামেরা অনুমতি স্থায়ীভাবে বন্ধ করা আছে। বারকোড স্ক্যান করতে অ্যাপ সেটিংস থেকে ক্যামেরা চালু করুন।"
                    } else {
                        "Camera access is permanently denied. Open App Settings and enable Camera permission to scan barcodes."
                    }
                } else {
                    if (isBn) {
                        "পণ্যের বারকোড দ্রুত স্ক্যান করে কার্টে যোগ করতে ক্যামেরা ব্যবহার করা হয়। কোনো ছবি সংরক্ষণ করা হয় না।"
                    } else {
                        "Camera access is used only to scan product barcodes directly into your cart. No photos are stored."
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = appColors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("scanner_permission_cancel_button")
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel", color = appColors.textSecondary)
                }
                if (isPermanentlyDenied) {
                    Button(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("scanner_open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "অ্যাপ সেটিংস" else "Open Settings",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Button(
                        onClick = onRequestPermission,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("scanner_grant_permission_button")
                    ) {
                        Text(
                            text = if (hasRequestedBefore) {
                                if (isBn) "আবার অনুমতি দিন" else "Allow Camera"
                            } else {
                                if (isBn) "ক্যামেরা চালু করুন" else "Allow Camera"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosBarcodeScannerModalContent(
    initialMultiScan: Boolean,
    cartTotal: Double?,
    cartItemCount: Int,
    isScannerActive: AtomicBoolean,
    isClosing: Boolean,
    onMarkClosing: () -> Unit,
    onDismissRequest: () -> Unit,
    onDoneToCart: () -> Unit,
    onAddNewProduct: ((barcode: String) -> Unit)?,
    preCheckSuccessForBeep: ((code: String) -> Boolean)?,
    onScanWithFeedback: (code: String, isMultiScan: Boolean) -> BarcodeScanFeedback
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()
    val settings = remember(context) { ScannerSettings.load(context) }
    val currentScanHandler by rememberUpdatedState(onScanWithFeedback)
    val currentPreCheck by rememberUpdatedState(preCheckSuccessForBeep)

    var isMultiScan by rememberSaveable { mutableStateOf(initialMultiScan) }
    val currentMultiScan by rememberUpdatedState(isMultiScan)

    // Strictly BACK camera on phones; default BACK on tablets with switch toggle
    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    val effectiveLensFacing = if (isTablet) lensFacing else CameraSelector.LENS_FACING_BACK

    var hasFrontCamera by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isTorchOn by rememberSaveable { mutableStateOf(settings.defaultTorchEnabled) }
    var showTypeBarcodeDialog by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }

    // Feedback & flash state (last scanned item preserved across rotation)
    var activeFeedback by remember { mutableStateOf<BarcodeScanFeedback?>(null) }
    var feedbackTimestamp by remember { mutableLongStateOf(0L) }
    var flashState by remember { mutableStateOf(ViewfinderFlashState.NONE) }
    var lastItemName by rememberSaveable { mutableStateOf("") }
    var lastItemPrice by rememberSaveable { mutableStateOf("") }
    var lastItemQtyText by rememberSaveable { mutableStateOf("") }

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

    // Pause hardware scanner key capture while manual barcode entry dialog is open
    DisposableEffect(showTypeBarcodeDialog) {
        HardwareScannerManager.setOtherTextFieldFocused("SCANNER_MANUAL_INPUT", showTypeBarcodeDialog)
        onDispose {
            HardwareScannerManager.setOtherTextFieldFocused("SCANNER_MANUAL_INPUT", false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isScannerActive.set(false)
            try {
                toneGenerator?.release()
                toneGenerator = null
            } catch (t: Throwable) {
                Log.e("ScannerClose", "Error releasing ToneGenerator on dispose", t)
            }
        }
    }

    fun applyFeedback(feedback: BarcodeScanFeedback, alreadyPlayedTone: Boolean = false) {
        if (!isScannerActive.get()) return
        if (!alreadyPlayedTone) {
            val isSuccess = feedback is BarcodeScanFeedback.Matched || feedback is BarcodeScanFeedback.RawScanned
            BarcodeScannerEngine.playFeedback(
                context = context,
                toneGenerator = toneGenerator,
                isSuccess = isSuccess,
                beepEnabled = settings.beepEnabled,
                vibrateEnabled = settings.vibrateEnabled
            )
        }
        activeFeedback = feedback
        feedbackTimestamp = System.currentTimeMillis()
        when (feedback) {
            is BarcodeScanFeedback.Matched -> {
                lastItemName = feedback.productName
                lastItemPrice = feedback.priceText
                lastItemQtyText = feedback.customBadgeText ?: if (feedback.itemCartQty % 1.0 == 0.0) {
                    feedback.itemCartQty.toInt().toString()
                } else {
                    String.format(Locale.US, "%.2f", feedback.itemCartQty)
                }
                flashState = ViewfinderFlashState.SUCCESS
            }
            is BarcodeScanFeedback.RawScanned -> {
                lastItemName = feedback.barcode
                lastItemPrice = feedback.formatName
                lastItemQtyText = ""
                flashState = ViewfinderFlashState.SUCCESS
            }
            is BarcodeScanFeedback.OutOfStock -> {
                flashState = ViewfinderFlashState.WARNING
            }
            is BarcodeScanFeedback.NotFound -> {
                flashState = ViewfinderFlashState.ERROR
            }
        }
    }

    LaunchedEffect(feedbackTimestamp) {
        if (feedbackTimestamp > 0L) {
            delay(420L)
            flashState = ViewfinderFlashState.NONE
            delay(3600L)
            if (System.currentTimeMillis() - feedbackTimestamp >= 3900L && activeFeedback !is BarcodeScanFeedback.NotFound) {
                activeFeedback = null
            }
        }
    }

    if (showTypeBarcodeDialog) {
        var manualCode by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTypeBarcodeDialog = false },
            containerColor = appColors.cardSurface,
            title = {
                Text(
                    text = if (isBn) "বারকোড লিখুন" else "Type Barcode Manually",
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text(if (isBn) "বারকোড নম্বর" else "Barcode Number") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = manualCode.trim()
                        if (trimmed.isNotBlank()) {
                            showTypeBarcodeDialog = false
                            val feedback = currentScanHandler(trimmed, currentMultiScan)
                            applyFeedback(feedback)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.primaryButtonBg,
                        contentColor = Color.White
                    )
                ) {
                    Text(if (isBn) "যোগ করুন" else "Submit", fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTypeBarcodeDialog = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel", color = appColors.textSecondary)
                }
            }
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth(0.96f)
            .fillMaxHeight(0.94f)
            .padding(vertical = 8.dp),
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
            // Top Header: Title | Tablet Camera Switch | Torch | Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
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
                    Column(
                        modifier = Modifier
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { showDiagnostics = !showDiagnostics }
                            )
                            .testTag("scanner_title_header")
                    ) {
                        Text(
                            text = if (isBn) "POS বারকোড স্ক্যানার" else "POS Barcode Scanner",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isMultiScan) {
                                if (isBn) "ধারাবাহিক স্ক্যান চালু" else "Continuous POS Scan"
                            } else {
                                if (isBn) "একক স্ক্যান মোড" else "Single Scan Mode"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMultiScan) appColors.successGreen else appColors.textSecondary
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Camera switch button shown on tablets when front camera exists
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
                                .testTag("scanner_switch_camera_button")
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

                    // Torch toggle button
                    Surface(
                        shape = CircleShape,
                        color = if (isTorchOn && hasFlashUnit) appColors.lightGoldTint else appColors.cardSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isTorchOn && hasFlashUnit) appColors.accentGold else appColors.cardBorder
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(enabled = hasFlashUnit) {
                                isTorchOn = !isTorchOn
                            }
                            .testTag("scanner_torch_button")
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
                        onClick = onDismissRequest,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("scanner_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                            tint = appColors.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Responsive Body: side-by-side in landscape/tablet landscape, stacked in portrait
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val isLandscapeSplit = maxWidth > maxHeight && maxWidth >= 520.dp

                val viewfinderComposable: @Composable (Modifier) -> Unit = { vfMod ->
                    BarcodeCameraViewfinder(
                        lensFacing = effectiveLensFacing,
                        isTorchOn = isTorchOn,
                        onTorchStateChanged = { isTorchOn = it },
                        onHasFlashUnitChanged = { hasFlashUnit = it },
                        onHasFrontCameraChanged = { hasFrontCamera = it },
                        flashState = flashState,
                        isBn = isBn,
                        isClosing = isClosing,
                        showDiagnostics = showDiagnostics,
                        onBarcodeDecoded = { decoded ->
                            if (!isScannerActive.get()) return@BarcodeCameraViewfinder
                            val isSingleMode = !currentMultiScan
                            // Play beep & vibration immediately BEFORE UI / cart updates
                            val preCheck = currentPreCheck
                            val playedEarly = if (preCheck != null && isScannerActive.get()) {
                                val ok = preCheck(decoded.rawValue)
                                if (isScannerActive.get()) {
                                    BarcodeScannerEngine.playFeedback(
                                        context = context,
                                        toneGenerator = toneGenerator,
                                        isSuccess = ok,
                                        beepEnabled = settings.beepEnabled,
                                        vibrateEnabled = settings.vibrateEnabled
                                    )
                                }
                                true
                            } else {
                                false
                            }
                            if (!isScannerActive.get()) return@BarcodeCameraViewfinder
                            if (isSingleMode) {
                                // Prevent any queued single-scan callback from invoking currentScanHandler twice
                                val feedback = currentScanHandler(decoded.rawValue, false)
                                if (feedback is BarcodeScanFeedback.Matched || feedback is BarcodeScanFeedback.RawScanned) {
                                    isScannerActive.set(false)
                                    onMarkClosing()
                                    return@BarcodeCameraViewfinder
                                }
                                if (isScannerActive.get()) {
                                    applyFeedback(feedback, alreadyPlayedTone = playedEarly)
                                }
                            } else {
                                val feedback = currentScanHandler(decoded.rawValue, true)
                                if (isScannerActive.get()) {
                                    applyFeedback(feedback, alreadyPlayedTone = playedEarly)
                                }
                            }
                        },
                        modifier = vfMod,
                        bottomOverlayContent = {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = activeFeedback != null,
                                enter = slideInVertically { it / 2 } + fadeIn(),
                                exit = slideOutVertically { it / 2 } + fadeOut()
                            ) {
                                activeFeedback?.let { fb ->
                                    ScanStatusBanner(
                                        feedback = fb,
                                        isBn = isBn,
                                        onAddProduct = if (fb is BarcodeScanFeedback.NotFound && onAddNewProduct != null) {
                                            { onAddNewProduct(fb.barcode) }
                                        } else null
                                    )
                                }
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = activeFeedback == null,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                Surface(
                                    color = Color(0xCC0F172A),
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "ফ্রেমের ভেতর বারকোড ধরুন"
                                        } else {
                                            "Align barcode inside frame"
                                        },
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    )
                }

                val controlsComposable: @Composable (Modifier) -> Unit = { ctrlMod ->
                    Column(
                        modifier = ctrlMod,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Mode switch + Type barcode row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clickable { isMultiScan = !isMultiScan }
                                    .padding(vertical = 4.dp)
                                    .testTag("scanner_continuous_toggle")
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isMultiScan) Color(0xFF16A34A) else appColors.cardBorder,
                                    modifier = Modifier
                                        .width(48.dp)
                                        .height(28.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(3.dp),
                                        contentAlignment = if (isMultiScan) Alignment.CenterEnd else Alignment.CenterStart
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.SwapHoriz,
                                                    contentDescription = null,
                                                    tint = if (isMultiScan) Color(0xFF15803D) else Color(0xFF475569),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isBn) "ধারাবাহিক মোড" else "Continuous",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.bottomBarSelectedPill,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier
                                    .clickable { showTypeBarcodeDialog = true }
                                    .testTag("scanner_type_barcode_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Keyboard,
                                        contentDescription = if (isBn) "বারকোড লিখুন" else "Type Barcode",
                                        tint = appColors.navyPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "লিখুন" else "Type Code",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.navyPrimary
                                    )
                                }
                            }
                        }

                        // Bottom POS Overlay Card: Last Scanned Item + Price + Cart Total + Done button
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = appColors.cardSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scanner_bottom_summary_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (cartTotal != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (lastItemName.isNotBlank()) {
                                                    lastItemName
                                                } else {
                                                    if (isBn) "স্ক্যান করার জন্য প্রস্তুত" else "Ready to scan items"
                                                },
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (lastItemPrice.isNotBlank()) {
                                                    if (lastItemQtyText.isNotBlank()) {
                                                        "$lastItemPrice • Qty $lastItemQtyText"
                                                    } else {
                                                        lastItemPrice
                                                    }
                                                } else {
                                                    if (isBn) "আইটেম স্ক্যান হলে এখানে দেখা যাবে" else "Last scanned item & price appear here"
                                                },
                                                fontSize = 12.sp,
                                                color = appColors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = if (isBn) "কার্ট মোট ($cartItemCount)" else "Cart ($cartItemCount)",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = appColors.textSecondary
                                            )
                                            Text(
                                                text = "₹${String.format(Locale.US, "%.2f", cartTotal)}",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = appColors.textPrimary
                                            )
                                        }
                                    }
                                }

                                Button(
                                    onClick = onDoneToCart,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = appColors.primaryButtonBg,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("scanner_done_button")
                                ) {
                                    if (cartTotal != null) {
                                        Icon(
                                            imageVector = Icons.Default.ShoppingCart,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = if (cartTotal != null) {
                                            if (isBn) "সম্পন্ন • কার্টে যান" else "Done • View Cart"
                                        } else {
                                            if (isBn) "সম্পন্ন" else "Done"
                                        },
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                if (isLandscapeSplit) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        viewfinderComposable(
                            Modifier
                                .weight(1.45f)
                                .fillMaxHeight()
                        )
                        controlsComposable(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        viewfinderComposable(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                        controlsComposable(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanStatusBanner(
    feedback: BarcodeScanFeedback,
    isBn: Boolean,
    onAddProduct: (() -> Unit)? = null
) {
    val appColors = MaterialTheme.appColors
    when (feedback) {
        is BarcodeScanFeedback.Matched -> {
            val qtyStr = if (feedback.itemCartQty % 1.0 == 0.0) {
                feedback.itemCartQty.toInt().toString()
            } else {
                String.format(Locale.US, "%.2f", feedback.itemCartQty)
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scanner_match_banner"),
                shape = RoundedCornerShape(14.dp),
                color = appColors.lightGreenTint,
                border = BorderStroke(1.5.dp, appColors.successGreen),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = appColors.successGreen,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = feedback.productName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${feedback.priceText} • ${feedback.barcode}",
                            fontSize = 11.5.sp,
                            color = appColors.successGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF15803D)
                    ) {
                        Text(
                            text = feedback.customBadgeText
                                ?: if (isBn) "পরিমাণ: $qtyStr" else "Qty: $qtyStr",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        is BarcodeScanFeedback.OutOfStock -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scanner_out_of_stock_banner"),
                shape = RoundedCornerShape(14.dp),
                color = appColors.lightGoldTint,
                border = BorderStroke(1.5.dp, appColors.warningAccent),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = appColors.warningAccent,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "স্টক শেষ • যোগ করা হয়নি" else "Out of stock • Not added",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.warningAccent
                        )
                        Text(
                            text = buildString {
                                append(feedback.productName)
                                if (feedback.availableText.isNotBlank()) {
                                    append(" (")
                                    append(if (isBn) "উপলব্ধ: " else "Available: ")
                                    append(feedback.availableText)
                                    append(")")
                                }
                            },
                            fontSize = 11.5.sp,
                            color = appColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        is BarcodeScanFeedback.NotFound -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scanner_not_found_banner"),
                shape = RoundedCornerShape(14.dp),
                color = appColors.lightRedTint,
                border = BorderStroke(1.5.dp, appColors.dangerAccent),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = appColors.dangerAccent,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "বারকোড পাওয়া যায়নি" else "Barcode not found",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent
                        )
                        Text(
                            text = feedback.message.ifBlank { feedback.barcode },
                            fontSize = 11.5.sp,
                            color = appColors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (onAddProduct != null) {
                        Button(
                            onClick = onAddProduct,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = appColors.primaryButtonBg,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("scanner_add_product_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "নতুন পণ্য" else "Create Product",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        is BarcodeScanFeedback.RawScanned -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scanner_raw_banner"),
                shape = RoundedCornerShape(14.dp),
                color = appColors.lightGreenTint,
                border = BorderStroke(1.5.dp, appColors.successGreen),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = appColors.successGreen,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "বারকোড স্ক্যান হয়েছে" else "Barcode Scanned",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = feedback.barcode,
                            fontSize = 12.sp,
                            color = appColors.successGreen
                        )
                    }
                }
            }
        }
    }
}

internal tailrec fun Context.findScannerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findScannerActivity()
    else -> null
}
