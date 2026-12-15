package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.ThemeAccentGold
import com.example.ui.theme.ThemeCardBorder
import com.example.ui.theme.ThemeLightGoldTint
import com.example.ui.theme.ThemeLightGreenTint
import com.example.ui.theme.ThemeLightRedTint
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.appColors
import com.example.ui.theme.isExpandedTabletWidth
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillReturnAdjustment
import com.example.util.BillReturnStatus
import com.example.util.OnlineOrderSaleHelper
import com.example.util.PnlCalculations
import com.example.util.ReceiptPrinter
import com.example.util.ReturnExchangeCalculator
import com.example.util.SalesHistoryHelper
import com.example.util.SalesHistoryPaymentFilter
import com.example.util.SalesHistoryPeriod
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun SalesHistoryDialog(
    sales: List<Sale>,
    allSaleItems: List<SaleItem>,
    products: List<Product> = emptyList(),
    customers: List<Customer> = emptyList(),
    saleReturns: List<SaleReturn> = emptyList(),
    allReturnItems: List<ReturnItem> = emptyList(),
    staffId: String = "",
    staffName: String = "",
    initialSaleId: String? = null,
    canDeleteSales: Boolean = true,
    canDeleteReturns: Boolean = canDeleteSales,
    onDeleteSale: (String) -> Unit = {},
    onDismissDuplicate: (String) -> Unit = {},
    onDeleteReturn: ((String) -> Unit)? = null,
    onProcessReturn: ((SaleReturn, List<ReturnItem>) -> Unit)? = null,
    onEnsureShareToken: ((String, (String?) -> Unit) -> Unit)? = null,
    isLoadingOlderHistory: Boolean = false,
    onLoadOlderHistory: (() -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val overlayHost = LocalFullScreenOverlayHost.current
    val currentView = LocalView.current
    val isHostedInsideDialog = findDialogWindowProvider(currentView) != null

    if (overlayHost != null && !isHostedInsideDialog) {
        val overlayToken = remember { Any() }
        val latestSales by rememberUpdatedState(sales)
        val latestAllSaleItems by rememberUpdatedState(allSaleItems)
        val latestProducts by rememberUpdatedState(products)
        val latestCustomers by rememberUpdatedState(customers)
        val latestSaleReturns by rememberUpdatedState(saleReturns)
        val latestAllReturnItems by rememberUpdatedState(allReturnItems)
        val latestStaffId by rememberUpdatedState(staffId)
        val latestStaffName by rememberUpdatedState(staffName)
        val latestInitialSaleId by rememberUpdatedState(initialSaleId)
        val latestCanDeleteSales by rememberUpdatedState(canDeleteSales)
        val latestCanDeleteReturns by rememberUpdatedState(canDeleteReturns)
        val latestOnDeleteSale by rememberUpdatedState(onDeleteSale)
        val latestOnDismissDuplicate by rememberUpdatedState(onDismissDuplicate)
        val latestOnDeleteReturn by rememberUpdatedState(onDeleteReturn)
        val latestOnProcessReturn by rememberUpdatedState(onProcessReturn)
        val latestOnEnsureShareToken by rememberUpdatedState(onEnsureShareToken)
        val latestIsLoadingOlderHistory by rememberUpdatedState(isLoadingOlderHistory)
        val latestOnLoadOlderHistory by rememberUpdatedState(onLoadOlderHistory)
        val latestOnDismiss by rememberUpdatedState(onDismissRequest)

        DisposableEffect(overlayHost, overlayToken) {
            overlayHost.show(overlayToken) {
                SalesHistoryScreenContent(
                    sales = latestSales,
                    allSaleItems = latestAllSaleItems,
                    products = latestProducts,
                    customers = latestCustomers,
                    saleReturns = latestSaleReturns,
                    allReturnItems = latestAllReturnItems,
                    staffId = latestStaffId,
                    staffName = latestStaffName,
                    initialSaleId = latestInitialSaleId,
                    canDeleteSales = latestCanDeleteSales,
                    canDeleteReturns = latestCanDeleteReturns,
                    onDeleteSale = { latestOnDeleteSale(it) },
                    onDismissDuplicate = { latestOnDismissDuplicate(it) },
                    onDeleteReturn = latestOnDeleteReturn,
                    onProcessReturn = latestOnProcessReturn,
                    onEnsureShareToken = latestOnEnsureShareToken,
                    isLoadingOlderHistory = latestIsLoadingOlderHistory,
                    onLoadOlderHistory = latestOnLoadOlderHistory,
                    onDismissRequest = { latestOnDismiss() },
                    isActivityOverlay = true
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

            SalesHistoryScreenContent(
                sales = sales,
                allSaleItems = allSaleItems,
                products = products,
                customers = customers,
                saleReturns = saleReturns,
                allReturnItems = allReturnItems,
                staffId = staffId,
                staffName = staffName,
                initialSaleId = initialSaleId,
                canDeleteSales = canDeleteSales,
                canDeleteReturns = canDeleteReturns,
                onDeleteSale = onDeleteSale,
                onDismissDuplicate = onDismissDuplicate,
                onDeleteReturn = onDeleteReturn,
                onProcessReturn = onProcessReturn,
                onEnsureShareToken = onEnsureShareToken,
                isLoadingOlderHistory = isLoadingOlderHistory,
                onLoadOlderHistory = onLoadOlderHistory,
                onDismissRequest = onDismissRequest,
                isActivityOverlay = false
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SalesHistoryScreenContent(
    sales: List<Sale>,
    allSaleItems: List<SaleItem>,
    products: List<Product>,
    customers: List<Customer>,
    saleReturns: List<SaleReturn>,
    allReturnItems: List<ReturnItem>,
    staffId: String,
    staffName: String,
    initialSaleId: String?,
    canDeleteSales: Boolean,
    canDeleteReturns: Boolean,
    onDeleteSale: (String) -> Unit,
    onDismissDuplicate: (String) -> Unit,
    onDeleteReturn: ((String) -> Unit)?,
    onProcessReturn: ((SaleReturn, List<ReturnItem>) -> Unit)?,
    onEnsureShareToken: ((String, (String?) -> Unit) -> Unit)?,
    isLoadingOlderHistory: Boolean,
    onLoadOlderHistory: (() -> Unit)?,
    onDismissRequest: () -> Unit,
    isActivityOverlay: Boolean
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val isExpanded = isExpandedTabletWidth()

    val completedSales = remember(sales) { SalesHistoryHelper.completedSalesOnly(sales) }
    val itemsBySaleId = remember(allSaleItems) { allSaleItems.groupBy { it.saleId } }
    val returnsBySaleId = remember(saleReturns) { saleReturns.groupBy { it.saleId } }
    val returnItemsByReturnId = remember(allReturnItems) { allReturnItems.groupBy { it.returnId } }
    val productMap = remember(products) { products.associateBy { it.id } }
    val customerMap = remember(customers) { customers.associateBy { it.id } }
    val billAdjBySaleId = remember(completedSales, allSaleItems, saleReturns, allReturnItems, productMap) {
        ReturnExchangeCalculator.computeBillReturnAdjustments(
            sales = completedSales,
            allSaleItems = allSaleItems,
            allReturns = saleReturns,
            allReturnItems = allReturnItems,
            productMap = productMap
        )
    }
    val suspectedDuplicateIds = remember(completedSales, itemsBySaleId) {
        SalesHistoryHelper.findSuspectedDuplicateSaleIds(completedSales, itemsBySaleId)
    }

    val initialPeriod = remember(initialSaleId, completedSales) {
        if (initialSaleId == null) {
            SalesHistoryPeriod.THIS_WEEK
        } else {
            val targetSale = completedSales.find { it.id == initialSaleId }
            val todayStart = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            if (targetSale != null && targetSale.datetime >= todayStart) {
                SalesHistoryPeriod.TODAY
            } else {
                SalesHistoryPeriod.ALL_TIME
            }
        }
    }

    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    var selectedPeriod by remember { mutableStateOf(initialPeriod) }
    var selectedPaymentFilter by remember { mutableStateOf(SalesHistoryPaymentFilter.ALL) }
    var selectedCustomModeFilter by remember { mutableStateOf<String?>(null) }
    var duplicatesOnly by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var customDateMillis by remember { mutableStateOf<Long?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    var selectedSaleId by remember(initialSaleId) { mutableStateOf(initialSaleId) }
    var salePendingDelete by remember { mutableStateOf<Sale?>(null) }
    var saleForThermalPrint by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }
    var saleForReceiptPreview by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }
    var saleForReturn by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }
    var createdReturnVoucher by remember { mutableStateOf<Pair<SaleReturn, List<ReturnItem>>?>(null) }
    var inspectedReturnVoucher by remember { mutableStateOf<Pair<SaleReturn, List<ReturnItem>>?>(null) }

    // Available custom mode filter chips (active custom modes + any historical custom modes present in sales)
    val availableCustomModeChips = remember(storeInfoState.paymentModes, completedSales, isBn) {
        val seen = linkedMapOf<String, String>()
        com.example.data.model.PaymentModeRegistry.customModesOnly(storeInfoState.paymentModes).forEach { m ->
            seen[m.storageKey.lowercase()] = m.storageKey
        }
        completedSales.forEach { s ->
            val key = com.example.data.model.PaymentModeRegistry.canonicalStorageKey(
                s.paymentMode,
                storeInfoState.paymentModes
            )
            if (!com.example.data.model.PaymentModeRegistry.isBuiltInKey(key) &&
                !key.equals("HOLD", ignoreCase = true)
            ) {
                seen.putIfAbsent(key.lowercase(), key)
            }
        }
        seen.values.toList()
    }

    val filteredSales = remember(
        completedSales,
        itemsBySaleId,
        selectedPeriod,
        selectedPaymentFilter,
        selectedCustomModeFilter,
        searchQuery,
        customDateMillis,
        duplicatesOnly,
        suspectedDuplicateIds,
        storeInfoState.paymentModes,
        storeInfoState.paymentModeBehaviorHistory
    ) {
        SalesHistoryHelper.filterSales(
            sales = completedSales,
            itemsBySaleId = itemsBySaleId,
            period = selectedPeriod,
            paymentFilter = selectedPaymentFilter,
            searchQuery = searchQuery,
            customDateMillis = customDateMillis,
            duplicatesOnly = duplicatesOnly,
            suspectedDuplicateIds = suspectedDuplicateIds,
            customModeFilter = selectedCustomModeFilter
        )
    }

    LaunchedEffect(suspectedDuplicateIds) {
        if (suspectedDuplicateIds.isEmpty()) {
            duplicatesOnly = false
        }
    }

    // Keep tablet right-pane populated when switching filters or deleting a bill
    LaunchedEffect(filteredSales, isExpanded) {
        val currentExists = selectedSaleId != null && completedSales.any { it.id == selectedSaleId }
        if (selectedSaleId != null && !currentExists) {
            selectedSaleId = if (isExpanded) filteredSales.firstOrNull()?.id else null
        } else if (isExpanded && selectedSaleId == null && filteredSales.isNotEmpty()) {
            selectedSaleId = filteredSales.first().id
        }
    }

    val selectedSale = remember(selectedSaleId, completedSales) {
        selectedSaleId?.let { id -> completedSales.find { it.id == id } }
    }

    val listDateFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH) }
    val detailDateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.ENGLISH) }
    val customDateLabelFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH) }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = customDateMillis ?: System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            customDateMillis = millis
                            selectedPeriod = SalesHistoryPeriod.CUSTOM_DATE
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(if (isBn) "ঠিক আছে" else "Apply", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (saleForThermalPrint != null) {
        val (sale, items) = saleForThermalPrint!!
        BluetoothPrinterDialog(
            sale = sale,
            items = items,
            customerRunningBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(sale),
            onDismissRequest = { saleForThermalPrint = null }
        )
    }

    if (saleForReceiptPreview != null) {
        val (sale, items) = saleForReceiptPreview!!
        val customer = customerMap[sale.customerId]
        ReceiptModal(
            sale = sale,
            items = items,
            customerPhone = customer?.phone ?: "",
            customerBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(sale),
            customer = customer,
            onEnsureShareToken = onEnsureShareToken,
            onDismissRequest = { saleForReceiptPreview = null }
        )
    }

    if (saleForReturn != null && onProcessReturn != null) {
        val (sale, items) = saleForReturn!!
        ReturnItemsSelectionDialog(
            sale = sale,
            saleItems = items,
            products = products,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            linkedCustomer = customerMap[sale.customerId],
            staffId = staffId,
            staffName = staffName,
            onDismissRequest = { saleForReturn = null },
            onConfirmReturn = { saleReturn, returnItems ->
                saleForReturn = null
                onProcessReturn(saleReturn, returnItems)
                createdReturnVoucher = saleReturn to returnItems
                Toast.makeText(
                    context,
                    if (isBn) "ফেরত / পরিবর্তন সফলভাবে সম্পন্ন হয়েছে" else "Return / exchange processed successfully",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (createdReturnVoucher != null) {
        val (ret, items) = createdReturnVoucher!!
        val phone = customerMap[ret.customerId]?.phone.orEmpty()
        ReturnVoucherDetailDialog(
            saleReturn = ret,
            returnItems = items,
            customerPhone = phone,
            justCreated = true,
            canDeleteReturn = canDeleteReturns,
            onDeleteReturn = onDeleteReturn,
            onDismissRequest = { createdReturnVoucher = null }
        )
    }

    if (inspectedReturnVoucher != null) {
        val (ret, items) = inspectedReturnVoucher!!
        val phone = customerMap[ret.customerId]?.phone.orEmpty()
        ReturnVoucherDetailDialog(
            saleReturn = ret,
            returnItems = items,
            customerPhone = phone,
            justCreated = false,
            canDeleteReturn = canDeleteReturns,
            onDeleteReturn = onDeleteReturn,
            onDismissRequest = { inspectedReturnVoucher = null }
        )
    }

    if (salePendingDelete != null) {
        val target = salePendingDelete!!
        val targetItems = itemsBySaleId[target.id].orEmpty()
        val duplicateCounterpart = remember(target, completedSales, itemsBySaleId) {
            SalesHistoryHelper.findCounterpartDuplicateSale(target, completedSales, itemsBySaleId)
        }
        val targetProfit = remember(target, targetItems, productMap) {
            PnlCalculations.calculateBillProfit(target, targetItems, productMap)
        }
        val paymentLabel = com.example.data.model.PaymentModeRegistry.resolveDisplayLabel(
            rawMode = target.paymentMode,
            isBn = isBn,
            configuredModes = storeInfoState.paymentModes
        )
        val confirmDeleteAction = {
            val deleteId = target.id
            salePendingDelete = null
            if (selectedSaleId == deleteId) {
                selectedSaleId = null
            }
            onDeleteSale(deleteId)
            Toast.makeText(
                context,
                if (isBn) "বিল মুছে ফেলা হয়েছে এবং স্টক ও হিসাব আপডেট করা হয়েছে" else "Bill deleted; stock, profit & totals reversed",
                Toast.LENGTH_SHORT
            ).show()
        }

        if (duplicateCounterpart != null) {
            val counterpartItems = itemsBySaleId[duplicateCounterpart.id].orEmpty()
            val counterpartProfit = remember(duplicateCounterpart, counterpartItems, productMap) {
                PnlCalculations.calculateBillProfit(duplicateCounterpart, counterpartItems, productMap)
            }
            Dialog(
                onDismissRequest = { salePendingDelete = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.appColors.cardSurface,
                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 16.dp)
                        .widthIn(max = 640.dp)
                        .testTag("sales_history_delete_confirm_dialog")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.dangerAccent,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "দুটি বিল পাশাপাশি মিলিয়ে দেখে মুছুন" else "Compare Both Bills Before Deleting",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "বাম দিকের বিলটি মুছে যাবে এবং ডান দিকের বিলটি থেকে যাবে।"
                                    } else {
                                        "Side-by-side check: only the left bill will be deleted; the right bill stays."
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.appColors.textSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DuplicateComparisonBillCard(
                                title = if (isBn) "মুছে যাবে" else "Delete This Bill",
                                sale = target,
                                items = targetItems,
                                profit = targetProfit,
                                productMap = productMap,
                                dateFormat = detailDateFormat,
                                accentColor = MaterialTheme.appColors.dangerAccent,
                                tintColor = MaterialTheme.appColors.lightRedTint,
                                isBn = isBn,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sales_history_compare_delete_card")
                            )
                            DuplicateComparisonBillCard(
                                title = if (isBn) "থেকে যাবে" else "Keep This Bill",
                                sale = duplicateCounterpart,
                                items = counterpartItems,
                                profit = counterpartProfit,
                                productMap = productMap,
                                dateFormat = detailDateFormat,
                                accentColor = MaterialTheme.appColors.successGreen,
                                tintColor = MaterialTheme.appColors.lightGreenTint,
                                isBn = isBn,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sales_history_compare_keep_card")
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.appColors.elevatedSurface,
                            border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isBn) {
                                    "মুছে ফেললে যা হবে:\n" +
                                        "• বিক্রীত পণ্যের স্টক স্বয়ংক্রিয়ভাবে ফেরত যুক্ত হবে\n" +
                                        "• এই বিলের লাভ (${PnlCalculations.formatInr(targetProfit)}) বাতিল হবে\n" +
                                        "• $paymentLabel মোট টাকা (${PnlCalculations.formatInr(target.finalAmount)}) বাদ যাবে\n" +
                                        "• খাতা / বাকি বা জমার এন্ট্রি থাকলে গ্রাহকের ব্যালেন্স সংশোধন হবে"
                                } else {
                                    "Deleting this bill will reverse:\n" +
                                        "• Stock deducted by the bill will be restored\n" +
                                        "• Bill profit (${PnlCalculations.formatInr(targetProfit)}) will be reversed\n" +
                                        "• $paymentLabel collection (${PnlCalculations.formatInr(target.finalAmount)}) will be reversed\n" +
                                        "• Any linked Khata credit/deposit entry & customer due balance will be reversed"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.appColors.textSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { salePendingDelete = null },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("sales_history_delete_cancel")
                            ) {
                                Text(
                                    text = if (isBn) "বাতিল" else "Cancel",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Button(
                                onClick = confirmDeleteAction,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("sales_history_delete_confirm")
                            ) {
                                Text(
                                    text = if (isBn) "বিল মুছুন" else "Delete Bill",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        } else {
            AlertDialog(
                onDismissRequest = { salePendingDelete = null },
                modifier = Modifier.testTag("sales_history_delete_confirm_dialog"),
                icon = {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.appColors.dangerAccent,
                        modifier = Modifier.size(30.dp)
                    )
                },
                title = {
                    Text(
                        text = if (isBn) "ভুল বা ডুপ্লিকেট বিল মুছবেন?" else "Delete Mistaken Bill?",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isBn) {
                                "বিল ${BengaliReceiptTranslator.formatBillNumber(target.id)} (${PnlCalculations.formatInr(target.finalAmount)}, ${targetItems.size} আইটেম) স্থায়ীভাবে মুছে ফেলা হবে।"
                            } else {
                                "Bill ${BengaliReceiptTranslator.formatBillNumber(target.id)} (${PnlCalculations.formatInr(target.finalAmount)}, ${targetItems.size} items) will be permanently deleted."
                            },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.appColors.textPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "• বিক্রীত পণ্যের স্টক স্বয়ংক্রিয়ভাবে ফেরত যুক্ত হবে।\n" +
                                    "• বিলের লাভ (${PnlCalculations.formatInr(targetProfit)}) ও $paymentLabel হিসাব থেকে বাদ যাবে।\n" +
                                    "• খাতা (বাকি / জমা) এন্ট্রি থাকলে গ্রাহকের বকেয়া সংশোধন হবে।"
                            } else {
                                "• Stock deducted by this bill will be restored automatically.\n" +
                                    "• Bill profit (${PnlCalculations.formatInr(targetProfit)}) and $paymentLabel total will be reversed.\n" +
                                    "• Any linked Khata entry & customer balance will be reversed."
                            },
                            fontSize = 12.5.sp,
                            color = MaterialTheme.appColors.textSecondary
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { salePendingDelete = null },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sales_history_delete_cancel")
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = confirmDeleteAction,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sales_history_delete_confirm")
                    ) {
                        Text(
                            text = if (isBn) "মুছে ফেলুন" else "Delete Bill",
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            )
        }
    }

    if (isActivityOverlay) {
        BackHandler(enabled = true) {
            if (!isExpanded && selectedSale != null) {
                selectedSaleId = null
            } else {
                onDismissRequest()
            }
        }
        val view = LocalView.current
        val isDark = MaterialTheme.appColors.isDark
        DisposableEffect(view, isDark) {
            val activityWindow = context.findHostActivity()?.window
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
    } else {
        BackHandler(enabled = !isExpanded && selectedSale != null) {
            selectedSaleId = null
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sales_history_screen"),
        color = MaterialTheme.appColors.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
                // Top Navy App Bar
                Surface(
                    color = if (MaterialTheme.appColors.isDark) Color(0xFF161B22) else ThemeNavyPrimary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                                )
                            )
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = {
                                    if (!isExpanded && selectedSale != null) {
                                        selectedSaleId = null
                                    } else {
                                        onDismissRequest()
                                    }
                                },
                                modifier = Modifier.testTag("sales_history_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = if (isBn) "ফিরে যান" else "Back",
                                    tint = Color.White
                                )
                            }
                            Column {
                                val showingMobileDetail = !isExpanded && selectedSale != null
                                Text(
                                    text = if (showingMobileDetail) {
                                        if (isBn) "বিলের সম্পূর্ণ বিবরণ" else "Bill Item History"
                                    } else {
                                        if (isBn) "বিক্রির পূর্ণ ইতিহাস" else "Sales History"
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = if (showingMobileDetail && selectedSale != null) {
                                    "${BengaliReceiptTranslator.formatBillNumber(selectedSale.id)} • ${detailDateFormat.format(Date(selectedSale.datetime)).replace("AM", "am").replace("PM", "pm")}"
                                } else {
                                    val periodText = if (selectedPeriod == SalesHistoryPeriod.CUSTOM_DATE && customDateMillis != null) {
                                        customDateLabelFormat.format(Date(customDateMillis!!))
                                    } else {
                                        if (isBn) selectedPeriod.bnLabel else selectedPeriod.enLabel
                                    }
                                    "$periodText • ${filteredSales.size} ${if (isBn) "বিল" else if (filteredSales.size == 1) "Bill" else "Bills"}"
                                }
                                Text(
                                    text = subtitle,
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!isExpanded && selectedSale != null) {
                            TextButton(
                                onClick = { selectedSaleId = null },
                                modifier = Modifier.testTag("sales_history_all_bills_button")
                            ) {
                                Text(
                                    text = if (isBn) "সব বিল" else "All Bills",
                                    color = MaterialTheme.appColors.accentGold,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }

                // Body: Expanded Tablet Split Pane OR Compact Phone Master/Detail Switch
                // Bottom safe insets are handled per pane (list footer + elevated action dock)
                // so the white action dock extends seamlessly behind transparent gesture nav bars.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                ) {
                    if (isExpanded) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(0.42f)
                                    .fillMaxHeight()
                            ) {
                                SalesHistoryListPane(
                                    filteredSales = filteredSales,
                                    itemsBySaleId = itemsBySaleId,
                                    billAdjBySaleId = billAdjBySaleId,
                                    returnsBySaleId = returnsBySaleId,
                                    returnItemsByReturnId = returnItemsByReturnId,
                                    productMap = productMap,
                                    suspectedDuplicateIds = suspectedDuplicateIds,
                                    selectedPeriod = selectedPeriod,
                                    selectedPaymentFilter = selectedPaymentFilter,
                                    availableCustomModeChips = availableCustomModeChips,
                                    selectedCustomModeFilter = selectedCustomModeFilter,
                                    duplicatesOnly = duplicatesOnly,
                                    searchQuery = searchQuery,
                                    customDateLabel = customDateMillis?.let { customDateLabelFormat.format(Date(it)) },
                                    selectedSaleId = selectedSale?.id,
                                    isBn = isBn,
                                    dateFormat = listDateFormat,
                                    onSelectPeriod = { period ->
                                        if (period == SalesHistoryPeriod.CUSTOM_DATE) {
                                            showDatePicker = true
                                        } else {
                                            selectedPeriod = period
                                        }
                                    },
                                    onSelectPaymentFilter = {
                                        selectedCustomModeFilter = null
                                        selectedPaymentFilter = it
                                    },
                                    onSelectCustomModeFilter = { modeKey ->
                                        selectedCustomModeFilter = if (selectedCustomModeFilter.equals(modeKey, ignoreCase = true)) null else modeKey
                                        if (selectedCustomModeFilter != null) {
                                            selectedPaymentFilter = SalesHistoryPaymentFilter.ALL
                                        }
                                    },
                                    onToggleDuplicatesOnly = { duplicatesOnly = !duplicatesOnly },
                                    onSearchQueryChange = { searchQuery = it },
                                    onSelectSale = { selectedSaleId = it.id },
                                    isLoadingOlderHistory = isLoadingOlderHistory,
                                    onLoadOlderHistory = onLoadOlderHistory
                                )
                            }

                            VerticalDivider(color = MaterialTheme.appColors.cardBorder, thickness = 1.dp)

                            Box(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight()
                            ) {
                                if (selectedSale != null) {
                                    val saleItems = itemsBySaleId[selectedSale.id].orEmpty()
                                    val custPhone = customerMap[selectedSale.customerId]?.phone ?: ""
                                    SalesHistoryDetailPane(
                                        sale = selectedSale,
                                        items = saleItems,
                                        productMap = productMap,
                                        customerPhone = custPhone,
                                        isSuspectedDuplicate = selectedSale.id in suspectedDuplicateIds,
                                        canDeleteSales = canDeleteSales,
                                        canProcessReturn = onProcessReturn != null,
                                        isBn = isBn,
                                        dateFormat = detailDateFormat,
                                        billAdjustment = billAdjBySaleId[selectedSale.id],
                                        returnsForSale = returnsBySaleId[selectedSale.id].orEmpty(),
                                        returnItemsByReturnId = returnItemsByReturnId,
                                        onInspectReturnVoucher = { ret, rItems -> inspectedReturnVoucher = ret to rItems },
                                        onThermalPrint = {
                                            if (saleItems.isNotEmpty()) saleForThermalPrint = selectedSale to saleItems
                                        },
                                        onReceiptPreview = {
                                            if (saleItems.isNotEmpty()) saleForReceiptPreview = selectedSale to saleItems
                                        },
                                        onPdfPrint = {
                                            ReceiptPrinter.printReceipt(
                                                context = context,
                                                sale = selectedSale,
                                                items = saleItems,
                                                isBengali = isBn,
                                                customerRunningBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(selectedSale)
                                            )
                                        },
                                         onWhatsAppShare = {
                                            val linkedCustomer = customerMap[selectedSale.customerId]
                                            val billSnapshotBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(selectedSale)
                                            val saleTotals = BengaliReceiptTranslator.calculateTotals(selectedSale, saleItems, billSnapshotBalance)
                                            if (saleTotals.showKhataBlock) {
                                                val existingToken = linkedCustomer?.shareToken?.trim()
                                                    ?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) }
                                                fun sendWithToken(token: String?) {
                                                    val event = com.example.util.CustomerNotificationService.buildEventForSale(
                                                        context = context,
                                                        sale = selectedSale,
                                                        items = saleItems,
                                                        customer = linkedCustomer,
                                                        customerBalanceOverride = billSnapshotBalance,
                                                        shareTokenOverride = token
                                                    )
                                                    val msg = event?.let { com.example.util.CustomerNotificationService.buildMessage(it) }
                                                        ?: BengaliReceiptTranslator.buildFormattedReceiptText(context, selectedSale, saleItems, isBn)
                                                    com.example.util.CustomerNotificationService.send(
                                                        context = context,
                                                        message = msg,
                                                        rawPhone = custPhone,
                                                        channel = com.example.util.NotificationChannel.WHATSAPP,
                                                        isBn = isBn,
                                                        label = "SalesHistoryWhatsApp"
                                                    )
                                                }
                                                if (existingToken != null || selectedSale.customerId.isBlank() || onEnsureShareToken == null) {
                                                    sendWithToken(existingToken)
                                                } else {
                                                    onEnsureShareToken(selectedSale.customerId) { ensuredToken ->
                                                        sendWithToken(ensuredToken)
                                                    }
                                                }
                                            } else {
                                                val msg = BengaliReceiptTranslator.buildFormattedReceiptText(context, selectedSale, saleItems, isBn)
                                                com.example.util.CustomerNotificationService.send(
                                                    context = context,
                                                    message = msg,
                                                    rawPhone = custPhone,
                                                    channel = com.example.util.NotificationChannel.WHATSAPP,
                                                    isBn = isBn,
                                                    label = "SalesHistoryWhatsApp"
                                                )
                                            }
                                        },
                                        onShareGeneric = {
                                            val msg = BengaliReceiptTranslator.buildFormattedReceiptText(context, selectedSale, saleItems, isBn)
                                            if (msg.isNotBlank()) ReceiptPrinter.shareViaGenericIntent(context, msg)
                                        },
                                        onReturnRequest = {
                                            if (saleItems.isNotEmpty()) saleForReturn = selectedSale to saleItems
                                        },
                                        onDeleteRequest = { salePendingDelete = selectedSale },
                                        onDismissDuplicate = { onDismissDuplicate(selectedSale.id) }
                                    )
                                } else {
                                    EmptyDetailPlaceholder(isBn = isBn)
                                }
                            }
                        }
                    } else {
                        if (selectedSale != null) {
                            val saleItems = itemsBySaleId[selectedSale.id].orEmpty()
                            val custPhone = customerMap[selectedSale.customerId]?.phone ?: ""
                            SalesHistoryDetailPane(
                                sale = selectedSale,
                                items = saleItems,
                                productMap = productMap,
                                customerPhone = custPhone,
                                isSuspectedDuplicate = selectedSale.id in suspectedDuplicateIds,
                                canDeleteSales = canDeleteSales,
                                canProcessReturn = onProcessReturn != null,
                                isBn = isBn,
                                dateFormat = detailDateFormat,
                                billAdjustment = billAdjBySaleId[selectedSale.id],
                                returnsForSale = returnsBySaleId[selectedSale.id].orEmpty(),
                                returnItemsByReturnId = returnItemsByReturnId,
                                onInspectReturnVoucher = { ret, rItems -> inspectedReturnVoucher = ret to rItems },
                                onThermalPrint = {
                                    if (saleItems.isNotEmpty()) saleForThermalPrint = selectedSale to saleItems
                                },
                                onReceiptPreview = {
                                    if (saleItems.isNotEmpty()) saleForReceiptPreview = selectedSale to saleItems
                                },
                                onPdfPrint = {
                                    ReceiptPrinter.printReceipt(
                                        context = context,
                                        sale = selectedSale,
                                        items = saleItems,
                                        isBengali = isBn,
                                        customerRunningBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(selectedSale)
                                    )
                                },
                                onWhatsAppShare = {
                                    val linkedCustomer = customerMap[selectedSale.customerId]
                                    val billSnapshotBalance = BengaliReceiptTranslator.resolveBillSnapshotBalance(selectedSale)
                                    val saleTotals = BengaliReceiptTranslator.calculateTotals(selectedSale, saleItems, billSnapshotBalance)
                                    if (saleTotals.showKhataBlock) {
                                        val existingToken = linkedCustomer?.shareToken?.trim()
                                            ?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) }
                                        fun sendWithToken(token: String?) {
                                            val event = com.example.util.CustomerNotificationService.buildEventForSale(
                                                context = context,
                                                sale = selectedSale,
                                                items = saleItems,
                                                customer = linkedCustomer,
                                                customerBalanceOverride = billSnapshotBalance,
                                                shareTokenOverride = token
                                            )
                                            val msg = event?.let { com.example.util.CustomerNotificationService.buildMessage(it) }
                                                ?: BengaliReceiptTranslator.buildFormattedReceiptText(context, selectedSale, saleItems, isBn)
                                            com.example.util.CustomerNotificationService.send(
                                                context = context,
                                                message = msg,
                                                rawPhone = custPhone,
                                                channel = com.example.util.NotificationChannel.WHATSAPP,
                                                isBn = isBn,
                                                label = "SalesHistoryWhatsApp"
                                            )
                                        }
                                        if (existingToken != null || selectedSale.customerId.isBlank() || onEnsureShareToken == null) {
                                            sendWithToken(existingToken)
                                        } else {
                                            onEnsureShareToken(selectedSale.customerId) { ensuredToken ->
                                                sendWithToken(ensuredToken)
                                            }
                                        }
                                    } else {
                                        val msg = BengaliReceiptTranslator.buildFormattedReceiptText(context, selectedSale, saleItems, isBn)
                                        com.example.util.CustomerNotificationService.send(
                                            context = context,
                                            message = msg,
                                            rawPhone = custPhone,
                                            channel = com.example.util.NotificationChannel.WHATSAPP,
                                            isBn = isBn,
                                            label = "SalesHistoryWhatsApp"
                                        )
                                    }
                                },
                                onShareGeneric = {
                                    val msg = BengaliReceiptTranslator.buildFormattedReceiptText(context, selectedSale, saleItems, isBn)
                                    if (msg.isNotBlank()) ReceiptPrinter.shareViaGenericIntent(context, msg)
                                },
                                onReturnRequest = {
                                    if (saleItems.isNotEmpty()) saleForReturn = selectedSale to saleItems
                                },
                                onDeleteRequest = { salePendingDelete = selectedSale },
                                onDismissDuplicate = { onDismissDuplicate(selectedSale.id) }
                            )
                        } else {
                            SalesHistoryListPane(
                                filteredSales = filteredSales,
                                itemsBySaleId = itemsBySaleId,
                                billAdjBySaleId = billAdjBySaleId,
                                returnsBySaleId = returnsBySaleId,
                                returnItemsByReturnId = returnItemsByReturnId,
                                productMap = productMap,
                                suspectedDuplicateIds = suspectedDuplicateIds,
                                selectedPeriod = selectedPeriod,
                                selectedPaymentFilter = selectedPaymentFilter,
                                availableCustomModeChips = availableCustomModeChips,
                                selectedCustomModeFilter = selectedCustomModeFilter,
                                duplicatesOnly = duplicatesOnly,
                                searchQuery = searchQuery,
                                customDateLabel = customDateMillis?.let { customDateLabelFormat.format(Date(it)) },
                                selectedSaleId = null,
                                isBn = isBn,
                                dateFormat = listDateFormat,
                                onSelectPeriod = { period ->
                                    if (period == SalesHistoryPeriod.CUSTOM_DATE) {
                                        showDatePicker = true
                                    } else {
                                        selectedPeriod = period
                                    }
                                },
                                onSelectPaymentFilter = {
                                    selectedCustomModeFilter = null
                                    selectedPaymentFilter = it
                                },
                                onSelectCustomModeFilter = { modeKey ->
                                    selectedCustomModeFilter = if (selectedCustomModeFilter.equals(modeKey, ignoreCase = true)) null else modeKey
                                    if (selectedCustomModeFilter != null) {
                                        selectedPaymentFilter = SalesHistoryPaymentFilter.ALL
                                    }
                                },
                                onToggleDuplicatesOnly = { duplicatesOnly = !duplicatesOnly },
                                onSearchQueryChange = { searchQuery = it },
                                onSelectSale = { selectedSaleId = it.id },
                                isLoadingOlderHistory = isLoadingOlderHistory,
                                onLoadOlderHistory = onLoadOlderHistory
                            )
                        }
                    }
                }
            }
        }
    }

@Composable
private fun SalesHistoryListPane(
    filteredSales: List<Sale>,
    itemsBySaleId: Map<String, List<SaleItem>>,
    billAdjBySaleId: Map<String, BillReturnAdjustment>,
    returnsBySaleId: Map<String, List<SaleReturn>>,
    returnItemsByReturnId: Map<String, List<ReturnItem>>,
    productMap: Map<String, Product>,
    suspectedDuplicateIds: Set<String>,
    selectedPeriod: SalesHistoryPeriod,
    selectedPaymentFilter: SalesHistoryPaymentFilter,
    availableCustomModeChips: List<String>,
    selectedCustomModeFilter: String?,
    duplicatesOnly: Boolean,
    searchQuery: String,
    customDateLabel: String?,
    selectedSaleId: String?,
    isBn: Boolean,
    dateFormat: SimpleDateFormat,
    onSelectPeriod: (SalesHistoryPeriod) -> Unit,
    onSelectPaymentFilter: (SalesHistoryPaymentFilter) -> Unit,
    onSelectCustomModeFilter: (String?) -> Unit,
    onToggleDuplicatesOnly: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSale: (Sale) -> Unit,
    isLoadingOlderHistory: Boolean,
    onLoadOlderHistory: (() -> Unit)?
) {
    val totalSales = remember(filteredSales, billAdjBySaleId) {
        filteredSales.sumOf { billAdjBySaleId[it.id]?.effectiveRevenue ?: PnlCalculations.resolveSaleRevenue(it) }
    }
    val totalProfit = remember(filteredSales, itemsBySaleId, productMap, billAdjBySaleId) {
        filteredSales.sumOf { sale ->
            billAdjBySaleId[sale.id]?.effectiveProfit
                ?: PnlCalculations.calculateBillProfit(sale, itemsBySaleId[sale.id].orEmpty(), productMap)
        }
    }
    val totalUnits = remember(filteredSales, itemsBySaleId, returnsBySaleId, returnItemsByReturnId) {
        val soldUnits = filteredSales.sumOf { sale ->
            itemsBySaleId[sale.id].orEmpty().sumOf { it.quantity }
        }
        val retDelta = filteredSales.sumOf { sale ->
            returnsBySaleId[sale.id].orEmpty().sumOf { ret ->
                returnItemsByReturnId[ret.id].orEmpty().sumOf { rItem ->
                    if (ReturnExchangeCalculator.isReplacementItem(rItem)) rItem.quantity else -rItem.quantity
                }
            }
        }
        ReturnExchangeCalculator.roundQty((soldUnits + retDelta).coerceAtLeast(0.0))
    }

    val appColors = MaterialTheme.appColors
    Column(modifier = Modifier.fillMaxSize()) {
        // Filter Controls Header Card
        Surface(
            color = appColors.cardSurface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Search field
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            text = if (isBn) "গ্রাহক, পণ্যের নাম বা বিল আইডি খুঁজুন..." else "Search customer, product name, or bill ID...",
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = if (isBn) "মুছুন" else "Clear",
                                    tint = appColors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = appColors.navyPrimary,
                        unfocusedBorderColor = appColors.cardBorder,
                        focusedContainerColor = appColors.elevatedSurface,
                        unfocusedContainerColor = appColors.elevatedSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sales_history_search_input")
                )

                // Period Filter Chips (Today, Yesterday, This Week, This Month, All Time, Pick Date)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SalesHistoryPeriod.entries.forEach { period ->
                        val isSelected = selectedPeriod == period
                        val label = if (period == SalesHistoryPeriod.CUSTOM_DATE && customDateLabel != null) {
                            customDateLabel
                        } else if (isBn) {
                            period.bnLabel
                        } else {
                            period.enLabel
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isSelected) appColors.lightGoldTint else appColors.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) appColors.accentGold else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onSelectPeriod(period) }
                                .testTag("sales_history_period_${period.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (period == SalesHistoryPeriod.CUSTOM_DATE) {
                                    Icon(
                                        imageVector = Icons.Default.CalendarToday,
                                        contentDescription = null,
                                        tint = if (isSelected) appColors.navyPrimary else appColors.textSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                }
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) appColors.navyPrimary else appColors.textSecondary
                                )
                            }
                        }
                    }
                }

                // Payment Mode Chips + Optional Duplicate Alert Filter Chip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SalesHistoryPaymentFilter.entries.forEach { mode ->
                        val isSelected = selectedCustomModeFilter == null && selectedPaymentFilter == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) appColors.primaryButtonBg else appColors.cardSurface,
                            border = BorderStroke(1.dp, if (isSelected) appColors.primaryButtonBg else appColors.cardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectPaymentFilter(mode) }
                                .testTag("sales_history_payment_${mode.name.lowercase()}")
                        ) {
                            Text(
                                text = if (isBn) mode.bnLabel else mode.enLabel,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else appColors.textSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
                    availableCustomModeChips.forEach { modeKey ->
                        val isSelected = selectedCustomModeFilter.equals(modeKey, ignoreCase = true)
                        val label = com.example.data.model.PaymentModeRegistry.resolveDisplayLabel(
                            rawMode = modeKey,
                            isBn = isBn,
                            configuredModes = storeInfoState.paymentModes
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) appColors.infoAccent else appColors.cardSurface,
                            border = BorderStroke(1.dp, if (isSelected) appColors.infoAccent else appColors.cardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectCustomModeFilter(modeKey) }
                                .testTag("sales_history_custom_mode_${modeKey.lowercase()}")
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else appColors.textSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (suspectedDuplicateIds.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (duplicatesOnly) Color(0xFFD97706) else appColors.lightGoldTint,
                            border = BorderStroke(1.dp, appColors.warningAccent),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleDuplicatesOnly() }
                                .testTag("sales_history_duplicates_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = if (duplicatesOnly) Color.White else appColors.warningAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "ডুপ্লিকেট (${suspectedDuplicateIds.size})" else "Duplicates (${suspectedDuplicateIds.size})",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (duplicatesOnly) Color.White else appColors.warningAccent
                                )
                            }
                        }
                    }
                }

                // Period KPI Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HistorySummaryPill(
                        label = if (isBn) "বিল" else "Bills",
                        value = "${filteredSales.size}",
                        valueColor = appColors.navyPrimary,
                        bgColor = appColors.elevatedSurface,
                        modifier = Modifier.weight(0.8f)
                    )
                    HistorySummaryPill(
                        label = if (isBn) "মোট বিক্রি" else "Sales",
                        value = PnlCalculations.formatInr(totalSales),
                        valueColor = appColors.successGreen,
                        bgColor = appColors.lightGreenTint,
                        modifier = Modifier.weight(1.2f)
                    )
                    HistorySummaryPill(
                        label = if (isBn) "লাভ" else "Profit",
                        value = PnlCalculations.formatInr(totalProfit),
                        valueColor = if (totalProfit < -0.005) appColors.dangerAccent else appColors.successGreen,
                        bgColor = if (totalProfit < -0.005) appColors.lightRedTint else appColors.lightGreenTint,
                        modifier = Modifier.weight(1.1f)
                    )
                    val unitText = if (totalUnits % 1.0 == 0.0) "${totalUnits.toInt()}" else "%.1f".format(totalUnits)
                    HistorySummaryPill(
                        label = if (isBn) "পণ্য" else "Units",
                        value = unitText,
                        valueColor = appColors.textPrimary,
                        bgColor = appColors.elevatedSurface,
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }
        }

        HorizontalDivider(color = appColors.cardBorder)

        // Filtered Bill List
        if (filteredSales.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.ReceiptLong,
                        contentDescription = null,
                        tint = appColors.textMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isBn) "এই সময়ে কোনো বিল পাওয়া যায়নি" else "No sales bills found for this filter",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = appColors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isBn) "উপর থেকে 'এই সপ্তাহ' বা 'সব সময়' বাছাই করে দেখুন" else "Try switching period to This Week, This Month, or All Time",
                        fontSize = 12.5.sp,
                        color = appColors.textSecondary
                    )
                    if (onLoadOlderHistory != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = onLoadOlderHistory,
                            enabled = !isLoadingOlderHistory,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("load_older_sales_history_button")
                        ) {
                            if (isLoadingOlderHistory) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = if (isBn) "পুরনো বিল লোড করুন" else "Load older bills",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = if (isLoadingOlderHistory) {
                                    if (isBn) "পুরনো বিল লোড হচ্ছে..." else "Loading older bills..."
                                } else {
                                    if (isBn) "পুরনো বিল লোড করুন (>৩০ দিন)" else "Load older bills (>30 days)"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredSales, key = { it.id }) { sale ->
                    val saleItems = itemsBySaleId[sale.id].orEmpty()
                    val profit = PnlCalculations.calculateBillProfit(sale, saleItems, productMap)
                    val billAdj = billAdjBySaleId[sale.id]
                    val hasReturnAdj = billAdj != null && billAdj.status != BillReturnStatus.NONE
                    val displayRevenue = billAdj?.effectiveRevenue ?: PnlCalculations.resolveSaleRevenue(sale)
                    val displayProfit = billAdj?.effectiveProfit ?: profit
                    val isSelected = selectedSaleId == sale.id
                    val isDuplicate = sale.id in suspectedDuplicateIds
                    val itemCount = if (saleItems.isNotEmpty()) saleItems.size else 1
                    val custName = sale.customerName.ifBlank {
                        if (isBn) "খুচরা ক্রেতা" else "Walk-in Customer"
                    }
                    val formattedTime = dateFormat.format(Date(sale.datetime))
                        .replace("AM", "am")
                        .replace("PM", "pm")

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectSale(sale) }
                            .testTag("sales_history_bill_${sale.id}"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) appColors.infoTint else appColors.cardSurface
                        ),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                isSelected -> appColors.infoAccent
                                isDuplicate -> appColors.warningAccent
                                else -> appColors.cardBorder
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PaymentModeChip(paymentMode = sale.paymentMode)
                                    if (hasReturnAdj && billAdj != null) {
                                        val (badgeLabel, badgeBg, badgeFg) = when (billAdj.status) {
                                            BillReturnStatus.RETURNED -> Triple(
                                                if (isBn) "ফেরত" else "RETURNED",
                                                appColors.lightRedTint,
                                                appColors.dangerAccent
                                            )
                                            BillReturnStatus.PARTIAL -> Triple(
                                                if (isBn) "আংশিক ফেরত" else "PARTIAL",
                                                appColors.lightGoldTint,
                                                appColors.accentGold
                                            )
                                            BillReturnStatus.EXCHANGED -> Triple(
                                                if (isBn) "বদল" else "EXCHANGED",
                                                appColors.infoTint,
                                                appColors.infoAccent
                                            )
                                            BillReturnStatus.NONE -> Triple("", Color.Transparent, Color.Transparent)
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = badgeBg
                                        ) {
                                            Text(
                                                text = badgeLabel,
                                                color = badgeFg,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = custName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = appColors.navyPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "$formattedTime • $itemCount ${if (itemCount > 1) "Items" else "Item"}",
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                    val onlineOrderLabel = OnlineOrderSaleHelper.extractOnlineOrderLabel(sale)
                                    if (onlineOrderLabel != null) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = appColors.infoTint,
                                            border = BorderStroke(0.8.dp, appColors.infoAccent.copy(alpha = 0.5f)),
                                            modifier = Modifier.testTag("sales_history_online_order_badge_${sale.id}")
                                        ) {
                                            Text(
                                                text = onlineOrderLabel,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.infoAccent,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    if (isDuplicate) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = appColors.lightGoldTint,
                                            border = BorderStroke(0.8.dp, appColors.warningAccent)
                                        ) {
                                            Text(
                                                text = if (isBn) "ডুপ্লিকেট?" else "Duplicate?",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.warningAccent,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = PnlCalculations.formatInr(displayRevenue),
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp,
                                        color = if (billAdj?.status == BillReturnStatus.RETURNED) appColors.textSecondary else appColors.navyPrimary
                                    )
                                    if (hasReturnAdj) {
                                        Text(
                                            text = "${if (isBn) "মূল" else "Orig"}: ${PnlCalculations.formatInr(PnlCalculations.resolveSaleRevenue(sale))}",
                                            fontSize = 10.sp,
                                            color = appColors.textMuted
                                        )
                                    }
                                    Text(
                                        text = "${if (isBn) "লাভ" else "Profit"}: ${PnlCalculations.formatInr(displayProfit)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (displayProfit < -0.005) appColors.dangerAccent else appColors.successGreen
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (onLoadOlderHistory != null) {
                    item(key = "load_older_sales_history_footer") {
                        OutlinedButton(
                            onClick = onLoadOlderHistory,
                            enabled = !isLoadingOlderHistory,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("load_older_sales_history_button")
                        ) {
                            if (isLoadingOlderHistory) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = if (isBn) "পুরনো বিল লোড করুন" else "Load older bills",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = if (isLoadingOlderHistory) {
                                    if (isBn) "পুরনো বিল লোড হচ্ছে..." else "Loading older bills..."
                                } else {
                                    if (isBn) "পুরনো বিল লোড করুন (>৩০ দিন)" else "Load older bills (>30 days)"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                item(key = "sales_history_list_bottom_inset") {
                    val safeBottom = WindowInsets.safeDrawing
                        .union(WindowInsets.navigationBars)
                        .union(WindowInsets.mandatorySystemGestures)
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(safeBottom.only(WindowInsetsSides.Bottom))
                            .height(8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyDetailPlaceholder(isBn: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.ReceiptLong,
                contentDescription = null,
                tint = MaterialTheme.appColors.textMuted,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (isBn) "বিস্তারিত দেখতে বাম দিক থেকে একটি বিল বেছে নিন" else "Select any bill on the left to inspect all items and prices",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.appColors.textSecondary
            )
        }
    }
}

@Composable
internal fun PaymentModeChip(paymentMode: String) {
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali
    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    val behavior = com.example.data.model.PaymentModeRegistry.resolveBehavior(
        rawMode = paymentMode,
        configuredModes = storeInfoState.paymentModes,
        behaviorHistory = storeInfoState.paymentModeBehaviorHistory
    )
    val label = com.example.data.model.PaymentModeRegistry.resolveDisplayLabel(
        rawMode = paymentMode,
        isBn = isBn,
        configuredModes = storeInfoState.paymentModes
    )
    val isSplit = paymentMode.trim().equals(com.example.data.model.PaymentModeRegistry.ID_SPLIT, ignoreCase = true)
    val bgColor = when {
        isSplit -> MaterialTheme.colorScheme.secondaryContainer
        behavior == com.example.data.model.PaymentModeBehavior.CASH_LIKE -> appColors.lightGreenTint
        behavior == com.example.data.model.PaymentModeBehavior.UPI_LIKE -> appColors.infoTint
        else -> appColors.lightRedTint
    }
    val textColor = when {
        isSplit -> MaterialTheme.colorScheme.onSecondaryContainer
        behavior == com.example.data.model.PaymentModeBehavior.CASH_LIKE -> appColors.successGreen
        behavior == com.example.data.model.PaymentModeBehavior.UPI_LIKE -> appColors.infoAccent
        else -> appColors.dangerAccent
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun HistorySummaryPill(
    label: String,
    value: String,
    valueColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                color = MaterialTheme.appColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DuplicateComparisonBillCard(
    title: String,
    sale: Sale,
    items: List<SaleItem>,
    profit: Double,
    productMap: Map<String, Product>,
    dateFormat: SimpleDateFormat,
    accentColor: Color,
    tintColor: Color,
    isBn: Boolean,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val billNo = BengaliReceiptTranslator.formatBillNumber(sale.id)
    val timeText = dateFormat.format(Date(sale.datetime))
        .replace("AM", "am")
        .replace("PM", "pm")
    val custName = sale.customerName.ifBlank { if (isBn) "খুচরা ক্রেতা" else "Walk-in Customer" }
    val staffName = sale.staffName.ifBlank { sale.staffId }.ifBlank { "-" }
    val deviceName = sale.createdByDeviceName.ifBlank { sale.createdByDeviceId }.ifBlank { "-" }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.2.dp, accentColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = tintColor
            ) {
                Text(
                    text = title,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
            Text(
                text = billNo,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                color = appColors.navyPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = timeText,
                fontSize = 10.5.sp,
                color = appColors.textSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PaymentModeChip(paymentMode = sale.paymentMode)
            }
            Text(
                text = custName,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = appColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${if (isBn) "কর্মী" else "Staff"}: $staffName",
                fontSize = 10.5.sp,
                color = appColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${if (isBn) "ডিভাইস" else "Device"}: $deviceName",
                fontSize = 10.5.sp,
                color = appColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(color = appColors.cardBorder)
            Text(
                text = PnlCalculations.formatInr(sale.finalAmount),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                color = accentColor
            )
            Text(
                text = "${if (isBn) "লাভ" else "Profit"}: ${PnlCalculations.formatInr(profit)}",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = appColors.textSecondary
            )
            if (items.isNotEmpty()) {
                HorizontalDivider(color = appColors.cardBorder)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    items.forEach { item ->
                        val product = productMap[item.productId]
                        val name = if (isBn) {
                            item.productNameBn.ifBlank { product?.nameBn.orEmpty() }
                                .ifBlank { item.productNameEn.ifBlank { product?.nameEn.orEmpty() } }
                        } else {
                            item.productNameEn.ifBlank { product?.nameEn.orEmpty() }
                                .ifBlank { item.productNameBn.ifBlank { product?.nameBn.orEmpty() } }
                        }.ifBlank { "Item" }
                        val qtyStr = if (item.quantity % 1.0 == 0.0) {
                            "${item.quantity.toLong()}"
                        } else {
                            String.format(Locale.US, "%.2f", item.quantity).trimEnd('0').trimEnd('.')
                        }
                        val sub = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
                        Text(
                            text = "$name × $qtyStr • ${PnlCalculations.formatInr(sub)}",
                            fontSize = 10.sp,
                            color = appColors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
