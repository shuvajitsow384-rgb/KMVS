package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CashRegisterClosing
import com.example.ui.theme.appColors
import com.example.util.GallaCashEntryMode
import com.example.util.GallaCategory
import com.example.util.GallaDenominationCount
import com.example.util.GallaLedgerSummary
import com.example.util.GallaVarianceStatus
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Interactive 3-step horizontal progress bar for the guided night closing workflow:
 * 1. Review Expected Cash -> 2. Count Drawer Cash -> 3. Handover & Close
 */
@Composable
fun GallaStepProgressBar(
    currentStep: Int,
    isBn: Boolean,
    onSelectStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val steps = listOf(
        0 to (if (isBn) "হিসাব দেখুন" else "Review"),
        1 to (if (isBn) "টাকা গুনুন" else "Count Cash"),
        2 to (if (isBn) "বন্ধ করুন" else "Close")
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEach { (idx, label) ->
            val isActive = currentStep == idx
            val isCompleted = currentStep > idx
            val bg = when {
                isActive -> MaterialTheme.colorScheme.primary
                isCompleted -> appColors.lightGreenTint
                else -> appColors.elevatedSurface
            }
            val border = when {
                isActive -> MaterialTheme.colorScheme.primary
                isCompleted -> appColors.successGreen.copy(alpha = 0.45f)
                else -> appColors.cardBorder
            }
            val textColor = when {
                isActive -> MaterialTheme.colorScheme.onPrimary
                isCompleted -> appColors.successGreen
                else -> appColors.textSecondary
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bg,
                border = BorderStroke(1.dp, border),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectStep(idx) }
                    .testTag("galla_step_pill_${idx + 1}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (isCompleted) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Text(
                            text = "${idx + 1}.",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            color = textColor
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = label,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Step 1: Review Expected Cash — Clean hero expected cash figure, non-cash UPI/Credit reference,
 * optional carryover float edit (no forced morning step), and tappable category rows for drill-down.
 */
@Composable
fun GallaReviewStepPane(
    summary: GallaLedgerSummary,
    openingFloatOverrideText: String,
    isBn: Boolean,
    onOpeningFloatTextChange: (String) -> Unit,
    onInspectCategory: (GallaCategory) -> Unit,
    onOpenMovementsTab: () -> Unit,
    onNextStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    var showEditOpeningFloat by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Expected Cash Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = appColors.lightGoldTint,
            border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("galla_expected_hero_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "ড্রয়ারে থাকার কথা (প্রত্যাশিত নগদ)" else "Expected Cash in Drawer",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.warningAccent
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (summary.todayClosingsCount > 0) appColors.lightGreenTint else MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = if (summary.todayClosingsCount > 0) {
                                if (isBn) "আজ বন্ধ হয়েছে ✓" else "Closed Today ✓"
                            } else {
                                if (isBn) "খোলা • ${summary.billsCount} বিল" else "Open • ${summary.billsCount} bills"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (summary.todayClosingsCount > 0) appColors.successGreen else appColors.textPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = "₹${formatGallaAmount(summary.expectedCash)}",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = appColors.textPrimary
                )

                Text(
                    text = if (isBn) {
                        "যেকোনো লাইনে ট্যাপ করে আজকের বিস্তারিত তালিকা দেখুন"
                    } else {
                        "Tap any row below to inspect today's exact entries"
                    },
                    fontSize = 11.5.sp,
                    color = appColors.textSecondary
                )

                // Non-cash reference pills (tappable too!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.infoTint,
                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onInspectCategory(GallaCategory.UPI_SALES) }
                            .testTag("galla_row_UPI_SALES")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (isBn) "UPI বিক্রি" else "UPI Sales",
                                    fontSize = 10.5.sp,
                                    color = appColors.infoAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "₹${formatGallaAmount(summary.upiSalesTotal)}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = appColors.textPrimary
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onInspectCategory(GallaCategory.CREDIT_SALES) }
                            .testTag("galla_row_CREDIT_SALES")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (isBn) "বাকি (খাতা)" else "Credit Sales",
                                    fontSize = 10.5.sp,
                                    color = appColors.textSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "₹${formatGallaAmount(summary.creditSalesTotal)}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = appColors.textPrimary
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = appColors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Carryover Opening Float (auto-filled silently; optional edit toggle)
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "আগের দিনের রাখা খুচরো (ওপেনিং)" else "Carried Over Opening Cash",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = if (isBn) "আগের ক্লোজিং থেকে স্বয়ংক্রিয়ভাবে নেওয়া" else "Auto-carried from previous closing",
                            fontSize = 11.sp,
                            color = appColors.textSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "₹${formatGallaAmount(summary.openingFloat)}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.5.sp,
                            color = appColors.textPrimary
                        )
                        IconButton(
                            onClick = { showEditOpeningFloat = !showEditOpeningFloat },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("galla_edit_opening_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = if (isBn) "ওপেনিং বদলান" else "Edit opening float",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showEditOpeningFloat) {
                    OutlinedTextField(
                        value = openingFloatOverrideText,
                        onValueChange = onOpeningFloatTextChange,
                        label = { Text(if (isBn) "আজকের শুরুর খুচরো (₹)" else "Override Starting Cash (₹)") },
                        placeholder = { Text(formatGallaAmount(summary.openingFloat)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("galla_opening_float_input")
                    )
                }
            }
        }

        // Cash In (+) Section
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isBn) "ড্রয়ারে টাকা এসেছে (+)" else "Cash Added to Drawer (+)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = appColors.successGreen
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.CASH_SALES,
                    amount = summary.cashSalesTotal,
                    count = summary.itemsFor(GallaCategory.CASH_SALES).size,
                    isPositive = true,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_SALES) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.KHATA_CASH,
                    amount = summary.khataCashCollected,
                    count = summary.itemsFor(GallaCategory.KHATA_CASH).size,
                    isPositive = true,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.KHATA_CASH) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.FLOAT_IN,
                    amount = summary.cashAddedTotal,
                    count = summary.itemsFor(GallaCategory.FLOAT_IN).size,
                    isPositive = true,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.FLOAT_IN) }
                )
            }
        }

        // Cash Out (-) Section
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "ড্রয়ার থেকে টাকা বেরিয়েছে (-)" else "Cash Taken Out of Drawer (−)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = appColors.dangerAccent
                    )
                    TextButton(
                        onClick = onOpenMovementsTab,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("galla_quick_add_movement_btn")
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "+ জমা / তোলা" else "+ Cash In/Out",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                GallaTappableLedgerRow(
                    category = GallaCategory.CASH_REFUNDS,
                    amount = summary.cashRefundsTotal,
                    count = summary.itemsFor(GallaCategory.CASH_REFUNDS).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_REFUNDS) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.CASH_EXPENSES,
                    amount = summary.cashExpensesTotal,
                    count = summary.itemsFor(GallaCategory.CASH_EXPENSES).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_EXPENSES) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.CASH_PURCHASES,
                    amount = summary.cashPurchasesTotal,
                    count = summary.itemsFor(GallaCategory.CASH_PURCHASES).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_PURCHASES) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.CASH_PAYROLL,
                    amount = summary.cashPayrollTotal,
                    count = summary.itemsFor(GallaCategory.CASH_PAYROLL).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_PAYROLL) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.CASH_DROPS,
                    amount = summary.cashDroppedTotal,
                    count = summary.itemsFor(GallaCategory.CASH_DROPS).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_DROPS) }
                )
            }
        }

        Button(
            onClick = onNextStep,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("galla_step1_next_btn")
        ) {
            Text(
                text = if (isBn) "পরের ধাপ: ড্রয়ারের টাকা গুনুন" else "Next: Count Drawer Cash",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun GallaTappableLedgerRow(
    category: GallaCategory,
    amount: Double,
    count: Int,
    isPositive: Boolean,
    isBn: Boolean,
    onClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val amountColor = when {
        amount <= 0.005 -> appColors.textMuted
        isPositive -> appColors.successGreen
        else -> appColors.dangerAccent
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = appColors.elevatedSurface,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("galla_row_${category.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = gallaCategoryLabel(category, isBn),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = appColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (count > 0) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = appColors.subtleSurface
                    ) {
                        Text(
                            text = "$count",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${if (amount <= 0.005) "" else if (isPositive) "+" else "-"}₹${formatGallaAmount(amount)}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = amountColor
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = appColors.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Step 2: Count Drawer Cash — Seamless toggle between Direct Total Entry and Note-by-Note Counter,
 * paired with a live color-coded Reconciliation Verdict Banner.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaCountCashStepPane(
    entryMode: GallaCashEntryMode,
    directTotalText: String,
    denomCounts: SnapshotStateMap<Int, Int>,
    coinsText: String,
    expectedCash: Double,
    countedCash: Double,
    variance: Double,
    varianceStatus: GallaVarianceStatus,
    isBn: Boolean,
    onEntryModeChange: (GallaCashEntryMode) -> Unit,
    onDirectTotalChange: (String) -> Unit,
    onCoinsChange: (String) -> Unit,
    onBackToReview: () -> Unit,
    onNextStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sticky Live Reconciliation Verdict Banner
        GallaVarianceVerdictBanner(
            expectedCash = expectedCash,
            countedCash = countedCash,
            variance = variance,
            varianceStatus = varianceStatus,
            isBn = isBn,
            onInspectEntriesClick = if (varianceStatus != GallaVarianceStatus.MATCHED && countedCash > 0.0) {
                onBackToReview
            } else null
        )

        // Segmented Mode Toggle: Quick Total vs Count Notes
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
                            .clickable { onEntryModeChange(mode) }
                            .testTag("galla_mode_${mode.name}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(
                                text = label,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else appColors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (entryMode == GallaCashEntryMode.DIRECT_TOTAL) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                border = BorderStroke(1.dp, appColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isBn) "ড্রয়ারে গোনা মোট নগদ টাকা লিখুন" else "Enter Total Cash Counted in Drawer",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = appColors.textPrimary
                    )
                    OutlinedTextField(
                        value = directTotalText,
                        onValueChange = onDirectTotalChange,
                        label = { Text(if (isBn) "গোনা নগদ টাকা (₹)" else "Counted Cash Amount (₹)") },
                        placeholder = { Text(formatGallaAmount(expectedCash.coerceAtLeast(0.0))) },
                        leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("galla_direct_total_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (expectedCash > 0.005) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightGreenTint,
                                border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onDirectTotalChange(formatGallaAmount(expectedCash)) }
                                    .testTag("galla_match_expected_chip")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        text = if (isBn) {
                                            "প্রত্যাশিত টাকা বসান (₹${formatGallaAmount(expectedCash)})"
                                        } else {
                                            "Match Expected (₹${formatGallaAmount(expectedCash)})"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.successGreen
                                    )
                                }
                            }
                        }
                        listOf(100, 500).forEach { addAmt ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.subtleSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        val curr = directTotalText.toDoubleOrNull() ?: 0.0
                                        onDirectTotalChange(formatGallaAmount(curr + addAmt))
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        text = "+₹$addAmt",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                        }
                        if (directTotalText.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightRedTint,
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onDirectTotalChange("") }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        text = if (isBn) "মুছুন" else "Clear",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            GallaDenominationGridCard(
                denomCounts = denomCounts,
                coinsText = coinsText,
                isBn = isBn,
                onCoinsChange = onCoinsChange
            )
        }

        // Step Navigation
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onBackToReview,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(0.42f)
                    .heightIn(min = 50.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (isBn) "পেছনে" else "Back", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onNextStep,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(0.58f)
                    .heightIn(min = 50.dp)
                    .testTag("galla_step2_next_btn")
            ) {
                Text(
                    text = if (isBn) "পরের ধাপ: বন্ধ করুন" else "Next: Handover & Close",
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaDenominationGridCard(
    denomCounts: SnapshotStateMap<Int, Int>,
    coinsText: String,
    isBn: Boolean,
    onCoinsChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    var editingDenom by remember { mutableStateOf<Int?>(null) }

    if (editingDenom != null) {
        val denom = editingDenom!!
        GallaDenominationManualEntryDialog(
            denom = denom,
            currentCount = denomCounts[denom] ?: 0,
            isBn = isBn,
            onApply = { newCount ->
                if (newCount <= 0) {
                    denomCounts.remove(denom)
                } else {
                    denomCounts[denom] = newCount
                }
                editingDenom = null
            },
            onDismiss = { editingDenom = null }
        )
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = modifier.fillMaxWidth()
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "নোট ও কয়েন সংখ্যা লিখুন" else "Count Notes & Coins",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = if (isBn) "মাঝের সংখ্যায় ট্যাপ করে কীবোর্ডে লিখুন" else "Tap the middle number to type with keyboard",
                        fontSize = 11.sp,
                        color = appColors.textSecondary
                    )
                }
                TextButton(
                    onClick = {
                        denomCounts.clear()
                        onCoinsChange("")
                    }
                ) {
                    Text(if (isBn) "সব শূন্য করুন" else "Reset All", fontSize = 12.sp)
                }
            }

            GallaDenominationCount.INDIA_DENOMINATIONS.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { denom ->
                        val count = denomCounts[denom] ?: 0
                        val lineTotal = count * denom
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (count > 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            else appColors.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (count > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else appColors.cardBorder
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "₹$denom",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp,
                                        color = appColors.textPrimary
                                    )
                                    Text(
                                        text = "₹$lineTotal",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        color = if (count > 0) MaterialTheme.colorScheme.primary else appColors.textMuted
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            val next = (count - 1).coerceAtLeast(0)
                                            if (next == 0) denomCounts.remove(denom) else denomCounts[denom] = next
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("galla_denom_minus_$denom")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Remove,
                                            contentDescription = "Decrease ₹$denom",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (count > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                            else appColors.cardBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .widthIn(min = 44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { editingDenom = denom }
                                            .testTag("galla_denom_edit_$denom")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = count.toString(),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.sp,
                                                textAlign = TextAlign.Center,
                                                color = appColors.textPrimary,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { denomCounts[denom] = count + 1 },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("galla_denom_plus_$denom")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "Increase ₹$denom",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            OutlinedTextField(
                value = coinsText,
                onValueChange = onCoinsChange,
                label = { Text(if (isBn) "খুচরো কয়েন (₹)" else "Loose Coins Total (₹)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("galla_coins_input")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaDenominationManualEntryDialog(
    denom: Int,
    currentCount: Int,
    isBn: Boolean,
    onApply: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val initialText = if (currentCount > 0) currentCount.toString() else ""
    var countField by remember(denom) {
        mutableStateOf(
            TextFieldValue(
                text = initialText,
                selection = TextRange(0, initialText.length)
            )
        )
    }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(denom) {
        delay(80)
        runCatching { focusRequester.requestFocus() }
        keyboardController?.show()
    }

    val parsedCount = countField.text.trim().toIntOrNull()?.coerceIn(0, 99999) ?: 0
    val lineTotal = parsedCount * denom

    fun applyAndClose() {
        onApply(parsedCount)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isBn) "₹$denom নোটের সংখ্যা" else "₹$denom Note Count",
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isBn) "মোট মূল্য: ₹$lineTotal" else "Line total: ₹$lineTotal",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = countField,
                    onValueChange = { next ->
                        val digits = next.text.filter { it.isDigit() }.take(5)
                        countField = next.copy(
                            text = digits,
                            selection = TextRange(digits.length)
                        )
                    },
                    label = { Text(if (isBn) "নোটের সংখ্যা লিখুন" else "Number of ₹$denom notes") },
                    placeholder = { Text("0") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { applyAndClose() }),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("galla_manual_denom_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5, 10, 50).forEach { delta ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val updated = (parsedCount + delta).coerceAtMost(99999).toString()
                                    countField = TextFieldValue(
                                        text = updated,
                                        selection = TextRange(updated.length)
                                    )
                                }
                                .testTag("galla_manual_denom_plus_$delta")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "+$delta",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightRedTint,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                countField = TextFieldValue(text = "", selection = TextRange(0))
                            }
                            .testTag("galla_manual_denom_clear")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (isBn) "শূন্য (0)" else "Clear (0)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = appColors.dangerAccent
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = { applyAndClose() },
                modifier = Modifier.testTag("galla_manual_denom_apply_btn")
            ) {
                Text(if (isBn) "বসান" else "Apply", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun GallaVarianceVerdictBanner(
    expectedCash: Double,
    countedCash: Double,
    variance: Double,
    varianceStatus: GallaVarianceStatus,
    isBn: Boolean,
    onInspectEntriesClick: (() -> Unit)? = null
) {
    val appColors = MaterialTheme.appColors
    val (bg, accent, icon, statusTitle) = when (varianceStatus) {
        GallaVarianceStatus.MATCHED -> Quadruple(
            appColors.lightGreenTint,
            appColors.successGreen,
            Icons.Default.CheckCircle,
            if (isBn) "সঠিক মিলেছে (Balanced)" else "Balanced & Matched"
        )
        GallaVarianceStatus.EXCESS -> Quadruple(
            appColors.infoTint,
            appColors.infoAccent,
            Icons.Default.Warning,
            if (isBn) "ড্রয়ারে ₹${formatGallaAmount(abs(variance))} বেশি" else "Excess by +₹${formatGallaAmount(abs(variance))}"
        )
        GallaVarianceStatus.SHORTAGE -> Quadruple(
            appColors.lightRedTint,
            appColors.dangerAccent,
            Icons.Default.Warning,
            if (isBn) "ড্রয়ারে ₹${formatGallaAmount(abs(variance))} ঘাটতি" else "Short by −₹${formatGallaAmount(abs(variance))}"
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("galla_variance_banner")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = statusTitle,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.5.sp,
                        color = accent
                    )
                }
                if (onInspectEntriesClick != null) {
                    Text(
                        text = if (isBn) "হিসাব যাচাই ›" else "Check Entries ›",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onInspectEntriesClick)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${if (isBn) "প্রত্যাশিত:" else "Expected:"} ₹${formatGallaAmount(expectedCash)}",
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )
                Text(
                    text = "${if (isBn) "গোনা নগদ:" else "Counted:"} ₹${formatGallaAmount(countedCash)}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/**
 * Step 3: Handover & Close — Split tomorrow's retained float vs owner take-home/bank deposit,
 * add optional remark, close today's register, and immediately Print or Share the Z-Report.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaHandoverCloseStepPane(
    expectedCash: Double,
    countedCash: Double,
    variance: Double,
    varianceStatus: GallaVarianceStatus,
    retainedFloatText: String,
    resolvedRetainedFloat: Double,
    resolvedHandedOver: Double,
    closingNotes: String,
    isSavingClosing: Boolean,
    isPrintingZReport: Boolean,
    lastSavedClosing: CashRegisterClosing?,
    isBn: Boolean,
    onRetainedFloatChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onBackToCount: () -> Unit,
    onCloseRegister: () -> Unit,
    onPrintReport: () -> Unit,
    onShareReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GallaVarianceVerdictBanner(
            expectedCash = expectedCash,
            countedCash = countedCash,
            variance = variance,
            varianceStatus = varianceStatus,
            isBn = isBn
        )

        // Split Card: Keep for Tomorrow vs Handover / Bank
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isBn) "গোনা টাকা ভাগ করুন (₹${formatGallaAmount(countedCash)})" else "Split Counted Cash (₹${formatGallaAmount(countedCash)})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = appColors.textPrimary
                )

                OutlinedTextField(
                    value = retainedFloatText,
                    onValueChange = onRetainedFloatChange,
                    label = { Text(if (isBn) "কালকের জন্য ড্রয়ারে রাখা খুচরো (₹)" else "Keep in Drawer for Tomorrow (₹)") },
                    placeholder = { Text("0") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_retained_float_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 500, 1000, 2000).forEach { preset ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.subtleSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onRetainedFloatChange(preset.toString()) }
                        ) {
                            Text(
                                text = "₹$preset",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    if (countedCash > 0.005) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.subtleSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onRetainedFloatChange(formatGallaAmount(countedCash)) }
                        ) {
                            Text(
                                text = if (isBn) "সব রাখুন" else "Keep All",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = appColors.divider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (isBn) "ড্রয়ারে থাকছে" else "Tomorrow's Float",
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = "₹${formatGallaAmount(resolvedRetainedFloat)}",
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
                                text = if (isBn) "মালিক / ব্যাংক জমা" else "Owner / Bank",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "₹${formatGallaAmount(resolvedHandedOver)}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = closingNotes,
                    onValueChange = onNotesChange,
                    label = { Text(if (isBn) "ক্লোজিং নোট (ঐচ্ছিক)" else "Closing Note (Optional)") },
                    placeholder = { Text(if (isBn) "যেমন: খুচরো ঘাটতি বা ব্যাংক জমা" else "e.g., All balanced or banked cash") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_closing_notes_input")
                )
            }
        }

        // Primary Action: Close Today's Galla
        Button(
            onClick = onCloseRegister,
            enabled = !isSavingClosing,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("galla_close_register_btn")
        ) {
            if (isSavingClosing) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = if (isBn) "আজকের গাল্লা বন্ধ ও সংরক্ষণ করুন" else "Close & Save Today's Galla",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }

        // Print & Share Z-Report Row + Back button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onBackToCount,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            OutlinedButton(
                onClick = onPrintReport,
                enabled = !isPrintingZReport,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("galla_print_zreport_btn")
            ) {
                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (isBn) "প্রিন্ট Z-রিপোর্ট" else "Print Z-Report", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onShareReport,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("galla_share_zreport_btn")
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (isBn) "WhatsApp / শেয়ার" else "Share Report", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (lastSavedClosing != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = appColors.lightGreenTint,
                border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = appColors.successGreen, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (isBn) {
                            "শেষ ক্লোজিং সংরক্ষিত হয়েছে — গোনা নগদ ₹${formatGallaAmount(lastSavedClosing.countedCash)}"
                        } else {
                            "Latest closing saved — Counted ₹${formatGallaAmount(lastSavedClosing.countedCash)}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.successGreen
                    )
                }
            }
        }
    }
}
