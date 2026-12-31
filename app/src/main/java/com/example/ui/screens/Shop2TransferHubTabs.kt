package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import com.example.ui.theme.appColors
import com.example.util.Shop2AccountSummary
import com.example.util.Shop2ChargeKind
import com.example.util.Shop2HistoryEntry
import com.example.util.Shop2HistoryEntryType
import com.example.util.Shop2PaymentKind
import com.example.util.Shop2PaymentMode
import com.example.util.Shop2ShortageResolution
import com.example.util.StockOutAccountingHelper
import com.example.util.StockTransferEngine
import com.example.util.StockTransferStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

sealed interface Shop2MoneyRow {
    val sortTimestamp: Long
    val key: String

    data class PaymentIn(val payment: Shop2Payment) : Shop2MoneyRow {
        override val sortTimestamp: Long get() = payment.datetime
        override val key: String get() = "pay_${payment.id}"
    }

    data class ChargeOut(val charge: Shop2Charge) : Shop2MoneyRow {
        override val sortTimestamp: Long get() = charge.datetime
        override val key: String get() = "chg_${charge.id}"
    }
}

@Composable
internal fun Shop2ListPaneContent(
    activeTab: Int,
    transferStatusFilter: String,
    onFilterChange: (String) -> Unit,
    historyEntries: List<Shop2HistoryEntry>,
    filteredTransfers: List<StockTransfer>,
    moneyRows: List<Shop2MoneyRow>,
    shortages: List<Shop2ShortageItem>,
    selectedTransferId: String?,
    shop2Name: String,
    isBusy: Boolean,
    isBn: Boolean,
    onSelectTransfer: (StockTransfer) -> Unit,
    onReceiveTransfer: (StockTransfer) -> Unit,
    onCancelTransfer: (StockTransfer) -> Unit,
    onShareTransferSlip: (StockTransfer) -> Unit,
    onPrintTransferSlip: (StockTransfer) -> Unit,
    onPrintPaymentReceipt: (Shop2Payment) -> Unit,
    onPrintChargeVoucher: (Shop2Charge) -> Unit,
    onReversePayment: (Shop2Payment) -> Unit,
    onReverseCharge: (Shop2Charge) -> Unit,
    onResolveShortage: (Shop2ShortageItem) -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        shop2ListPaneItems(
            activeTab = activeTab,
            transferStatusFilter = transferStatusFilter,
            onFilterChange = onFilterChange,
            historyEntries = historyEntries,
            filteredTransfers = filteredTransfers,
            moneyRows = moneyRows,
            shortages = shortages,
            selectedTransferId = selectedTransferId,
            shop2Name = shop2Name,
            dateFmt = dateFmt,
            isBusy = isBusy,
            isBn = isBn,
            horizontalItemPadding = 0.dp,
            onSelectTransfer = onSelectTransfer,
            onReceiveTransfer = onReceiveTransfer,
            onCancelTransfer = onCancelTransfer,
            onShareTransferSlip = onShareTransferSlip,
            onPrintTransferSlip = onPrintTransferSlip,
            onPrintPaymentReceipt = onPrintPaymentReceipt,
            onPrintChargeVoucher = onPrintChargeVoucher,
            onReversePayment = onReversePayment,
            onReverseCharge = onReverseCharge,
            onResolveShortage = onResolveShortage
        )
    }
}

internal fun LazyListScope.shop2ListPaneItems(
    activeTab: Int,
    transferStatusFilter: String,
    onFilterChange: (String) -> Unit,
    historyEntries: List<Shop2HistoryEntry>,
    filteredTransfers: List<StockTransfer>,
    moneyRows: List<Shop2MoneyRow>,
    shortages: List<Shop2ShortageItem>,
    selectedTransferId: String?,
    shop2Name: String,
    dateFmt: SimpleDateFormat,
    isBusy: Boolean,
    isBn: Boolean,
    horizontalItemPadding: Dp = 14.dp,
    onSelectTransfer: (StockTransfer) -> Unit,
    onReceiveTransfer: (StockTransfer) -> Unit,
    onCancelTransfer: (StockTransfer) -> Unit,
    onShareTransferSlip: (StockTransfer) -> Unit,
    onPrintTransferSlip: (StockTransfer) -> Unit,
    onPrintPaymentReceipt: (Shop2Payment) -> Unit,
    onPrintChargeVoucher: (Shop2Charge) -> Unit,
    onReversePayment: (Shop2Payment) -> Unit,
    onReverseCharge: (Shop2Charge) -> Unit,
    onResolveShortage: (Shop2ShortageItem) -> Unit
) {
    when (activeTab) {
        0 -> {
            if (historyEntries.isEmpty()) {
                item(key = "shop2_empty_history") {
                    Shop2EmptyListMessage(
                        text = if (isBn) "কোনো লেনদেনের ইতিহাস নেই" else "No matching Shop 2 history entries",
                        horizontalPadding = horizontalItemPadding
                    )
                }
            } else {
                items(historyEntries, key = { "shop2_hist_${it.id}" }) { entry ->
                    Box(modifier = Modifier.padding(horizontal = horizontalItemPadding)) {
                        Shop2HistoryEntryCard(
                            entry = entry,
                            dateFmt = dateFmt,
                            isBusy = isBusy,
                            isBn = isBn,
                            onSelectTransfer = onSelectTransfer,
                            onReceiveTransfer = onReceiveTransfer,
                            onShareTransferSlip = onShareTransferSlip,
                            onPrintTransferSlip = onPrintTransferSlip,
                            onPrintPaymentReceipt = onPrintPaymentReceipt,
                            onPrintChargeVoucher = onPrintChargeVoucher,
                            onReversePayment = onReversePayment,
                            onReverseCharge = onReverseCharge
                        )
                    }
                }
            }
        }

        1 -> {
            item(key = "shop2_transfer_status_filters") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalItemPadding),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val filters = listOf(
                        "ALL" to (if (isBn) "সব" else "All"),
                        StockTransferStatus.IN_TRANSIT to (if (isBn) "পথে আছে" else "In Transit"),
                        StockTransferStatus.RECEIVED to (if (isBn) "গৃহীত" else "Received"),
                        StockTransferStatus.CANCELLED to (if (isBn) "বাতিল" else "Cancelled")
                    )
                    items(filters) { (key, label) ->
                        FilterChip(
                            selected = transferStatusFilter == key,
                            onClick = { onFilterChange(key) },
                            label = { Text(label, fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            if (filteredTransfers.isEmpty()) {
                item(key = "shop2_empty_transfers") {
                    Shop2EmptyListMessage(
                        text = if (isBn) "কোনো স্টক ট্রান্সফার পাওয়া যায়নি" else "No matching stock transfers",
                        horizontalPadding = horizontalItemPadding
                    )
                }
            } else {
                items(filteredTransfers, key = { "shop2_tr_${it.id}" }) { tr ->
                    Box(modifier = Modifier.padding(horizontal = horizontalItemPadding)) {
                        Shop2TransferCard(
                            tr = tr,
                            isSelected = selectedTransferId == tr.id,
                            dateFmt = dateFmt,
                            isBusy = isBusy,
                            isBn = isBn,
                            onSelectTransfer = onSelectTransfer,
                            onReceiveTransfer = onReceiveTransfer,
                            onCancelTransfer = onCancelTransfer,
                            onShareTransferSlip = onShareTransferSlip,
                            onPrintTransferSlip = onPrintTransferSlip
                        )
                    }
                }
            }
        }

        2 -> {
            if (moneyRows.isEmpty()) {
                item(key = "shop2_empty_money") {
                    Shop2EmptyListMessage(
                        text = if (isBn) "কোনো পেমেন্ট বা টাকা দেওয়ার এন্ট্রি নেই" else "No payments, opening due, or cash entries yet",
                        horizontalPadding = horizontalItemPadding
                    )
                }
            } else {
                items(moneyRows, key = { "shop2_money_${it.key}" }) { row ->
                    Box(modifier = Modifier.padding(horizontal = horizontalItemPadding)) {
                        when (row) {
                            is Shop2MoneyRow.PaymentIn -> Shop2PaymentRowCard(
                                pay = row.payment,
                                dateFmt = dateFmt,
                                isBusy = isBusy,
                                isBn = isBn,
                                onPrintReceipt = onPrintPaymentReceipt,
                                onReversePayment = onReversePayment
                            )
                            is Shop2MoneyRow.ChargeOut -> Shop2ChargeRowCard(
                                charge = row.charge,
                                shop2Name = shop2Name,
                                dateFmt = dateFmt,
                                isBusy = isBusy,
                                isBn = isBn,
                                onPrintVoucher = onPrintChargeVoucher,
                                onReverseCharge = onReverseCharge
                            )
                        }
                    }
                }
            }
        }

        else -> {
            if (shortages.isEmpty()) {
                item(key = "shop2_empty_shortages") {
                    Shop2EmptyListMessage(
                        text = if (isBn) "কোনো ঘাটতি বা নষ্ট আইটেম নেই" else "No Short/Damaged items recorded",
                        horizontalPadding = horizontalItemPadding
                    )
                }
            } else {
                items(shortages, key = { "shop2_short_${it.id}" }) { sh ->
                    Box(modifier = Modifier.padding(horizontal = horizontalItemPadding)) {
                        Shop2ShortageCard(
                            shortage = sh,
                            isBusy = isBusy,
                            isBn = isBn,
                            onResolveShortage = onResolveShortage
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Shop2EmptyListMessage(
    text: String,
    horizontalPadding: Dp
) {
    val appColors = MaterialTheme.appColors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = appColors.textSecondary)
    }
}

@Composable
private fun Shop2ShortageCard(
    shortage: Shop2ShortageItem,
    isBusy: Boolean,
    isBn: Boolean,
    onResolveShortage: (Shop2ShortageItem) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isPending = shortage.resolutionStatus == Shop2ShortageResolution.PENDING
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
                    Text(shortage.productName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = "${shortage.transferNumber} • ${if (isBn) "ঘাটতি:" else "Short:"} ${StockOutAccountingHelper.formatCleanQty(shortage.shortQty)} ${shortage.unitType} (₹${StockTransferEngine.formatRupees(shortage.lossAmount)})",
                        fontSize = 12.sp,
                        color = appColors.warningAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (!isPending) {
                    val resLabel = if (shortage.resolutionStatus == Shop2ShortageResolution.WRITTEN_OFF) {
                        if (isBn) "ক্ষতি (Loss)" else "Written Off"
                    } else {
                        if (isBn) "স্টকে ফেরত" else "Returned to Stock"
                    }
                    Surface(color = appColors.elevatedSurface, shape = RoundedCornerShape(6.dp)) {
                        Text(resLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
            if (shortage.resolutionNote.isNotBlank()) {
                Text(shortage.resolutionNote, fontSize = 11.sp, color = appColors.textSecondary)
            }
            if (isPending) {
                Button(
                    onClick = { onResolveShortage(shortage) },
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

@Composable
private fun Shop2HistoryEntryCard(
    entry: Shop2HistoryEntry,
    dateFmt: SimpleDateFormat,
    isBusy: Boolean,
    isBn: Boolean,
    onSelectTransfer: (StockTransfer) -> Unit,
    onReceiveTransfer: (StockTransfer) -> Unit,
    onShareTransferSlip: (StockTransfer) -> Unit,
    onPrintTransferSlip: (StockTransfer) -> Unit,
    onPrintPaymentReceipt: (Shop2Payment) -> Unit,
    onPrintChargeVoucher: (Shop2Charge) -> Unit,
    onReversePayment: (Shop2Payment) -> Unit,
    onReverseCharge: (Shop2Charge) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val badgeBg: Color
    val badgeFg: Color
    when (entry.type) {
        Shop2HistoryEntryType.PAYMENT_IN -> {
            badgeBg = if (entry.isInactiveOrReversed) appColors.elevatedSurface else appColors.lightGreenTint
            badgeFg = if (entry.isInactiveOrReversed) appColors.textMuted else appColors.successGreen
        }
        Shop2HistoryEntryType.TRANSFER_RECEIVED -> {
            badgeBg = appColors.lightGreenTint
            badgeFg = appColors.successGreen
        }
        Shop2HistoryEntryType.TRANSFER_SENT -> {
            badgeBg = appColors.lightGoldTint
            badgeFg = appColors.warningAccent
        }
        Shop2HistoryEntryType.OPENING_DUE, Shop2HistoryEntryType.CASH_GIVEN -> {
            badgeBg = if (entry.isInactiveOrReversed) appColors.elevatedSurface else appColors.lightRedTint
            badgeFg = if (entry.isInactiveOrReversed) appColors.textMuted else appColors.accentMaroon
        }
        Shop2HistoryEntryType.TRANSFER_CANCELLED, Shop2HistoryEntryType.SHORTAGE_RESOLVED -> {
            badgeBg = appColors.elevatedSurface
            badgeFg = appColors.textSecondary
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .let { mod ->
                val tr = entry.sourceTransfer
                if (tr != null) mod.clickable { onSelectTransfer(tr) } else mod
            },
        colors = CardDefaults.cardColors(
            containerColor = if (entry.isInactiveOrReversed) appColors.elevatedSurface.copy(alpha = 0.7f) else appColors.cardSurface
        ),
        border = BorderStroke(1.dp, appColors.cardBorder),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (entry.isInactiveOrReversed) appColors.textMuted else appColors.navyPrimary,
                        textDecoration = if (entry.isInactiveOrReversed) TextDecoration.LineThrough else TextDecoration.None
                    )
                    Text(
                        text = "${dateFmt.format(Date(entry.timestampMs))} • ${entry.subtitle}",
                        fontSize = 11.sp,
                        color = appColors.textSecondary
                    )
                }
                if (abs(entry.signedDueDelta) > 0.005) {
                    val sign = if (entry.signedDueDelta > 0) "+" else "-"
                    val amtColor = if (entry.signedDueDelta > 0) appColors.accentMaroon else appColors.successGreen
                    Text(
                        text = "${sign}₹${StockTransferEngine.formatRupees(abs(entry.signedDueDelta))}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = amtColor
                    )
                }
            }

            if (entry.note.isNotBlank()) {
                Text(
                    text = entry.note,
                    fontSize = 12.sp,
                    color = appColors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = entry.statusBadge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    if (entry.cashEffectLabel.isNotBlank()) {
                        Surface(color = appColors.elevatedSurface, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = entry.cashEffectLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.textSecondary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                entry.runningBalanceAfter?.let { bal ->
                    val balText = when {
                        bal > 0.005 -> "${if (isBn) "বাকি:" else "Bal Due:"} ₹${StockTransferEngine.formatRupees(bal)}"
                        bal < -0.005 -> "${if (isBn) "অগ্রিম:" else "Bal Adv:"} ₹${StockTransferEngine.formatRupees(-bal)}"
                        else -> if (isBn) "সমতা ₹0" else "Bal ₹0"
                    }
                    Text(
                        text = balText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            bal > 0.005 -> appColors.accentMaroon
                            bal < -0.005 -> appColors.successGreen
                            else -> appColors.navyPrimary
                        }
                    )
                }
            }

            val tr = entry.sourceTransfer
            val pay = entry.sourcePayment
            val chg = entry.sourceCharge
            if (tr != null || (pay != null && !pay.isReversed) || (chg != null && !chg.isReversed)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (tr != null) {
                        if (tr.status == StockTransferStatus.IN_TRANSIT) {
                            OutlinedButton(
                                onClick = { onReceiveTransfer(tr) },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (isBn) "রিসিভ" else "Receive", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = appColors.successGreen)
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        OutlinedButton(
                            onClick = { onPrintTransferSlip(tr) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("history_print_transfer_btn_${tr.id}")
                        ) {
                            Icon(Icons.Default.Print, contentDescription = "Print transfer slip", modifier = Modifier.size(15.dp), tint = appColors.navyPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { onShareTransferSlip(tr) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share transfer slip", modifier = Modifier.size(15.dp), tint = appColors.navyPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "স্লিপ" else "Slip", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else if (pay != null && !pay.isReversed) {
                        OutlinedButton(
                            onClick = { onPrintPaymentReceipt(pay) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("history_print_payment_btn_${pay.id}")
                        ) {
                            Icon(Icons.Default.Print, contentDescription = "Print payment receipt", modifier = Modifier.size(15.dp), tint = appColors.navyPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { onReversePayment(pay) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Undo, contentDescription = "Reverse payment", modifier = Modifier.size(15.dp), tint = appColors.dangerAccent)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "রিভার্স" else "Reverse", fontSize = 12.sp, color = appColors.dangerAccent)
                        }
                    } else if (chg != null && !chg.isReversed) {
                        OutlinedButton(
                            onClick = { onPrintChargeVoucher(chg) },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("history_print_charge_btn_${chg.id}")
                        ) {
                            Icon(Icons.Default.Print, contentDescription = "Print cash voucher", modifier = Modifier.size(15.dp), tint = appColors.navyPrimary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { onReverseCharge(chg) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Undo, contentDescription = "Reverse entry", modifier = Modifier.size(15.dp), tint = appColors.dangerAccent)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "রিভার্স" else "Reverse", fontSize = 12.sp, color = appColors.dangerAccent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Shop2TransferCard(
    tr: StockTransfer,
    isSelected: Boolean,
    dateFmt: SimpleDateFormat,
    isBusy: Boolean,
    isBn: Boolean,
    onSelectTransfer: (StockTransfer) -> Unit,
    onReceiveTransfer: (StockTransfer) -> Unit,
    onCancelTransfer: (StockTransfer) -> Unit,
    onShareTransferSlip: (StockTransfer) -> Unit,
    onPrintTransferSlip: (StockTransfer) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val lines = remember(tr.id, tr.itemsJson) { StockTransferEngine.itemsFromJson(tr.itemsJson) }
    val itemCountText = if (lines.size == 1) {
        if (isBn) "১টি আইটেম" else "1 item"
    } else {
        if (isBn) "${lines.size}টি আইটেম" else "${lines.size} items"
    }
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
                        text = "${dateFmt.format(Date(tr.createdAt))} • $itemCountText",
                        fontSize = 11.sp,
                        color = appColors.textSecondary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { onPrintTransferSlip(tr) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("print_transfer_slip_btn_${tr.id}")
                    ) {
                        Icon(
                            Icons.Default.Print,
                            contentDescription = "Print transfer slip on thermal printer",
                            tint = appColors.navyPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { onShareTransferSlip(tr) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("share_transfer_slip_btn_${tr.id}")
                    ) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = "Share transfer slip on WhatsApp",
                            tint = appColors.navyPrimary,
                            modifier = Modifier.size(19.dp)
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
            }

            val isRec = tr.status == StockTransferStatus.RECEIVED
            val preview = lines.take(3).joinToString(", ") { line ->
                val q = if (isRec) line.receivedQty else line.sentQty
                val bq = if (isRec) line.effectiveBaseReceivedQty() else line.effectiveBaseSentQty()
                "${line.productName} (${StockTransferEngine.formatLineQtyDisplay(q, line, useBaseQty = bq)})"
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

@Composable
private fun Shop2PaymentRowCard(
    pay: Shop2Payment,
    dateFmt: SimpleDateFormat,
    isBusy: Boolean,
    isBn: Boolean,
    onPrintReceipt: (Shop2Payment) -> Unit,
    onReversePayment: (Shop2Payment) -> Unit
) {
    val appColors = MaterialTheme.appColors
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
                        text = "+₹${StockTransferEngine.formatRupees(pay.amount)}",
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
                    text = "${dateFmt.format(Date(pay.datetime))} • ${pay.note.ifBlank { if (isBn) "পেমেন্ট ইন" else "Payment In" }}",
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onPrintReceipt(pay) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("print_payment_receipt_btn_${pay.id}")
                    ) {
                        Icon(
                            Icons.Default.Print,
                            contentDescription = "Print payment receipt",
                            tint = appColors.navyPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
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

@Composable
private fun Shop2ChargeRowCard(
    charge: Shop2Charge,
    shop2Name: String,
    dateFmt: SimpleDateFormat,
    isBusy: Boolean,
    isBn: Boolean,
    onPrintVoucher: (Shop2Charge) -> Unit,
    onReverseCharge: (Shop2Charge) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isOpening = charge.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true)
    val badgeText = if (isOpening) {
        if (isBn) "আগের বাকি" else "OPENING DUE"
    } else {
        StockTransferEngine.chargeSourceLabel(charge.sourcePocket, isBn)
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (charge.isReversed) appColors.elevatedSurface.copy(alpha = 0.7f) else appColors.cardSurface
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
                        text = "₹${StockTransferEngine.formatRupees(charge.amount)}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (charge.isReversed) appColors.textMuted else appColors.accentMaroon,
                        textDecoration = if (charge.isReversed) TextDecoration.LineThrough else TextDecoration.None
                    )
                    Surface(
                        color = if (charge.isReversed) appColors.elevatedSurface else appColors.lightRedTint,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (charge.isReversed) appColors.textMuted else appColors.accentMaroon,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = if (isOpening) {
                        if (isBn) "আগের বকেয়া • ${dateFmt.format(Date(charge.datetime))}" else "Previous Due • ${dateFmt.format(Date(charge.datetime))}"
                    } else {
                        if (isBn) "$shop2Name-কে দেওয়া • ${dateFmt.format(Date(charge.datetime))}" else "Given to $shop2Name • ${dateFmt.format(Date(charge.datetime))}"
                    },
                    fontSize = 11.sp,
                    color = appColors.textSecondary
                )
                if (charge.note.isNotBlank()) {
                    Text(
                        text = charge.note,
                        fontSize = 11.sp,
                        color = appColors.textPrimary
                    )
                }
                if (charge.isReversed) {
                    Text(
                        text = "${if (isBn) "রিভার্স:" else "Reversed:"} ${charge.reverseReason}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.dangerAccent
                    )
                }
            }
            if (!charge.isReversed) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onPrintVoucher(charge) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("print_charge_voucher_btn_${charge.id}")
                    ) {
                        Icon(
                            Icons.Default.Print,
                            contentDescription = "Print cash voucher",
                            tint = appColors.navyPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = { onReverseCharge(charge) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reverse_charge_btn_${charge.id}")
                    ) {
                        Icon(Icons.Default.Undo, contentDescription = "Reverse entry", modifier = Modifier.size(16.dp), tint = appColors.dangerAccent)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isBn) "রিভার্স" else "Reverse", fontSize = 12.sp, color = appColors.dangerAccent)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Shop2TabletInspectorPane(
    selectedTransfer: StockTransfer?,
    summary: Shop2AccountSummary,
    shop2Name: String,
    isBusy: Boolean,
    isBn: Boolean,
    onReceiveTransfer: (StockTransfer) -> Unit,
    onCancelTransfer: (StockTransfer) -> Unit,
    onShareTransferSlip: (StockTransfer) -> Unit,
    onPrintTransferSlip: (StockTransfer) -> Unit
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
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
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { onPrintTransferSlip(selectedTransfer) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inspector_print_slip_btn")
                ) {
                    Icon(Icons.Default.Print, contentDescription = "Print Slip", modifier = Modifier.size(16.dp), tint = appColors.navyPrimary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onShareTransferSlip(selectedTransfer) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("inspector_share_slip_btn")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share Slip", modifier = Modifier.size(16.dp), tint = appColors.navyPrimary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isBn) "স্লিপ" else "Share", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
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
                        val sentLabel = StockTransferEngine.formatLineQtyDisplay(line.sentQty, line, useBaseQty = line.effectiveBaseSentQty())
                        val recLabel = StockTransferEngine.formatLineQtyDisplay(line.receivedQty, line, useBaseQty = line.effectiveBaseReceivedQty())
                        val shortSuffix = if (line.effectiveBaseShortQty() > 0.0005) {
                            " • ${StockTransferEngine.formatShortQtyLabel(line)}"
                        } else ""
                        "Sent $sentLabel • Rec $recLabel$shortSuffix @ ₹${StockTransferEngine.formatUnitPrice(line.unitPrice)}"
                    } else {
                        "${StockTransferEngine.formatLineQtyDisplay(line.sentQty, line, useBaseQty = line.effectiveBaseSentQty())} @ ₹${StockTransferEngine.formatUnitPrice(line.unitPrice)}"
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
                        "$shop2Name Net Due: ₹${StockTransferEngine.formatRupees(summary.dueAmount)}"
                    } else {
                        "$shop2Name Advance Available: ₹${StockTransferEngine.formatRupees(summary.advanceLeft)}"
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
