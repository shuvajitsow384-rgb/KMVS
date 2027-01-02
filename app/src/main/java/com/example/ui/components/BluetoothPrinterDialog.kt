package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PictureAsPdf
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.ReceiptPrinter
import com.example.util.ThermalPrintingService
import kotlinx.coroutines.launch

@SuppressLint("MissingPermission")
@Composable
fun BluetoothPrinterDialog(
    sale: Sale,
    items: List<SaleItem>,
    onDismissRequest: () -> Unit,
    customerRunningBalance: Double? = null,
    initialIsBengali: Boolean? = null,
    isEstimate: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isAppBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    if (items.isEmpty()) {
        LaunchedEffect(Unit) {
            onDismissRequest()
        }
        return
    }

    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    var isBengaliPrint by remember {
        mutableStateOf(initialIsBengali ?: com.example.ui.screens.StorePreferences.isReceiptBengali(context))
    }
    var selectedWidth by remember { mutableStateOf(com.example.ui.screens.StorePreferences.getPaperWidth(context)) }
    val printDarkness = remember { com.example.ui.screens.StorePreferences.getPrintDarkness(context) }
    var footerFeedMm by remember { mutableStateOf(com.example.data.store.StoreInfoManager.getFooterFeedMm(context)) }
    val feedCommandMode = remember { com.example.ui.screens.StorePreferences.getPaperFeedCommandMode(context) }
    val includeDynamicUpiQr = remember { com.example.ui.screens.StorePreferences.isPrintDynamicUpiQrEnabled(context) }
    val printSpeedMode = remember { com.example.ui.screens.StorePreferences.getPrintSpeedMode(context) }
    val defaultPrinterAddress = remember { com.example.ui.screens.StorePreferences.getDefaultPrinterAddress(context) }

    LaunchedEffect(Unit) {
        footerFeedMm = com.example.data.store.StoreInfoManager.readPersistedFooterFeedMm(context)
    }
    LaunchedEffect(storeInfoState.footerFeedMm, storeInfoState.dataStoreLoaded) {
        if (storeInfoState.dataStoreLoaded) {
            footerFeedMm = storeInfoState.footerFeedMm
        }
    }

    var pairedDevices by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var showAllDevices by remember { mutableStateOf(false) }
    var selectedDevice by remember { mutableStateOf<BluetoothDevice?>(null) }

    var isPrinting by remember { mutableStateOf(false) }
    var isTestingFeed by remember { mutableStateOf(false) }
    var printStatusMessage by remember { mutableStateOf<String?>(null) }
    var isSuccess by remember { mutableStateOf<Boolean?>(null) }
    var hasPermission by remember { mutableStateOf(ThermalPrintingService.hasBluetoothPermission(context)) }

    val filteredPrinters = remember(pairedDevices, defaultPrinterAddress) {
        pairedDevices.filter { device ->
            ThermalPrintingService.isLikelyPrinter(device) ||
                (defaultPrinterAddress.isNotBlank() && device.address.equals(defaultPrinterAddress, ignoreCase = true))
        }
    }
    val displayedDevices = remember(pairedDevices, filteredPrinters, showAllDevices) {
        if (showAllDevices) pairedDevices else filteredPrinters
    }

    val bluetoothPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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

    fun pickPreferredDevice(devices: List<BluetoothDevice>): BluetoothDevice? {
        if (devices.isEmpty()) return null
        return devices.firstOrNull {
            defaultPrinterAddress.isNotBlank() && it.address.equals(defaultPrinterAddress, ignoreCase = true)
        } ?: devices.first()
    }

    fun refreshPairedDevices() {
        val all = ThermalPrintingService.getPairedPrinters(context)
        pairedDevices = all
        val candidates = if (showAllDevices) {
            all
        } else {
            all.filter { device ->
                ThermalPrintingService.isLikelyPrinter(device) ||
                    (defaultPrinterAddress.isNotBlank() && device.address.equals(defaultPrinterAddress, ignoreCase = true))
            }
        }
        val currentAddr = selectedDevice?.address
        selectedDevice = candidates.firstOrNull { it.address == currentAddr } ?: pickPreferredDevice(candidates)
    }

    LaunchedEffect(displayedDevices) {
        val currentAddr = selectedDevice?.address
        if (currentAddr == null || displayedDevices.none { it.address == currentAddr }) {
            selectedDevice = pickPreferredDevice(displayedDevices)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        hasPermission = allGranted
        if (allGranted) {
            refreshPairedDevices()
        } else {
            Toast.makeText(
                context,
                if (isAppBn) "ব্লুটুথ অনুমতি প্রয়োজন" else "Bluetooth permission is required to print",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(bluetoothPermissions)
        } else {
            refreshPairedDevices()
        }
    }

    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = if (tabletWidth) 820.dp else 760.dp)
                    .padding(vertical = 12.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = appColors.bottomBarSelectedPill,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Bluetooth,
                                        contentDescription = null,
                                        tint = appColors.navyPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isAppBn) "ব্লুটুথ থার্মাল প্রিন্টার" else "Bluetooth Thermal Printer",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = when {
                                        isEstimate && isAppBn -> "আনুমানিক বিল প্রিন্ট (অপরিশোধিত)"
                                        isEstimate -> "Estimate Slip Printing (Not Paid)"
                                        isAppBn -> "ESC/POS রসিদ মুদ্রণ"
                                        else -> "ESC/POS Receipt Printing"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .then(if (tabletWidth) Modifier.size(TABLET_MIN_TOUCH_TARGET) else Modifier)
                        ) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Paper Width Selector: 58 mm vs 80 mm
                    Text(
                        text = if (isAppBn) "কাগজের প্রস্থ নির্বাচন (Paper Width):" else "Paper Width:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThermalPrintingService.PaperWidth.entries.forEach { width ->
                            val isSelected = selectedWidth == width
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedWidth = width
                                    com.example.ui.screens.StorePreferences.setPaperSize(
                                        context,
                                        if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) "80mm" else "58mm"
                                    )
                                },
                                label = {
                                    Text(
                                        width.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.primaryButtonBg,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Language Toggle: Bengali vs English (prints ONE language only)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAppBn) "ভাষা (Language):" else "Receipt Language:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = isBengaliPrint,
                                onClick = {
                                    isBengaliPrint = true
                                    com.example.ui.screens.StorePreferences.setBillReceiptLang(context, "BN")
                                },
                                label = { Text("বাংলা (Bengali)", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF15803D),
                                    selectedLabelColor = Color.White
                                )
                            )
                            FilterChip(
                                selected = !isBengaliPrint,
                                onClick = {
                                    isBengaliPrint = false
                                    com.example.ui.screens.StorePreferences.setBillReceiptLang(context, "EN")
                                },
                                label = { Text("English", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF15803D),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Footer Feed (mm): 10 / 15 / 20 / 25 / 30 mm (default 20 mm = 160 dots at 203 dpi)
                    Text(
                        text = if (isAppBn) {
                            "ফুটার ফিড (মিমি): $footerFeedMm মিমি (~${ThermalPrintingService.mmToDots(footerFeedMm)} ডট)"
                        } else {
                            "Footer Feed (mm): $footerFeedMm mm (~${ThermalPrintingService.mmToDots(footerFeedMm)} dots)"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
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
                                    com.example.ui.screens.StorePreferences.setPaperFeedMm(context, mm)
                                    scope.launch {
                                        com.example.data.store.StoreInfoManager.saveFooterFeedMm(context, mm)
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
                                    selectedContainerColor = appColors.primaryButtonBg,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bluetooth_dialog_feed_${mm}mm")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isAppBn) {
                            "ডার্কনেস: ${printDarkness.label(true)} • ফিড: $footerFeedMm মিমি (${feedCommandMode.label(true)})"
                        } else {
                            "Darkness: ${printDarkness.label(false)} • Feed: $footerFeedMm mm (${feedCommandMode.label(false)})"
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Paired Printers Header + Refresh + "Show all devices" toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAppBn) {
                                    if (showAllDevices) "সকল পেয়ার্ড ডিভাইস (${displayedDevices.size})"
                                    else "পেয়ার্ড প্রিন্টার (${displayedDevices.size})"
                                } else {
                                    if (showAllDevices) "All Paired Devices (${displayedDevices.size})"
                                    else "Paired Printers (${displayedDevices.size})"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isAppBn) "সব দেখান" else "Show all devices",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Switch(
                                checked = showAllDevices,
                                onCheckedChange = { showAllDevices = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = appColors.primaryButtonBg),
                                modifier = Modifier.testTag("bluetooth_show_all_devices_toggle")
                            )
                            IconButton(
                                onClick = {
                                    if (!hasPermission) {
                                        permissionLauncher.launch(bluetoothPermissions)
                                    } else {
                                        refreshPairedDevices()
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Taller, dedicated scrollable paired-devices container (never overlaps banner below)
                    if (!hasPermission) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = appColors.lightGoldTint),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = if (isAppBn) "ব্লুটুথ ডিভাইস খুঁজতে অনুমতি প্রয়োজন" else "Bluetooth permission is required to list paired printers.",
                                    fontSize = 12.sp,
                                    color = appColors.warningAccent
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { permissionLauncher.launch(bluetoothPermissions) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFD97706),
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(if (isAppBn) "অনুমতি দিন" else "Grant Permission", fontSize = 12.sp)
                                }
                            }
                        }
                    } else if (pairedDevices.isEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BluetoothSearching,
                                    contentDescription = null,
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isAppBn) "কোনো সংযুক্ত প্রিন্টার পাওয়া যায়নি" else "No paired Bluetooth printers found",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isAppBn) "প্রথমে ফোনের ব্লুটুথ সেটিংসে গিয়ে আপনার থার্মাল প্রিন্টারটি পেয়ার (Pair) করে নিন।" else "Please pair your POS printer in Android Bluetooth Settings first.",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                                )
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Cannot open Bluetooth settings", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isAppBn) "ব্লুটুথ সেটিংস খুলুন" else "Open Bluetooth Settings", fontSize = 11.sp)
                                }
                            }
                        }
                    } else if (displayedDevices.isEmpty() && !showAllDevices) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Print,
                                    contentDescription = null,
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isAppBn) {
                                        "${pairedDevices.size}টি পেয়ার্ড ডিভাইসের মধ্যে কোনো প্রিন্টার শনাক্ত হয়নি"
                                    } else {
                                        "No printers detected among ${pairedDevices.size} paired devices"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    color = appColors.textPrimary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { showAllDevices = true },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("bluetooth_show_all_devices_empty_button")
                                ) {
                                    Text(if (isAppBn) "সকল ডিভাইস দেখান" else "Show all devices", fontSize = 12.sp)
                                }
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 148.dp, max = if (tabletWidth) 280.dp else 240.dp)
                                .testTag("bluetooth_paired_devices_list"),
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                displayedDevices.forEach { device ->
                                    val isSelected = selectedDevice?.address == device.address
                                    val deviceName = try {
                                        device.name?.takeIf { it.isNotBlank() } ?: "Unknown Printer"
                                    } catch (_: Exception) {
                                        "Bluetooth Device"
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) appColors.bottomBarSelectedPill else appColors.cardSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .clickable { selectedDevice = device }
                                            .border(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) appColors.primaryButtonBg else appColors.cardBorder,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Print,
                                                contentDescription = null,
                                                tint = if (isSelected) appColors.navyPrimary else appColors.textMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = deviceName,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 13.sp,
                                                    color = appColors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = device.address,
                                                    fontSize = 10.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = "Selected",
                                                    tint = appColors.successGreen,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Dedicated non-overlapping status banner row BELOW the device list
                    AnimatedVisibility(visible = printStatusMessage != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .testTag("bluetooth_print_status_banner")
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSuccess == true) appColors.lightGreenTint else appColors.lightRedTint,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSuccess == true) appColors.successGreen.copy(alpha = 0.35f)
                                    else appColors.returnBorder
                                )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSuccess == true) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (isSuccess == true) appColors.successGreen else appColors.dangerAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = printStatusMessage ?: "",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isSuccess == true) appColors.successGreen else appColors.dangerAccent,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Primary Action: Print via Bluetooth
                    Button(
                        onClick = {
                            val device = selectedDevice
                            if (device == null) {
                                Toast.makeText(
                                    context,
                                    if (isAppBn) "অনুগ্রহ করে একটি প্রিন্টার নির্বাচন করুন" else "Please select a printer",
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@Button
                            }
                            isPrinting = true
                            printStatusMessage = if (isAppBn) "প্রিন্টারে সংযোগ স্থাপন করা হচ্ছে..." else "Connecting to Bluetooth printer..."
                            isSuccess = null

                            scope.launch {
                                val storeProfile = com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context)
                                val result = ThermalPrintingService.printReceiptOverBluetooth(
                                    device = device,
                                    sale = sale,
                                    items = items,
                                    width = selectedWidth,
                                    isBengali = isBengaliPrint,
                                    storeProfile = storeProfile,
                                    darkness = printDarkness,
                                    feedMm = footerFeedMm,
                                    feedCommandMode = feedCommandMode,
                                    speedMode = printSpeedMode,
                                    includeUpiQr = includeDynamicUpiQr,
                                    customerRunningBalance = customerRunningBalance,
                                    isEstimate = isEstimate
                                )
                                isPrinting = false
                                if (result.isSuccess) {
                                    isSuccess = true
                                    printStatusMessage = when {
                                        isEstimate && isAppBn -> "✓ আনুমানিক বিল প্রিন্ট হয়েছে!"
                                        isEstimate -> "✓ Estimate bill printed!"
                                        isAppBn -> "✓ সফলভাবে প্রিন্ট হয়েছে!"
                                        else -> "✓ Receipt printed successfully!"
                                    }
                                } else {
                                    isSuccess = false
                                    val errMsg = result.exceptionOrNull()?.message ?: "Connection failed"
                                    printStatusMessage = if (isAppBn) "ত্রুটি: প্রিন্টারে সংযোগ বিচ্ছিন্ন ($errMsg)" else "Error: $errMsg"
                                }
                            }
                        },
                        enabled = !isPrinting && !isTestingFeed && selectedDevice != null && items.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("bluetooth_print_action_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        )
                    ) {
                        if (isPrinting) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isAppBn) "প্রিন্ট হচ্ছে..." else "Printing...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(imageVector = Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isAppBn) "থার্মাল প্রিন্ট করুন (${selectedWidth.label})" else "Print via Bluetooth (${selectedWidth.label})",
                                fontSize = adaptiveBodySize(14.sp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Secondary Actions: Test Feed + System Print / PDF Fallback
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val device = selectedDevice
                                if (device == null) {
                                    Toast.makeText(
                                        context,
                                        if (isAppBn) "অনুগ্রহ করে একটি প্রিন্টার নির্বাচন করুন" else "Please select a printer",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@OutlinedButton
                                }
                                isTestingFeed = true
                                printStatusMessage = if (isAppBn) "কাগজ ফিড পরীক্ষা হচ্ছে ($footerFeedMm মিমি)..." else "Testing paper feed ($footerFeedMm mm)..."
                                isSuccess = null
                                scope.launch {
                                    val res = ThermalPrintingService.sendPaperFeedOverBluetooth(
                                        device = device,
                                        feedMm = footerFeedMm,
                                        feedCommandMode = feedCommandMode,
                                        paperWidth = selectedWidth,
                                        speedMode = com.example.ui.screens.StorePreferences.getPrintSpeedMode(context)
                                    )
                                    isTestingFeed = false
                                    if (res.isSuccess) {
                                        isSuccess = true
                                        val dots = ThermalPrintingService.mmToDots(footerFeedMm)
                                        printStatusMessage = if (isAppBn) {
                                            "✓ $footerFeedMm মিমি ($dots ডট) ফিড পাঠানো হয়েছে"
                                        } else {
                                            "✓ Fed $footerFeedMm mm ($dots dots) via ${feedCommandMode.label(false)}"
                                        }
                                    } else {
                                        isSuccess = false
                                        val err = res.exceptionOrNull()?.message ?: "Feed failed"
                                        printStatusMessage = if (isAppBn) "ফিড ত্রুটি: $err" else "Feed error: $err"
                                    }
                                }
                            },
                            enabled = !isPrinting && !isTestingFeed && selectedDevice != null,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("bluetooth_dialog_test_feed_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isTestingFeed) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = if (isAppBn) "টেস্ট ফিড (${footerFeedMm} মিমি)" else "Test feed (${footerFeedMm}mm)",
                                fontSize = adaptiveBodySize(12.sp),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (!isEstimate) {
                            OutlinedButton(
                                onClick = {
                                    ReceiptPrinter.printReceipt(
                                        context = context,
                                        sale = sale,
                                        items = items,
                                        isBengali = isBengaliPrint,
                                        customerRunningBalance = customerRunningBalance
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("system_print_fallback_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(imageVector = Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isAppBn) "PDF / সিস্টেম প্রিন্ট" else "PDF / Print", fontSize = adaptiveBodySize(12.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}
