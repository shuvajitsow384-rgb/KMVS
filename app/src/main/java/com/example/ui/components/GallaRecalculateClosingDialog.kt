package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CashRegisterClosing
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.BillDiscountCalculator
import com.example.util.GallaRecalcWindowPreset
import com.example.util.GallaRegisterCalculator
import com.example.util.GallaVarianceStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Owner/Admin modal that recalculates a past Galla closing's expected cash and variance
 * from real stored bills, Khata cash payments, expenses, purchases, payroll, and drawer movements,
 * while preserving the shopkeeper's actual counted notes and handover split.
 */
@Composable
fun GallaRecalculateClosingDialog(
    closing: CashRegisterClosing,
    isSaving: Boolean,
    isBn: Boolean,
    onComputePreview: (GallaRecalcWindowPreset, Double?) -> CashRegisterClosing,
    onApply: (CashRegisterClosing) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val rangeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val isMidnightSuspect = remember(closing) {
        GallaRegisterCalculator.isLikelyMidnightCutoffClosing(closing)
    }

    var selectedPreset by remember(closing.id) {
        mutableStateOf(
            if (isMidnightSuspect) {
                GallaRecalcWindowPreset.INCLUDE_PREVIOUS_DAY
            } else {
                GallaRecalcWindowPreset.AUTO_CONTINUOUS
            }
        )
    }
    var openingOverrideText by remember(closing.id) { mutableStateOf("") }
    val parsedOpeningOverride = openingOverrideText.trim().toDoubleOrNull()?.coerceAtLeast(0.0)

    val preview = remember(closing, selectedPreset, parsedOpeningOverride) {
        onComputePreview(selectedPreset, parsedOpeningOverride)
    }
    val oldVariance = GallaRegisterCalculator.effectiveVariance(closing)
    val newVariance = GallaRegisterCalculator.effectiveVariance(preview)
    val oldStatus = GallaRegisterCalculator.classifyVariance(oldVariance)
    val newStatus = GallaRegisterCalculator.classifyVariance(newVariance)
    val previewCashIn = BillDiscountCalculator.round2(
        preview.cashSalesTotal +
            preview.khataCashCollected +
            preview.customerAdvanceCashTotal +
            preview.cashAddedTotal +
            preview.supplierRefundCashTotal
    )
    val splitDrops = preview.personalWithdrawalTotal + preview.bankDepositTotal
    val effectiveDrops = if (splitDrops > 0.005) splitDrops else preview.cashDroppedTotal
    val previewCashOut = BillDiscountCalculator.round2(
        preview.cashPurchasesTotal +
            preview.cashRefundsTotal +
            preview.udharGivenTotal +
            preview.advanceReturnedTotal +
            preview.cashExpensesTotal +
            effectiveDrops +
            preview.cashPayrollTotal +
            preview.shop2CashOutTotal
    )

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
                    .testTag("galla_recalc_closing_dialog")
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
                                text = if (isBn) "পুরোনো ক্লোজিং ঠিক করুন" else "Fix & Recalculate Closing",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.5.sp,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isBn) {
                                    "আসল বিল ও খরচের তালিকা থেকে নতুন করে হিসাব মিলিয়ে নিন"
                                } else {
                                    "Recompute expected cash from real bills & ledger while keeping your counted cash"
                                },
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("galla_recalc_close_btn")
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
                        // Before vs. After Comparison Card
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("galla_recalc_comparison_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (isBn) "আগের হিসাব বনাম নতুন হিসাব" else "Before vs. After Preview",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.textPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RecalcCompareColumn(
                                        title = if (isBn) "আগের হিসাব" else "Before",
                                        expected = closing.expectedCash,
                                        variance = oldVariance,
                                        status = oldStatus,
                                        isBn = isBn,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    RecalcCompareColumn(
                                        title = if (isBn) "নতুন হিসাব" else "After Fix",
                                        expected = preview.expectedCash,
                                        variance = newVariance,
                                        status = newStatus,
                                        isBn = isBn,
                                        highlight = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.elevatedSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Schedule,
                                            contentDescription = null,
                                            tint = appColors.warningAccent,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "${rangeFmt.format(Date(preview.openedAt))} → ${rangeFmt.format(Date(preview.closedAt))}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.textPrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Window Preset Selector
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (isBn) "কোন সময়ের বিল ও খরচ ধরবেন?" else "Choose Shift Window to Recalculate",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.textPrimary
                                )

                                val presets = listOf(
                                    Triple(
                                        GallaRecalcWindowPreset.AUTO_CONTINUOUS,
                                        if (isBn) "ধারাবাহিক (আগের ক্লোজিং থেকে)" else "Auto Continuous (Since Prior Closing)",
                                        if (isBn) "আগের ক্লোজিংয়ের পর থেকে বন্ধ করার সময় পর্যন্ত সব লেনদেন" else "Counts everything from prior closing (or prior day if closed past midnight)"
                                    ),
                                    Triple(
                                        GallaRecalcWindowPreset.INCLUDE_PREVIOUS_DAY,
                                        if (isBn) "আগের পুরো দিন + সেই সকাল" else "Include Previous Business Day",
                                        if (isBn) "রাত ১২টার পর ক্লোজিং করলে আগের পুরো দিনের বিক্রি যোগ হবে" else "Ideal for late-night (12 AM–5 AM) closings missing yesterday's sales"
                                    ),
                                    Triple(
                                        GallaRecalcWindowPreset.SAME_CALENDAR_DAY,
                                        if (isBn) "শুধু সেই দিন (রাত ১২টা থেকে)" else "Same Calendar Day Only",
                                        if (isBn) "ক্লোজিং তারিখের রাত ১২:০০ AM থেকে বন্ধ করার সময় পর্যন্ত" else "Counts only from 12:00 AM of the closing date up to closing time"
                                    )
                                )

                                presets.forEach { (preset, label, desc) ->
                                    val selected = selectedPreset == preset
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            appColors.elevatedSurface
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else appColors.cardBorder
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { selectedPreset = preset }
                                            .testTag("galla_recalc_preset_${preset.name}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = selected,
                                                onClick = { selectedPreset = preset }
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = label,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.textPrimary
                                                )
                                                Text(
                                                    text = desc,
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = openingOverrideText,
                                    onValueChange = { raw ->
                                        openingOverrideText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    label = {
                                        Text(
                                            if (isBn) "শুরুর খুচরো বদলাতে চাইলে লিখুন (ঐচ্ছিক)" else "Override Opening Cash (Optional)"
                                        )
                                    },
                                    placeholder = { Text("₹${formatGallaAmount(preview.openingFloat)}") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("galla_recalc_opening_input")
                                )
                            }
                        }

                        // Recalculated Formula Breakdown Card
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isBn) "নতুন হিসাবের বিস্তারিত" else "Recalculated Breakdown",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.textPrimary
                                )
                                RecalcBreakdownRow(
                                    label = if (isBn) "শুরুর খুচরো (Opening)" else "Opening Cash (Chillar)",
                                    valueText = "₹${formatGallaAmount(preview.openingFloat)}",
                                    valueColor = appColors.textPrimary
                                )
                                RecalcBreakdownRow(
                                    label = if (isBn) "(+) নগদ বিক্রি" else "(+) Cash Sales",
                                    valueText = "+₹${formatGallaAmount(preview.cashSalesTotal)}",
                                    valueColor = appColors.successGreen
                                )
                                if (preview.khataCashCollected > 0.005) {
                                    RecalcBreakdownRow(
                                        label = if (isBn) "(+) খাতা নগদ আদায়" else "(+) Khata Cash Collected",
                                        valueText = "+₹${formatGallaAmount(preview.khataCashCollected)}",
                                        valueColor = appColors.successGreen
                                    )
                                }
                                if (preview.cashAddedTotal > 0.005) {
                                    RecalcBreakdownRow(
                                        label = if (isBn) "(+) ড্রয়ারে জমা" else "(+) Drawer Float Added",
                                        valueText = "+₹${formatGallaAmount(preview.cashAddedTotal)}",
                                        valueColor = appColors.successGreen
                                    )
                                }
                                if (previewCashOut > 0.005) {
                                    RecalcBreakdownRow(
                                        label = if (isBn) "(-) মোট নগদ বেরিয়েছে (খরচ/সাপ্লায়ার/রিফান্ড)" else "(-) Total Cash Paid Out",
                                        valueText = "−₹${formatGallaAmount(previewCashOut)}",
                                        valueColor = appColors.dangerAccent
                                    )
                                }
                                HorizontalDivider(color = appColors.divider)
                                RecalcBreakdownRow(
                                    label = if (isBn) "ড্রয়ারে থাকার কথা (নতুন)" else "New Should Be in Drawer",
                                    valueText = "₹${formatGallaAmount(preview.expectedCash)}",
                                    valueColor = appColors.textPrimary,
                                    bold = true
                                )
                                RecalcBreakdownRow(
                                    label = if (isBn) "আপনার হাতে গোনা টাকা (অপরিবর্তিত)" else "Your Actual Counted (Preserved)",
                                    valueText = "₹${formatGallaAmount(preview.countedCash)}",
                                    valueColor = MaterialTheme.colorScheme.primary,
                                    bold = true
                                )
                                Text(
                                    text = if (isBn) {
                                        "সূত্র: ₹${formatGallaAmount(preview.openingFloat)} + ₹${formatGallaAmount(previewCashIn)} − ₹${formatGallaAmount(previewCashOut)} = ₹${formatGallaAmount(preview.expectedCash)}"
                                    } else {
                                        "Formula: ₹${formatGallaAmount(preview.openingFloat)} + ₹${formatGallaAmount(previewCashIn)} − ₹${formatGallaAmount(previewCashOut)} = ₹${formatGallaAmount(preview.expectedCash)}"
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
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
                                .weight(0.4f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { onApply(preview) },
                            enabled = !isSaving,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.6f)
                                .heightIn(min = 48.dp)
                                .testTag("galla_recalc_apply_btn")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = if (isBn) "ঠিক করে সংরক্ষণ করুন" else "Apply & Save Fix",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecalcCompareColumn(
    title: String,
    expected: Double,
    variance: Double,
    status: GallaVarianceStatus,
    isBn: Boolean,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val statusColor = when (status) {
        GallaVarianceStatus.MATCHED -> appColors.successGreen
        GallaVarianceStatus.EXCESS -> appColors.infoAccent
        GallaVarianceStatus.SHORTAGE -> appColors.dangerAccent
    }
    val statusLabel = when (status) {
        GallaVarianceStatus.MATCHED -> if (isBn) "মিলেছে ₹0" else "Balanced ₹0"
        GallaVarianceStatus.EXCESS -> "${if (isBn) "বেশি" else "Extra"} +₹${formatGallaAmount(abs(variance))}"
        GallaVarianceStatus.SHORTAGE -> "${if (isBn) "কম" else "Short"} −₹${formatGallaAmount(abs(variance))}"
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else appColors.elevatedSurface,
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else appColors.cardBorder
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (highlight) MaterialTheme.colorScheme.primary else appColors.textSecondary
            )
            Text(
                text = "${if (isBn) "থাকার কথা:" else "Should Be:"} ₹${formatGallaAmount(expected)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = appColors.textPrimary
            )
            Text(
                text = statusLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = statusColor
            )
        }
    }
}

@Composable
private fun RecalcBreakdownRow(
    label: String,
    valueText: String,
    valueColor: androidx.compose.ui.graphics.Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.appColors.textSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = valueText,
            fontSize = 12.5.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}
