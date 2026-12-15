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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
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
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.BillDiscountCalculator
import com.example.util.GallaCashEntryMode
import com.example.util.GallaDenominationCount
import com.example.util.GallaRegisterCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateTimeFmt = remember { SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()) }
    val varianceStatus = GallaRegisterCalculator.classifyVariance(closing.variance)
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
                            variance = closing.variance,
                            varianceStatus = varianceStatus,
                            isBn = isBn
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
                                        text = if (isBn) "গাল্লায় রাখা (পরের দিন)" else "Retained Float",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.retainedFloatForNextDay)}",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = appColors.textPrimary
                                    )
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
                                        text = if (isBn) "মালিক / ব্যাংক জমা" else "Handed Over",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.handedOverAmount)}",
                                        fontSize = 16.sp,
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
                                if (closing.cashAddedTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(+) ড্রয়ারে জমা (Float In)" else "(+) Float Added",
                                        amount = closing.cashAddedTotal,
                                        color = appColors.successGreen,
                                        prefix = "+"
                                    )
                                }
                                if (closing.cashRefundsTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) নগদ রিফান্ড" else "(-) Cash Refunds",
                                        amount = closing.cashRefundsTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.cashExpensesTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) নগদ খরচ" else "(-) Cash Expenses",
                                        amount = closing.cashExpensesTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.cashPurchasesTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) সাপ্লায়ার নগদ পেমেন্ট" else "(-) Supplier Cash Paid",
                                        amount = closing.cashPurchasesTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.cashPayrollTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) কর্মী নগদ বেতন" else "(-) Staff Cash Salary",
                                        amount = closing.cashPayrollTotal,
                                        color = appColors.dangerAccent,
                                        prefix = "-"
                                    )
                                }
                                if (closing.cashDroppedTotal > 0.005) {
                                    GallaDetailLine(
                                        label = if (isBn) "(-) সেফ ড্রপ / মালিক তোলা" else "(-) Safe Drops / Drawings",
                                        amount = closing.cashDroppedTotal,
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
                                    label = if (isBn) "UPI / ডিজিটাল বিক্রি (নগদ নয়)" else "UPI / Digital Sales (Non-Cash)",
                                    amount = closing.upiSalesTotal,
                                    color = appColors.infoAccent
                                )
                                GallaDetailLine(
                                    label = if (isBn) "বাকি / খাতা বিক্রি (নগদ নয়)" else "Credit / Khata Sales (Non-Cash)",
                                    amount = closing.creditSalesTotal,
                                    color = appColors.textSecondary
                                )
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
    var notesText by remember(closing.id) { mutableStateOf(closing.notes) }

    val currentDenomSnapshot = GallaDenominationCount(
        counts = denomCounts.toMap(),
        coinsRupees = coinsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
        entryMode = entryMode,
        directTotalRupees = directTotalText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    )
    val retainedInput = retainedFloatText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val previewClosing = GallaRegisterCalculator.recalculateEditedClosing(
        existing = closing,
        newDenomCount = currentDenomSnapshot,
        newRetainedFloatInput = retainedInput,
        newNotes = notesText
    )
    val previewStatus = GallaRegisterCalculator.classifyVariance(previewClosing.variance)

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
                                text = "${closing.shiftDate} • ${if (isBn) "প্রত্যাশিত:" else "Expected:"} ₹${formatGallaAmount(closing.expectedCash)}",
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
                            isBn = isBn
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
                                            .heightIn(min = 46.dp)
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

                        // Retained Float & Handover Split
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
                                OutlinedTextField(
                                    value = retainedFloatText,
                                    onValueChange = { raw -> retainedFloatText = raw.filter { it.isDigit() || it == '.' } },
                                    label = { Text(if (isBn) "কালকের জন্য ড্রয়ারে রাখা খুচরো (₹)" else "Retained Float for Next Day (₹)") },
                                    placeholder = { Text("0") },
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
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = appColors.elevatedSurface,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(
                                                text = if (isBn) "ড্রয়ারে থাকছে" else "Retained",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                            Text(
                                                text = "₹${formatGallaAmount(previewClosing.retainedFloatForNextDay)}",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(
                                                text = if (isBn) "হ্যান্ডওভার (স্বয়ংক্রিয়)" else "Handed Over (Auto)",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            Text(
                                                text = "₹${formatGallaAmount(previewClosing.handedOverAmount)}",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = notesText,
                                    onValueChange = { notesText = it },
                                    label = { Text(if (isBn) "ক্লোজিং নোট (ঐচ্ছিক)" else "Closing Note (Optional)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("galla_edit_notes_input")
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
                        Button(
                            onClick = { onSave(previewClosing) },
                            enabled = !isSaving,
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
 * Dialog for editing a logged mid-day cash drawer movement (Float In, Safe Drop, Owner Drawing).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaEditMovementDialog(
    movement: CashDrawerMovement,
    isSaving: Boolean,
    isBn: Boolean,
    onSave: (CashDrawerMovement) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    var editType by remember(movement.id) { mutableStateOf(movement.type) }
    var editAmountText by remember(movement.id) {
        mutableStateOf(formatGallaAmount(movement.amount))
    }
    var editNote by remember(movement.id) { mutableStateOf(movement.note) }

    val parsedAmount = editAmountText.trim().toDoubleOrNull() ?: 0.0
    val isValidAmount = parsedAmount > 0.005

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isBn) "ড্রয়ার লেনদেন সম্পাদনা" else "Edit Drawer Entry",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val options = listOf(
                        Triple(GallaRegisterCalculator.MOVEMENT_FLOAT_IN, if (isBn) "জমা (+)" else "Float In (+)", appColors.successGreen),
                        Triple(GallaRegisterCalculator.MOVEMENT_CASH_DROP, if (isBn) "সেফ ড্রপ (-)" else "Safe Drop (-)", appColors.warningAccent),
                        Triple(GallaRegisterCalculator.MOVEMENT_OWNER_DRAWING, if (isBn) "তোলা (-)" else "Drawing (-)", appColors.dangerAccent)
                    )
                    options.forEach { (key, label, tint) ->
                        val selected = editType == key
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) tint.copy(alpha = 0.16f) else appColors.elevatedSurface,
                            border = BorderStroke(1.dp, if (selected) tint else appColors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { editType = key }
                                .testTag("galla_edit_move_type_$key")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) tint else appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = editAmountText,
                    onValueChange = { raw -> editAmountText = raw.filter { it.isDigit() || it == '.' } },
                    label = { Text(if (isBn) "টাকার পরিমাণ (₹)" else "Cash Amount (₹)") },
                    isError = !isValidAmount,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_edit_move_amount_input")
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
                                .clickable { editAmountText = amt.toString() }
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

                OutlinedTextField(
                    value = editNote,
                    onValueChange = { editNote = it },
                    label = { Text(if (isBn) "কারণ / নোট" else "Reason / Note") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_edit_move_note_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = movement.copy(
                        type = editType,
                        amount = BillDiscountCalculator.round2(parsedAmount),
                        note = editNote.trim(),
                        updatedAt = System.currentTimeMillis(),
                        needsSync = true
                    )
                    onSave(updated)
                },
                enabled = isValidAmount && !isSaving,
                modifier = Modifier.testTag("galla_edit_move_save_btn")
            ) {
                Text(if (isBn) "সংরক্ষণ" else "Save", fontWeight = FontWeight.Bold)
            }
        }
    )
}
