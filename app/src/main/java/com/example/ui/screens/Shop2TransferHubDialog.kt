package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import com.example.data.store.StoreInfoManager
import com.example.ui.components.Shop2ThermalPrintDialog
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.ReceiptStoreProfile
import com.example.util.Shop2AccountSummary
import com.example.util.Shop2ChargeKind
import com.example.util.Shop2DateFilter
import com.example.util.Shop2HistoryEntry
import com.example.util.Shop2PrintRequest
import com.example.util.Shop2ShortageResolution
import com.example.util.Shop2ThermalPrinter
import com.example.util.StockTransferEngine
import com.example.util.StockTransferStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Stable
class Shop2TransferHubState(
    internal val context: Context,
    val shop2Name: String,
    val shop2Phone: String,
    val storeName: String,
    val summary: Shop2AccountSummary,
    val transfers: List<StockTransfer>,
    val payments: List<Shop2Payment>,
    val shortages: List<Shop2ShortageItem>,
    val charges: List<Shop2Charge>,
    val products: List<com.example.data.model.Product>,
    val drawerAvailable: Double,
    val bankAvailable: Double,
    val reserveAvailable: Double,
    val receiptStoreProfile: ReceiptStoreProfile,
    val isBusy: Boolean,
    val fullHistoryTimeline: List<Shop2HistoryEntry>,
    val filteredHistory: List<Shop2HistoryEntry>,
    val filteredTransfers: List<StockTransfer>,
    val filteredMoneyRows: List<Shop2MoneyRow>,
    val filteredShortages: List<Shop2ShortageItem>,
    val selectedTransfer: StockTransfer?,
    activeTab: Int,
    onActiveTabChange: (Int) -> Unit,
    transferStatusFilter: String,
    onTransferStatusFilterChange: (String) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    dateFilter: Shop2DateFilter,
    onDateFilterChange: (Shop2DateFilter) -> Unit,
    customStartMs: Long?,
    onCustomStartMsChange: (Long?) -> Unit,
    customEndMs: Long?,
    onCustomEndMsChange: (Long?) -> Unit,
    selectedTransferId: String?,
    onSelectedTransferIdChange: (String?) -> Unit,
    showNewTransferDialog: Boolean,
    onShowNewTransferDialogChange: (Boolean) -> Unit,
    showPaymentDialog: Boolean,
    onShowPaymentDialogChange: (Boolean) -> Unit,
    showChargeDialog: Boolean,
    onShowChargeDialogChange: (Boolean) -> Unit,
    showEditProfileDialog: Boolean,
    onShowEditProfileDialogChange: (Boolean) -> Unit,
    showCustomDateDialog: Boolean,
    onShowCustomDateDialogChange: (Boolean) -> Unit,
    transferToReceive: StockTransfer?,
    onTransferToReceiveChange: (StockTransfer?) -> Unit,
    transferToCancel: StockTransfer?,
    onTransferToCancelChange: (StockTransfer?) -> Unit,
    paymentToReverse: Shop2Payment?,
    onPaymentToReverseChange: (Shop2Payment?) -> Unit,
    chargeToReverse: Shop2Charge?,
    onChargeToReverseChange: (Shop2Charge?) -> Unit,
    shortageToResolve: Shop2ShortageItem?,
    onShortageToResolveChange: (Shop2ShortageItem?) -> Unit,
    activePrintRequest: Shop2PrintRequest?,
    onActivePrintRequestChange: (Shop2PrintRequest?) -> Unit
) {
    var activeTab by mutableIntStateOf(activeTab)
        internal set
    var transferStatusFilter by mutableStateOf(transferStatusFilter)
        internal set
    var searchQuery by mutableStateOf(searchQuery)
        internal set
    var dateFilter by mutableStateOf(dateFilter)
        internal set
    var customStartMs by mutableStateOf(customStartMs)
        internal set
    var customEndMs by mutableStateOf(customEndMs)
        internal set
    var selectedTransferId by mutableStateOf(selectedTransferId)
        internal set

    private val updateActiveTab = onActiveTabChange
    private val updateTransferStatusFilter = onTransferStatusFilterChange
    private val updateSearchQuery = onSearchQueryChange
    private val updateDateFilter = onDateFilterChange
    private val updateCustomStartMs = onCustomStartMsChange
    private val updateCustomEndMs = onCustomEndMsChange
    private val updateSelectedTransferId = onSelectedTransferIdChange
    private val updateShowNewTransferDialog = onShowNewTransferDialogChange
    private val updateShowPaymentDialog = onShowPaymentDialogChange
    private val updateShowChargeDialog = onShowChargeDialogChange
    private val updateShowEditProfileDialog = onShowEditProfileDialogChange
    private val updateShowCustomDateDialog = onShowCustomDateDialogChange
    private val updateTransferToReceive = onTransferToReceiveChange
    private val updateTransferToCancel = onTransferToCancelChange
    private val updatePaymentToReverse = onPaymentToReverseChange
    private val updateChargeToReverse = onChargeToReverseChange
    private val updateShortageToResolve = onShortageToResolveChange
    private val updateActivePrintRequest = onActivePrintRequestChange

    internal val modalNewTransferOpen = showNewTransferDialog
    internal val modalPaymentOpen = showPaymentDialog
    internal val modalChargeOpen = showChargeDialog
    internal val modalEditProfileOpen = showEditProfileDialog
    internal val modalCustomDateOpen = showCustomDateDialog
    internal val modalTransferToReceive = transferToReceive
    internal val modalTransferToCancel = transferToCancel
    internal val modalPaymentToReverse = paymentToReverse
    internal val modalChargeToReverse = chargeToReverse
    internal val modalShortageToResolve = shortageToResolve
    internal val modalPrintRequest = activePrintRequest

    fun selectTab(tab: Int) = updateActiveTab(tab)
    fun selectTransferStatusFilter(filter: String) = updateTransferStatusFilter(filter)
    fun setSearch(query: String) = updateSearchQuery(query)
    fun selectDateFilter(filter: Shop2DateFilter) {
        if (filter == Shop2DateFilter.CUSTOM) {
            updateShowCustomDateDialog(true)
        } else {
            updateDateFilter(filter)
        }
    }
    fun applyCustomDateRange(low: Long?, high: Long?) {
        updateCustomStartMs(low)
        updateCustomEndMs(high)
        updateDateFilter(Shop2DateFilter.CUSTOM)
        updateShowCustomDateDialog(false)
    }
    fun dismissCustomDateDialog() = updateShowCustomDateDialog(false)

    fun selectTransfer(transfer: StockTransfer) = updateSelectedTransferId(transfer.id)
    fun selectTransferById(id: String?) = updateSelectedTransferId(id)

    fun openNewTransfer() = updateShowNewTransferDialog(true)
    fun closeNewTransfer() = updateShowNewTransferDialog(false)
    fun openPayment() = updateShowPaymentDialog(true)
    fun closePayment() = updateShowPaymentDialog(false)
    fun openCharge() = updateShowChargeDialog(true)
    fun closeCharge() = updateShowChargeDialog(false)
    fun openEditProfile() = updateShowEditProfileDialog(true)
    fun closeEditProfile() = updateShowEditProfileDialog(false)

    fun openReceiveTransfer(transfer: StockTransfer) = updateTransferToReceive(transfer)
    fun closeReceiveTransfer() = updateTransferToReceive(null)
    fun openCancelTransfer(transfer: StockTransfer) = updateTransferToCancel(transfer)
    fun closeCancelTransfer() = updateTransferToCancel(null)
    fun openReversePayment(payment: Shop2Payment) = updatePaymentToReverse(payment)
    fun closeReversePayment() = updatePaymentToReverse(null)
    fun openReverseCharge(charge: Shop2Charge) = updateChargeToReverse(charge)
    fun closeReverseCharge() = updateChargeToReverse(null)
    fun openResolveShortage(shortage: Shop2ShortageItem) = updateShortageToResolve(shortage)
    fun closeResolveShortage() = updateShortageToResolve(null)

    fun openPrintStatement(isBn: Boolean) {
        val periodLabel = Shop2ThermalPrinter.dateFilterDisplayLabel(
            filter = dateFilter,
            customStartMs = customStartMs,
            customEndMs = customEndMs,
            isBn = isBn
        )
        updateActivePrintRequest(
            Shop2PrintRequest.AccountStatement(
                periodLabel = periodLabel,
                searchQuery = searchQuery,
                filteredEntries = filteredHistory
            )
        )
    }
    fun printTransferSlip(transfer: StockTransfer) = updateActivePrintRequest(Shop2PrintRequest.TransferSlip(transfer))
    fun printPaymentReceipt(payment: Shop2Payment) = updateActivePrintRequest(Shop2PrintRequest.PaymentReceipt(payment))
    fun printChargeVoucher(charge: Shop2Charge) = updateActivePrintRequest(Shop2PrintRequest.ChargeVoucher(charge))
    fun dismissPrintRequest() = updateActivePrintRequest(null)

    fun shareTransferSlip(transfer: StockTransfer, isBn: Boolean) {
        val slip = StockTransferEngine.formatSingleTransferSlip(
            storeName = storeName,
            shop2Name = shop2Name,
            transfer = transfer,
            accountSummary = summary,
            isBn = isBn
        )
        shareShop2WhatsAppText(context = context, text = slip, shop2Phone = shop2Phone)
    }

    fun shareWhatsAppStatement(isBn: Boolean) {
        val text = StockTransferEngine.formatWhatsAppStatement(
            storeName = storeName,
            summary = summary,
            transfers = transfers,
            payments = payments,
            shortages = shortages,
            isBn = isBn,
            charges = charges,
            shop2Name = shop2Name
        )
        shareShop2WhatsAppText(context = context, text = text, shop2Phone = shop2Phone)
    }
}

@Composable
fun rememberShop2TransferHubState(
    viewModel: StoreViewModel,
    isBn: Boolean
): Shop2TransferHubState {
    val context = LocalContext.current
    val transfers by viewModel.stockTransfers.collectAsState()
    val payments by viewModel.shop2Payments.collectAsState()
    val shortages by viewModel.shop2Shortages.collectAsState()
    val charges by viewModel.shop2Charges.collectAsState()
    val summary by viewModel.shop2AccountSummary.collectAsState()
    val products by viewModel.products.collectAsState()
    val cashBalances by viewModel.cashBalances.collectAsState()
    val cashLedgerEntries by viewModel.cashLedgerEntries.collectAsState()
    val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val sales by viewModel.sales.collectAsState()
    val isBusy by viewModel.isShop2ActionInFlight.collectAsState()
    val storeInfo by StoreInfoManager.state.collectAsState()

    val shop2Name = storeInfo.shop2Name.trim().ifBlank { if (isBn) "দোকান ২" else "Shop 2" }
    val shop2Phone = storeInfo.shop2Phone.trim()
    val storeName = storeInfo.storeName.ifBlank { "Main Shop" }
    val drawerAvailable = remember(
        cashLedgerEntries,
        cashRegisterClosings,
        cashDrawerMovements,
        purchases,
        expenses,
        sales
    ) {
        viewModel.buildLiveGallaSummary().expectedCash
    }
    val bankAvailable = cashBalances?.bankBalance ?: 0.0
    val reserveAvailable = cashBalances?.reserveBalance ?: 0.0

    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var transferStatusFilter by rememberSaveable { mutableStateOf("ALL") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var dateFilter by rememberSaveable { mutableStateOf(Shop2DateFilter.ALL) }
    var customStartMs by rememberSaveable { mutableStateOf<Long?>(null) }
    var customEndMs by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedTransferId by rememberSaveable { mutableStateOf<String?>(null) }

    var showNewTransferDialog by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }
    var showChargeDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showCustomDateDialog by remember { mutableStateOf(false) }
    var transferToReceive by remember { mutableStateOf<StockTransfer?>(null) }
    var transferToCancel by remember { mutableStateOf<StockTransfer?>(null) }
    var paymentToReverse by remember { mutableStateOf<Shop2Payment?>(null) }
    var chargeToReverse by remember { mutableStateOf<Shop2Charge?>(null) }
    var shortageToResolve by remember { mutableStateOf<Shop2ShortageItem?>(null) }
    var activePrintRequest by remember { mutableStateOf<Shop2PrintRequest?>(null) }

    val receiptStoreProfile = remember(storeInfo) {
        ReceiptStoreProfile(
            storeName = storeInfo.storeName,
            storeNameBn = storeInfo.storeNameBn,
            address = storeInfo.address,
            phone = storeInfo.phone,
            upiVpa = storeInfo.upiVpa
        )
    }

    val fullHistoryTimeline = remember(transfers, payments, shortages, charges, shop2Name, isBn) {
        StockTransferEngine.buildShop2HistoryTimeline(
            transfers = transfers,
            payments = payments,
            shortages = shortages,
            charges = charges,
            shop2Name = shop2Name,
            isBn = isBn
        )
    }

    val filteredHistory = remember(fullHistoryTimeline, searchQuery, dateFilter, customStartMs, customEndMs) {
        val q = searchQuery.trim()
        fullHistoryTimeline.filter { entry ->
            val inDate = StockTransferEngine.matchesDateRange(
                timestampMs = entry.timestampMs,
                filter = dateFilter,
                customStartMs = customStartMs,
                customEndMs = customEndMs
            )
            if (!inDate) return@filter false
            if (q.isBlank()) return@filter true
            entry.title.contains(q, ignoreCase = true) ||
                entry.subtitle.contains(q, ignoreCase = true) ||
                entry.note.contains(q, ignoreCase = true) ||
                entry.statusBadge.contains(q, ignoreCase = true) ||
                entry.cashEffectLabel.contains(q, ignoreCase = true) ||
                StockTransferEngine.formatRupees(abs(entry.signedDueDelta)).contains(q) ||
                (entry.sourceTransfer?.let { tr ->
                    StockTransferEngine.itemsFromJson(tr.itemsJson).any { it.productName.contains(q, ignoreCase = true) }
                } == true)
        }
    }

    val filteredTransfers = remember(transfers, transferStatusFilter, searchQuery, dateFilter, customStartMs, customEndMs) {
        val q = searchQuery.trim()
        transfers.filter { tr ->
            if (tr.isDeleted) return@filter false
            val matchesStatus = when (transferStatusFilter) {
                StockTransferStatus.IN_TRANSIT -> tr.status == StockTransferStatus.IN_TRANSIT
                StockTransferStatus.RECEIVED -> tr.status == StockTransferStatus.RECEIVED
                StockTransferStatus.CANCELLED -> tr.status == StockTransferStatus.CANCELLED
                else -> true
            }
            if (!matchesStatus) return@filter false
            val inDate = StockTransferEngine.matchesDateRange(tr.createdAt, dateFilter, customStartMs, customEndMs)
            if (!inDate) return@filter false
            if (q.isBlank()) return@filter true
            tr.transferNumber.contains(q, ignoreCase = true) ||
                tr.note.contains(q, ignoreCase = true) ||
                tr.staffName.contains(q, ignoreCase = true) ||
                StockTransferEngine.formatRupees(tr.sentTotalAmount).contains(q) ||
                StockTransferEngine.itemsFromJson(tr.itemsJson).any { it.productName.contains(q, ignoreCase = true) }
        }
    }

    val filteredMoneyRows = remember(payments, charges, searchQuery, dateFilter, customStartMs, customEndMs, isBn) {
        val q = searchQuery.trim()
        val pRows = payments.filter { !it.isDeleted }.mapNotNull { pay ->
            if (!StockTransferEngine.matchesDateRange(pay.datetime, dateFilter, customStartMs, customEndMs)) return@mapNotNull null
            if (q.isNotBlank()) {
                val matches = pay.note.contains(q, ignoreCase = true) ||
                    pay.transferNumber.contains(q, ignoreCase = true) ||
                    pay.paymentMode.contains(q, ignoreCase = true) ||
                    pay.staffName.contains(q, ignoreCase = true) ||
                    StockTransferEngine.formatRupees(pay.amount).contains(q) ||
                    "payment".contains(q, ignoreCase = true)
                if (!matches) return@mapNotNull null
            }
            Shop2MoneyRow.PaymentIn(pay)
        }
        val cRows = charges.filter { !it.isDeleted }.mapNotNull { chg ->
            if (!StockTransferEngine.matchesDateRange(chg.datetime, dateFilter, customStartMs, customEndMs)) return@mapNotNull null
            if (q.isNotBlank()) {
                val kindLabel = if (chg.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true)) {
                    "opening due old balance"
                } else {
                    "money cash given"
                }
                val pocketLabel = StockTransferEngine.chargeSourceLabel(chg.sourcePocket, isBn)
                val matches = chg.note.contains(q, ignoreCase = true) ||
                    chg.staffName.contains(q, ignoreCase = true) ||
                    pocketLabel.contains(q, ignoreCase = true) ||
                    kindLabel.contains(q, ignoreCase = true) ||
                    StockTransferEngine.formatRupees(chg.amount).contains(q)
                if (!matches) return@mapNotNull null
            }
            Shop2MoneyRow.ChargeOut(chg)
        }
        (pRows + cRows).sortedByDescending { it.sortTimestamp }
    }

    val filteredShortages = remember(shortages, searchQuery) {
        val q = searchQuery.trim()
        shortages.filter { sh ->
            if (sh.isDeleted) return@filter false
            if (q.isBlank()) return@filter true
            sh.productName.contains(q, ignoreCase = true) ||
                sh.transferNumber.contains(q, ignoreCase = true) ||
                sh.resolutionNote.contains(q, ignoreCase = true)
        }.sortedWith(
            compareBy<Shop2ShortageItem> { it.resolutionStatus != Shop2ShortageResolution.PENDING }
                .thenByDescending { it.createdAt }
        )
    }

    val selectedTransfer = remember(transfers, selectedTransferId, filteredTransfers) {
        transfers.firstOrNull { it.id == selectedTransferId } ?: filteredTransfers.firstOrNull()
    }

    return Shop2TransferHubState(
        context = context,
        shop2Name = shop2Name,
        shop2Phone = shop2Phone,
        storeName = storeName,
        summary = summary,
        transfers = transfers,
        payments = payments,
        shortages = shortages,
        charges = charges,
        products = products,
        drawerAvailable = drawerAvailable,
        bankAvailable = bankAvailable,
        reserveAvailable = reserveAvailable,
        receiptStoreProfile = receiptStoreProfile,
        isBusy = isBusy,
        fullHistoryTimeline = fullHistoryTimeline,
        filteredHistory = filteredHistory,
        filteredTransfers = filteredTransfers,
        filteredMoneyRows = filteredMoneyRows,
        filteredShortages = filteredShortages,
        selectedTransfer = selectedTransfer,
        activeTab = activeTab,
        onActiveTabChange = { activeTab = it },
        transferStatusFilter = transferStatusFilter,
        onTransferStatusFilterChange = { transferStatusFilter = it },
        searchQuery = searchQuery,
        onSearchQueryChange = { searchQuery = it },
        dateFilter = dateFilter,
        onDateFilterChange = { dateFilter = it },
        customStartMs = customStartMs,
        onCustomStartMsChange = { customStartMs = it },
        customEndMs = customEndMs,
        onCustomEndMsChange = { customEndMs = it },
        selectedTransferId = selectedTransferId,
        onSelectedTransferIdChange = { selectedTransferId = it },
        showNewTransferDialog = showNewTransferDialog,
        onShowNewTransferDialogChange = { showNewTransferDialog = it },
        showPaymentDialog = showPaymentDialog,
        onShowPaymentDialogChange = { showPaymentDialog = it },
        showChargeDialog = showChargeDialog,
        onShowChargeDialogChange = { showChargeDialog = it },
        showEditProfileDialog = showEditProfileDialog,
        onShowEditProfileDialogChange = { showEditProfileDialog = it },
        showCustomDateDialog = showCustomDateDialog,
        onShowCustomDateDialogChange = { showCustomDateDialog = it },
        transferToReceive = transferToReceive,
        onTransferToReceiveChange = { transferToReceive = it },
        transferToCancel = transferToCancel,
        onTransferToCancelChange = { transferToCancel = it },
        paymentToReverse = paymentToReverse,
        onPaymentToReverseChange = { paymentToReverse = it },
        chargeToReverse = chargeToReverse,
        onChargeToReverseChange = { chargeToReverse = it },
        shortageToResolve = shortageToResolve,
        onShortageToResolveChange = { shortageToResolve = it },
        activePrintRequest = activePrintRequest,
        onActivePrintRequestChange = { activePrintRequest = it }
    )
}

@Composable
fun Shop2TransferHubDialog(
    viewModel: StoreViewModel,
    isBn: Boolean,
    onDismissRequest: () -> Unit
) {
    val state = rememberShop2TransferHubState(viewModel = viewModel, isBn = isBn)
    val isTablet = isTabletWidth()
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    Shop2TransferHubDialogs(state = state, viewModel = viewModel, isBn = isBn)

    Dialog(
        onDismissRequest = { if (!state.isBusy) onDismissRequest() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = if (isTablet) {
                    Modifier
                        .fillMaxWidth(0.95f)
                        .widthIn(max = 1080.dp)
                        .fillMaxHeight(0.92f)
                } else {
                    Modifier.fillMaxSize()
                },
                shape = if (isTablet) RoundedCornerShape(18.dp) else RoundedCornerShape(0.dp),
                color = appColors.background
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val availableHeight = maxHeight
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        shop2TransferSectionItems(
                            state = state,
                            isBn = isBn,
                            isTablet = isTablet,
                            availableHeight = availableHeight,
                            dateFmt = dateFmt,
                            embeddedMode = false,
                            onDismissRequest = onDismissRequest
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun Shop2TransferHubDialogs(
    state: Shop2TransferHubState,
    viewModel: StoreViewModel,
    isBn: Boolean
) {
    val context = state.context
    val shop2Name = state.shop2Name
    val shop2Phone = state.shop2Phone
    val isBusy = state.isBusy

    if (state.modalNewTransferOpen) {
        NewStockTransferDialog(
            products = state.products,
            shop2Name = shop2Name,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeNewTransfer() },
            onSendTransfer = { transferId, lines, note ->
                viewModel.sendStockTransfer(transferId, lines, note) { res ->
                    if (res.isSuccess) {
                        val created = res.getOrNull()
                        if (created != null) state.selectTransferById(created.id)
                        state.closeNewTransfer()
                        Toast.makeText(
                            context,
                            if (isBn) "$shop2Name-এ স্টক পাঠানো হয়েছে" else "Stock sent to $shop2Name",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to send transfer",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    state.modalTransferToReceive?.let { target ->
        ReceiveStockTransferDialog(
            transfer = target,
            accountSummary = state.summary,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeReceiveTransfer() },
            onConfirmReceive = { qtyMap, baseQtyMap, payOpt, partAmt, note ->
                viewModel.receiveStockTransfer(
                    transferId = target.id,
                    receivedQtyByLineId = qtyMap,
                    receivedBaseQtyByLineId = baseQtyMap,
                    paymentOption = payOpt,
                    partPayAmount = partAmt,
                    note = note
                ) { res ->
                    if (res.isSuccess) {
                        state.closeReceiveTransfer()
                        Toast.makeText(
                            context,
                            if (isBn) "ট্রান্সফার গ্রহণ ও হিসাব আপডেট হয়েছে" else "Transfer marked Received",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to receive transfer",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if (state.modalPaymentOpen) {
        RecordShop2PaymentDialog(
            accountSummary = state.summary,
            shop2Name = shop2Name,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closePayment() },
            onSavePayment = { paymentId, amount, mode, note ->
                viewModel.recordShop2Payment(paymentId, amount, mode, note) { res ->
                    if (res.isSuccess) {
                        state.closePayment()
                        Toast.makeText(
                            context,
                            if (isBn) "পেমেন্ট রেকর্ড হয়েছে" else "$shop2Name payment saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to save payment",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if (state.modalChargeOpen) {
        RecordShop2ChargeDialog(
            shop2Name = shop2Name,
            drawerAvailable = state.drawerAvailable,
            bankAvailable = state.bankAvailable,
            reserveAvailable = state.reserveAvailable,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeCharge() },
            onSaveOpeningDue = { chargeId, amount, datetimeMs, note ->
                viewModel.recordShop2OpeningDue(chargeId, amount, datetimeMs, note) { res ->
                    if (res.isSuccess) {
                        state.closeCharge()
                        Toast.makeText(
                            context,
                            if (isBn) "আগের বকেয়া সেভ হয়েছে" else "Opening Due saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to save opening due",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onSaveCashGiven = { chargeId, amount, sourcePocket, note ->
                viewModel.recordShop2CashGiven(chargeId, amount, sourcePocket, shop2Name, note) { res ->
                    if (res.isSuccess) {
                        state.closeCharge()
                        Toast.makeText(
                            context,
                            if (isBn) "$shop2Name-কে টাকা দেওয়া সেভ হয়েছে" else "Money given to $shop2Name saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to save entry",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if (state.modalEditProfileOpen) {
        EditShop2ProfileDialog(
            initialName = shop2Name,
            initialPhone = shop2Phone,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeEditProfile() },
            onSave = { newName, newPhone ->
                viewModel.updateShop2Profile(newName, newPhone) { res ->
                    if (res.isSuccess) {
                        state.closeEditProfile()
                        Toast.makeText(
                            context,
                            if (isBn) "দোকানের তথ্য আপডেট হয়েছে" else "Shop 2 details saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to update Shop 2 details",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if (state.modalCustomDateOpen) {
        Shop2CustomDateRangeDialog(
            initialStartMs = state.customStartMs,
            initialEndMs = state.customEndMs,
            isBn = isBn,
            onDismiss = { state.dismissCustomDateDialog() },
            onApply = { low, high -> state.applyCustomDateRange(low, high) }
        )
    }

    state.modalTransferToCancel?.let { target ->
        CancelStockTransferConfirmDialog(
            transfer = target,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeCancelTransfer() },
            onConfirmCancel = { reason ->
                viewModel.cancelStockTransfer(target.id, reason) { res ->
                    if (res.isSuccess) {
                        state.closeCancelTransfer()
                        Toast.makeText(
                            context,
                            if (isBn) "ট্রান্সফার বাতিল ও স্টক ফেরত হয়েছে" else "Transfer cancelled & stock returned",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to cancel transfer",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    state.modalPaymentToReverse?.let { target ->
        ReverseShop2PaymentConfirmDialog(
            payment = target,
            shop2Name = shop2Name,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeReversePayment() },
            onConfirmReverse = { reason ->
                viewModel.reverseShop2Payment(target.id, reason) { res ->
                    if (res.isSuccess) {
                        state.closeReversePayment()
                        Toast.makeText(
                            context,
                            if (isBn) "পেমেন্ট রিভার্স করা হয়েছে" else "Payment reversed",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to reverse payment",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    state.modalChargeToReverse?.let { target ->
        ReverseShop2ChargeConfirmDialog(
            charge = target,
            shop2Name = shop2Name,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeReverseCharge() },
            onConfirmReverse = { reason ->
                viewModel.reverseShop2Charge(target.id, reason) { res ->
                    if (res.isSuccess) {
                        state.closeReverseCharge()
                        Toast.makeText(
                            context,
                            if (isBn) "এন্ট্রি রিভার্স হয়েছে" else "Entry reversed & balance updated",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to reverse entry",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    state.modalShortageToResolve?.let { target ->
        ResolveShop2ShortageDialog(
            shortage = target,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { state.closeResolveShortage() },
            onResolve = { writeOff, note ->
                viewModel.resolveShop2Shortage(target.id, writeOff, note) { res ->
                    if (res.isSuccess) {
                        state.closeResolveShortage()
                        Toast.makeText(
                            context,
                            if (writeOff) {
                                if (isBn) "ক্ষতি (Loss) হিসেবে সেভ হয়েছে" else "Written off as Stock Loss"
                            } else {
                                if (isBn) "মূল স্টকে ফেরত যোগ হয়েছে" else "Returned to Main Shop stock"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to resolve short/damaged item",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    state.modalPrintRequest?.let { printReq ->
        Shop2ThermalPrintDialog(
            request = printReq,
            summary = state.summary,
            shop2Name = shop2Name,
            shop2Phone = shop2Phone,
            storeProfile = state.receiptStoreProfile,
            initialIsBn = isBn,
            onDismissRequest = { state.dismissPrintRequest() }
        )
    }
}

fun LazyListScope.shop2TransferSectionItems(
    state: Shop2TransferHubState,
    isBn: Boolean,
    isTablet: Boolean,
    availableHeight: Dp,
    dateFmt: SimpleDateFormat,
    embeddedMode: Boolean = false,
    onDismissRequest: (() -> Unit)? = null
) {
    val edgePadding = if (embeddedMode) 14.dp else 0.dp

    item(key = "shop2_header") {
        val appColors = MaterialTheme.appColors
        Surface(
            color = appColors.cardSurface,
            shape = if (embeddedMode) RoundedCornerShape(14.dp) else RoundedCornerShape(0.dp),
            border = if (embeddedMode) BorderStroke(1.dp, appColors.cardBorder) else null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = edgePadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.bottomBarSelectedPill,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.LocalShipping,
                                contentDescription = state.shop2Name,
                                tint = appColors.navyPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "${state.shop2Name} ট্রান্সফার ও হিসাব" else "Stock Transfer — ${state.shop2Name}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.navyPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val phoneBadge = state.shop2Phone.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                        Text(
                            text = if (isBn) "সেলস বা কাস্টমার খাতা থেকে আলাদা$phoneBadge" else "Separate from Sales, Profit & Khata$phoneBadge",
                            fontSize = 11.sp,
                            color = appColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { state.openPrintStatement(isBn) },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shop2_print_statement_button")
                    ) {
                        Icon(
                            Icons.Default.Print,
                            contentDescription = if (isBn) "থার্মাল স্টেটমেন্ট প্রিন্ট" else "Print Statement on Thermal Printer",
                            tint = appColors.navyPrimary
                        )
                    }
                    IconButton(
                        onClick = { state.openEditProfile() },
                        enabled = !state.isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shop2_edit_profile_button")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Shop 2 Name & Phone", tint = appColors.navyPrimary)
                    }
                    if (!embeddedMode && onDismissRequest != null) {
                        IconButton(
                            onClick = { if (!state.isBusy) onDismissRequest() },
                            enabled = !state.isBusy,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("shop2_hub_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textPrimary)
                        }
                    }
                }
            }
        }
    }

    item(key = "shop2_summary") {
        val appColors = MaterialTheme.appColors
        Surface(
            color = appColors.cardSurface,
            shape = if (embeddedMode) RoundedCornerShape(14.dp) else RoundedCornerShape(0.dp),
            border = if (embeddedMode) BorderStroke(1.dp, appColors.cardBorder) else null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = edgePadding)
        ) {
            Shop2SummaryHeaderCard(
                summary = state.summary,
                shop2Name = state.shop2Name,
                isBn = isBn,
                isTablet = isTablet,
                onNewTransfer = { state.openNewTransfer() },
                onRecordPayment = { state.openPayment() },
                onRecordCharge = { state.openCharge() },
                onShareWhatsApp = { state.shareWhatsAppStatement(isBn) }
            )
        }
    }

    item(key = "shop2_search_date") {
        val appColors = MaterialTheme.appColors
        Surface(
            color = appColors.cardSurface,
            shape = if (embeddedMode) RoundedCornerShape(14.dp) else RoundedCornerShape(0.dp),
            border = if (embeddedMode) BorderStroke(1.dp, appColors.cardBorder) else null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = edgePadding)
        ) {
            Shop2SearchAndDateBar(
                searchQuery = state.searchQuery,
                onSearchChange = { state.setSearch(it) },
                dateFilter = state.dateFilter,
                customStartMs = state.customStartMs,
                customEndMs = state.customEndMs,
                isBn = isBn,
                onSelectDateFilter = { state.selectDateFilter(it) }
            )
        }
    }

    item(key = "shop2_sub_tabs") {
        val appColors = MaterialTheme.appColors
        val activePayCashCount = state.payments.count { !it.isDeleted && !it.isReversed } +
            state.charges.count { !it.isDeleted && !it.isReversed }
        val tabs = listOf(
            Triple(0, if (isBn) "সব হিসাব (${state.fullHistoryTimeline.size})" else "All History (${state.fullHistoryTimeline.size})", "shop2_tab_all_history"),
            Triple(1, if (isBn) "ট্রান্সফার (${state.transfers.count { !it.isDeleted }})" else "Transfers (${state.transfers.count { !it.isDeleted }})", "shop2_tab_transfers"),
            Triple(2, if (isBn) "পেমেন্ট ও নগদ ($activePayCashCount)" else "Pay & Cash ($activePayCashCount)", "shop2_tab_payments_cash"),
            Triple(3, if (isBn) "ঘাটতি (${state.summary.pendingShortagesCount})" else "Short/Dmg (${state.summary.pendingShortagesCount})", "shop2_tab_shortages")
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (embeddedMode) 14.dp else 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs, key = { it.first }) { (idx, label, tag) ->
                FilterChip(
                    selected = state.activeTab == idx,
                    onClick = { state.selectTab(idx) },
                    label = {
                        Text(
                            text = label,
                            fontSize = adaptiveBodySize(12.sp, 13.sp),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = appColors.primaryButtonBg,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(tag)
                )
            }
        }
    }

    if (isTablet) {
        item(key = "shop2_tablet_split_pane") {
            val appColors = MaterialTheme.appColors
            val paneHeight = (availableHeight - 32.dp).coerceAtLeast(480.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(paneHeight)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                    Shop2ListPaneContent(
                        activeTab = state.activeTab,
                        transferStatusFilter = state.transferStatusFilter,
                        onFilterChange = { state.selectTransferStatusFilter(it) },
                        historyEntries = state.filteredHistory,
                        filteredTransfers = state.filteredTransfers,
                        moneyRows = state.filteredMoneyRows,
                        shortages = state.filteredShortages,
                        selectedTransferId = state.selectedTransfer?.id,
                        shop2Name = state.shop2Name,
                        isBusy = state.isBusy,
                        isBn = isBn,
                        onSelectTransfer = { state.selectTransfer(it) },
                        onReceiveTransfer = { state.openReceiveTransfer(it) },
                        onCancelTransfer = { state.openCancelTransfer(it) },
                        onShareTransferSlip = { state.shareTransferSlip(it, isBn) },
                        onPrintTransferSlip = { state.printTransferSlip(it) },
                        onPrintPaymentReceipt = { state.printPaymentReceipt(it) },
                        onPrintChargeVoucher = { state.printChargeVoucher(it) },
                        onReversePayment = { state.openReversePayment(it) },
                        onReverseCharge = { state.openReverseCharge(it) },
                        onResolveShortage = { state.openResolveShortage(it) }
                    )
                }
                Surface(
                    modifier = Modifier.weight(0.42f).fillMaxHeight(),
                    shape = RoundedCornerShape(14.dp),
                    color = appColors.cardSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Shop2TabletInspectorPane(
                        selectedTransfer = state.selectedTransfer,
                        summary = state.summary,
                        shop2Name = state.shop2Name,
                        isBusy = state.isBusy,
                        isBn = isBn,
                        onReceiveTransfer = { state.openReceiveTransfer(it) },
                        onCancelTransfer = { state.openCancelTransfer(it) },
                        onShareTransferSlip = { state.shareTransferSlip(it, isBn) },
                        onPrintTransferSlip = { state.printTransferSlip(it) }
                    )
                }
            }
        }
    } else {
        shop2ListPaneItems(
            activeTab = state.activeTab,
            transferStatusFilter = state.transferStatusFilter,
            onFilterChange = { state.selectTransferStatusFilter(it) },
            historyEntries = state.filteredHistory,
            filteredTransfers = state.filteredTransfers,
            moneyRows = state.filteredMoneyRows,
            shortages = state.filteredShortages,
            selectedTransferId = state.selectedTransferId,
            shop2Name = state.shop2Name,
            dateFmt = dateFmt,
            isBusy = state.isBusy,
            isBn = isBn,
            horizontalItemPadding = if (embeddedMode) 14.dp else 12.dp,
            onSelectTransfer = { state.selectTransfer(it) },
            onReceiveTransfer = { state.openReceiveTransfer(it) },
            onCancelTransfer = { state.openCancelTransfer(it) },
            onShareTransferSlip = { state.shareTransferSlip(it, isBn) },
            onPrintTransferSlip = { state.printTransferSlip(it) },
            onPrintPaymentReceipt = { state.printPaymentReceipt(it) },
            onPrintChargeVoucher = { state.printChargeVoucher(it) },
            onReversePayment = { state.openReversePayment(it) },
            onReverseCharge = { state.openReverseCharge(it) },
            onResolveShortage = { state.openResolveShortage(it) }
        )
    }
}

@Composable
private fun Shop2SummaryHeaderCard(
    summary: Shop2AccountSummary,
    shop2Name: String,
    isBn: Boolean,
    isTablet: Boolean,
    onNewTransfer: () -> Unit,
    onRecordPayment: () -> Unit,
    onRecordCharge: () -> Unit,
    onShareWhatsApp: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        color = appColors.cardSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(0.9f)) {
                    val statusTitle = when {
                        summary.dueAmount > 0.005 -> if (isBn) "$shop2Name থেকে বাকি" else "$shop2Name Due"
                        summary.advanceLeft > 0.005 -> if (isBn) "$shop2Name অগ্রিম জমা" else "Advance Left"
                        else -> if (isBn) "হিসাব সমান (Settled)" else "Account Settled"
                    }
                    val statusValue = when {
                        summary.dueAmount > 0.005 -> "₹${StockTransferEngine.formatRupees(summary.dueAmount)}"
                        summary.advanceLeft > 0.005 -> "₹${StockTransferEngine.formatRupees(summary.advanceLeft)}"
                        else -> "₹0"
                    }
                    val statusColor = when {
                        summary.dueAmount > 0.005 -> appColors.accentMaroon
                        summary.advanceLeft > 0.005 -> appColors.successGreen
                        else -> appColors.navyPrimary
                    }
                    Text(statusTitle, fontSize = 11.sp, color = appColors.textSecondary, fontWeight = FontWeight.Medium)
                    Text(statusValue, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = statusColor)
                }

                Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1.1f)) {
                    Text(
                        text = "${if (isBn) "গৃহীত মাল:" else "Goods Rec:"} ₹${StockTransferEngine.formatRupees(summary.totalReceivedCharged)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary
                    )
                    if (summary.totalOpeningDue > 0.005 || summary.totalMoneyGiven > 0.005) {
                        val extra = buildList {
                            if (summary.totalOpeningDue > 0.005) add("${if (isBn) "আগের:" else "Old:"} ₹${StockTransferEngine.formatRupees(summary.totalOpeningDue)}")
                            if (summary.totalMoneyGiven > 0.005) add("${if (isBn) "টাকা:" else "Cash Out:"} ₹${StockTransferEngine.formatRupees(summary.totalMoneyGiven)}")
                        }.joinToString(" • ")
                        Text(
                            text = extra,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = appColors.accentMaroon
                        )
                    }
                    Text(
                        text = "${if (isBn) "জমা:" else "Paid:"} ₹${StockTransferEngine.formatRupees(summary.totalValidPayments)} (Cash ₹${StockTransferEngine.formatRupees(summary.totalPaidCash)} • UPI ₹${StockTransferEngine.formatRupees(summary.totalPaidUpi)})",
                        fontSize = 11.sp,
                        color = appColors.textSecondary
                    )
                    if (summary.inTransitCount > 0) {
                        Text(
                            text = "${if (isBn) "পথে আছে:" else "In Transit:"} ${summary.inTransitCount} (₹${StockTransferEngine.formatRupees(summary.inTransitValue)})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.warningAccent
                        )
                    }
                }
            }

            if (isTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Shop2ActionButtonsRow1(
                        isBn = isBn,
                        onNewTransfer = onNewTransfer,
                        onRecordPayment = onRecordPayment,
                        modifier = Modifier.weight(2f)
                    )
                    Shop2ActionButtonsRow2(
                        isBn = isBn,
                        onRecordCharge = onRecordCharge,
                        onShareWhatsApp = onShareWhatsApp,
                        modifier = Modifier.weight(2f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Shop2ActionButtonsRow1(
                        isBn = isBn,
                        onNewTransfer = onNewTransfer,
                        onRecordPayment = onRecordPayment,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Shop2ActionButtonsRow2(
                        isBn = isBn,
                        onRecordCharge = onRecordCharge,
                        onShareWhatsApp = onShareWhatsApp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun Shop2ActionButtonsRow1(
    isBn: Boolean,
    onNewTransfer: () -> Unit,
    onRecordPayment: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onNewTransfer,
            colors = ButtonDefaults.buttonColors(containerColor = appColors.primaryButtonBg, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("shop2_new_transfer_button")
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isBn) "নতুন ট্রান্সফার" else "New Transfer",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OutlinedButton(
            onClick = onRecordPayment,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("shop2_record_payment_button")
        ) {
            Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(17.dp), tint = appColors.successGreen)
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isBn) "পেমেন্ট / অগ্রিম" else "Pay / Adv (In)",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = appColors.successGreen,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Shop2ActionButtonsRow2(
    isBn: Boolean,
    onRecordCharge: () -> Unit,
    onShareWhatsApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onRecordCharge,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("shop2_give_money_or_due_button")
        ) {
            Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(17.dp), tint = appColors.accentMaroon)
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isBn) "টাকা দিন / পুরনো বাকি" else "Give / Old Due",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = appColors.accentMaroon,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OutlinedButton(
            onClick = onShareWhatsApp,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("shop2_whatsapp_statement_button")
        ) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(17.dp), tint = appColors.navyPrimary)
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isBn) "WhatsApp হিসাব" else "WhatsApp",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = appColors.navyPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Shop2SearchAndDateBar(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    dateFilter: Shop2DateFilter,
    customStartMs: Long?,
    customEndMs: Long?,
    isBn: Boolean,
    onSelectDateFilter: (Shop2DateFilter) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val shortDateFmt = remember { SimpleDateFormat("dd MMM", Locale.US) }
    val customLabel = if (dateFilter == Shop2DateFilter.CUSTOM && customStartMs != null && customEndMs != null) {
        "${shortDateFmt.format(Date(customStartMs))}–${shortDateFmt.format(Date(customEndMs))}"
    } else {
        if (isBn) "তারিখ বাছাই" else "Custom"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(appColors.cardSurface)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    text = if (isBn) "চালান নং, পণ্য, নোট বা টাকা খুঁজুন..." else "Search transfer, product, note, or ₹...",
                    fontSize = 12.sp
                )
            },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("shop2_search_input")
        )

        val dateOptions = listOf(
            Shop2DateFilter.ALL to (if (isBn) "সব তারিখ" else "All"),
            Shop2DateFilter.TODAY to (if (isBn) "আজ" else "Today"),
            Shop2DateFilter.LAST_7_DAYS to (if (isBn) "৭ দিন" else "7D"),
            Shop2DateFilter.LAST_30_DAYS to (if (isBn) "৩০ দিন" else "30D"),
            Shop2DateFilter.CUSTOM to customLabel
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(dateOptions) { (opt, label) ->
                FilterChip(
                    selected = dateFilter == opt,
                    onClick = { onSelectDateFilter(opt) },
                    label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}

private fun shareShop2WhatsAppText(
    context: Context,
    text: String,
    shop2Phone: String
) {
    val normalizedPhone = StockTransferEngine.normalizeWhatsAppPhone(shop2Phone)
    val packages = listOf("com.whatsapp", "com.whatsapp.w4b")

    if (normalizedPhone.isNotBlank()) {
        val uri = Uri.parse("https://wa.me/$normalizedPhone?text=${Uri.encode(text)}")
        for (pkg in packages) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        try {
            val browserOrChooser = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserOrChooser)
            return
        } catch (_: Exception) {
        }
    }

    for (pkg in packages) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return
        } catch (_: Exception) {
        }
    }
    try {
        val fallback = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            },
            "Share Shop 2 Statement"
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    } catch (_: Exception) {
        Toast.makeText(context, "No share app available", Toast.LENGTH_SHORT).show()
    }
}
