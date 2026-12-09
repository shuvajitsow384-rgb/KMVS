package com.example.ui.screens.settings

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.UnifiedOffersHubDialog
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveTwoCardRow
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveCenteredPage
import com.example.ui.theme.isTabletWidth
import com.example.util.KhataUtils
import com.example.util.ThermalPrintingService
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("MissingPermission")
@Composable
fun BillingHardwareTab(
    isBn: Boolean,
    storeName: String,
    address: String,
    phone: String,
    upiId: String,
    receiptFooter: String,
    paperSize: String,
    onPaperSizeChange: (String) -> Unit,
    onOpenStoreEdit: () -> Unit,
    onOpenKhataInterestSettings: () -> Unit,
    interestSettingsVersion: Int,
    onUpiOrFooterUpdated: (newUpi: String, newFooter: String) -> Unit = { _, _ -> },
    onSavePaymentModes: (List<com.example.data.model.PaymentModeOption>) -> Unit = {},
    khataItemsBackfillProgress: com.example.util.KhataItemsBackfillProgress = com.example.util.KhataItemsBackfillProgress(),
    onRunKhataItemsBackfill: () -> Unit = {},
    onDeliveryChargeSettingsChanged: (enabled: Boolean, chargePaise: Long, freeAbovePaise: Long) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Bluetooth Printer State
    var hasBtPermission by remember {
        mutableStateOf(ThermalPrintingService.hasBluetoothPermission(context))
    }
    var pairedPrinters by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var defaultPrinterName by remember { mutableStateOf(StorePreferences.getDefaultPrinterName(context)) }
    var defaultPrinterAddress by remember { mutableStateOf(StorePreferences.getDefaultPrinterAddress(context)) }
    var showPairedPrinterPicker by remember { mutableStateOf(false) }

    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()

    // Print Tuning State
    var printDarkness by remember { mutableStateOf(StorePreferences.getPrintDarkness(context)) }
    var speedMode by remember { mutableStateOf(StorePreferences.getPrintSpeedMode(context)) }
    var feedMm by remember { mutableIntStateOf(com.example.data.store.StoreInfoManager.getFooterFeedMm(context)) }
    var feedCommandMode by remember { mutableStateOf(StorePreferences.getPaperFeedCommandMode(context)) }

    LaunchedEffect(Unit) {
        feedMm = com.example.data.store.StoreInfoManager.readPersistedFooterFeedMm(context)
    }
    LaunchedEffect(storeInfoState.footerFeedMm, storeInfoState.dataStoreLoaded) {
        if (storeInfoState.dataStoreLoaded) {
            feedMm = storeInfoState.footerFeedMm
        }
    }

    var isPrinting by remember { mutableStateOf(false) }
    var printStatusSuccess by remember { mutableStateOf<Boolean?>(null) }
    var printStatusMessage by remember { mutableStateOf<String?>(null) }

    // Billing & Hardware Policy State
    var scannerBeep by remember { mutableStateOf(StorePreferences.isScannerBeepEnabled(context)) }
    var scannerVibrate by remember { mutableStateOf(StorePreferences.isScannerVibrateEnabled(context)) }
    var scannerContinuous by remember { mutableStateOf(StorePreferences.isScannerContinuousModeEnabled(context)) }
    var scannerDefaultTorch by remember { mutableStateOf(StorePreferences.isScannerDefaultTorchEnabled(context)) }
    var externalScannerEnabled by remember { mutableStateOf(StorePreferences.isExternalScannerEnabled(context)) }
    var showTestScanDialog by remember { mutableStateOf(false) }
    var dynamicUpiQr by remember { mutableStateOf(StorePreferences.isPrintDynamicUpiQrEnabled(context)) }
    var pdfFormat by remember { mutableStateOf(StorePreferences.getPdfReceiptFormat(context)) }
    var currentUpiId by remember(upiId) { mutableStateOf(upiId) }
    var currentFooter by remember(receiptFooter) { mutableStateOf(receiptFooter) }
    var showCustomizePdfUpiDialog by remember { mutableStateOf(false) }

    var billLang by remember { mutableStateOf(StorePreferences.getBillReceiptLang(context)) }
    var smsLang by remember { mutableStateOf(StorePreferences.getSmsNotificationLang(context)) }
    var calcMode by remember { mutableStateOf(StorePreferences.getKhataCalcMode(context)) }
    var autoSendSms by remember { mutableStateOf(StorePreferences.isAutoSendKhataSmsEnabled(context)) }
    var shortSmsEnabled by remember { mutableStateOf(StorePreferences.isShortKhataSmsEnabled(context)) }
    var preferredSmsSubId by remember { mutableIntStateOf(StorePreferences.getPreferredSmsSubscriptionId(context)) }
    var costProtection by remember { mutableStateOf(StorePreferences.isCostPriceProfitProtectionEnabled(context)) }
    var maxDiscountPct by remember { mutableIntStateOf(StorePreferences.getMaxDiscountPct(context)) }
    var showOffersHubDialog by remember { mutableStateOf(false) }
    var showPaymentModesDialog by remember { mutableStateOf(false) }

    val globalInterestRate = remember(interestSettingsVersion) { KhataUtils.getGlobalInterestRate(context) }
    val globalGraceDays = remember(interestSettingsVersion) { KhataUtils.getGlobalGraceDays(context) }

    val activeWidth = if (paperSize == "80mm") {
        ThermalPrintingService.PaperWidth.WIDTH_80MM
    } else {
        ThermalPrintingService.PaperWidth.WIDTH_58MM
    }
    val receiptIsBengali = !billLang.equals("EN", ignoreCase = true)
    val receiptStoreProfile = remember(storeName, storeInfoState.storeNameBn, address, phone, currentUpiId) {
        com.example.util.ReceiptStoreProfile(
            storeName = storeName.trim(),
            storeNameBn = storeInfoState.storeNameBn.trim(),
            address = address.trim(),
            phone = phone.trim(),
            upiVpa = currentUpiId.trim()
        )
    }
    val tuning = ThermalPrintingService.PrintTuningConfig(
        paperWidth = activeWidth,
        darkness = printDarkness,
        isBengali = receiptIsBengali,
        feedMm = feedMm,
        feedCommandMode = feedCommandMode,
        speedMode = speedMode,
        includeDynamicUpiQr = dynamicUpiQr
    )

    val bluetoothPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
    } else {
        arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.all { it }
        hasBtPermission = granted
        if (granted) {
            pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
            if (defaultPrinterAddress.isBlank() && pairedPrinters.isNotEmpty()) {
                val first = pairedPrinters.first()
                val firstName = try { first.name ?: "Bluetooth Printer" } catch (_: Exception) { "Bluetooth Printer" }
                defaultPrinterName = firstName
                defaultPrinterAddress = first.address
                StorePreferences.setDefaultPrinter(context, firstName, first.address)
            }
        }
    }

    LaunchedEffect(hasBtPermission) {
        if (hasBtPermission) {
            pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
            if (defaultPrinterAddress.isBlank() && pairedPrinters.isNotEmpty()) {
                val first = pairedPrinters.first()
                val firstName = try { first.name ?: "Bluetooth Printer" } catch (_: Exception) { "Bluetooth Printer" }
                defaultPrinterName = firstName
                defaultPrinterAddress = first.address
                StorePreferences.setDefaultPrinter(context, firstName, first.address)
            }
        }
    }

    fun resolvePrinterDevice(): BluetoothDevice? {
        return pairedPrinters.firstOrNull { it.address == defaultPrinterAddress } ?: pairedPrinters.firstOrNull()
    }

    fun triggerPrintTestReceipt() {
        if (!hasBtPermission) {
            btPermissionLauncher.launch(bluetoothPermissions)
            return
        }
        val dev = resolvePrinterDevice()
        if (dev == null) {
            Toast.makeText(
                context,
                if (isBn) "অনুগ্রহ করে প্রথমে একটি প্রিন্টার পেয়ার করুন" else "Pair & select a Bluetooth printer first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        isPrinting = true
        printStatusMessage = null
        scope.launch {
            val persistedFeed = com.example.data.store.StoreInfoManager.readPersistedFooterFeedMm(context)
            feedMm = persistedFeed
            val res = ThermalPrintingService.printTestReceiptOverBluetooth(
                device = dev,
                storeProfile = receiptStoreProfile,
                tuning = tuning.copy(feedMm = persistedFeed)
            )
            isPrinting = false
            if (res.isSuccess) {
                printStatusSuccess = true
                printStatusMessage = if (isBn) "টেস্ট রসিদ সফলভাবে প্রিন্ট হয়েছে!" else "Test receipt printed successfully!"
            } else {
                printStatusSuccess = false
                printStatusMessage = res.exceptionOrNull()?.message ?: "Print failed"
            }
        }
    }

    fun triggerPrintTestQr() {
        if (!hasBtPermission) {
            btPermissionLauncher.launch(bluetoothPermissions)
            return
        }
        val dev = resolvePrinterDevice()
        if (dev == null) {
            Toast.makeText(
                context,
                if (isBn) "অনুগ্রহ করে প্রথমে একটি প্রিন্টার পেয়ার করুন" else "Pair & select a Bluetooth printer first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (!com.example.util.UpiQrUrlBuilder.isValidUpiVpa(receiptStoreProfile.upiVpa)) {
            val msg = if (isBn) {
                "পেমেন্ট QR প্রিন্ট করতে স্টোর প্রোফাইলে আপনার UPI ID সেট করুন"
            } else {
                "Set your UPI ID in Store Profile to print payment QR codes"
            }
            printStatusSuccess = false
            printStatusMessage = msg
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            return
        }
        isPrinting = true
        printStatusMessage = null
        scope.launch {
            val persistedFeed = com.example.data.store.StoreInfoManager.readPersistedFooterFeedMm(context)
            feedMm = persistedFeed
            val res = ThermalPrintingService.printTestQrOverBluetooth(
                device = dev,
                storeProfile = receiptStoreProfile,
                tuning = tuning.copy(feedMm = persistedFeed)
            )
            isPrinting = false
            if (res.isSuccess) {
                printStatusSuccess = true
                printStatusMessage = if (isBn) {
                    "টেস্ট QR ও পেমেন্ট লিংক প্রিন্ট হয়েছে!"
                } else {
                    "Test QR & payment link printed successfully!"
                }
            } else {
                printStatusSuccess = false
                printStatusMessage = res.exceptionOrNull()?.message ?: "Test QR print failed"
            }
        }
    }

    val isTablet = isTabletWidth()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SettingsPalette.ScreenBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .adaptiveCenteredPage()
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Bluetooth Thermal Printer & Print Tuning Card
            item {
            SettingsCardContainer(modifier = Modifier.testTag("thermal_printer_settings_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsLeadingBadge(
                        icon = Icons.Default.Print,
                        bgColor = SettingsPalette.MaroonSoftBg,
                        iconTint = SettingsPalette.Maroon
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isBn) "ব্লুটুথ থার্মাল প্রিন্টার" else "Bluetooth Thermal Printer",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SettingsPalette.MaroonSoftBg,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = if (activeWidth == ThermalPrintingService.PaperWidth.WIDTH_80MM) "80mm" else "58mm",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SettingsPalette.Maroon,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (isBn) "ESC/POS হাই-স্পিড রসিদ ও বারকোড প্রিন্টিং" else "ESC/POS High-Speed Receipt & Barcode Printing",
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            if (!hasBtPermission) {
                                btPermissionLauncher.launch(bluetoothPermissions)
                            } else {
                                pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
                                Toast.makeText(
                                    context,
                                    if (isBn) "${pairedPrinters.size}টি প্রিন্টার পাওয়া গেছে" else "Refreshed: ${pairedPrinters.size} paired printer(s)",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier.testTag("refresh_printers_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh paired printers", tint = SettingsPalette.Maroon)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // ACTIVE POS PRINTER sub-card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SettingsPalette.SubtleSurface,
                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ACTIVE POS PRINTER",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = SettingsPalette.TextSecondary
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, SettingsPalette.CardBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(
                                                if (defaultPrinterAddress.isNotBlank()) SettingsPalette.TextSecondary else SettingsPalette.AmberText,
                                                CircleShape
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (defaultPrinterAddress.isNotBlank()) "Standby" else "Not Paired",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = defaultPrinterName.ifBlank { "No Bluetooth Printer Selected" },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (defaultPrinterAddress.isNotBlank()) {
                                "$defaultPrinterAddress • ${if (activeWidth == ThermalPrintingService.PaperWidth.WIDTH_80MM) "80mm / 576 dots" else "58mm / 384 dots"}"
                            } else {
                                "Pair a 58mm/80mm printer in Bluetooth settings and tap Refresh"
                            },
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        val btnHeight = if (isTablet) 48.dp else 44.dp
                        val onReconnectClick: () -> Unit = {
                            if (!hasBtPermission) {
                                btPermissionLauncher.launch(bluetoothPermissions)
                            } else {
                                pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
                                if (pairedPrinters.isEmpty()) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Open Android Bluetooth settings to pair", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    showPairedPrinterPicker = !showPairedPrinterPicker
                                }
                            }
                        }
                        val onTogglePrinterList: () -> Unit = {
                            if (!hasBtPermission) {
                                btPermissionLauncher.launch(bluetoothPermissions)
                            } else {
                                pairedPrinters = ThermalPrintingService.getPairedPrinters(context)
                                showPairedPrinterPicker = !showPairedPrinterPicker
                            }
                        }

                        @Composable
                        fun ReconnectPrinterButton(modifier: Modifier) {
                            OutlinedButton(
                                onClick = onReconnectClick,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = modifier
                                    .height(btnHeight)
                                    .testTag("reconnect_printer_button")
                            ) {
                                Icon(Icons.Default.Bluetooth, contentDescription = null, tint = SettingsPalette.Navy, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "পুনঃসংযোগ" else "Reconnect",
                                    fontSize = adaptiveBodySize(12.sp, 14.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.TextPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        @Composable
                        fun PrintTestReceiptButton(modifier: Modifier) {
                            Button(
                                onClick = { triggerPrintTestReceipt() },
                                enabled = !isPrinting,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = modifier
                                    .height(btnHeight)
                                    .testTag("thermal_test_print_button")
                            ) {
                                if (isPrinting) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "টেস্ট রসিদ" else "Print Test Receipt",
                                    fontSize = adaptiveBodySize(12.sp, 13.sp),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        @Composable
                        fun PrinterDropdownButton() {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                                modifier = Modifier
                                    .size(btnHeight)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onTogglePrinterList)
                                    .testTag("toggle_paired_printer_list")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (showPairedPrinterPicker) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Select paired printer",
                                        tint = SettingsPalette.TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            if (maxWidth >= 340.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ReconnectPrinterButton(Modifier.weight(1f))
                                    PrintTestReceiptButton(Modifier.weight(1.3f))
                                    PrinterDropdownButton()
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ReconnectPrinterButton(Modifier.weight(1f))
                                        PrinterDropdownButton()
                                    }
                                    PrintTestReceiptButton(Modifier.fillMaxWidth())
                                }
                            }
                        }

                        AnimatedVisibility(visible = showPairedPrinterPicker) {
                            Column(
                                modifier = Modifier.padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (pairedPrinters.isEmpty()) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                            } catch (_: Exception) {
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (isBn) "ব্লুটুথ সেটিংস খুলুন" else "Open Android Bluetooth Settings", fontSize = 12.sp)
                                    }
                                } else {
                                    pairedPrinters.forEach { device ->
                                        val devName = try { device.name ?: "Bluetooth Printer" } catch (_: Exception) { "Bluetooth Printer" }
                                        val isSelected = defaultPrinterAddress == device.address
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSelected) SettingsPalette.MaroonSoftBg else SettingsPalette.CardSurface,
                                            border = BorderStroke(1.dp, if (isSelected) SettingsPalette.Maroon else SettingsPalette.CardBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    defaultPrinterName = devName
                                                    defaultPrinterAddress = device.address
                                                    StorePreferences.setDefaultPrinter(context, devName, device.address)
                                                    showPairedPrinterPicker = false
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(devName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                Text(device.address, fontSize = 10.sp, color = SettingsPalette.TextSecondary)
                                                if (isSelected) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SettingsPalette.Maroon, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = printStatusMessage != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (printStatusSuccess == true) SettingsPalette.GreenSoftBg else SettingsPalette.MaroonSoftBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (printStatusSuccess == true) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (printStatusSuccess == true) SettingsPalette.Green else SettingsPalette.Maroon,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = printStatusMessage ?: "",
                                        fontSize = 11.sp,
                                        color = if (printStatusSuccess == true) SettingsPalette.Green else SettingsPalette.Maroon
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = SettingsPalette.Divider)

                PrinterTuningSection(
                    isBn = isBn,
                    storeProfile = receiptStoreProfile,
                    tuning = tuning,
                    isPrinting = isPrinting,
                    onPaperWidthChange = { width ->
                        val sizeStr = if (width == ThermalPrintingService.PaperWidth.WIDTH_80MM) "80mm" else "58mm"
                        StorePreferences.setPaperSize(context, sizeStr)
                        onPaperSizeChange(sizeStr)
                    },
                    onReceiptLanguageChange = { useBengali ->
                        val langCode = if (useBengali) "BN" else "EN"
                        billLang = langCode
                        StorePreferences.setBillReceiptLang(context, langCode)
                    },
                    onDarknessChange = { level ->
                        printDarkness = level
                        StorePreferences.setPrintDarkness(context, level)
                    },
                    onFeedMmChange = { mm ->
                        feedMm = mm
                        StorePreferences.setPaperFeedMm(context, mm)
                        scope.launch {
                            com.example.data.store.StoreInfoManager.saveFooterFeedMm(context, mm)
                        }
                    },
                    onFeedCommandModeChange = { mode ->
                        feedCommandMode = mode
                        StorePreferences.setPaperFeedCommandMode(context, mode)
                        scope.launch {
                            com.example.data.store.StoreInfoManager.saveFeedCommandMode(context, mode)
                        }
                    },
                    onSpeedModeChange = { mode ->
                        speedMode = mode
                        StorePreferences.setPrintSpeedMode(context, mode)
                    },
                    onTestFeedClick = {
                        val dev = resolvePrinterDevice()
                        if (dev == null) {
                            Toast.makeText(
                                context,
                                if (isBn) "টিয়ার-বার ফিড পরীক্ষা করতে আগে প্রিন্টার নির্বাচন করুন" else "Select a paired Bluetooth printer to test feed",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            scope.launch {
                                val res = ThermalPrintingService.sendPaperFeedOverBluetooth(
                                    device = dev,
                                    feedMm = feedMm,
                                    feedCommandMode = feedCommandMode,
                                    paperWidth = tuning.paperWidth,
                                    speedMode = speedMode
                                )
                                val dots = ThermalPrintingService.mmToDots(feedMm)
                                Toast.makeText(
                                    context,
                                    if (res.isSuccess) "Fed $feedMm mm ($dots dots)" else (res.exceptionOrNull()?.message ?: "Feed failed"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onPrintTestReceiptClick = { triggerPrintTestReceipt() },
                    onPrintTestQrClick = { triggerPrintTestQr() }
                )
            }
        }

        // 2 & 3. Scanner Settings + PDF Receipts & UPI Payment QR (2 columns on Expanded tablet)
        item {
            AdaptiveTwoCardRow(
                spacing = 14.dp,
                first = {
                    ScannerSettingsCard(
                        isBn = isBn,
                        beepEnabled = scannerBeep,
                        vibrateEnabled = scannerVibrate,
                        continuousModeEnabled = scannerContinuous,
                        defaultTorchEnabled = scannerDefaultTorch,
                        externalScannerEnabled = externalScannerEnabled,
                        onBeepChange = { enabled ->
                            scannerBeep = enabled
                            StorePreferences.setScannerBeepEnabled(context, enabled)
                        },
                        onVibrateChange = { enabled ->
                            scannerVibrate = enabled
                            StorePreferences.setScannerVibrateEnabled(context, enabled)
                        },
                        onContinuousModeChange = { enabled ->
                            scannerContinuous = enabled
                            StorePreferences.setScannerContinuousModeEnabled(context, enabled)
                        },
                        onDefaultTorchChange = { enabled ->
                            scannerDefaultTorch = enabled
                            StorePreferences.setScannerDefaultTorchEnabled(context, enabled)
                        },
                        onExternalScannerChange = { enabled ->
                            externalScannerEnabled = enabled
                            StorePreferences.setExternalScannerEnabled(context, enabled)
                            com.example.util.HardwareScannerManager.isEnabled = enabled
                        },
                        onOpenTestScan = { showTestScanDialog = true }
                    )
                },
                second = {
                    PdfAndUpiQrCard(
                        isBn = isBn,
                        upiId = currentUpiId,
                        pdfFormat = pdfFormat,
                        dynamicUpiQrEnabled = dynamicUpiQr,
                        onToggleDynamicQr = { enabled ->
                            dynamicUpiQr = enabled
                            StorePreferences.setPrintDynamicUpiQrEnabled(context, enabled)
                            scope.launch {
                                com.example.data.store.StoreInfoManager.saveDynamicUpiQrEnabled(context, enabled)
                            }
                        },
                        onCustomizeClick = { showCustomizePdfUpiDialog = true }
                    )
                }
            )
        }

        // 3b. Custom Payment Modes (Cash, UPI, Credit + custom modes synced in store_settings)
        item {
            PaymentModesSettingsCard(
                isBn = isBn,
                paymentModes = storeInfoState.paymentModes,
                onOpenManager = { showPaymentModesDialog = true }
            )
        }

        // 3c. Delivery Charge Policy & Post-Completion WhatsApp Bill Toggle
        item {
            DeliveryChargeSettingsCard(
                isBn = isBn,
                onDeliveryChargeSettingsChanged = onDeliveryChargeSettingsChanged
            )
        }

        // 4 & 5. Bill & SMS Language + Khata Interest & Credit Policy (2 columns on Expanded tablet)
        item {
            AdaptiveTwoCardRow(
                spacing = 14.dp,
                first = {
                    BillAndSmsLanguageCard(
                        isBn = isBn,
                        billLang = billLang,
                        smsLang = smsLang,
                        onBillLangChange = { lang ->
                            billLang = lang
                            StorePreferences.setBillReceiptLang(context, lang)
                        },
                        onSmsLangChange = { lang ->
                            smsLang = lang
                            StorePreferences.setSmsNotificationLang(context, lang)
                        }
                    )
                },
                second = {
                    KhataInterestPolicyCard(
                        isBn = isBn,
                        interestRate = globalInterestRate,
                        graceDays = globalGraceDays,
                        calcMode = calcMode,
                        onToggleCalcMode = {
                            val next = if (calcMode == "COMPOUNDING") "SIMPLE" else "COMPOUNDING"
                            calcMode = next
                            StorePreferences.setKhataCalcMode(context, next)
                            Toast.makeText(context, "Interest Calc Mode: $next", Toast.LENGTH_SHORT).show()
                        },
                        onConfigureClick = onOpenKhataInterestSettings,
                        khataItemsBackfillProgress = khataItemsBackfillProgress,
                        onRunKhataItemsBackfill = onRunKhataItemsBackfill
                    )
                }
            )
        }

        // 6, 7 & 8: Auto-Send Khata Credit SMS, Cost Price Profit Protection, Unified Offers & Promotions
        item {
            AutoKhataSmsAndProtectionsSection(
                isBn = isBn,
                storeName = storeName,
                smsLang = smsLang,
                upiVpa = currentUpiId,
                creditDays = globalGraceDays,
                monthlyInterestRate = globalInterestRate,
                autoSendSms = autoSendSms,
                shortSmsEnabled = shortSmsEnabled,
                preferredSmsSubId = preferredSmsSubId,
                costProtectionEnabled = costProtection,
                maxDiscountWithoutApprovalPct = maxDiscountPct,
                onToggleAutoSms = { enabled ->
                    autoSendSms = enabled
                    StorePreferences.setAutoSendKhataSmsEnabled(context, enabled)
                },
                onToggleShortSms = { enabled ->
                    shortSmsEnabled = enabled
                    StorePreferences.setShortKhataSmsEnabled(context, enabled)
                },
                onPreferredSmsSubIdChange = { subId ->
                    preferredSmsSubId = subId
                    StorePreferences.setPreferredSmsSubscriptionId(context, subId)
                },
                onToggleCostProtection = { enabled ->
                    costProtection = enabled
                    StorePreferences.setCostPriceProfitProtectionEnabled(context, enabled)
                },
                onMaxDiscountWithoutApprovalPctChange = { pct ->
                    maxDiscountPct = pct.coerceIn(0, 100)
                    StorePreferences.setMaxDiscountPct(context, maxDiscountPct)
                },
                onOpenOffersHub = { showOffersHubDialog = true }
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    if (showCustomizePdfUpiDialog) {
        CustomizePdfUpiDialog(
            isBn = isBn,
            initialUpiId = currentUpiId,
            initialFormat = pdfFormat,
            initialFooter = currentFooter,
            onSave = { newUpi, newFormat, newFooter ->
                currentUpiId = newUpi
                pdfFormat = newFormat
                currentFooter = newFooter
                StorePreferences.setPdfReceiptFormat(context, newFormat)
                StorePreferences.saveStoreInfo(
                    context = context,
                    name = storeName,
                    proprietor = StorePreferences.getProprietor(context),
                    phone = phone,
                    address = address,
                    upiId = newUpi,
                    receiptFooter = newFooter,
                    paperSize = paperSize
                )
                onUpiOrFooterUpdated(newUpi, newFooter)
                Toast.makeText(
                    context,
                    if (isBn) "PDF ও UPI সেটিংস সংরক্ষিত হয়েছে" else "PDF & UPI QR settings saved",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { showCustomizePdfUpiDialog = false }
        )
    }

    if (showOffersHubDialog) {
        UnifiedOffersHubDialog(
            onDismissRequest = { showOffersHubDialog = false }
        )
    }

    if (showTestScanDialog) {
        com.example.ui.components.TestBarcodeScanDialog(
            isBn = isBn,
            onDismissRequest = { showTestScanDialog = false }
        )
    }

    if (showPaymentModesDialog) {
        PaymentModesManagerDialog(
            isBn = isBn,
            initialModes = storeInfoState.paymentModes,
            onSaveModes = { updatedModes ->
                onSavePaymentModes(updatedModes)
            },
            onDismiss = { showPaymentModesDialog = false }
        )
    }
}

@Composable
internal fun SettingsCardContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SettingsPalette.CardSurface,
        border = BorderStroke(1.dp, SettingsPalette.CardBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
internal fun SettingsLeadingBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    bgColor: Color,
    iconTint: Color
) {
    Surface(
        shape = CircleShape,
        color = bgColor,
        modifier = Modifier.size(42.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}
