package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Customer
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.BillDiscountCalculator
import com.example.util.CashPocket
import com.example.util.CashPocketEngine
import com.example.util.GallaCashEntryMode
import com.example.util.GallaDenominationCount
import com.example.util.GallaRegisterCalculator
import com.example.util.GallaVarianceStatus
import com.example.util.SupplierCashSource
import com.example.util.VarianceReason
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Full Z-Report inspection modal for a historical closing record.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaClosingDetailDialog(
    closing: CashRegisterClosing,
    isOwnerOrAdmin: Boolean,
    isPrintingZReport: Boolean,
    isBn: Boolean,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onRecalculate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()) }
    val shortRangeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val effectiveVar = remember(closing.countedCash, closing.expectedCash) {
        GallaRegisterCalculator.effectiveVariance(closing)
    }
    val explainedLabel = remember(closing.id, closing.explainedDifferenceAmount, closing.varianceReason, closing.countedCash, closing.expectedCash, isBn) {
        GallaRegisterCalculator.explainedSummaryLabel(closing, isBn)
    }
    val varianceStatus = GallaRegisterCalculator.classifyVariance(effectiveVar)
    val parsedDenom = remember(closing.denominationsJson) {
        GallaDenominationCount.fromJson(closing.denominationsJson)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(0.90f)
                    .testTag("galla_closing_detail_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "গাল্লা Z-রিপোর্ট বিস্তারিত" else "Galla Z-Report Details",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.5.sp,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${closing.shiftDate} • ${dateTimeFmt.format(Date(closing.closedAt))}",
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (closing.openedAt > 0L && closing.openedAt < closing.closedAt) {
                                Text(
                                    text = "${if (isBn) "হিসাব:" else "Shift:"} ${shortRangeFmt.format(Date(closing.openedAt))} → ${shortRangeFmt.format(Date(closing.closedAt))}",
                                    fontSize = 11.sp,
                                    color = appColors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("galla_detail_close_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    // Scrollable Body
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GallaVarianceVerdictBanner(
                            expectedCash = closing.expectedCash,
                            countedCash = closing.countedCash,
                            variance = effectiveVar,
                            varianceStatus = varianceStatus,
                            isBn = isBn,
                            explainedLabel = explainedLabel
                        )

                        // Handover Split
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = if (isBn) "পরের শিফটের খুচরো" else "Kept for Next Shift",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.retainedFloatForNextDay)}",
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                            if (closing.movedToReserveAmount > 0.005) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.lightGreenTint,
                                    border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.4f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = if (isBn) "রিজার্ভে জমা" else "Moved to Reserve",
                                            fontSize = 11.sp,
                                            color = appColors.successGreen,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "₹${formatGallaAmount(closing.movedToReserveAmount)}",
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = appColors.successGreen
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = if (isBn) "মালিক / ব্যাংক" else "Handed to Owner",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.handedOverAmount)}",
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        // Denomination / Count Mode Breakdown
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val modeTitle = if (parsedDenom.entryMode == GallaCashEntryMode.DIRECT_TOTAL) {
                                    if (isBn) "সরাসরি মোট নগদ এন্ট্রি" else "Direct Cash Total Entry"
                                } else {
                                    if (isBn) "নোট ও কয়েন বিবরণ" else "Note & Coin Breakdown"
                                }
                                Text(
                                    text = modeTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.textPrimary
                                )
                                if (parsedDenom.entryMode == GallaCashEntryMode.DENOMINATIONS) {
                                    val nonZero = GallaDenominationCount.INDIA_DENOMINATIONS.filter {
                                        (parsedDenom.counts[it] ?: 0) > 0
                                    }
                                    if (nonZero.isEmpty() && parsedDenom.coinsRupees <= 0.005) {
                                        Text(
                                            text = if (isBn) "কোনো নোট সংখ্যা সংরক্ষিত নেই" else "No note counts recorded (₹0)",
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            nonZero.forEach { denom ->
                                                val qty = parsedDenom.counts[denom] ?: 0
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = appColors.elevatedSurface,
                                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                                ) {
                                                    Text(
                                                        text = "₹$denom × $qty = ₹${denom * qty}",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = appColors.textPrimary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }
                                            if (parsedDenom.coinsRupees > 0.005) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = appColors.elevatedSurface,
                                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                                ) {
                                                    Text(
                                                        text = "${if (isBn) "কয়েন" else "Coins"} = ₹${formatGallaAmount(parsedDenom.coinsRupees)}",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = appColors.textPrimary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = if (isBn) {
                                            "গোনা মোট নগদ: ₹${formatGallaAmount(closing.countedCash)}"
                                        } else {
                                            "Counted directly as total: ₹${formatGallaAmount(closing.countedCash)}"
                                        },
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                        }

                        // Full Cash Ledger Breakdown
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isBn) "শিফট ক্যাশ হিসাব" else "Shift Cash Breakdown",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.textPrimary
                                )
                                GallaDetailLine(
                                    label = if (isBn) "ওপেনিং ফ্লোট" else "Opening Float",
                                    amount = closing.openingFloat,
                                    color = appColors.textPrimary
                                )
                                GallaDetailLine(
                                    label = if (isBn) "(+) নগদ বিক্রি" else "(+) Cash Sales",
                                    amount = closing.cashSalesTotal,
                                    color = appColors.successGreen,
                                    prefix = "+"
                                )
                                if (closing.khataCashCollected > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(+) খাতা নগদ আদায়" else "(+) Khata Cash Collected",
                                        amount = closing.khataCashCollected,
                                        color = appColors.successGreen,
                                        prefix = "+"
                                    )
                                }
                                if (closing.customerAdvanceCashTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(+) কাস্টমার অগ্রিম" else "(+) Customer Advance",
                                        amount = closing.customerAdvanceCashTotal,
                                        color = appColors.successGreen,
                                        prefix = "+"
                                    )
                                }
                                if (closing.cashAddedTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(+) নগদ যোগ / ব্যাংক তোলা" else "(+) Cash Added / Bank Withdrawal",
                                        amount = closing.cashAddedTotal,
                                        color = appColors.successGreen,
                                        prefix = "+"
                                    )
                                }
                                if (closing.supplierRefundCashTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(+) সাপ্লায়ার রিফান্ড" else "(+) Supplier Refund",
                                        amount = closing.supplierRefundCashTotal,
                                        color = appColors.successGreen,
                                        prefix = "+"
                                    )
                                }
                                if (closing.cashPurchasesTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) সাপ্লায়ার পেমেন্ট (নগদ)" else "(-) Supplier Payments (Cash)",
                                        amount = closing.cashPurchasesTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.cashRefundsTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) নগদ রিফান্ড" else "(-) Customer Refunds",
                                        amount = closing.cashRefundsTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.udharGivenTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) নগদ ধার দেওয়া" else "(-) Udhar Given",
                                        amount = closing.udharGivenTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.advanceReturnedTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) অগ্রিম ফেরত" else "(-) Advance Returned",
                                        amount = closing.advanceReturnedTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.cashExpensesTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) দোকানের নগদ খরচ" else "(-) Shop Expenses (Cash)",
                                        amount = closing.cashExpensesTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.personalWithdrawalTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) ব্যক্তিগত তোলা" else "(-) Personal Withdrawal",
                                        amount = closing.personalWithdrawalTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.bankDepositTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) ব্যাংকে জমা" else "(-) Bank Deposit",
                                        amount = closing.bankDepositTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                } else if (closing.personalWithdrawalTotal <= 0.005 && closing.cashDroppedTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) সেফ ড্রপ / মালিক তোলা" else "(-) Safe Drops / Drawings",
                                        amount = closing.cashDroppedTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.cashPayrollTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) কর্মী বেতন / অগ্রিম" else "(-) Staff Salary / Advance",
                                        amount = closing.cashPayrollTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.shop2CashOutTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) দোকান ২ নগদ দেওয়া" else "(-) Shop 2 Cash Given",
                                        amount = closing.shop2CashOutTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                HorizontalDivider(color = appColors.divider)
                                GallaDetailLine(
                                    label = if (isBn) "প্রত্যাশিত নগদ" else "Expected Cash",
                                    amount = closing.expectedCash,
                                    color = appColors.textPrimary,
                                    isBold = true
                                )
                                GallaDetailLine(
                                    label = if (isBn) "UPI বিক্রি (নগদ নয়)" else "UPI Sales (Not in Drawer)",
                                    amount = closing.upiSalesTotal,
                                    color = appColors.infoAccent
                                )
                                val creditGivenToday = GallaRegisterCalculator.creditGivenTodayForClosing(closing)
                                GallaDetailLine(
                                    label = if (isBn) "আজ মোট বাকি দেওয়া (Credit Given Today)" else "Credit Given Today",
                                    amount = creditGivenToday,
                                    color = appColors.infoAccent,
                                    isBold = creditGivenToday > 0.005
                                )
                                if (closing.creditSalesTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "• বাকি / খাতা বিল (নগদ নয়)" else "• Credit Sales Bills (Non-Cash)",
                                        amount = closing.creditSalesTotal,
                                        color = appColors.textSecondary
                                    )
                                }
                                if (closing.manualCreditGoodsTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "• ম্যানুয়াল মাল বাকি (খাতা)" else "• Manual Goods Credit (Non-Cash)",
                                        amount = closing.manualCreditGoodsTotal,
                                        color = appColors.textSecondary
                                    )
                                }
                                if (closing.upiPurchasesTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "সাপ্লায়ার UPI / ব্যাংক" else "Supplier UPI / Bank",
                                        amount = closing.upiPurchasesTotal,
                                        color = appColors.infoAccent
                                    )
                                }
                                if (closing.upiExpensesTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "খরচ UPI / ব্যাংক" else "Expenses UPI / Bank",
                                        amount = closing.upiExpensesTotal,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                        }

                        // Metadata & Notes
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (closing.closedByStaffName.isNotBlank()) {
                                    Text(
                                        text = "${if (isBn) "বন্ধ করেছেন:" else "Closed by:"} ${closing.closedByStaffName}",
                                        fontSize = 12.sp,
                                        color = appColors.textPrimary
                                    )
                                }
                                if (closing.deviceName.isNotBlank()) {
                                    Text(
                                        text = "${if (isBn) "ডিভাইস:" else "Device:"} ${closing.deviceName}",
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                                Text(
                                    text = if (closing.notes.isNotBlank()) {
                                        "${if (isBn) "নোট:" else "Notes:"} ${closing.notes}"
                                    } else {
                                        if (isBn) "নোট: কোনো নোট যোগ করা হয়নি" else "Notes: No notes added"
                                    },
                                    fontSize = 12.sp,
                                    color = if (closing.notes.isNotBlank()) appColors.textPrimary else appColors.textMuted
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    // Action Footer
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onPrint,
                                enabled = !isPrintingZReport,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onShare,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "শেয়ার" else "Share", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (isOwnerOrAdmin) {
                            OutlinedButton(
                                onClick = onRecalculate,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = appColors.warningAccent
                                ),
                                border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("galla_detail_recalc_btn")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "আসল বিল থেকে পুনরায় হিসাব ঠিক করুন" else "Fix & Recalculate from Bills",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onEdit,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("galla_detail_edit_btn")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isBn) "সম্পাদনা (Edit)" else "Edit Closing", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onDelete,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("galla_detail_delete_btn")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isBn) "মুছুন" else "Delete", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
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
private fun GallaDetailLine(
    label: String,
    amount: Double,
    color: Color,
    prefix: String = "",
    isBold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.appColors.textSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${if (amount <= 0.005) "" else prefix}₹${formatGallaAmount(amount)}",
            fontSize = 12.5.sp,
            fontWeight = if (isBold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (amount <= 0.005 && !isBold) MaterialTheme.appColors.textMuted else color
        )
    }
}

/**
 * Admin-only Edit Closing dialog: edits Quick Total or Note Counts (with tappable keyboard input),
 * Retained Float, and Closing Notes, automatically recalculating variance and handover amount.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaEditClosingDialog(
    closing: CashRegisterClosing,
    isSaving: Boolean,
    isBn: Boolean,
    onSave: (CashRegisterClosing) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val initialParsed = remember(closing.id, closing.denominationsJson, closing.countedCash) {
        val parsed = GallaDenominationCount.fromJson(closing.denominationsJson)
        if (closing.denominationsJson.isBlank()) {
            GallaDenominationCount(
                entryMode = GallaCashEntryMode.DIRECT_TOTAL,
                directTotalRupees = closing.countedCash
            )
        } else {
            parsed
        }
    }

    var entryMode by remember(closing.id) { mutableStateOf(initialParsed.entryMode) }
    var directTotalText by remember(closing.id) {
        mutableStateOf(
            if (initialParsed.entryMode == GallaCashEntryMode.DIRECT_TOTAL) {
                formatGallaAmount(closing.countedCash)
            } else {
                ""
            }
        )
    }
    val denomCounts = remember(closing.id) {
        mutableStateMapOf<Int, Int>().apply {
            initialParsed.counts.forEach { (k, v) -> if (v > 0) put(k, v) }
        }
    }
    var coinsText by remember(closing.id) {
        mutableStateOf(
            if (initialParsed.coinsRupees > 0.005) formatGallaAmount(initialParsed.coinsRupees) else ""
        )
    }
    var retainedFloatText by remember(closing.id) {
        mutableStateOf(
            if (closing.retainedFloatForNextDay > 0.005) formatGallaAmount(closing.retainedFloatForNextDay) else ""
        )
    }
    var moveToReserveText by remember(closing.id) {
        mutableStateOf(
            if (closing.movedToReserveAmount > 0.005) formatGallaAmount(closing.movedToReserveAmount) else ""
        )
    }
    var handToOwnerText by remember(closing.id) {
        mutableStateOf(
            if (closing.handedOverAmount > 0.005) formatGallaAmount(closing.handedOverAmount) else ""
        )
    }
    var retainedCappedWarning by remember(closing.id) { mutableStateOf(false) }
    var selectedVarianceReason by remember(closing.id) {
        mutableStateOf(VarianceReason.fromKeyOrNull(closing.varianceReason))
    }
    var notesText by remember(closing.id) { mutableStateOf(closing.notes) }

    val baseExpectedCash = remember(closing.id, closing.expectedCash, closing.explainedDifferenceAmount) {
        GallaRegisterCalculator.baseExpectedCash(closing)
    }
    val currentDenomSnapshot = GallaDenominationCount(
        counts = denomCounts.toMap(),
        coinsRupees = coinsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
        entryMode = entryMode,
        directTotalRupees = directTotalText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    )
    val editCountedCash = currentDenomSnapshot.totalCounted
    val retainedInput = retainedFloatText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val reserveInput = moveToReserveText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val ownerInput = handToOwnerText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val rawDifference = BillDiscountCalculator.round2(editCountedCash - baseExpectedCash)

    LaunchedEffect(rawDifference) {
        if (rawDifference < -0.50 && selectedVarianceReason?.isExplainedAsCashIn == true) {
            selectedVarianceReason = null
        }
    }

    val allocation = CashPocketEngine.validateClosingAllocation(
        countedCash = editCountedCash,
        expectedCash = baseExpectedCash,
        keepInDrawer = retainedInput,
        moveToReserve = reserveInput,
        handToOwner = ownerInput,
        varianceReason = selectedVarianceReason?.key.orEmpty()
    )
    val previewClosing = GallaRegisterCalculator.recalculateEditedClosing(
        existing = closing,
        newDenomCount = currentDenomSnapshot,
        newRetainedFloatInput = retainedInput,
        newNotes = notesText,
        newMoveToReserve = reserveInput,
        newHandToOwner = ownerInput,
        newVarianceReason = selectedVarianceReason?.key ?: ""
    )
    val previewStatus = GallaRegisterCalculator.classifyVariance(previewClosing.variance)
    val previewExplainedLabel = GallaRegisterCalculator.explainedSummaryLabel(previewClosing, isBn)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(0.92f)
                    .testTag("galla_edit_closing_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "গাল্লা ক্লোজিং সম্পাদনা" else "Edit Galla Closing",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.5.sp,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = "${closing.shiftDate} • ${if (isBn) "প্রত্যাশিত:" else "Should Be:"} ₹${formatGallaAmount(baseExpectedCash)}",
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GallaVarianceVerdictBanner(
                            expectedCash = previewClosing.expectedCash,
                            countedCash = previewClosing.countedCash,
                            variance = previewClosing.variance,
                            varianceStatus = previewStatus,
                            isBn = isBn,
                            explainedLabel = previewExplainedLabel
                        )

                        // Mode Toggle
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val modes = listOf(
                                    GallaCashEntryMode.DIRECT_TOTAL to (if (isBn) "সরাসরি মোট টাকা" else "Quick Total"),
                                    GallaCashEntryMode.DENOMINATIONS to (if (isBn) "নোট গুনে হিসাব" else "Count Notes")
                                )
                                modes.forEach { (mode, label) ->
                                    val selected = entryMode == mode
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                if (mode == GallaCashEntryMode.DIRECT_TOTAL &&
                                                    entryMode == GallaCashEntryMode.DENOMINATIONS &&
                                                    directTotalText.isBlank()
                                                ) {
                                                    directTotalText = formatGallaAmount(previewClosing.countedCash)
                                                }
                                                entryMode = mode
                                            }
                                            .testTag("galla_edit_mode_${mode.name}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                            Text(
                                                text = label,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary else appColors.textSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (entryMode == GallaCashEntryMode.DIRECT_TOTAL) {
                            OutlinedTextField(
                                value = directTotalText,
                                onValueChange = { raw -> directTotalText = raw.filter { it.isDigit() || it == '.' } },
                                label = { Text(if (isBn) "গোনা নগদ টাকা (₹)" else "Counted Cash Amount (₹)") },
                                leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("galla_edit_direct_total_input")
                            )
                        } else {
                            GallaDenominationGridCard(
                                denomCounts = denomCounts,
                                coinsText = coinsText,
                                isBn = isBn,
                                onCoinsChange = { raw -> coinsText = raw.filter { it.isDigit() || it == '.' } }
                            )
                        }

                        // 3-way Split: Keep + Move to Reserve + Hand to Owner
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "গোনা টাকা ভাগ করুন (₹${formatGallaAmount(editCountedCash)})"
                                        } else {
                                            "Split Counted Cash (₹${formatGallaAmount(editCountedCash)})"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = appColors.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (allocation.isBalanced) appColors.lightGreenTint else appColors.lightRedTint
                                    ) {
                                        val remLabel = when {
                                            allocation.isBalanced -> if (isBn) "সঠিক মিলেছে ✓" else "Balanced ✓"
                                            allocation.remainingUnallocated > 0.0 -> if (isBn) {
                                                "বাকি: ₹${formatGallaAmount(allocation.remainingUnallocated)}"
                                            } else {
                                                "Remaining: ₹${formatGallaAmount(allocation.remainingUnallocated)}"
                                            }
                                            else -> if (isBn) {
                                                "বেশি: ₹${formatGallaAmount(abs(allocation.remainingUnallocated))}"
                                            } else {
                                                "Over by: ₹${formatGallaAmount(abs(allocation.remainingUnallocated))}"
                                            }
                                        }
                                        Text(
                                            text = remLabel,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (allocation.isBalanced) appColors.successGreen else appColors.dangerAccent,
                                            modifier = Modifier
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("galla_edit_allocation_badge")
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = retainedFloatText,
                                    onValueChange = { raw ->
                                        val cleaned = raw.filter { it.isDigit() || it == '.' }
                                        val parsed = cleaned.toDoubleOrNull()
                                        if (parsed != null && parsed > editCountedCash + 0.005) {
                                            retainedFloatText = formatGallaAmount(editCountedCash)
                                            retainedCappedWarning = true
                                        } else {
                                            retainedFloatText = cleaned
                                            retainedCappedWarning = false
                                        }
                                    },
                                    label = { Text(if (isBn) "কালকের জন্য ড্রয়ারে রাখুন (₹)" else "Keep in Drawer for Tomorrow (₹)") },
                                    placeholder = { Text("0") },
                                    supportingText = if (retainedCappedWarning) {
                                        {
                                            Text(
                                                text = if (isBn) {
                                                    "গোনা নগদ (₹${formatGallaAmount(editCountedCash)})-এর বেশি রাখা যাবে না — ₹${formatGallaAmount(editCountedCash)} করা হয়েছে"
                                                } else {
                                                    "Cannot exceed counted cash (₹${formatGallaAmount(editCountedCash)}) — capped"
                                                },
                                                color = appColors.warningAccent,
                                                fontSize = 11.5.sp
                                            )
                                        }
                                    } else null,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("galla_edit_retained_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = moveToReserveText,
                                        onValueChange = { raw -> moveToReserveText = raw.filter { it.isDigit() || it == '.' } },
                                        label = {
                                            Text(
                                                text = if (isBn) "রিজার্ভে রাখুন (₹)" else "Move to Reserve (₹)",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        placeholder = { Text("0") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("galla_edit_reserve_input")
                                    )
                                    OutlinedTextField(
                                        value = handToOwnerText,
                                        onValueChange = { raw -> handToOwnerText = raw.filter { it.isDigit() || it == '.' } },
                                        label = {
                                            Text(
                                                text = if (isBn) "মালিককে দিন (₹)" else "Hand to Owner (₹)",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        placeholder = { Text("0") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("galla_edit_owner_input")
                                    )
                                }

                                if (allocation.remainingUnallocated > 0.005) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.lightGreenTint,
                                            border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f)),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    val next = BillDiscountCalculator.round2(reserveInput + allocation.remainingUnallocated)
                                                    moveToReserveText = if (next > 0.005) formatGallaAmount(next) else ""
                                                }
                                                .testTag("galla_edit_fill_reserve_btn")
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Text(
                                                    text = if (isBn) {
                                                        "বাকি ₹${formatGallaAmount(allocation.remainingUnallocated)} → রিজার্ভ"
                                                    } else {
                                                        "Rest ₹${formatGallaAmount(allocation.remainingUnallocated)} → Reserve"
                                                    },
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.successGreen
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    val next = BillDiscountCalculator.round2(ownerInput + allocation.remainingUnallocated)
                                                    handToOwnerText = if (next > 0.005) formatGallaAmount(next) else ""
                                                }
                                                .testTag("galla_edit_fill_owner_btn")
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Text(
                                                    text = if (isBn) {
                                                        "বাকি ₹${formatGallaAmount(allocation.remainingUnallocated)} → মালিক"
                                                    } else {
                                                        "Rest ₹${formatGallaAmount(allocation.remainingUnallocated)} → Owner"
                                                    },
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }

                                // Reclassify difference option (never auto-mutates old closings; owner chooses manually)
                                val showReclassifySection = allocation.requiresVarianceReason ||
                                    closing.explainedDifferenceAmount > 0.005 ||
                                    selectedVarianceReason != null
                                if (showReclassifySection) {
                                    val availableReasons = VarianceReason.availableFor(rawDifference)
                                    HorizontalDivider(color = appColors.divider)
                                    val rawDiffLabel = when {
                                        rawDifference > 0.50 -> "+₹${formatGallaAmount(rawDifference)}"
                                        rawDifference < -0.50 -> "−₹${formatGallaAmount(abs(rawDifference))}"
                                        else -> "₹0"
                                    }
                                    Text(
                                        text = if (isBn) {
                                            "পার্থক্য পুনরায় শ্রেণিবদ্ধ করুন ($rawDiffLabel)"
                                        } else {
                                            "Reclassify difference ($rawDiffLabel)"
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (allocation.requiresVarianceReason && !allocation.isVarianceReasonProvided) {
                                            appColors.dangerAccent
                                        } else {
                                            appColors.textPrimary
                                        }
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        availableReasons.forEach { reason ->
                                            val isSelected = selectedVarianceReason == reason
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isSelected) MaterialTheme.colorScheme.primary else appColors.cardBorder
                                                ),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { selectedVarianceReason = reason }
                                                    .testTag("galla_edit_reason_${reason.key}")
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                                ) {
                                                    Text(
                                                        text = reason.label(isBn),
                                                        fontSize = 12.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (selectedVarianceReason != null && rawDifference > 0.50) {
                                        val isExplained = selectedVarianceReason!!.isExplainedAsCashIn
                                        val diffAmtText = formatGallaAmount(rawDifference)
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isExplained) appColors.lightGreenTint else appColors.lightGoldTint,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isExplained) appColors.successGreen.copy(alpha = 0.45f) else appColors.accentGold.copy(alpha = 0.45f)
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            val helperMsg = when (selectedVarianceReason) {
                                                VarianceReason.OWNER_ADDED_CASH -> if (isBn) {
                                                    "সংরক্ষণ করলে +₹$diffAmtText এই শিফটে Cash In (OWNER_ADDED) হবে এবং পার্থক্য ₹0 দেখাবে।"
                                                } else {
                                                    "On Save, +₹$diffAmtText will be recorded as Cash In (OWNER_ADDED) in this shift and variance will become ₹0."
                                                }
                                                VarianceReason.BANK_WITHDRAWAL -> if (isBn) {
                                                    "সংরক্ষণ করলে ড্রয়ারে +₹$diffAmtText Cash In ও ব্যাংক থেকে −₹$diffAmtText বাদ হবে এবং পার্থক্য ₹0 দেখাবে।"
                                                } else {
                                                    "On Save, +₹$diffAmtText will be recorded as Cash In in Drawer, −₹$diffAmtText subtracted from Bank, and variance will become ₹0."
                                                }
                                                else -> if (isBn) {
                                                    "হিসাবে আসল পার্থক্য (+₹$diffAmtText) ও Net Var রাখা হবে (আগের সমন্বিত এন্ট্রি থাকলে তা বাদ যাবে)।"
                                                } else {
                                                    "Will be kept as real variance (+₹$diffAmtText) in History and Net Var (reversing any previous explained entry)."
                                                }
                                            }
                                            Text(
                                                text = helperMsg,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isExplained) appColors.successGreen else appColors.warningAccent,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = notesText,
                                    onValueChange = { notesText = it },
                                    label = {
                                        Text(if (isBn) "ক্লোজিং নোট (ঐচ্ছিক)" else "Closing Note (Optional)")
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("galla_edit_notes_input")
                                )
                            }
                        }

                        if (!allocation.canClose) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightRedTint,
                                border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("galla_edit_blocked_banner")
                            ) {
                                Text(
                                    text = when {
                                        !allocation.isBalanced -> if (isBn) {
                                            "রাখা + রিজার্ভ + মালিক অবশ্যই গোনা টাকা ₹${formatGallaAmount(editCountedCash)}-এর সমান হতে হবে (বাকি: ₹${formatGallaAmount(allocation.remainingUnallocated)})"
                                        } else {
                                            "Keep + Reserve + Owner must equal Counted ₹${formatGallaAmount(editCountedCash)} (Remaining: ₹${formatGallaAmount(allocation.remainingUnallocated)})"
                                        }
                                        else -> if (isBn) {
                                            "সংরক্ষণ করার আগে পার্থক্যের কারণ নির্বাচন করুন"
                                        } else {
                                            "Select a difference reason above before saving"
                                        }
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.dangerAccent,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.42f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                        }
                        val canSaveEditedClosing = !isSaving && allocation.canClose
                        Button(
                            onClick = { onSave(previewClosing) },
                            enabled = canSaveEditedClosing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.58f)
                                .heightIn(min = 48.dp)
                                .testTag("galla_edit_closing_save_btn")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(if (isBn) "পরিবর্তন সংরক্ষণ" else "Save Changes", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Unified dialog for adding or editing a cash drawer movement across all physical Cash In/Out types,
 * with searchable customer selection for customer-related movements (Udhar Given creates Khata due).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaCashMovementDialog(
    initialMovement: CashDrawerMovement? = null,
    initialType: String = GallaRegisterCalculator.MOVEMENT_CASH_ADDED,
    customers: List<Customer>,
    staffId: String,
    staffName: String,
    deviceId: String,
    deviceName: String,
    isSaving: Boolean,
    isBn: Boolean,
    onSave: (CashDrawerMovement) -> Unit,
    onDismiss: () -> Unit,
    onOpenSupplierRefund: (() -> Unit)? = null
) {
    val appColors = MaterialTheme.appColors
    val isEditing = initialMovement != null
    val normalizedInitialType = remember(initialMovement?.id, initialType) {
        val raw = (initialMovement?.type ?: initialType).trim().uppercase(Locale.ROOT)
        when (raw) {
            GallaRegisterCalculator.MOVEMENT_FLOAT_IN -> GallaRegisterCalculator.MOVEMENT_CASH_ADDED
            GallaRegisterCalculator.MOVEMENT_OWNER_DRAWING -> GallaRegisterCalculator.MOVEMENT_PERSONAL_WITHDRAWAL
            GallaRegisterCalculator.MOVEMENT_CASH_DROP -> GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT
            else -> raw.ifBlank { GallaRegisterCalculator.MOVEMENT_CASH_ADDED }
        }
    }

    var selectedType by remember(initialMovement?.id, initialType) { mutableStateOf(normalizedInitialType) }
    var selectedCashPocket by remember(initialMovement?.id) {
        val initKey = when (normalizedInitialType) {
            GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL -> initialMovement?.targetPocket
            else -> initialMovement?.pocket
        }
        mutableStateOf(
            if (initKey.equals(CashPocket.RESERVE.key, ignoreCase = true)) {
                SupplierCashSource.RESERVE
            } else {
                SupplierCashSource.DRAWER
            }
        )
    }
    var amountText by remember(initialMovement?.id) {
        mutableStateOf(
            if (initialMovement != null && initialMovement.amount > 0.005) {
                formatGallaAmount(initialMovement.amount)
            } else ""
        )
    }
    var noteText by remember(initialMovement?.id) { mutableStateOf(initialMovement?.note.orEmpty()) }
    var selectedCustomerId by remember(initialMovement?.id) { mutableStateOf(initialMovement?.customerId.orEmpty()) }
    var selectedCustomerName by remember(initialMovement?.id) { mutableStateOf(initialMovement?.customerName.orEmpty()) }
    var customerSearchQuery by remember(initialMovement?.id) { mutableStateOf("") }

    val customerCreditTypes = remember(isBn) {
        listOf(
            GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN to (if (isBn) "মাল বাকি (নগদ নয়)" else "Goods Credit (No Cash)"),
            GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN to (if (isBn) "নগদ ধার (ড্রয়ার থেকে −)" else "Cash Given / Udhar (−Drawer)")
        )
    }
    val cashInTypes = remember(isBn) {
        listOf(
            GallaRegisterCalculator.MOVEMENT_CASH_ADDED to (if (isBn) "নগদ যোগ" else "Cash Added"),
            GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL to (if (isBn) "ব্যাংক থেকে তোলা" else "Bank Withdrawal"),
            GallaRegisterCalculator.MOVEMENT_CUSTOMER_ADVANCE to (if (isBn) "কাস্টমার অগ্রিম" else "Customer Advance"),
            GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND to (if (isBn) "সাপ্লায়ার রিফান্ড" else "Supplier Refund")
        )
    }
    val cashOutTypes = remember(isBn) {
        listOf(
            GallaRegisterCalculator.MOVEMENT_PERSONAL_WITHDRAWAL to (if (isBn) "ব্যক্তিগত তোলা" else "Personal Withdrawal"),
            GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT to (if (isBn) "ব্যাংকে জমা" else "Bank Deposit"),
            GallaRegisterCalculator.MOVEMENT_CUSTOMER_REFUND to (if (isBn) "কাস্টমার রিফান্ড" else "Customer Refund"),
            GallaRegisterCalculator.MOVEMENT_ADVANCE_RETURNED to (if (isBn) "অগ্রিম ফেরত" else "Advance Returned")
        )
    }

    val showCustomerPicker = GallaRegisterCalculator.movementTypeRequiresCustomer(selectedType)
    val isGoodsCreditType = GallaRegisterCalculator.isGoodsCreditMovementType(selectedType)
    val isUdharType = selectedType == GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN
    val isCustomerCreditRequired = GallaRegisterCalculator.isCustomerCreditMovementType(selectedType)
    val parsedAmount = amountText.trim().toDoubleOrNull() ?: 0.0
    val isValidAmount = parsedAmount > 0.005
    val isCustomerValid = !isCustomerCreditRequired || selectedCustomerId.isNotBlank()

    val filteredCustomers = remember(customers, customerSearchQuery) {
        val active = customers.filter { !it.isDeleted && it.name.isNotBlank() }
        val q = customerSearchQuery.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) {
            active.take(20)
        } else {
            active.filter {
                it.name.lowercase(Locale.ROOT).contains(q) || it.phone.contains(q)
            }.take(20)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(0.90f)
                    .testTag("galla_cash_movement_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (isEditing) {
                                    if (isBn) "ক্যাশ মুভমেন্ট সম্পাদনা" else "Edit Cash Movement"
                                } else {
                                    if (isBn) "নতুন ক্যাশ মুভমেন্ট" else "Add Cash Movement"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = appColors.textPrimary
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Customer Credit (Khata + Galla Atomic)
                        Text(
                            text = if (isBn) "কাস্টমার বাকি (খাতা ও গাল্লায় একসাথে যোগ হবে)" else "Customer Credit (Khata + Galla Together)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            customerCreditTypes.forEach { (key, label) ->
                                val selected = selectedType == key
                                val isCash = key == GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN
                                val activeBg = if (isCash) appColors.lightRedTint else appColors.infoTint
                                val activeBorder = if (isCash) appColors.dangerAccent else appColors.infoAccent
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) activeBg else appColors.elevatedSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) activeBorder else appColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { selectedType = key }
                                        .testTag("galla_move_type_$key")
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) activeBorder else appColors.textPrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Cash In Types
                        Text(
                            text = if (isBn) "নগদ এসেছে (+ Cash In)" else "Cash In (+)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.successGreen
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            cashInTypes.forEach { (key, label) ->
                                val selected = selectedType == key
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) appColors.lightGreenTint else appColors.elevatedSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) appColors.successGreen else appColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            if (key == GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND && onOpenSupplierRefund != null) {
                                                onOpenSupplierRefund()
                                            } else {
                                                selectedType = key
                                            }
                                        }
                                        .testTag("galla_move_type_$key")
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) appColors.successGreen else appColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }

                        // Cash Out Types
                        Text(
                            text = if (isBn) "নগদ বেরিয়েছে (− Cash Out)" else "Cash Out (−)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            cashOutTypes.forEach { (key, label) ->
                                val selected = selectedType == key
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) appColors.lightRedTint else appColors.elevatedSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) appColors.dangerAccent else appColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { selectedType = key }
                                        .testTag("galla_move_type_$key")
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) appColors.dangerAccent else appColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }

                        val showsPocketSelector = selectedType == GallaRegisterCalculator.MOVEMENT_CASH_ADDED ||
                            selectedType == GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL ||
                            selectedType == GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT

                        if (showsPocketSelector) {
                            val pocketPrompt = when (selectedType) {
                                GallaRegisterCalculator.MOVEMENT_CASH_ADDED ->
                                    if (isBn) "কোন পকেটে নগদ যোগ হবে:" else "Add cash to:"
                                GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL ->
                                    if (isBn) "ব্যাংক থেকে তোলা টাকা কোথায় যাবে:" else "Move withdrawn cash to:"
                                else ->
                                    if (isBn) "ব্যাংকে জমা দেওয়ার টাকা কোন পকেট থেকে:" else "Take deposit cash from:"
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = pocketPrompt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SupplierCashSource.entries.forEach { src ->
                                        val isChosen = selectedCashPocket == src
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isChosen) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChosen) MaterialTheme.colorScheme.primary else appColors.cardBorder
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { selectedCashPocket = src }
                                                .testTag("galla_move_pocket_${src.key}")
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                            ) {
                                                Text(
                                                    text = src.label(isBn),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.5.sp,
                                                    color = if (isChosen) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isGoodsCreditType) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.infoTint,
                                border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (isBn) {
                                        "মাল বাকি: কাস্টমারের খাতায় বাকি বাড়বে ও 'আজ মোট বাকি'-তে যোগ হবে। ড্রয়ারের প্রত্যাশিত নগদ (Should Be) বদলাবে না।"
                                    } else {
                                        "Goods Credit: Adds due to Customer Khata + Credit Given Today. Does NOT change Expected Drawer Cash."
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.infoAccent,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        } else if (isUdharType) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightGoldTint,
                                border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (isBn) {
                                        "নগদ ধার: ড্রয়ার থেকে নগদ কমবে, কাস্টমারের খাতায় বাকি বাড়বে এবং আজ মোট বাকি-তে যোগ হবে।"
                                    } else {
                                        "Cash Given (Udhar): Subtracts cash from Expected Drawer Cash, adds Khata due, and counts in Credit Given Today."
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.warningAccent,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { raw -> amountText = raw.filter { it.isDigit() || it == '.' } },
                            label = {
                                Text(
                                    if (isGoodsCreditType) {
                                        if (isBn) "বাকির পরিমাণ (₹)" else "Credit Amount (₹)"
                                    } else {
                                        if (isBn) "টাকার পরিমাণ (₹)" else "Cash Amount (₹)"
                                    }
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("galla_move_amount_input")
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(100, 500, 1000, 2000).forEach { amt ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = appColors.subtleSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { amountText = amt.toString() }
                                ) {
                                    Text(
                                        text = "₹$amt",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (showCustomerPicker) {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = BorderStroke(
                                    1.dp,
                                    if (!isCustomerValid) appColors.dangerAccent else appColors.cardBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (isCustomerCreditRequired) {
                                                    if (isBn) "কাস্টমার বেছে নিন *" else "Select Customer * (Required)"
                                                } else {
                                                    if (isBn) "কাস্টমার বেছে নিন (ঐচ্ছিক)" else "Select Customer (Optional)"
                                                },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (!isCustomerValid) appColors.dangerAccent else appColors.textPrimary
                                            )
                                        }
                                        if (selectedCustomerId.isNotBlank()) {
                                            TextButton(
                                                onClick = {
                                                    selectedCustomerId = ""
                                                    selectedCustomerName = ""
                                                }
                                            ) {
                                                Text(if (isBn) "মুছুন" else "Clear", fontSize = 11.5.sp)
                                            }
                                        }
                                    }

                                    if (selectedCustomerId.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = appColors.lightGreenTint,
                                            border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.4f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = selectedCustomerName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = appColors.successGreen,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                            )
                                        }
                                    }

                                    OutlinedTextField(
                                        value = customerSearchQuery,
                                        onValueChange = { customerSearchQuery = it },
                                        placeholder = {
                                            Text(if (isBn) "কাস্টমারের নাম বা ফোন খুঁজুন" else "Search customer name or phone")
                                        },
                                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("galla_move_customer_search")
                                    )

                                    if (filteredCustomers.isEmpty()) {
                                        Text(
                                            text = if (isBn) "কোনো কাস্টমার পাওয়া যায়নি" else "No matching customers found",
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            filteredCustomers.forEach { cust ->
                                                val chosen = selectedCustomerId == cust.id
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (chosen) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (chosen) MaterialTheme.colorScheme.primary else appColors.cardBorder
                                                    ),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            selectedCustomerId = cust.id
                                                            selectedCustomerName = cust.name
                                                        }
                                                        .testTag("galla_move_customer_${cust.id}")
                                                ) {
                                                    Text(
                                                        text = cust.name,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (chosen) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text(if (isBn) "কারণ / নোট" else "Reason / Note") },
                            placeholder = {
                                Text(
                                    if (isBn) "যেমন: ব্যাংক জমা, ঘর খরচ বা কাস্টমার উধার"
                                    else "e.g., Bank deposit, home cash, or reason"
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("galla_move_note_input")
                        )
                    }

                    HorizontalDivider(color = appColors.divider)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.4f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                val now = System.currentTimeMillis()
                                val cleanCustomerId = if (showCustomerPicker) selectedCustomerId else ""
                                val cleanCustomerName = if (showCustomerPicker) selectedCustomerName else ""
                                val (resolvedPocket, resolvedTargetPocket) = when (selectedType) {
                                    GallaRegisterCalculator.MOVEMENT_CASH_ADDED ->
                                        selectedCashPocket.key to selectedCashPocket.key
                                    GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL ->
                                        CashPocket.BANK.key to selectedCashPocket.key
                                    GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT ->
                                        selectedCashPocket.key to CashPocket.BANK.key
                                    else -> CashPocket.DRAWER.key to ""
                                }
                                val resultMovement = if (initialMovement != null) {
                                    initialMovement.copy(
                                        type = selectedType,
                                        amount = BillDiscountCalculator.round2(parsedAmount),
                                        note = noteText.trim(),
                                        pocket = resolvedPocket,
                                        targetPocket = resolvedTargetPocket,
                                        customerId = cleanCustomerId,
                                        customerName = cleanCustomerName,
                                        updatedAt = now,
                                        needsSync = true
                                    )
                                } else {
                                    CashDrawerMovement(
                                        id = UUID.randomUUID().toString(),
                                        datetime = now,
                                        type = selectedType,
                                        amount = BillDiscountCalculator.round2(parsedAmount),
                                        note = noteText.trim(),
                                        pocket = resolvedPocket,
                                        targetPocket = resolvedTargetPocket,
                                        staffId = staffId,
                                        staffName = staffName,
                                        deviceId = deviceId,
                                        deviceName = deviceName,
                                        customerId = cleanCustomerId,
                                        customerName = cleanCustomerName,
                                        linkedLedgerId = "",
                                        updatedAt = now,
                                        isDeleted = false,
                                        deletedAt = 0L,
                                        needsSync = true
                                    )
                                }
                                onSave(resultMovement)
                            },
                            enabled = isValidAmount && isCustomerValid && !isSaving,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.6f)
                                .heightIn(min = 48.dp)
                                .testTag("galla_save_movement_btn")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = if (isEditing) {
                                    if (isBn) "আপডেট করুন" else "Update"
                                } else {
                                    if (isBn) "সংরক্ষণ করুন" else "Save Movement"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

