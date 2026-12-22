package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import com.example.data.store.StoreInfoManager
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.Shop2AccountSummary
import com.example.util.Shop2ChargeKind
import com.example.util.Shop2DateFilter
import com.example.util.Shop2ShortageResolution
import com.example.util.StockTransferEngine
import com.example.util.StockTransferStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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

    var activeTab by remember { mutableIntStateOf(0) } // 0=All History, 1=Transfers, 2=Pay & Cash, 3=Short/Dmg
    var transferStatusFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var dateFilter by remember { mutableStateOf(Shop2DateFilter.ALL) }
    var customStartMs by remember { mutableStateOf<Long?>(null) }
    var customEndMs by remember { mutableStateOf<Long?>(null) }
    var selectedTransferId by remember { mutableStateOf<String?>(null) }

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

    val shareTransferSlip: (StockTransfer) -> Unit = { tr ->
        val slip = StockTransferEngine.formatSingleTransferSlip(
            storeName = storeInfo.storeName.ifBlank { "Main Shop" },
            shop2Name = shop2Name,
            transfer = tr,
            accountSummary = summary,
            isBn = isBn
        )
        shareShop2WhatsAppText(context = context, text = slip, shop2Phone = shop2Phone)
    }

    if (showNewTransferDialog) {
        NewStockTransferDialog(
            products = products,
            shop2Name = shop2Name,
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
            shop2Name = shop2Name,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { showPaymentDialog = false },
            onSavePayment = { paymentId, amount, mode, note ->
                viewModel.recordShop2Payment(paymentId, amount, mode, note) { res ->
                    if (res.isSuccess) {
                        showPaymentDialog = false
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

    if (showChargeDialog) {
        RecordShop2ChargeDialog(
            shop2Name = shop2Name,
            drawerAvailable = drawerAvailable,
            bankAvailable = bankAvailable,
            reserveAvailable = reserveAvailable,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { showChargeDialog = false },
            onSaveOpeningDue = { chargeId, amount, datetimeMs, note ->
                viewModel.recordShop2OpeningDue(chargeId, amount, datetimeMs, note) { res ->
                    if (res.isSuccess) {
                        showChargeDialog = false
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
                        showChargeDialog = false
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

    if (showEditProfileDialog) {
        EditShop2ProfileDialog(
            initialName = storeInfo.shop2Name,
            initialPhone = storeInfo.shop2Phone,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { showEditProfileDialog = false },
            onSave = { newName, newPhone ->
                viewModel.updateShop2Profile(newName, newPhone) { res ->
                    if (res.isSuccess) {
                        showEditProfileDialog = false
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

    if (showCustomDateDialog) {
        Shop2CustomDateRangeDialog(
            initialStartMs = customStartMs,
            initialEndMs = customEndMs,
            isBn = isBn,
            onDismiss = { showCustomDateDialog = false },
            onApply = { low, high ->
                customStartMs = low
                customEndMs = high
                dateFilter = Shop2DateFilter.CUSTOM
                showCustomDateDialog = false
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
            shop2Name = shop2Name,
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

    chargeToReverse?.let { target ->
        ReverseShop2ChargeConfirmDialog(
            charge = target,
            shop2Name = shop2Name,
            isBusy = isBusy,
            isBn = isBn,
            onDismiss = { chargeToReverse = null },
            onConfirmReverse = { reason ->
                viewModel.reverseShop2Charge(target.id, reason) { res ->
                    if (res.isSuccess) {
                        chargeToReverse = null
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
                    // Header with Editable Shop 2 Profile button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appColors.cardSurface)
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
                                        contentDescription = shop2Name,
                                        tint = appColors.navyPrimary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "$shop2Name ট্রান্সফার ও হিসাব" else "Stock Transfer — $shop2Name",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.navyPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val phoneBadge = shop2Phone.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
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
                                onClick = { showEditProfileDialog = true },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("shop2_edit_profile_button")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Shop 2 Name & Phone", tint = appColors.navyPrimary)
                            }
                            IconButton(
                                onClick = { if (!isBusy) onDismissRequest() },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("shop2_hub_close_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textPrimary)
                            }
                        }
                    }

                    HorizontalDivider(color = appColors.cardBorder)

                    // Account Summary & Clean 2x2 / 4-across Action Banner
                    Shop2SummaryHeaderCard(
                        summary = summary,
                        shop2Name = shop2Name,
                        isBn = isBn,
                        isTablet = isTablet,
                        onNewTransfer = { showNewTransferDialog = true },
                        onRecordPayment = { showPaymentDialog = true },
                        onRecordCharge = { showChargeDialog = true },
                        onShareWhatsApp = {
                            val storeName = storeInfo.storeName.ifBlank { "Main Shop" }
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
                    )

                    HorizontalDivider(color = appColors.cardBorder)

                    // Shared Search & Date Filters
                    Shop2SearchAndDateBar(
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        dateFilter = dateFilter,
                        customStartMs = customStartMs,
                        customEndMs = customEndMs,
                        isBn = isBn,
                        onSelectDateFilter = { chosen ->
                            if (chosen == Shop2DateFilter.CUSTOM) {
                                showCustomDateDialog = true
                            } else {
                                dateFilter = chosen
                            }
                        }
                    )

                    // Sub-Tabs (4 Tabs)
                    val activePayCashCount = payments.count { !it.isDeleted && !it.isReversed } +
                        charges.count { !it.isDeleted && !it.isReversed }
                    val tabs = listOf(
                        Triple(0, if (isBn) "সব হিসাব (${fullHistoryTimeline.size})" else "All History (${fullHistoryTimeline.size})", "shop2_tab_all_history"),
                        Triple(1, if (isBn) "ট্রান্সফার (${transfers.count { !it.isDeleted }})" else "Transfers (${transfers.count { !it.isDeleted }})", "shop2_tab_transfers"),
                        Triple(2, if (isBn) "পেমেন্ট ও নগদ ($activePayCashCount)" else "Pay & Cash ($activePayCashCount)", "shop2_tab_payments_cash"),
                        Triple(3, if (isBn) "ঘাটতি (${summary.pendingShortagesCount})" else "Short/Dmg (${summary.pendingShortagesCount})", "shop2_tab_shortages")
                    )
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appColors.cardSurface)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(tabs, key = { it.first }) { (idx, label, tag) ->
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
                                    .heightIn(min = 48.dp)
                                    .testTag(tag)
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
                                    historyEntries = filteredHistory,
                                    filteredTransfers = filteredTransfers,
                                    moneyRows = filteredMoneyRows,
                                    shortages = filteredShortages,
                                    selectedTransferId = selectedTransfer?.id,
                                    shop2Name = shop2Name,
                                    isBusy = isBusy,
                                    isBn = isBn,
                                    onSelectTransfer = { selectedTransferId = it.id },
                                    onReceiveTransfer = { transferToReceive = it },
                                    onCancelTransfer = { transferToCancel = it },
                                    onShareTransferSlip = shareTransferSlip,
                                    onReversePayment = { paymentToReverse = it },
                                    onReverseCharge = { chargeToReverse = it },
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
                                    shop2Name = shop2Name,
                                    isBusy = isBusy,
                                    isBn = isBn,
                                    onReceiveTransfer = { transferToReceive = it },
                                    onCancelTransfer = { transferToCancel = it },
                                    onShareTransferSlip = shareTransferSlip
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
                                historyEntries = filteredHistory,
                                filteredTransfers = filteredTransfers,
                                moneyRows = filteredMoneyRows,
                                shortages = filteredShortages,
                                selectedTransferId = selectedTransferId,
                                shop2Name = shop2Name,
                                isBusy = isBusy,
                                isBn = isBn,
                                onSelectTransfer = { selectedTransferId = it.id },
                                onReceiveTransfer = { transferToReceive = it },
                                onCancelTransfer = { transferToCancel = it },
                                onShareTransferSlip = shareTransferSlip,
                                onReversePayment = { paymentToReverse = it },
                                onReverseCharge = { chargeToReverse = it },
                                onResolveShortage = { shortageToResolve = it }
                            )
                        }
                    }
                }
            }
        }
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
