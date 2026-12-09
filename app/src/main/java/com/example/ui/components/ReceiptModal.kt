package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.data.model.Customer
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.store.StoreInfoManager
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.appColors
import com.example.util.BengaliReceiptTranslator
import com.example.util.CustomerNotificationService
import com.example.util.NotificationChannel
import com.example.util.KhataLinkHelper
import com.example.util.ReceiptExportHelper
import com.example.util.ReceiptPrinter
import com.example.util.ThermalPrintingService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Hosts full-screen modal overlays directly inside the Activity's own root Box
 * (above the Scaffold / NavigationBar) so edge-to-edge WindowInsets and viewport
 * bounds are always exact on every OEM, tablet, and Android 15/16 device.
 * Supports a LIFO stack so nested full-screen modals (e.g., Sales History -> Receipt Preview)
 * preserve underlying scroll and selection state.
 */
class FullScreenOverlayHostState {
    private val _overlays = androidx.compose.runtime.mutableStateListOf<Pair<Any, @Composable () -> Unit>>()
    val overlays: List<Pair<Any, @Composable () -> Unit>> get() = _overlays
    val activeContent: (@Composable () -> Unit)? get() = _overlays.lastOrNull()?.second

    fun show(token: Any, content: @Composable () -> Unit) {
        val existingIdx = _overlays.indexOfFirst { it.first === token }
        if (existingIdx >= 0) {
            _overlays[existingIdx] = token to content
        } else {
            _overlays.add(token to content)
        }
    }

    fun dismiss(token: Any) {
        _overlays.removeAll { it.first === token }
    }
}

val LocalFullScreenOverlayHost = staticCompositionLocalOf<FullScreenOverlayHostState?> { null }

/**
 * Traverses up the ViewParent hierarchy to find whether the current view is hosted
 * inside an android.app.Dialog window via DialogWindowProvider.
 */
fun findDialogWindowProvider(view: android.view.View): DialogWindowProvider? {
    var cur: android.view.ViewParent? = view.parent
    while (cur != null) {
        if (cur is DialogWindowProvider) return cur
        cur = cur.parent
    }
    return null
}

private sealed interface QuickPrintState {
    data object Idle : QuickPrintState
    data object Printing : QuickPrintState
    data class Success(val printerName: String) : QuickPrintState
    data class Error(val message: String) : QuickPrintState
}

@Composable
fun ReceiptModal(
    sale: Sale,
    items: List<SaleItem>,
    onDismissRequest: () -> Unit,
    customerPhone: String = "",
    customerBalance: Double? = null,
    customer: Customer? = null,
    onEnsureShareToken: ((String, (String?) -> Unit) -> Unit)? = null,
    autoPrintOnOpen: Boolean = false
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) {
            onDismissRequest()
        }
        return
    }

    val overlayHost = LocalFullScreenOverlayHost.current
    val currentView = LocalView.current
    val isHostedInsideDialog = findDialogWindowProvider(currentView) != null

    if (overlayHost != null && !isHostedInsideDialog) {
        val overlayToken = remember { Any() }
        val latestSale by rememberUpdatedState(sale)
        val latestItems by rememberUpdatedState(items)
        val latestCustomerPhone by rememberUpdatedState(customerPhone)
        val latestCustomerBalance by rememberUpdatedState(customerBalance)
        val latestCustomer by rememberUpdatedState(customer)
        val latestOnEnsureShareToken by rememberUpdatedState(onEnsureShareToken)
        val latestOnDismiss by rememberUpdatedState(onDismissRequest)

        DisposableEffect(overlayHost, overlayToken) {
            overlayHost.show(overlayToken) {
                ReceiptModalScreenContent(
                    sale = latestSale,
                    items = latestItems,
                    customerPhone = latestCustomerPhone,
                    customerBalance = latestCustomerBalance,
                    customer = latestCustomer,
                    onEnsureShareToken = latestOnEnsureShareToken,
                    onDismissRequest = { latestOnDismiss() },
                    isActivityOverlay = true,
                    autoPrintOnOpen = autoPrintOnOpen
                )
            }
            onDispose {
                overlayHost.dismiss(overlayToken)
            }
        }
    } else {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = true
            )
        ) {
            val view = LocalView.current
            val isDark = MaterialTheme.appColors.isDark
            DisposableEffect(view, isDark) {
                val dialogWindow = findDialogWindowProvider(view)?.window ?: (view.parent as? DialogWindowProvider)?.window
                if (dialogWindow != null) {
                    dialogWindow.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                    dialogWindow.setLayout(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    val controller = WindowCompat.getInsetsController(dialogWindow, view)
                    controller.isAppearanceLightStatusBars = false
                    controller.isAppearanceLightNavigationBars = !isDark
                }
                onDispose {}
            }

            ReceiptModalScreenContent(
                sale = sale,
                items = items,
                customerPhone = customerPhone,
                customerBalance = customerBalance,
                customer = customer,
                onEnsureShareToken = onEnsureShareToken,
                onDismissRequest = onDismissRequest,
                isActivityOverlay = false,
                autoPrintOnOpen = autoPrintOnOpen
            )
        }
    }
}

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReceiptModalScreenContent(
    sale: Sale,
    items: List<SaleItem>,
    customerPhone: String,
    customerBalance: Double?,
    customer: Customer?,
    onEnsureShareToken: ((String, (String?) -> Unit) -> Unit)?,
    onDismissRequest: () -> Unit,
    isActivityOverlay: Boolean,
    autoPrintOnOpen: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isAppBn = LanguageManager.isBengali
    var receiptIsBn by remember(sale.id) {
        mutableStateOf(StorePreferences.isReceiptBengali(context))
    }

    if (isActivityOverlay) {
        BackHandler(enabled = true) { onDismissRequest() }
        val view = LocalView.current
        val isDark = MaterialTheme.appColors.isDark
        DisposableEffect(view, isDark) {
            val activityWindow = context.findActivity()?.window
            val controller = activityWindow?.let { WindowCompat.getInsetsController(it, view) }
            val prevLightStatus = controller?.isAppearanceLightStatusBars
            val prevLightNav = controller?.isAppearanceLightNavigationBars
            if (controller != null) {
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = !isDark
            }
            onDispose {
                if (controller != null) {
                    if (prevLightStatus != null) controller.isAppearanceLightStatusBars = prevLightStatus
                    if (prevLightNav != null) controller.isAppearanceLightNavigationBars = prevLightNav
                }
            }
        }
    }

    val billNo = remember(sale.id) { BengaliReceiptTranslator.formatBillNumber(sale.id) }
    val storeInfoState by StoreInfoManager.state.collectAsState()
    val storeProfile = remember(context, storeInfoState) {
        StoreInfoManager.getReceiptStoreProfile(context)
    }
    val headerLines = remember(storeProfile, receiptIsBn) {
        BengaliReceiptTranslator.resolveHeaderLines(storeProfile, receiptIsBn)
    }
    val totals = remember(sale, items, customerBalance) {
        BengaliReceiptTranslator.calculateTotals(sale, items, customerBalance)
    }
    val includeDynamicUpiQr = remember { StorePreferences.isPrintDynamicUpiQrEnabled(context) }
    val upiQrBlock = remember(sale, totals, storeProfile, receiptIsBn, includeDynamicUpiQr, billNo) {
        val payeeName = storeProfile.storeName.trim().ifBlank { BengaliReceiptTranslator.STORE_NAME_EN }
        ThermalPrintingService.buildUpiQrBlock(
            sale = sale,
            totals = totals,
            shopName = payeeName,
            billNo = billNo,
            isBengali = receiptIsBn,
            storeProfile = storeProfile,
            includeUpiQr = includeDynamicUpiQr
        )
    }
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US) }
    val formattedDateTime = remember(sale.datetime) { dateFormat.format(Date(sale.datetime)) }
    val customerName = remember(sale.customerName, receiptIsBn) {
        if (sale.customerName.isNotBlank()) sale.customerName else BengaliReceiptTranslator.walkInCustomer(receiptIsBn)
    }

    val savedPrinterName = remember { StorePreferences.getDefaultPrinterName(context) }
    val savedPrinterAddress = remember { StorePreferences.getDefaultPrinterAddress(context) }
    var quickPrintState by remember { mutableStateOf<QuickPrintState>(QuickPrintState.Idle) }
    var pendingQuickPrint by remember { mutableStateOf(false) }
    var showThermalDialog by remember { mutableStateOf(false) }
    var showWhatsAppSheet by remember { mutableStateOf(false) }
    var isExportingWhatsApp by remember { mutableStateOf(false) }

    fun buildAndDispatchShareText(onReady: (String) -> Unit) {
        if (!totals.showKhataBlock) {
            val msg = BengaliReceiptTranslator.buildFormattedReceiptText(
                sale = sale,
                items = items,
                isBengali = receiptIsBn,
                storeProfile = storeProfile,
                customerRunningBalance = customerBalance
            )
            onReady(msg)
            return
        }
        val existingToken = customer?.shareToken?.trim()
            ?.takeIf { KhataLinkHelper.isValidShareToken(it) }

        fun buildWithToken(token: String?) {
            val event = CustomerNotificationService.buildEventForSale(
                context = context,
                sale = sale,
                items = items,
                customer = customer,
                customerBalanceOverride = customerBalance,
                shareTokenOverride = token
            )
            val msg = if (event != null) {
                CustomerNotificationService.buildMessage(event)
            } else {
                BengaliReceiptTranslator.buildFormattedReceiptText(
                    sale = sale,
                    items = items,
                    isBengali = receiptIsBn,
                    storeProfile = storeProfile,
                    customerRunningBalance = customerBalance
                )
            }
            onReady(msg)
        }

        if (existingToken != null || sale.customerId.isBlank() || onEnsureShareToken == null) {
            buildWithToken(existingToken)
        } else {
            onEnsureShareToken(sale.customerId) { ensuredToken ->
                buildWithToken(ensuredToken)
            }
        }
    }

    val bluetoothPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        }
    }

    fun executeQuickPrint(device: BluetoothDevice) {
        if (quickPrintState is QuickPrintState.Printing) return
        quickPrintState = QuickPrintState.Printing
        scope.launch {
            val feedMm = StoreInfoManager.readPersistedFooterFeedMm(context)
            val result = ThermalPrintingService.printReceiptOverBluetooth(
                device = device,
                sale = sale,
                items = items,
                width = StorePreferences.getPaperWidth(context),
                isBengali = receiptIsBn,
                storeProfile = storeProfile,
                darkness = StorePreferences.getPrintDarkness(context),
                feedMm = feedMm,
                feedCommandMode = StorePreferences.getPaperFeedCommandMode(context),
                speedMode = StorePreferences.getPrintSpeedMode(context),
                includeUpiQr = includeDynamicUpiQr,
                customerRunningBalance = customerBalance
            )
            quickPrintState = if (result.isSuccess) {
                val printerLabel = device.name?.takeIf { it.isNotBlank() } ?: savedPrinterName.ifBlank { "Printer" }
                QuickPrintState.Success(printerLabel)
            } else {
                QuickPrintState.Error(result.exceptionOrNull()?.message ?: "Connection failed")
            }
        }
    }

    fun triggerQuickThermalPrint() {
        if (savedPrinterAddress.isBlank()) {
            showThermalDialog = true
            return
        }
        if (!ThermalPrintingService.hasBluetoothPermission(context)) {
            pendingQuickPrint = true
            return
        }
        val paired = ThermalPrintingService.getPairedPrinters(context)
        val matched = paired.firstOrNull { it.address.equals(savedPrinterAddress, ignoreCase = true) }
        if (matched == null) {
            showThermalDialog = true
        } else {
            executeQuickPrint(matched)
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.all { it }
        if (granted && pendingQuickPrint) {
            pendingQuickPrint = false
            val paired = ThermalPrintingService.getPairedPrinters(context)
            val matched = paired.firstOrNull {
                savedPrinterAddress.isNotBlank() && it.address.equals(savedPrinterAddress, ignoreCase = true)
            }
            if (matched != null) executeQuickPrint(matched) else showThermalDialog = true
        } else {
            pendingQuickPrint = false
            if (!granted) {
                Toast.makeText(
                    context,
                    if (isAppBn) "ব্লুটুথ অনুমতি প্রয়োজন" else "Bluetooth permission is required to print",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    LaunchedEffect(pendingQuickPrint) {
        if (pendingQuickPrint) {
            btPermissionLauncher.launch(bluetoothPermissions)
        }
    }

    var autoPrintAttempted by remember(sale.id) { mutableStateOf(false) }
    LaunchedEffect(sale.id, autoPrintOnOpen) {
        if (autoPrintOnOpen && !autoPrintAttempted) {
            autoPrintAttempted = true
            if (savedPrinterAddress.isNotBlank() && ThermalPrintingService.hasBluetoothPermission(context)) {
                val paired = ThermalPrintingService.getPairedPrinters(context)
                val matched = paired.firstOrNull { it.address.equals(savedPrinterAddress, ignoreCase = true) }
                if (matched != null) {
                    executeQuickPrint(matched)
                }
            }
        }
    }

    if (showThermalDialog) {
        BluetoothPrinterDialog(
            sale = sale,
            items = items,
            onDismissRequest = { showThermalDialog = false },
            customerRunningBalance = customerBalance,
            initialIsBengali = receiptIsBn
        )
    }

    if (showWhatsAppSheet) {
        val appColors = MaterialTheme.appColors
        ModalBottomSheet(
            onDismissRequest = { if (!isExportingWhatsApp) showWhatsAppSheet = false },
            containerColor = appColors.cardSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isAppBn) "WhatsApp-এ রসিদ পাঠান" else "Share Bill on WhatsApp",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                Text(
                    text = if (isAppBn) "আপনি কীভাবে রসিদটি পাঠাতে চান তা নির্বাচন করুন" else "Choose how to share this receipt (${if (receiptIsBn) "বাংলা" else "English"}):",
                    fontSize = 12.5.sp,
                    color = appColors.textSecondary
                )
                Spacer(modifier = Modifier.height(2.dp))

                WhatsAppShareOptionCard(
                    icon = Icons.Outlined.Image,
                    iconTint = appColors.successGreen,
                    iconBg = appColors.lightGreenTint,
                    title = if (isAppBn) "রসিদ ছবি হিসেবে পাঠান (PNG)" else "Share Receipt Image (PNG)",
                    subtitle = if (upiQrBlock != null) {
                        if (isAppBn) "সম্পূর্ণ কাগজের রসিদ ও QR কোড সহ" else "Crisp paper receipt with items & UPI QR"
                    } else {
                        if (isAppBn) "সম্পূর্ণ কাগজের রসিদ ও আইটেম তালিকা সহ" else "Crisp paper receipt with item breakdown"
                    },
                    enabled = !isExportingWhatsApp,
                    testTag = "whatsapp_share_image_option",
                    onClick = {
                        isExportingWhatsApp = true
                        scope.launch {
                            val res = ReceiptExportHelper.generateReceiptPngUri(
                                context = context,
                                sale = sale,
                                items = items,
                                isBengali = receiptIsBn,
                                customerRunningBalance = customerBalance
                            )
                            isExportingWhatsApp = false
                            res.onSuccess { uri ->
                                showWhatsAppSheet = false
                                val caption = "${headerLines.firstOrNull().orEmpty()} • $billNo"
                                ReceiptExportHelper.shareFileToWhatsApp(
                                    context = context,
                                    uri = uri,
                                    mimeType = "image/png",
                                    caption = caption,
                                    chooserTitle = "Share Receipt Image"
                                )
                            }.onFailure { err ->
                                Toast.makeText(context, "Could not create image: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )

                WhatsAppShareOptionCard(
                    icon = Icons.Default.PictureAsPdf,
                    iconTint = appColors.infoAccent,
                    iconBg = appColors.infoTint,
                    title = if (isAppBn) "PDF বিল হিসেবে পাঠান" else "Share PDF Bill",
                    subtitle = if (upiQrBlock != null) {
                        if (isAppBn) "বকেয়া হিসাব ও QR সহ প্রিন্টযোগ্য PDF" else "Printable PDF invoice with due balance & QR"
                    } else {
                        if (isAppBn) "প্রিন্টযোগ্য সম্পূর্ণ PDF বিল" else "Printable PDF invoice summary"
                    },
                    enabled = !isExportingWhatsApp,
                    testTag = "whatsapp_share_pdf_option",
                    onClick = {
                        isExportingWhatsApp = true
                        scope.launch {
                            val res = ReceiptExportHelper.generateReceiptPdfUri(
                                context = context,
                                sale = sale,
                                items = items,
                                isBengali = receiptIsBn,
                                customerRunningBalance = customerBalance
                            )
                            isExportingWhatsApp = false
                            res.onSuccess { uri ->
                                showWhatsAppSheet = false
                                val caption = "${headerLines.firstOrNull().orEmpty()} • $billNo"
                                ReceiptExportHelper.shareFileToWhatsApp(
                                    context = context,
                                    uri = uri,
                                    mimeType = "application/pdf",
                                    caption = caption,
                                    chooserTitle = "Share PDF Bill"
                                )
                            }.onFailure { err ->
                                Toast.makeText(context, "Could not create PDF: ${err.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )

                WhatsAppShareOptionCard(
                    icon = Icons.Default.Chat,
                    iconTint = appColors.navyPrimary,
                    iconBg = if (appColors.isDark) Color(0xFF1E293B) else Color(0xFFE0E7FF),
                    title = if (isAppBn) "টেক্সট মেসেজ পাঠান" else "Send Text Summary",
                    subtitle = if (isAppBn) "সরাসরি কাস্টমারের WhatsApp নম্বরে টেক্সট" else "Formatted text bill directly to customer chat",
                    enabled = !isExportingWhatsApp,
                    testTag = "whatsapp_share_text_option",
                    onClick = {
                        showWhatsAppSheet = false
                        buildAndDispatchShareText { msg ->
                            if (msg.isNotBlank()) {
                                CustomerNotificationService.send(
                                    context = context,
                                    message = msg,
                                    rawPhone = customerPhone,
                                    channel = NotificationChannel.WHATSAPP,
                                    isBn = isAppBn,
                                    label = "ReceiptModalWhatsApp"
                                )
                            }
                        }
                    }
                )

                if (isExportingWhatsApp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isAppBn) "রসিদ তৈরি হচ্ছে..." else "Preparing receipt...",
                            fontSize = 12.5.sp,
                            color = appColors.textSecondary
                        )
                    }
                }
            }
        }
    }

    val safeInsets = WindowInsets.safeDrawing
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.mandatorySystemGestures)

    val statusPillText = when {
        totals.isCreditOrDue && totals.received > 0.005 -> if (isAppBn) "আংশিক বাকি" else "PARTIAL"
        totals.isCreditOrDue -> if (isAppBn) "বাকি (খাতা)" else "CREDIT"
        else -> if (isAppBn) "পরিশোধিত" else "PAID"
    }

    val appColors = MaterialTheme.appColors
    val receiptScrollState = rememberScrollState()
    LaunchedEffect(sale.id) {
        receiptScrollState.scrollTo(0)
    }
    val hasScrollOverflow by remember(receiptScrollState) {
        derivedStateOf { receiptScrollState.maxValue > 0 }
    }
    val showScrollDownHint by remember(receiptScrollState) {
        derivedStateOf {
            receiptScrollState.canScrollForward &&
                (receiptScrollState.maxValue - receiptScrollState.value) > 24
        }
    }
    val scrollbarAlpha by animateFloatAsState(
        targetValue = when {
            !hasScrollOverflow -> 0f
            receiptScrollState.isScrollInProgress -> 0.65f
            else -> 0.28f
        },
        animationSpec = tween(durationMillis = 220),
        label = "receipt_scrollbar_alpha"
    )
    val scrollbarColor = if (appColors.isDark) Color(0xFF94A3B8) else Color(0xFF475569)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = appColors.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Status Banner (Sticky)
            Surface(
                color = ThemeSuccessGreen,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.testTag("receipt_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (isAppBn) "লেনদেন সফল হয়েছে" else "Transaction Successful",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.5.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "$billNo • $formattedDateTime",
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.White.copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = statusPillText,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Quick EN / বাংলা Toggle + Top Share
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { receiptIsBn = !receiptIsBn }
                                .padding(horizontal = 4.dp)
                                .testTag("receipt_language_toggle")
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LanguageChipPill(label = "EN", active = !receiptIsBn)
                                    LanguageChipPill(label = "বাংলা", active = receiptIsBn)
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                val msg = BengaliReceiptTranslator.buildFormattedReceiptText(
                                    sale = sale,
                                    items = items,
                                    isBengali = receiptIsBn,
                                    storeProfile = storeProfile,
                                    customerRunningBalance = customerBalance
                                )
                                if (msg.isNotBlank()) {
                                    ReceiptPrinter.shareViaGenericIntent(context, msg)
                                }
                            },
                            modifier = Modifier.testTag("receipt_share_top_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // Pinned Action Card: Thermal Quick Print, PDF Bill, WhatsApp, SMS + Printer Status
            val purpleAccent = if (appColors.isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
            val purpleBg = if (appColors.isDark) Color(0xFF2E1065) else Color(0xFFEDE9FE)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .testTag("receipt_pinned_action_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            ReceiptCircleAction(
                                icon = Icons.Default.Print,
                                label = if (isAppBn) "থার্মাল প্রিন্ট" else "Quick Print",
                                color = purpleAccent,
                                bgColor = purpleBg,
                                isLoading = quickPrintState is QuickPrintState.Printing,
                                onClick = { triggerQuickThermalPrint() },
                                testTag = "action_thermal_print",
                                modifier = Modifier.weight(1f)
                            )
                            ReceiptCircleAction(
                                icon = Icons.Default.PictureAsPdf,
                                label = if (isAppBn) "পিডিএফ বিল" else "PDF Bill",
                                color = appColors.infoAccent,
                                bgColor = appColors.infoTint,
                                onClick = {
                                    ReceiptPrinter.printReceipt(
                                        context = context,
                                        sale = sale,
                                        items = items,
                                        isBengali = receiptIsBn,
                                        customerRunningBalance = customerBalance
                                    )
                                },
                                testTag = "action_pdf_bill",
                                modifier = Modifier.weight(1f)
                            )
                            ReceiptCircleAction(
                                icon = Icons.Default.Share,
                                label = "WhatsApp",
                                color = appColors.successGreen,
                                bgColor = appColors.lightGreenTint,
                                onClick = { showWhatsAppSheet = true },
                                testTag = "action_whatsapp",
                                modifier = Modifier.weight(1f)
                            )
                            ReceiptCircleAction(
                                icon = Icons.Default.Chat,
                                label = if (isAppBn) "এসএমএস" else "SMS",
                                color = appColors.navyPrimary,
                                bgColor = if (appColors.isDark) Color(0xFF1E293B) else Color(0xFFE0E7FF),
                                onClick = {
                                    buildAndDispatchShareText { msg ->
                                        if (msg.isNotBlank()) {
                                            CustomerNotificationService.send(
                                                context = context,
                                                message = msg,
                                                rawPhone = customerPhone,
                                                channel = NotificationChannel.SMS,
                                                isBn = isAppBn,
                                                label = "ReceiptModalSms"
                                            )
                                        }
                                    }
                                },
                                testTag = "action_sms_bill",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = appColors.divider)

                        // Active Printer & Live Quick-Print Status Strip + Dialog Switcher
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                when (val st = quickPrintState) {
                                    QuickPrintState.Printing -> {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = purpleAccent
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isAppBn) "প্রিন্ট হচ্ছে..." else "Printing to ${savedPrinterName.ifBlank { "printer" }}...",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = appColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    is QuickPrintState.Success -> {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = appColors.successGreen,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isAppBn) "${st.printerName}-এ প্রিন্ট হয়েছে" else "Printed to ${st.printerName}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.successGreen,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    is QuickPrintState.Error -> {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            tint = appColors.dangerAccent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = st.message,
                                            fontSize = 11.5.sp,
                                            color = appColors.dangerAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    QuickPrintState.Idle -> {
                                        Text(
                                            text = if (savedPrinterAddress.isNotBlank()) {
                                                if (isAppBn) "প্রিন্টার: ${savedPrinterName.ifBlank { savedPrinterAddress }}"
                                                else "Printer: ${savedPrinterName.ifBlank { savedPrinterAddress }}"
                                            } else {
                                                if (isAppBn) "কোনো ডিফল্ট প্রিন্টার সেট নেই" else "No default printer saved"
                                            },
                                            fontSize = 11.5.sp,
                                            color = appColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            TextButton(
                                onClick = { showThermalDialog = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("open_printer_dialog_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = purpleAccent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isAppBn) "প্রিন্টার" else "Printers",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = purpleAccent
                                )
                            }
                        }
                    }
                }
            }

            // Prominent Change to Return / Balance Due Banner (pinned above paper receipt)
            if (totals.change > 0.005 || (totals.isCreditOrDue && totals.due > 0.005)) {
                val isChangeBanner = !totals.isCreditOrDue && totals.change > 0.005
                val bannerAccent = if (isChangeBanner) appColors.successGreen else appColors.dangerAccent
                val bannerBg = if (isChangeBanner) appColors.lightGreenTint else appColors.lightRedTint
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                        .padding(start = 14.dp, end = 14.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = bannerBg,
                        border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 560.dp)
                            .testTag(if (isChangeBanner) "receipt_change_to_return_banner" else "receipt_balance_due_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isChangeBanner) {
                                        if (receiptIsBn) "গ্রাহককে ফেরত দিন (Change to Return):" else "Change to Return to Customer:"
                                    } else {
                                        if (receiptIsBn) "বাকি (খাতায় যোগ হয়েছে):" else "Balance Due (Added to Khata):"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = bannerAccent
                                )
                                Text(
                                    text = if (isChangeBanner) {
                                        if (receiptIsBn) {
                                            "প্রাপ্ত: ${BengaliReceiptTranslator.formatCurrency(totals.received, true)} • বিল: ${BengaliReceiptTranslator.formatCurrency(totals.netTotal, true)}"
                                        } else {
                                            "Received: ${BengaliReceiptTranslator.formatCurrency(totals.received, false)} • Bill: ${BengaliReceiptTranslator.formatCurrency(totals.netTotal, false)}"
                                        }
                                    } else {
                                        if (receiptIsBn) {
                                            "প্রাপ্ত: ${BengaliReceiptTranslator.formatCurrency(totals.received, true)} • মোট বকেয়া: ${BengaliReceiptTranslator.formatCurrency(totals.totalDue, true)}"
                                        } else {
                                            "Received: ${BengaliReceiptTranslator.formatCurrency(totals.received, false)} • Total Khata Due: ${BengaliReceiptTranslator.formatCurrency(totals.totalDue, false)}"
                                        }
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                            Text(
                                text = BengaliReceiptTranslator.formatCurrency(
                                    if (isChangeBanner) totals.change else totals.due,
                                    receiptIsBn
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = bannerAccent
                            )
                        }
                    }
                }
            }

            // Dedicated Receipt Scroll Viewport with Slim Scrollbar & Scroll-Down Hint
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    )
                    .receiptVerticalScrollbar(
                        scrollState = receiptScrollState,
                        alpha = scrollbarAlpha,
                        color = scrollbarColor
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(receiptScrollState)
                        .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 10.dp)
                        .testTag("receipt_scroll_container"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Crisp Paper Receipt Card
                    ReceiptPaperCard(
                        sale = sale,
                        items = items,
                        billNo = billNo,
                        formattedDateTime = formattedDateTime,
                        customerName = customerName,
                        headerLines = headerLines,
                        totals = totals,
                        upiQrBlock = upiQrBlock,
                        isBn = receiptIsBn
                    )

                    // Extra breathing room so bottom serrated edge clears any scroll hint & sticky dock
                    Spacer(modifier = Modifier.height(if (hasScrollOverflow) 36.dp else 8.dp))
                }

                // Subtle bottom edge fade when more receipt content sits below the fold
                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollDownHint,
                    enter = fadeIn(animationSpec = tween(180)),
                    exit = fadeOut(animationSpec = tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        appColors.background.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                }

                // Tappable scroll-down cue pill for long bills / UPI QR below the fold
                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollDownHint,
                    enter = fadeIn(animationSpec = tween(200)) + slideInVertically(
                        animationSpec = tween(200),
                        initialOffsetY = { it / 2 }
                    ),
                    exit = fadeOut(animationSpec = tween(180)) + slideOutVertically(
                        animationSpec = tween(180),
                        targetOffsetY = { it / 2 }
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                scope.launch {
                                    receiptScrollState.animateScrollTo(receiptScrollState.maxValue)
                                }
                            }
                            .padding(horizontal = 6.dp)
                            .testTag("receipt_scroll_down_hint")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = appColors.cardSurface.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            shadowElevation = 4.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = if (isAppBn) "নিচে স্ক্রল করুন" else "Scroll down",
                                    tint = appColors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = when {
                                        upiQrBlock != null && isAppBn -> "QR ও নিচে দেখুন"
                                        upiQrBlock != null -> "Scroll for QR & more"
                                        isAppBn -> "নিচে আরও দেখুন"
                                        else -> "Scroll for more"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Sticky Button: Done / Next Sale
            Surface(
                color = appColors.cardSurface,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = appColors.cardBorder)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                safeInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                            )
                            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 560.dp)
                                .height(50.dp)
                                .testTag("done_next_sale_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.appColors.primaryButtonBg,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isAppBn) "সম্পন্ন / পরবর্তী বিক্রি" else "Done / Next Sale",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageChipPill(label: String, active: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) Color.White else Color.Transparent
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) ThemeSuccessGreen else Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ReceiptCircleAction(
    icon: ImageVector,
    label: String,
    color: Color,
    bgColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isLoading) { onClick() }
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag(testTag)
    ) {
        Surface(
            shape = CircleShape,
            color = bgColor,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = color,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = color,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.appColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WhatsAppShareOptionCard(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.appColors.elevatedSurface,
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(iconBg, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.appColors.textPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.appColors.textSecondary
                )
            }
        }
    }
}

private fun Modifier.receiptVerticalScrollbar(
    scrollState: ScrollState,
    alpha: Float,
    color: Color
): Modifier = drawWithContent {
    drawContent()
    val maxScroll = scrollState.maxValue
    if (alpha <= 0.01f || maxScroll <= 0) return@drawWithContent

    val verticalInset = 8.dp.toPx()
    val trackHeight = (size.height - verticalInset * 2f).coerceAtLeast(1f)
    val totalContentHeight = size.height + maxScroll.toFloat()
    val thumbHeight = (trackHeight * (size.height / totalContentHeight))
        .coerceIn(28.dp.toPx(), trackHeight)
    val scrollFraction = (scrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
    val thumbTop = verticalInset + (trackHeight - thumbHeight) * scrollFraction
    val thumbWidth = 3.5.dp.toPx()
    val thumbLeft = size.width - thumbWidth - 3.dp.toPx()

    drawRoundRect(
        color = color.copy(alpha = alpha),
        topLeft = Offset(thumbLeft, thumbTop),
        size = Size(thumbWidth, thumbHeight),
        cornerRadius = CornerRadius(thumbWidth / 2f, thumbWidth / 2f)
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
