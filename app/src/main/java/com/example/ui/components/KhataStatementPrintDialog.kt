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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.LedgerEntry
import com.example.data.store.StoreInfoManager
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.KhataStatementPartyType
import com.example.util.KhataStatementPrinter
import com.example.util.ThermalPrintingService
import com.example.utils.LedgerBalanceSnapshot
import com.example.utils.LedgerCalculator
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Unified Khata Statement Print dialog shared by both Customer Khata and Supplier Khata.
 * Supports:
 * 1. Multi-page A4 PDF Print / Save as PDF via Android System PrintManager
 * 2. Share A4 PDF via WhatsApp & Android Share Sheet
 * 3. Direct 58mm / 80mm Bluetooth Thermal Printing
 */
@SuppressLint("MissingPermission")
@Composable
fun KhataStatementPrintDialog(
    partyType: KhataStatementPartyType,
    partyId: String,
    partyName: String,
    partyPhone: String,
    partySecondaryMeta: String = "",
    dateFilterKey: String = "All Time",
    filteredEntries: List<LedgerEntry>,
    runningBalancesByEntryId: Map<String, LedgerBalanceSnapshot>,
    liveBalance: Double,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors
    val isAppBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()

    val storeInfoState by StoreInfoManager.state.collectAsState()
    var isBengaliStatement by remember { mutableStateOf(isAppBn) }
    var selectedWidth by remember { mutableStateOf(StorePreferences.getPaperWidth(context)) }
    val printDarkness = remember { StorePreferences.getPrintDarkness(context) }
    var footerFeedMm by remember { mutableStateOf(StoreInfoManager.getFooterFeedMm(context)) }
    val feedCommandMode = remember(storeInfoState.feedCommandMode, storeInfoState.dataStoreLoaded) {
        if (storeInfoState.dataStoreLoaded) {
            storeInfoState.feedCommandMode
        } else {
            StorePreferences.getPaperFeedCommandMode(context)
        }
    }
    val speedMode = remember { StorePreferences.getPrintSpeedMode(context) }

    var hasBtPermission by remember { mutableStateOf(ThermalPrintingService.hasBluetoothPermission(context)) }
    var pairedPrinters by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }
    var selectedPrinter by remember { mutableStateOf<BluetoothDevice?>(null) }

    var isSharingPdf by remember { mutableStateOf(false) }
    var isThermalPrinting by remember { mutableStateOf(false) }
    var isTestingFeed by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isStatusError by remember { mutableStateOf(false) }

    val storeProfile = remember(storeInfoState) {
        StoreInfoManager.getReceiptStoreProfile(context)
    }

    val statementDoc = remember(
        partyType,
        partyId,
        partyName,
        partyPhone,
        partySecondaryMeta,
        dateFilterKey,
        filteredEntries,
        runningBalancesByEntryId,
        liveBalance,
        storeProfile,
        isBengaliStatement
    ) {
        KhataStatementPrinter.buildStatementDocument(
            partyType = partyType,
            partyId = partyId,
            partyName = partyName,
            partyPhone = partyPhone,
            partySecondaryMeta = partySecondaryMeta,
            dateFilterKey = dateFilterKey,
            filteredEntries = filteredEntries,
            runningBalancesByEntryId = runningBalancesByEntryId,
            liveBalance = liveBalance,
            storeProfile = storeProfile,
            isBengali = isBengaliStatement
        )
    }

    fun refreshPrinters() {
        hasBtPermission = ThermalPrintingService.hasBluetoothPermission(context)
        if (!hasBtPermission) {
            pairedPrinters = emptyList()
            selectedPrinter = null
            return
        }
        val list = ThermalPrintingService.getPairedPrinters(context)
        pairedPrinters = list
        val savedAddr = StorePreferences.getDefaultPrinterAddress(context)
        selectedPrinter = list.firstOrNull { it.address == savedAddr }
            ?: selectedPrinter?.let { cur -> list.firstOrNull { it.address == cur.address } }
            ?: list.firstOrNull()
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPrinters()
    }

    LaunchedEffect(Unit) {
        footerFeedMm = StoreInfoManager.readPersistedFooterFeedMm(context)
        refreshPrinters()
    }

    Dialog(
        onDismissRequest = { if (!isThermalPrinting && !isTestingFeed && !isSharingPdf) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = if (isTablet) {
                    Modifier
                        .fillMaxWidth(0.88f)
                        .widthIn(max = 560.dp)
                        .padding(vertical = 16.dp)
                        .testTag("khata_statement_print_dialog")
                } else {
                    Modifier
                        .fillMaxWidth(0.95f)
                        .padding(vertical = 12.dp)
                        .testTag("khata_statement_print_dialog")
                },
                shape = RoundedCornerShape(22.dp),
                color = appColors.cardSurface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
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
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isAppBn) "খাতা স্টেটমেন্ট প্রিন্ট" else "Print Statement",
                                    fontSize = adaptiveBodySize(16.sp, 18.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${statementDoc.partyName} • ${statementDoc.dateFilterLabel}",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            enabled = !isThermalPrinting && !isTestingFeed && !isSharingPdf,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("statement_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isAppBn) "বন্ধ করুন" else "Close",
                                tint = appColors.textSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Statement Summary Preview Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = statementDoc.partyName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = appColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (statementDoc.partyPhone.isNotBlank()) {
                                        Text(
                                            text = "Ph: ${statementDoc.partyPhone}",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = appColors.infoTint
                                ) {
                                    Text(
                                        text = if (isAppBn) "${statementDoc.rows.size}টি লেনদেন" else "${statementDoc.rows.size} entries",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.infoAccent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = appColors.cardBorder)
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StatementMetricColumn(
                                    label = when (partyType) {
                                        KhataStatementPartyType.CUSTOMER -> if (isBengaliStatement) "বাকি যোগ" else "Credit Added"
                                        KhataStatementPartyType.SUPPLIER -> if (isBengaliStatement) "বিল / বাকি" else "Bills / Dues"
                                    },
                                    value = "₹${LedgerCalculator.formatMoney(statementDoc.totalAddedAmount)}",
                                    valueColor = appColors.accentMaroon,
                                    modifier = Modifier.weight(1f)
                                )
                                StatementMetricColumn(
                                    label = when (partyType) {
                                        KhataStatementPartyType.CUSTOMER -> if (isBengaliStatement) "মোট জমা" else "Received"
                                        KhataStatementPartyType.SUPPLIER -> if (isBengaliStatement) "মোট প্রদান" else "Paid"
                                    },
                                    value = "₹${LedgerCalculator.formatMoney(statementDoc.totalPaidAmount)}",
                                    valueColor = appColors.successGreen,
                                    modifier = Modifier.weight(1f)
                                )
                                val closingColor = when {
                                    statementDoc.closingBalance > 0.0 -> appColors.accentMaroon
                                    statementDoc.closingBalance < 0.0 -> appColors.infoAccent
                                    else -> appColors.successGreen
                                }
                                StatementMetricColumn(
                                    label = KhataStatementPrinter.balanceStatusLabel(
                                        partyType = partyType,
                                        balance = statementDoc.closingBalance,
                                        isBengali = isBengaliStatement
                                    ),
                                    value = "₹${LedgerCalculator.formatMoney(abs(statementDoc.closingBalance))}",
                                    valueColor = closingColor,
                                    alignment = Alignment.End,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (statementDoc.rows.isEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (isAppBn) {
                                        "এই সময়কালে কোনো লেনদেন নেই — বর্তমান ব্যালেন্স সারাংশ প্রিন্ট হবে।"
                                    } else {
                                        "No entries in this period — prints a current balance summary statement."
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Statement Language Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAppBn) "স্টেটমেন্টের ভাষা" else "Statement Language",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !isBengaliStatement,
                                onClick = { isBengaliStatement = false },
                                label = { Text("English", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.navyPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("statement_lang_en_chip")
                            )
                            FilterChip(
                                selected = isBengaliStatement,
                                onClick = { isBengaliStatement = true },
                                label = { Text("বাংলা", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.navyPrimary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("statement_lang_bn_chip")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Primary A4 PDF Actions: Print / Save PDF + Share PDF
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                statusMessage = null
                                KhataStatementPrinter.printStatementPdf(context, statementDoc)
                            },
                            enabled = !isThermalPrinting && !isTestingFeed && !isSharingPdf,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = appColors.navyPrimary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("statement_print_pdf_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isAppBn) "PDF প্রিন্ট / সেভ" else "Print / Save PDF",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    isSharingPdf = true
                                    statusMessage = null
                                    val res = KhataStatementPrinter.exportStatementPdfUri(context, statementDoc)
                                    isSharingPdf = false
                                    res.onSuccess { uri ->
                                        KhataStatementPrinter.shareStatementPdfUri(context, uri, statementDoc)
                                    }.onFailure { err ->
                                        isStatusError = true
                                        statusMessage = if (isAppBn) {
                                            "PDF তৈরি করা যায়নি: ${err.message}"
                                        } else {
                                            "Could not create PDF: ${err.message}"
                                        }
                                    }
                                }
                            },
                            enabled = !isThermalPrinting && !isTestingFeed && !isSharingPdf,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.2.dp, appColors.infoAccent),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.infoAccent),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("statement_share_pdf_btn")
                        ) {
                            if (isSharingPdf) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = appColors.infoAccent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isAppBn) "PDF শেয়ার" else "Share PDF",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Bluetooth Thermal Printer Section
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.subtleSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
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
                                        text = if (isAppBn) "থার্মাল প্রিন্টার (Bluetooth)" else "Thermal Printer (Bluetooth)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }

                                IconButton(
                                    onClick = { refreshPrinters() },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("statement_refresh_printers_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = if (isAppBn) "প্রিন্টার রিফ্রেশ করুন" else "Refresh Printers",
                                        tint = appColors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Paper Width Toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isAppBn) "পেপার:" else "Paper:",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                                FilterChip(
                                    selected = selectedWidth == ThermalPrintingService.PaperWidth.WIDTH_58MM,
                                    onClick = {
                                        selectedWidth = ThermalPrintingService.PaperWidth.WIDTH_58MM
                                        StorePreferences.setPaperSize(context, "58mm")
                                    },
                                    label = { Text("58 mm", fontSize = 11.5.sp) },
                                    modifier = Modifier.testTag("statement_width_58_chip")
                                )
                                FilterChip(
                                    selected = selectedWidth == ThermalPrintingService.PaperWidth.WIDTH_80MM,
                                    onClick = {
                                        selectedWidth = ThermalPrintingService.PaperWidth.WIDTH_80MM
                                        StorePreferences.setPaperSize(context, "80mm")
                                    },
                                    label = { Text("80 mm", fontSize = 11.5.sp) },
                                    modifier = Modifier.testTag("statement_width_80_chip")
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Footer Feed (mm): 10 / 15 / 20 / 25 / 30 mm
                            Text(
                                text = if (isAppBn) {
                                    "ফুটার ফিড (মিমি): $footerFeedMm মিমি (~${ThermalPrintingService.mmToDots(footerFeedMm)} ডট)"
                                } else {
                                    "Footer Feed (mm): $footerFeedMm mm (~${ThermalPrintingService.mmToDots(footerFeedMm)} dots)"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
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
                                            .testTag("statement_feed_${mm}mm")
                                    )
                                }
                            }
                            Text(
                                text = if (isAppBn) {
                                    "ফিড মোড: ${feedCommandMode.label(true)}"
                                } else {
                                    "Feed mode: ${feedCommandMode.label(false)}"
                                },
                                fontSize = 10.5.sp,
                                color = appColors.textSecondary
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            if (!hasBtPermission) {
                                OutlinedButton(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            btPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.BLUETOOTH_CONNECT,
                                                    Manifest.permission.BLUETOOTH_SCAN
                                                )
                                            )
                                        } else {
                                            refreshPrinters()
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("statement_grant_bt_btn")
                                ) {
                                    Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isAppBn) "ব্লুটুথ অনুমতি দিন" else "Allow Bluetooth Access",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else if (pairedPrinters.isEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = if (isAppBn) {
                                            "কোনো পেয়ার করা ব্লুটুথ প্রিন্টার পাওয়া যায়নি।"
                                        } else {
                                            "No paired Bluetooth printer found. Pair your thermal printer in Bluetooth Settings first."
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
                                            .heightIn(min = 44.dp)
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
                                // Paired printer chips/rows
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    pairedPrinters.forEach { device ->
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
                                                    StorePreferences.setDefaultPrinter(context, deviceName, device.address)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
                                                        contentDescription = null,
                                                        tint = appColors.successGreen,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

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
                                                    Toast.makeText(context, statusMessage, Toast.LENGTH_SHORT).show()
                                                }.onFailure { err ->
                                                    isStatusError = true
                                                    statusMessage = if (isAppBn) {
                                                        "কাগজ ফিড ব্যর্থ: ${err.message ?: "প্রিন্টার চালু আছে কিনা দেখুন"}"
                                                    } else {
                                                        "Paper feed failed: ${err.message ?: "Check printer power & Bluetooth"}"
                                                    }
                                                }
                                            }
                                        },
                                        enabled = selectedPrinter != null && !isThermalPrinting && !isTestingFeed && !isSharingPdf,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.2.dp, appColors.infoAccent),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.infoAccent),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("statement_test_feed_btn")
                                    ) {
                                        if (isTestingFeed) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = appColors.infoAccent
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (isAppBn) "ফিড হচ্ছে..." else "Feeding...",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDownward,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (isAppBn) "কাগজ ফিড (${footerFeedMm} মিমি)" else "Feed Paper (${footerFeedMm} mm)",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Button(
                                        onClick = {
                                            val target = selectedPrinter ?: return@Button
                                            scope.launch {
                                                isThermalPrinting = true
                                                statusMessage = null
                                                val res = KhataStatementPrinter.printStatementOverBluetooth(
                                                    device = target,
                                                    doc = statementDoc,
                                                    width = selectedWidth,
                                                    darkness = printDarkness,
                                                    feedMm = footerFeedMm,
                                                    feedCommandMode = feedCommandMode,
                                                    speedMode = speedMode
                                                )
                                                isThermalPrinting = false
                                                res.onSuccess {
                                                    isStatusError = false
                                                    statusMessage = if (isAppBn) {
                                                        "থার্মাল প্রিন্ট সম্পন্ন হয়েছে!"
                                                    } else {
                                                        "Thermal statement printed successfully!"
                                                    }
                                                    Toast.makeText(context, statusMessage, Toast.LENGTH_SHORT).show()
                                                }.onFailure { err ->
                                                    isStatusError = true
                                                    statusMessage = if (isAppBn) {
                                                        "থার্মাল প্রিন্ট ব্যর্থ: ${err.message ?: "প্রিন্টার চালু আছে কিনা দেখুন"}"
                                                    } else {
                                                        "Thermal print failed: ${err.message ?: "Check printer power & Bluetooth"}"
                                                    }
                                                }
                                            }
                                        },
                                        enabled = selectedPrinter != null && !isThermalPrinting && !isTestingFeed && !isSharingPdf,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = appColors.successGreen,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("statement_thermal_print_btn")
                                    ) {
                                        if (isThermalPrinting) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (isAppBn) "প্রিন্ট হচ্ছে..." else "Printing...",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Print,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (isAppBn) "থার্মাল প্রিন্ট করুন" else "Print on Thermal Printer",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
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

@Composable
private fun StatementMetricColumn(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    alignment: Alignment.Horizontal = Alignment.Start,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = alignment
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.appColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
