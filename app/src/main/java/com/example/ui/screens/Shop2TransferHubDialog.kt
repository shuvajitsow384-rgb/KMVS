package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import com.example.data.store.StoreInfoManager
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.Shop2AccountSummary
import com.example.util.Shop2PaymentKind
import com.example.util.Shop2PaymentMode
import com.example.util.Shop2ShortageResolution
import com.example.util.StockOutAccountingHelper
import com.example.util.StockTransferEngine
import com.example.util.StockTransferStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Shop2TransferHubDialog(
    viewModel: StoreViewModel,
    isBn: Boolean,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()

    val transfers by viewModel.stockTransfers.collectAsState()
    val payments by viewModel.shop2Payments.collectAsState()
    val shortages by viewModel.shop2Shortages.collectAsState()
    val summary by viewModel.shop2AccountSummary.collectAsState()
    val products by viewModel.products.collectAsState()
    val isBusy by viewModel.isShop2ActionInFlight.collectAsState()
    val storeInfo by StoreInfoManager.state.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Transfers, 1 = Payments, 2 = Short/Damaged
    var transferStatusFilter by remember { mutableStateOf("ALL") }
    var selectedTransferId by remember { mutableStateOf<String?>(null) }

    var showNewTransferDialog by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }
    var transferToReceive by remember { mutableStateOf<StockTransfer?>(null) }
    var transferToCancel by remember { mutableStateOf<StockTransfer?>(null) }
    var paymentToReverse by remember { mutableStateOf<Shop2Payment?>(null) }
    var shortageToResolve by remember { mutableStateOf<Shop2ShortageItem?>(null) }

    val filteredTransfers = remember(transfers, transferStatusFilter) {
        when (transferStatusFilter) {
            StockTransferStatus.IN_TRANSIT -> transfers.filter { it.status == StockTransferStatus.IN_TRANSIT }
            StockTransferStatus.RECEIVED -> transfers.filter { it.status == StockTransferStatus.RECEIVED }
            StockTransferStatus.CANCELLED -> transfers.filter { it.status == StockTransferStatus.CANCELLED }
            else -> transfers
        }
    }

    val selectedTransfer = remember(transfers, selectedTransferId, filteredTransfers) {
        transfers.firstOrNull { it.id == selectedTransferId } ?: filteredTransfers.firstOrNull()
    }

    val sortedShortages = remember(shortages) {
        shortages.sortedWith(
            compareBy<Shop2ShortageItem> { it.resolutionStatus != Shop2ShortageResolution.PENDING }
                .thenByDescending { it.createdAt }
        )
    }

    if (showNewTransferDialog) {
        NewStockTransferDialog(
            products = products,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { showNewTransferDialog = false },
            onSendTransfer = { transferId, lines, note ->
                viewModel.sendStockTransfer(transferId, lines, note) { res ->
                    if (res.isSuccess) {
                        val created = res.getOrNull()
                        if (created != null) selectedTransferId = created.id
                        showNewTransferDialog = false
                        Toast.makeText(
                            context,
                            if (isBn) "দোকান ২-এ স্টক পাঠানো হয়েছে" else "Stock sent to Shop 2",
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

    transferToReceive?.let { target ->
        ReceiveStockTransferDialog(
            transfer = target,
            accountSummary = summary,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { transferToReceive = null },
            onConfirmReceive = { qtyMap, payOpt, partAmt, note ->
                viewModel.receiveStockTransfer(
                    transferId = target.id,
                    receivedQtyByLineId = qtyMap,
                    paymentOption = payOpt,
                    partPayAmount = partAmt,
                    note = note
                ) { res ->
                    if (res.isSuccess) {
                        transferToReceive = null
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

    if (showPaymentDialog) {
        RecordShop2PaymentDialog(
            accountSummary = summary,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { showPaymentDialog = false },
            onSavePayment = { paymentId, amount, mode, note ->
                viewModel.recordShop2Payment(paymentId, amount, mode, note) { res ->
                    if (res.isSuccess) {
                        showPaymentDialog = false
                        Toast.makeText(
                            context,
                            if (isBn) "পেমেন্ট রেকর্ড হয়েছে" else "Shop 2 payment saved",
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

    transferToCancel?.let { target ->
        CancelStockTransferConfirmDialog(
            transfer = target,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { transferToCancel = null },
            onConfirmCancel = { reason ->
                viewModel.cancelStockTransfer(target.id, reason) { res ->
                    if (res.isSuccess) {
                        transferToCancel = null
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

    paymentToReverse?.let { target ->
        ReverseShop2PaymentConfirmDialog(
            payment = target,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { paymentToReverse = null },
            onConfirmReverse = { reason ->
                viewModel.reverseShop2Payment(target.id, reason) { res ->
                    if (res.isSuccess) {
                        paymentToReverse = null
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

    shortageToResolve?.let { target ->
        ResolveShop2ShortageDialog(
            shortage = target,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { shortageToResolve = null },
            onResolve = { writeOff, note ->
                viewModel.resolveShop2Shortage(target.id, writeOff, note) { res ->
                    if (res.isSuccess) {
                        shortageToResolve = null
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

    Dialog(
        onDismissRequest = { if (!isBusy) onDismissRequest() },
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
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appColors.cardSurface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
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
                                        contentDescription = "Shop 2",
                                        tint = appColors.navyPrimary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBn) "দোকান ২ স্টক ট্রান্সফার ও হিসাব" else "Stock Transfer to Shop 2",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.navyPrimary
                                )
                                Text(
                                    text = if (isBn) "সেলস বা কাস্টমার খাতা থেকে আলাদা হিসাব" else "Separate from Sales, Profit & Customer Khata",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = { if (!isBusy) onDismissRequest() },
                            enabled = !isBusy,
                            modifier = Modifier.testTag("shop2_hub_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textPrimary)
                        }
                    }

                    HorizontalDivider(color = appColors.cardBorder)

                    // Account Summary & Primary Actions Banner
                    Shop2SummaryHeaderCard(
                        summary = summary,
                        isBn = isBn,
                        isTablet = isTablet,
                        onNewTransfer = { showNewTransferDialog = true },
                        onRecordPayment = { showPaymentDialog = true },
                        onShareWhatsApp = {
                            val storeName = storeInfo.storeName.ifBlank { "Main Shop" }
                            val text = StockTransferEngine.formatWhatsAppStatement(
                                storeName = storeName,
                                summary = summary,
                                transfers = transfers,
                                payments = payments,
                                shortages = shortages,
                                isBn = isBn
                            )
                            shareShop2WhatsAppStatement(context, text)
                        }
                    )

                    // Sub-Tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appColors.cardSurface)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val tabs = listOf(
                            0 to (if (isBn) "ট্রান্সফার (${transfers.size})" else "Transfers (${transfers.size})"),
                            1 to (if (isBn) "পেমেন্ট (${payments.count { !it.isReversed }})" else "Payments (${payments.count { !it.isReversed }})"),
                            2 to (if (isBn) "ঘাটতি (${summary.pendingShortagesCount})" else "Short/Dmg (${summary.pendingShortagesCount})")
                        )
                        tabs.forEach { (idx, label) ->
                            FilterChip(
                                selected = activeTab == idx,
                                onClick = { activeTab = idx },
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
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = appColors.cardBorder)

                    if (isTablet) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                                Shop2ListPaneContent(
                                    activeTab = activeTab,
                                    transferStatusFilter = transferStatusFilter,
                                    onFilterChange = { transferStatusFilter = it },
                                    filteredTransfers = filteredTransfers,
                                    payments = payments,
                                    shortages = sortedShortages,
                                    selectedTransferId = selectedTransfer?.id,
                                    isBusy = isBusy,
                                    isBn = isBn,
                                    onSelectTransfer = { selectedTransferId = it.id },
                                    onReceiveTransfer = { transferToReceive = it },
                                    onCancelTransfer = { transferToCancel = it },
                                    onReversePayment = { paymentToReverse = it },
                                    onResolveShortage = { shortageToResolve = it }
                                )
                            }
                            Surface(
                                modifier = Modifier.weight(0.42f).fillMaxHeight(),
                                shape = RoundedCornerShape(14.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Shop2TabletInspectorPane(
                                    selectedTransfer = selectedTransfer,
                                    summary = summary,
                                    isBusy = isBusy,
                                    isBn = isBn,
                                    onReceiveTransfer = { transferToReceive = it },
                                    onCancelTransfer = { transferToCancel = it }
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Shop2ListPaneContent(
                                activeTab = activeTab,
                                transferStatusFilter = transferStatusFilter,
                                onFilterChange = { transferStatusFilter = it },
                                filteredTransfers = filteredTransfers,
                                payments = payments,
                                shortages = sortedShortages,
                                selectedTransferId = selectedTransferId,
                                isBusy = isBusy,
                                isBn = isBn,
                                onSelectTransfer = { selectedTransferId = it.id },
                                onReceiveTransfer = { transferToReceive = it },
                                onCancelTransfer = { transferToCancel = it },
                                onReversePayment = { paymentToReverse = it },
                                onResolveShortage = { shortageToResolve = it }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Shop2SummaryHeaderCard(
    summary: Shop2AccountSummary,
    isBn: Boolean,
    isTablet: Boolean,
    onNewTransfer: () -> Unit,
    onRecordPayment: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val statusTitle = when {
                        summary.dueAmount > 0.005 -> if (isBn) "দোকান ২ থেকে বাকি (Due)" else "Shop 2 Due"
                        summary.advanceLeft > 0.005 -> if (isBn) "দোকান ২ অগ্রিম জমা (Advance)" else "Advance Left"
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

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${if (isBn) "মোট প্রাপ্ত:" else "Received:"} ₹${StockTransferEngine.formatRupees(summary.totalReceivedCharged)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary
                    )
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

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onNewTransfer,
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.primaryButtonBg, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("shop2_new_transfer_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isBn) "নতুন ট্রান্সফার" else "New Transfer", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = onRecordPayment,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("shop2_record_payment_button")
                ) {
                    Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(18.dp), tint = appColors.successGreen)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isBn) "পেমেন্ট / অগ্রিম" else "Pay / Advance", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = appColors.successGreen)
                }

                OutlinedButton(
                    onClick = onShareWhatsApp,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("shop2_whatsapp_statement_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp), tint = appColors.navyPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isBn) "WhatsApp হিসাব" else if (isTablet) "WhatsApp Statement" else "WhatsApp", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun Shop2ListPaneContent(
    activeTab: Int,
    transferStatusFilter: String,
    onFilterChange: (String) -> Unit,
    filteredTransfers: List<StockTransfer>,
    payments: List<Shop2Payment>,
    shortages: List<Shop2ShortageItem>,
    selectedTransferId: String?,
    isBusy: Boolean,
    isBn: Boolean,
    onSelectTransfer: (StockTransfer) -> Unit,
    onReceiveTransfer: (StockTransfer) -> Unit,
    onCancelTransfer: (StockTransfer) -> Unit,
    onReversePayment: (Shop2Payment) -> Unit,
    onResolveShortage: (Shop2ShortageItem) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    when (activeTab) {
        0 -> {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val filters = listOf(
                        "ALL" to (if (isBn) "সব" else "All"),
                        StockTransferStatus.IN_TRANSIT to (if (isBn) "পথে আছে" else "In Transit"),
                        StockTransferStatus.RECEIVED to (if (isBn) "গৃহীত" else "Received"),
                        StockTransferStatus.CANCELLED to (if (isBn) "বাতিল" else "Cancelled")
                    )
                    filters.forEach { (key, label) ->
                        FilterChip(
                            selected = transferStatusFilter == key,
                            onClick = { onFilterChange(key) },
                            label = { Text(label, fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                if (filteredTransfers.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isBn) "কোনো স্টক ট্রান্সফার পাওয়া যায়নি" else "No stock transfers yet",
                            color = appColors.textSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(filteredTransfers, key = { it.id }) { tr ->
                            val lines = remember(tr.id, tr.itemsJson) { StockTransferEngine.itemsFromJson(tr.itemsJson) }
                            val isSelected = selectedTransferId == tr.id
                            val (statusText, statusBg, statusFg) = when (tr.status) {
                                StockTransferStatus.IN_TRANSIT -> Triple(
                                    if (isBn) "পথে আছে (In Transit)" else "In Transit",
                                    appColors.lightGoldTint,
                                    appColors.warningAccent
                                )
                                StockTransferStatus.RECEIVED -> Triple(
                                    if (isBn) "গৃহীত (Received)" else "Received",
                                    appColors.lightGreenTint,
                                    appColors.successGreen
                                )
                                else -> Triple(
                                    if (isBn) "বাতিল (Cancelled)" else "Cancelled",
                                    appColors.lightRedTint,
                                    appColors.dangerAccent
                                )
                            }

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectTransfer(tr) },
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = BorderStroke(
                                    if (isSelected) 2.dp else 1.dp,
                                    if (isSelected) appColors.navyPrimary else appColors.cardBorder
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tr.transferNumber,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = appColors.navyPrimary
                                            )
                                            Text(
                                                text = "${dateFmt.format(Date(tr.createdAt))} • ${lines.size} items",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                        Surface(color = statusBg, shape = RoundedCornerShape(8.dp)) {
                                            Text(
                                                text = statusText,
                                                color = statusFg,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    // Compact item lines preview
                                    val preview = lines.take(3).joinToString(", ") { line ->
                                        "${line.productName} (${StockOutAccountingHelper.formatCleanQty(if (tr.status == StockTransferStatus.RECEIVED) line.receivedQty else line.sentQty)} ${line.unitType})"
                                    } + if (lines.size > 3) " +${lines.size - 3} more" else ""
                                    if (preview.isNotBlank()) {
                                        Text(
                                            text = preview,
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${if (isBn) "পাঠানো:" else "Sent:"} ₹${StockTransferEngine.formatRupees(tr.sentTotalAmount)}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (tr.status == StockTransferStatus.RECEIVED) {
                                            Text(
                                                text = "${if (isBn) "চার্জ:" else "Charged:"} ₹${StockTransferEngine.formatRupees(tr.receivedTotalAmount)}",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.successGreen
                                            )
                                        }
                                    }

                                    if (tr.status == StockTransferStatus.RECEIVED) {
                                        val parts = buildList {
                                            if (tr.advanceAppliedAmount > 0.005) add("Adv ₹${StockTransferEngine.formatRupees(tr.advanceAppliedAmount)}")
                                            if (tr.paidCashAmount > 0.005) add("Cash ₹${StockTransferEngine.formatRupees(tr.paidCashAmount)}")
                                            if (tr.paidUpiAmount > 0.005) add("UPI ₹${StockTransferEngine.formatRupees(tr.paidUpiAmount)}")
                                            if (tr.creditDueAmount > 0.005) add("Due ₹${StockTransferEngine.formatRupees(tr.creditDueAmount)}")
                                            if (tr.shortTotalAmount > 0.005) add("Short ₹${StockTransferEngine.formatRupees(tr.shortTotalAmount)}")
                                        }
                                        if (parts.isNotEmpty()) {
                                            Text(
                                                text = parts.joinToString(" • "),
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    } else if (tr.status == StockTransferStatus.IN_TRANSIT) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { onCancelTransfer(tr) },
                                                enabled = !isBusy,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("cancel_transfer_btn_${tr.id}")
                                            ) {
                                                Text(if (isBn) "বাতিল" else "Cancel", color = appColors.dangerAccent, fontWeight = FontWeight.SemiBold)
                                            }
                                            Button(
                                                onClick = { onReceiveTransfer(tr) },
                                                enabled = !isBusy,
                                                colors = ButtonDefaults.buttonColors(containerColor = appColors.successGreen, contentColor = Color.White),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1.3f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("receive_transfer_btn_${tr.id}")
                                            ) {
                                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(if (isBn) "রিসিভ করুন" else "Received", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        1 -> {
            if (payments.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (isBn) "এখনো কোনো পেমেন্ট নেই" else "No Shop 2 payments yet", color = appColors.textSecondary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(payments, key = { it.id }) { pay ->
                        val kindLabel = when (pay.paymentKind) {
                            Shop2PaymentKind.AT_RECEIVE -> if (isBn) "রিসিভের সময়" else "At Receive"
                            Shop2PaymentKind.ADVANCE -> if (isBn) "অগ্রিম" else "Advance"
                            else -> if (isBn) "বাকি জমা" else "Due Payment"
                        }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (pay.isReversed) appColors.elevatedSurface.copy(alpha = 0.7f) else appColors.cardSurface
                            ),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "₹${StockTransferEngine.formatRupees(pay.amount)}",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (pay.isReversed) appColors.textMuted else appColors.successGreen,
                                            textDecoration = if (pay.isReversed) TextDecoration.LineThrough else TextDecoration.None
                                        )
                                        Surface(
                                            color = if (pay.paymentMode == Shop2PaymentMode.UPI) appColors.bottomBarSelectedPill else appColors.lightGreenTint,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = pay.paymentMode,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (pay.paymentMode == Shop2PaymentMode.UPI) appColors.navyPrimary else appColors.successGreen,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(kindLabel, fontSize = 11.sp, color = appColors.textSecondary)
                                    }
                                    Text(
                                        text = "${dateFmt.format(Date(pay.datetime))} • ${pay.note}",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                    if (pay.isReversed) {
                                        Text(
                                            text = "${if (isBn) "রিভার্স:" else "Reversed:"} ${pay.reverseReason}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.dangerAccent
                                        )
                                    }
                                }
                                if (!pay.isReversed) {
                                    OutlinedButton(
                                        onClick = { onReversePayment(pay) },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Undo, contentDescription = "Reverse payment", modifier = Modifier.size(16.dp), tint = appColors.dangerAccent)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (isBn) "রিভার্স" else "Reverse", fontSize = 12.sp, color = appColors.dangerAccent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        else -> {
            if (shortages.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (isBn) "কোনো ঘাটতি বা নষ্ট আইটেম নেই" else "No Short/Damaged items recorded", color = appColors.textSecondary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(shortages, key = { it.id }) { sh ->
                        val isPending = sh.resolutionStatus == Shop2ShortageResolution.PENDING
                        Card(
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, if (isPending) appColors.warningAccent.copy(alpha = 0.6f) else appColors.cardBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sh.productName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            text = "${sh.transferNumber} • ${if (isBn) "ঘাটতি:" else "Short:"} ${StockOutAccountingHelper.formatCleanQty(sh.shortQty)} ${sh.unitType} (₹${StockTransferEngine.formatRupees(sh.lossAmount)})",
                                            fontSize = 12.sp,
                                            color = appColors.warningAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (!isPending) {
                                        val resLabel = if (sh.resolutionStatus == Shop2ShortageResolution.WRITTEN_OFF) {
                                            if (isBn) "ক্ষতি (Loss)" else "Written Off"
                                        } else {
                                            if (isBn) "স্টকে ফেরত" else "Returned to Stock"
                                        }
                                        Surface(color = appColors.elevatedSurface, shape = RoundedCornerShape(6.dp)) {
                                            Text(resLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                                if (sh.resolutionNote.isNotBlank()) {
                                    Text(sh.resolutionNote, fontSize = 11.sp, color = appColors.textSecondary)
                                }
                                if (isPending) {
                                    Button(
                                        onClick = { onResolveShortage(sh) },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.buttonColors(containerColor = appColors.warningAccent, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isBn) "সমাধান করুন (ক্ষতি / স্টকে ফেরত)" else "Resolve (Loss / Return Stock)", fontWeight = FontWeight.Bold)
                                    }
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
private fun Shop2TabletInspectorPane(
    selectedTransfer: StockTransfer?,
    summary: Shop2AccountSummary,
    isBusy: Boolean,
    isBn: Boolean,
    onReceiveTransfer: (StockTransfer) -> Unit,
    onCancelTransfer: (StockTransfer) -> Unit
) {
    val appColors = MaterialTheme.appColors
    if (selectedTransfer == null) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                text = if (isBn) "বিস্তারিত দেখতে একটি ট্রান্সফার নির্বাচন করুন" else "Select a transfer to inspect item lines",
                color = appColors.textSecondary
            )
        }
        return
    }
    val lines = remember(selectedTransfer.id, selectedTransfer.itemsJson) {
        StockTransferEngine.itemsFromJson(selectedTransfer.itemsJson)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = selectedTransfer.transferNumber,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = appColors.navyPrimary
        )
        Text(
            text = "${if (isBn) "স্ট্যাটাস:" else "Status:"} ${selectedTransfer.status} • ${if (isBn) "কর্মী:" else "By:"} ${selectedTransfer.staffName.ifBlank { "Staff" }}",
            fontSize = 12.sp,
            color = appColors.textSecondary
        )
        if (selectedTransfer.note.isNotBlank()) {
            Text(
                text = "${if (isBn) "নোট:" else "Note:"} ${selectedTransfer.note}",
                fontSize = 12.sp,
                color = appColors.textPrimary
            )
        }
        HorizontalDivider(color = appColors.cardBorder)
        lines.forEach { line ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(line.productName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    val qtyDetail = if (selectedTransfer.status == StockTransferStatus.RECEIVED) {
                        "Sent ${StockOutAccountingHelper.formatCleanQty(line.sentQty)} • Rec ${StockOutAccountingHelper.formatCleanQty(line.receivedQty)} ${line.unitType} @ ₹${StockTransferEngine.formatRupees(line.unitPrice)}"
                    } else {
                        "${StockOutAccountingHelper.formatCleanQty(line.sentQty)} ${line.unitType} @ ₹${StockTransferEngine.formatRupees(line.unitPrice)}"
                    }
                    Text(qtyDetail, fontSize = 11.sp, color = appColors.textSecondary)
                }
                Text(
                    text = "₹${StockTransferEngine.formatRupees(if (selectedTransfer.status == StockTransferStatus.RECEIVED) line.receivedTotal else line.sentTotal)}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = appColors.navyPrimary
                )
            }
        }
        HorizontalDivider(color = appColors.cardBorder)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (isBn) "পাঠানো মোট:" else "Sent Total:", fontWeight = FontWeight.SemiBold)
            Text("₹${StockTransferEngine.formatRupees(selectedTransfer.sentTotalAmount)}", fontWeight = FontWeight.Bold)
        }
        if (selectedTransfer.status == StockTransferStatus.RECEIVED) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (isBn) "প্রাপ্ত চার্জ:" else "Charged:", fontWeight = FontWeight.Bold, color = appColors.successGreen)
                Text("₹${StockTransferEngine.formatRupees(selectedTransfer.receivedTotalAmount)}", fontWeight = FontWeight.Bold, color = appColors.successGreen)
            }
        } else if (selectedTransfer.status == StockTransferStatus.IN_TRANSIT) {
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = { onReceiveTransfer(selectedTransfer) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = appColors.successGreen, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "মাল রিসিভ করুন" else "Mark Received", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onCancelTransfer(selectedTransfer) },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল ও স্টক ফেরত" else "Cancel & Return Stock", color = appColors.dangerAccent)
            }
        }

        if (summary.advanceLeft > 0.005 || summary.dueAmount > 0.005) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                color = appColors.elevatedSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, appColors.cardBorder)
            ) {
                Text(
                    text = if (summary.dueAmount > 0.005) {
                        "Shop 2 Net Due: ₹${StockTransferEngine.formatRupees(summary.dueAmount)}"
                    } else {
                        "Shop 2 Advance Available: ₹${StockTransferEngine.formatRupees(summary.advanceLeft)}"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (summary.dueAmount > 0.005) appColors.accentMaroon else appColors.successGreen,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

private fun shareShop2WhatsAppStatement(context: Context, text: String) {
    val packages = listOf("com.whatsapp", "com.whatsapp.w4b")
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
