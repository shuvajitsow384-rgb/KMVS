package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.store.StoreInfoManager
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.ReceiptStoreProfile
import com.example.util.Shop2AccountSummary
import com.example.util.Shop2PrintRequest
import com.example.util.Shop2ThermalPrinter
import com.example.util.ThermalPrintingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("MissingPermission")
@Composable
fun Shop2ThermalPrintDialog(
    request: Shop2PrintRequest,
    summary: Shop2AccountSummary,
    shop2Name: String,
    shop2Phone: String,
    storeProfile: ReceiptStoreProfile,
    initialIsBn: Boolean,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors
    val isAppBn = LanguageManager.isBengali
    val tabletWidth = isTabletWidth()

    val storeInfoState by StoreInfoManager.state.collectAsState()
    var isBengaliPrint by remember { mutableStateOf(initialIsBn) }
    var selectedWidth by remember {
        mutableStateOf(
            if (StorePreferences.getPaperSize(context).equals("80mm", ignoreCase = true)) {
                ThermalPrintingService.PaperWidth.WIDTH_80MM
            } else {
                ThermalPrintingService.PaperWidth.WIDTH_58MM
            }
        )
    }
    val printDarkness = remember { StorePreferences.getPrintDarkness(context) }
    var footerFeedMm by remember { mutableStateOf(StoreInfoManager.getFooterFeedMm(context)) }
    val feedCommandMode = remember { StorePreferences.getPaperFeedCommandMode(context) }
    val speedMode = remember { StorePreferences.getPrintSpeedMode(context) }
    var defaultPrinterAddress by remember { mutableStateOf(StorePreferences.getDefaultPrinterAddress(context)) }

    LaunchedEffect(Unit) {
        footerFeedMm = StoreInfoManager.readPersistedFooterFeedMm(context)
    }
    LaunchedEffect(storeInfoState.footerFeedMm, storeInfoState.dataStoreLoaded) {
        if (storeInfoState.dataStoreLoaded) {
            footerFeedMm = storeInfoState.footerFeedMm
        }
    }

    var pairedDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var showAllDevices by remember { mutableStateOf(false) }
    var selectedPrinter by remember { mutableStateOf<BluetoothDevice?>(null) }
    var hasBtPermission by remember { mutableStateOf(ThermalPrintingService.hasBluetoothPermission(context)) }
    var isPrinting by remember { mutableStateOf(false) }
    var isTestingFeed by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isStatusError by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            previewBitmap = null
        }
    }

    LaunchedEffect(request, selectedWidth, isBengaliPrint, printDarkness, footerFeedMm, storeProfile, summary) {
        val nextBitmap = withContext(Dispatchers.Default) {
            Shop2ThermalPrinter.createBitmapForRequest(
                request = request,
                summary = summary,
                shop2Name = shop2Name,
                shop2Phone = shop2Phone,
                storeProfile = storeProfile,
                width = selectedWidth,
                isBengali = isBengaliPrint,
                darkness = printDarkness,
                includeTearBarPreview = true,
                previewFeedMm = footerFeedMm
            )
        }
        val old = previewBitmap
        previewBitmap = nextBitmap
        if (old != null && old !== nextBitmap && !old.isRecycled) {
            old.recycle()
        }
    }

    val likelyPrinters = remember(pairedDevices, defaultPrinterAddress) {
        pairedDevices.filter { device ->
            ThermalPrintingService.isLikelyPrinter(device) ||
                (defaultPrinterAddress.isNotBlank() && device.address.equals(defaultPrinterAddress, ignoreCase = true))
        }
    }
    val displayedPrinters = remember(pairedDevices, likelyPrinters, showAllDevices) {
        if (showAllDevices || likelyPrinters.isEmpty()) pairedDevices else likelyPrinters
    }

    fun pickPreferred(devices: List<BluetoothDevice>): BluetoothDevice? {
        if (devices.isEmpty()) return null
        return devices.firstOrNull {
            defaultPrinterAddress.isNotBlank() && it.address.equals(defaultPrinterAddress, ignoreCase = true)
        } ?: devices.first()
    }

    fun refreshPrinters() {
        hasBtPermission = ThermalPrintingService.hasBluetoothPermission(context)
        if (!hasBtPermission) {
            pairedDevices = emptyList()
            selectedPrinter = null
            return
        }
        val all = ThermalPrintingService.getPairedPrinters(context)
        pairedDevices = all
        val candidates = if (showAllDevices) {
            all
        } else {
            val filtered = all.filter { dev ->
                ThermalPrintingService.isLikelyPrinter(dev) ||
                    (defaultPrinterAddress.isNotBlank() && dev.address.equals(defaultPrinterAddress, ignoreCase = true))
            }
            filtered.ifEmpty { all }
        }
        val currentAddr = selectedPrinter?.address
        selectedPrinter = candidates.firstOrNull { it.address == currentAddr } ?: pickPreferred(candidates)
    }

    LaunchedEffect(displayedPrinters) {
        val currentAddr = selectedPrinter?.address
        if (currentAddr == null || displayedPrinters.none { it.address == currentAddr }) {
            selectedPrinter = pickPreferred(displayedPrinters)
        }
    }

    val btPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
        )
    } else {
        arrayOf(
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN
        )
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasBtPermission = results.values.all { it }
        if (hasBtPermission) {
            refreshPrinters()
        } else {
            isStatusError = true
            statusMessage = if (isAppBn) {
                "ব্লুটুথ প্রিন্টারের জন্য অনুমতি প্রয়োজন।"
            } else {
                "Bluetooth permission is required to connect to your printer."
            }
        }
    }

    LaunchedEffect(Unit) {
        if (hasBtPermission) {
            refreshPrinters()
        } else {
            btPermissionLauncher.launch(btPermissions)
        }
    }

    Dialog(
        onDismissRequest = { if (!isPrinting && !isTestingFeed) onDismissRequest() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = if (tabletWidth) 840.dp else 780.dp)
                    .padding(vertical = 10.dp),
                shape = RoundedCornerShape(22.dp),
                color = appColors.cardSurface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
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
                                shape = CircleShape,
                                color = appColors.infoAccent.copy(alpha = 0.14f),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Print,
                                        contentDescription = null,
                                        tint = appColors.infoAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = Shop2ThermalPrinter.dialogTitle(request, isAppBn),
                                    fontSize = adaptiveBodySize(16.sp, 18.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = Shop2ThermalPrinter.requestSubtitle(request, shop2Name, isAppBn),
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            enabled = !isPrinting && !isTestingFeed,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("shop2_print_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isAppBn) "বন্ধ করুন" else "Close",
                                tint = appColors.textSecondary
                            )
                        }
                    }

                    // Live Thermal Paper Preview Card
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF1F242D),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isAppBn) "লাইভ থার্মাল প্রিভিউ" else "Live Paper Preview",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFE2E8F0)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF334155)
                                ) {
                                    Text(
                                        text = if (selectedWidth == ThermalPrintingService.PaperWidth.WIDTH_58MM) "58 mm (384 dots)" else "80 mm (576 dots)",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            val bmp = previewBitmap
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 160.dp, max = 310.dp)
                                    .verticalScroll(rememberScrollState()),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                if (bmp == null || bmp.isRecycled) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(160.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 2.5.dp
                                        )
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color.White,
                                        shadowElevation = 4.dp,
                                        modifier = Modifier
                                            .widthIn(
                                                max = if (selectedWidth == ThermalPrintingService.PaperWidth.WIDTH_58MM) 260.dp else 340.dp
                                            )
                                            .fillMaxWidth()
                                            .testTag("shop2_thermal_preview_paper")
                                    ) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Thermal Print Preview",
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Paper Width & Language Toggles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = selectedWidth == ThermalPrintingService.PaperWidth.WIDTH_58MM,
                                onClick = {
                                    selectedWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM
                                    StorePreferences.setPaperSize(context, "58mm")
                                },
                                label = { Text("58 mm", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.navyPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("shop2_print_width_58_chip")
                            )
                            FilterChip(
                                selected = selectedWidth == ThermalPrintingService.PaperWidth.WIDTH_80MM,
                                onClick = {
                                    selectedWidth = ThermalPrintingService.PaperWidth.WIDTH_80MM
                                    StorePreferences.setPaperSize(context, "80mm")
                                },
                                label = { Text("80 mm", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.navyPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("shop2_print_width_80_chip")
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = !isBengaliPrint,
                                onClick = { isBengaliPrint = false },
                                label = { Text("EN", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.navyPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("shop2_print_lang_en_chip")
                            )
                            FilterChip(
                                selected = isBengaliPrint,
                                onClick = { isBengaliPrint = true },
                                label = { Text("বাংলা", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.navyPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("shop2_print_lang_bn_chip")
                            )
                        }
                    }

                    // Bluetooth Printer & Feed Section
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.subtleSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Bluetooth,
                                        contentDescription = null,
                                        tint = appColors.infoAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isAppBn) "ব্লুটুথ থার্মাল প্রিন্টার" else "Bluetooth Thermal Printer",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (pairedDevices.size > likelyPrinters.size && likelyPrinters.isNotEmpty()) {
                                        FilterChip(
                                            selected = showAllDevices,
                                            onClick = {
                                                showAllDevices = !showAllDevices
                                                refreshPrinters()
                                            },
                                            label = { Text(if (isAppBn) "সব" else "All BT", fontSize = 10.5.sp) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    IconButton(
                                        onClick = { refreshPrinters() },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("shop2_refresh_printers_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = if (isAppBn) "রিফ্রেশ" else "Refresh Printers",
                                            tint = appColors.textSecondary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }

                            // Footer feed quick selector
                            Text(
                                text = if (isAppBn) {
                                    "ফুটার ফিড: $footerFeedMm মিমি (~${ThermalPrintingService.mmToDots(footerFeedMm)} ডট)"
                                } else {
                                    "Footer Feed: $footerFeedMm mm (~${ThermalPrintingService.mmToDots(footerFeedMm)} dots)"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ThermalPrintingService.FOOTER_FEED_MM_OPTIONS.forEach { mm ->
                                    val isSelected = footerFeedMm == mm
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            footerFeedMm = mm
                                            StorePreferences.setPaperFeedMm(context, mm)
                                            scope.launch {
                                                StoreInfoManager.saveFooterFeedMm(context, mm)
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = "$mm",
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.navyPrimary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    )
                                }
                            }

                            if (!hasBtPermission) {
                                OutlinedButton(
                                    onClick = { btPermissionLauncher.launch(btPermissions) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("shop2_grant_bt_btn")
                                ) {
                                    Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isAppBn) "ব্লুটুথ অনুমতি দিন" else "Allow Bluetooth Access",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else if (displayedPrinters.isEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (isAppBn) {
                                            "কোনো পেয়ার করা ব্লুটুথ প্রিন্টার পাওয়া যায়নি। প্রথমে ফোনের Bluetooth Settings থেকে প্রিন্টার পেয়ার করুন।"
                                        } else {
                                            "No paired Bluetooth printer found. Pair your 58mm printer in Bluetooth Settings first."
                                        },
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isAppBn) "ব্লুটুথ সেটিংস খুলুন" else "Open Bluetooth Settings",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    displayedPrinters.forEach { device ->
                                        val isSelected = selectedPrinter?.address == device.address
                                        val deviceName = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Printer"
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isSelected) appColors.lightGreenTint else appColors.cardSurface,
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) appColors.successGreen else appColors.cardBorder
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    selectedPrinter = device
                                                    defaultPrinterAddress = device.address
                                                    StorePreferences.setDefaultPrinter(context, deviceName, device.address)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = deviceName,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = appColors.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = device.address,
                                                        fontSize = 10.5.sp,
                                                        color = appColors.textSecondary
                                                    )
                                                }
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = "Selected Printer",
                                                        tint = appColors.successGreen,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                val target = selectedPrinter ?: return@OutlinedButton
                                                scope.launch {
                                                    isTestingFeed = true
                                                    statusMessage = null
                                                    val res = ThermalPrintingService.sendPaperFeedOverBluetooth(
                                                        device = target,
                                                        feedMm = footerFeedMm,
                                                        feedCommandMode = feedCommandMode,
                                                        paperWidth = selectedWidth,
                                                        speedMode = speedMode
                                                    )
                                                    isTestingFeed = false
                                                    res.onSuccess {
                                                        isStatusError = false
                                                        statusMessage = if (isAppBn) {
                                                            "কাগজ ${footerFeedMm} মিমি ফিড করা হয়েছে!"
                                                        } else {
                                                            "Fed paper by ${footerFeedMm} mm!"
                                                        }
                                                    }.onFailure { err ->
                                                        isStatusError = true
                                                        statusMessage = if (isAppBn) {
                                                            "কাগজ ফিড ব্যর্থ: ${err.message ?: "প্রিন্টার চালু আছে কিনা দেখুন"}"
                                                        } else {
                                                            "Feed failed: ${err.message ?: "Check printer power & Bluetooth"}"
                                                        }
                                                    }
                                                }
                                            },
                                            enabled = selectedPrinter != null && !isPrinting && !isTestingFeed,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.2.dp, appColors.infoAccent),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.infoAccent),
                                            modifier = Modifier
                                                .weight(0.9f)
                                                .heightIn(min = 48.dp)
                                                .testTag("shop2_feed_paper_btn")
                                        ) {
                                            if (isTestingFeed) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = appColors.infoAccent
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.ArrowDownward,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isAppBn) "ফিড (${footerFeedMm}মিমি)" else "Feed (${footerFeedMm}mm)",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1
                                                )
                                            }
                                        }

                                        Button(
                                            onClick = {
                                                val target = selectedPrinter ?: return@Button
                                                scope.launch {
                                                    isPrinting = true
                                                    statusMessage = null
                                                    val res = Shop2ThermalPrinter.printRequestOverBluetooth(
                                                        device = target,
                                                        request = request,
                                                        summary = summary,
                                                        shop2Name = shop2Name,
                                                        shop2Phone = shop2Phone,
                                                        storeProfile = storeProfile,
                                                        width = selectedWidth,
                                                        isBengali = isBengaliPrint,
                                                        darkness = printDarkness,
                                                        feedMm = footerFeedMm,
                                                        feedCommandMode = feedCommandMode,
                                                        speedMode = speedMode
                                                    )
                                                    isPrinting = false
                                                    res.onSuccess {
                                                        isStatusError = false
                                                        statusMessage = if (isAppBn) {
                                                            "থার্মাল প্রিন্ট সম্পন্ন হয়েছে!"
                                                        } else {
                                                            "Printed successfully!"
                                                        }
                                                        Toast.makeText(context, statusMessage, Toast.LENGTH_SHORT).show()
                                                    }.onFailure { err ->
                                                        isStatusError = true
                                                        statusMessage = if (isAppBn) {
                                                            "প্রিন্ট ব্যর্থ: ${err.message ?: "প্রিন্টার চালু আছে কিনা দেখুন"}"
                                                        } else {
                                                            "Print failed: ${err.message ?: "Check printer power & Bluetooth"}"
                                                        }
                                                    }
                                                }
                                            },
                                            enabled = selectedPrinter != null && !isPrinting && !isTestingFeed,
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = appColors.successGreen,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier
                                                .weight(1.35f)
                                                .heightIn(min = 48.dp)
                                                .testTag("shop2_confirm_thermal_print_btn")
                                        ) {
                                            if (isPrinting) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.onPrimary
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (isAppBn) "প্রিন্ট হচ্ছে..." else "Printing...",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.Print,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (isAppBn) "প্রিন্ট করুন" else "Print Now",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = !statusMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isStatusError) appColors.lightRedTint else appColors.lightGreenTint,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isStatusError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = if (isStatusError) appColors.accentMaroon else appColors.successGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = statusMessage.orEmpty(),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isStatusError) appColors.accentMaroon else appColors.successGreen
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
