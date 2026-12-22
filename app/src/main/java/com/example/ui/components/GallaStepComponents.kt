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
import androidx.compose.material.icons.filled.Schedule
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
import com.example.util.ClosingAllocationValidation
import com.example.util.GallaCashEntryMode
import com.example.util.GallaCategory
import com.example.util.GallaDenominationCount
import com.example.util.GallaLedgerSummary
import com.example.util.GallaVarianceStatus
import com.example.util.VarianceReason
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    modifier: Modifier = Modifier,
    onAddCustomerCreditClick: (() -> Unit)? = null
) {
    val appColors = MaterialTheme.appColors
    var showEditOpeningFloat by remember { mutableStateOf(false) }
    val shiftFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val shiftStartLabel = remember(summary.shiftWindowStartMs) {
        shiftFmt.format(Date(summary.shiftWindowStartMs))
    }
    val showSettledBadge = !summary.hasUnclosedActivity && summary.todayClosingsCount > 0

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Expected Cash Card with Clear Shift Window & Visual Formula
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Shift Time Range Strip (Always visible so the user knows exact window counted)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_shift_window_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = appColors.warningAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "হিসাব: $shiftStartLabel → এখন"
                                } else {
                                    "Shift: $shiftStartLabel → Now"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = appColors.lightGreenTint
                        ) {
                            Text(
                                text = if (summary.isContinuousFromPreviousClosing) {
                                    if (isBn) "ধারাবাহিক" else "Continuous"
                                } else {
                                    if (isBn) "প্রথম শিফট" else "First Shift"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.successGreen,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "ড্রয়ারে থাকার কথা (প্রত্যাশিত)" else "Should Be in Drawer (Expected)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.warningAccent
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (showSettledBadge) appColors.lightGreenTint else MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = if (showSettledBadge) {
                                if (isBn) "বন্ধ হয়েছে ✓" else "Settled ✓"
                            } else {
                                if (isBn) "চলতি • ${summary.billsCount} বিল" else "Active • ${summary.billsCount} bills"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (showSettledBadge) appColors.successGreen else appColors.textPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = "₹${formatGallaAmount(summary.expectedCash)}",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (summary.isExpectedCashNegative) appColors.dangerAccent else appColors.textPrimary
                )

                if (summary.isExpectedCashNegative) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightRedTint,
                        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("galla_negative_cash_warning")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "নগদ বেরোনো টাকা হাতের ক্যাশের চেয়ে বেশি — এন্ট্রিগুলো যাচাই করুন"
                                } else {
                                    "Cash out is more than cash available - check entries"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.dangerAccent
                            )
                        }
                    }
                }

                // Simple Visual Equation Strip: Opening + Cash In − Cash Out = Expected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_math_formula_strip"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Text(
                                text = if (isBn) "শুরুর খুচরো" else "Opening",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "₹${formatGallaAmount(summary.openingFloat)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGreenTint,
                        border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.3f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Text(
                                text = if (isBn) "+ নগদ এসেছে" else "+ Cash In",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.successGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "+₹${formatGallaAmount(summary.totalCashIn)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.successGreen,
                                maxLines = 1
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightRedTint,
                        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.3f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Text(
                                text = if (isBn) "− নগদ গেছে" else "− Cash Out",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.dangerAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "−₹${formatGallaAmount(summary.totalCashOut)}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.dangerAccent,
                                maxLines = 1
                            )
                        }
                    }
                }

                Text(
                    text = if (isBn) {
                        "সূত্র: শুরুর খুচরো (₹${formatGallaAmount(summary.openingFloat)}) + নগদ এসেছে (₹${formatGallaAmount(summary.totalCashIn)}) − নগদ গেছে (₹${formatGallaAmount(summary.totalCashOut)}) = ₹${formatGallaAmount(summary.expectedCash)}"
                    } else {
                        "Formula: Opening (₹${formatGallaAmount(summary.openingFloat)}) + Cash In (₹${formatGallaAmount(summary.totalCashIn)}) − Cash Out (₹${formatGallaAmount(summary.totalCashOut)}) = ₹${formatGallaAmount(summary.expectedCash)}"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = appColors.textSecondary
                )

                // Not in Drawer (Info Only) reference pills
                Text(
                    text = if (isBn) "ড্রয়ারের বাইরে (শুধু তথ্যের জন্য, হিসাবে যোগ নয়):" else "Not in Drawer (Info Only — never in drawer total):",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.textMuted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GallaInfoReferencePill(
                        label = if (isBn) "UPI বিক্রি" else "UPI Sales",
                        amount = summary.upiSalesTotal,
                        accent = appColors.infoAccent,
                        bg = appColors.infoTint,
                        border = appColors.infoAccent.copy(alpha = 0.35f),
                        testTag = "galla_row_UPI_SALES",
                        onClick = { onInspectCategory(GallaCategory.UPI_SALES) },
                        modifier = Modifier.weight(1f)
                    )
                    GallaInfoReferencePill(
                        label = if (isBn) "বাকি (খাতা)" else "Credit Sales",
                        amount = summary.creditSalesTotal,
                        accent = appColors.textSecondary,
                        bg = MaterialTheme.colorScheme.surface,
                        border = appColors.cardBorder,
                        testTag = "galla_row_CREDIT_SALES",
                        onClick = { onInspectCategory(GallaCategory.CREDIT_SALES) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GallaInfoReferencePill(
                        label = if (isBn) "সাপ্লায়ার UPI/ব্যাংক" else "Supplier UPI/Bank",
                        amount = summary.upiPurchasesTotal,
                        accent = appColors.infoAccent,
                        bg = MaterialTheme.colorScheme.surface,
                        border = appColors.cardBorder,
                        testTag = "galla_row_UPI_PURCHASES",
                        onClick = { onInspectCategory(GallaCategory.UPI_PURCHASES) },
                        modifier = Modifier.weight(1f)
                    )
                    GallaInfoReferencePill(
                        label = if (isBn) "খরচ UPI/ব্যাংক" else "Expenses UPI/Bank",
                        amount = summary.upiExpensesTotal,
                        accent = appColors.textSecondary,
                        bg = MaterialTheme.colorScheme.surface,
                        border = appColors.cardBorder,
                        testTag = "galla_row_UPI_EXPENSES",
                        onClick = { onInspectCategory(GallaCategory.UPI_EXPENSES) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Credit Given Today summary (Credit Sales + Manual Goods Credit + Udhar Cash Given)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_review_credit_given_today_card")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "আজ মোট বাকি (Credit Given Today)" else "Credit Given Today",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "মাল বাকি ড্রয়ারে যোগ/বিয়োগ হয় না; নগদ ধার ড্রয়ার কমায়"
                                    } else {
                                        "Goods credit never alters Drawer cash; Cash Udhar reduces Drawer"
                                    },
                                    fontSize = 10.sp,
                                    color = appColors.textSecondary
                                )
                            }
                            Text(
                                text = "₹${formatGallaAmount(summary.creditGivenTodayTotal)}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.infoAccent
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GallaInfoReferencePill(
                                label = if (isBn) "মাল বাকি (খাতা)" else "Goods Credit",
                                amount = summary.manualCreditGoodsTotal,
                                accent = appColors.infoAccent,
                                bg = appColors.infoTint,
                                border = appColors.infoAccent.copy(alpha = 0.35f),
                                testTag = "galla_row_MANUAL_CREDIT_GOODS",
                                onClick = { onInspectCategory(GallaCategory.MANUAL_CREDIT_GOODS) },
                                modifier = Modifier.weight(1f)
                            )
                            GallaInfoReferencePill(
                                label = if (isBn) "নগদ ধার (−ড্রয়ার)" else "Cash Udhar",
                                amount = summary.udharGivenTotal,
                                accent = appColors.dangerAccent,
                                bg = appColors.lightRedTint,
                                border = appColors.dangerAccent.copy(alpha = 0.3f),
                                testTag = "galla_row_CREDIT_UDHAR_SUMMARY",
                                onClick = { onInspectCategory(GallaCategory.UDHAR_GIVEN) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (onAddCustomerCreditClick != null) {
                            OutlinedButton(
                                onClick = onAddCustomerCreditClick,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("galla_review_add_customer_credit_btn")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "কাস্টমার খাতায় বাকি যোগ করুন (গাল্লাসহ)" else "Add Customer Credit (Khata + Galla)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Carryover Opening Float (counted cash from last closing; optional edit toggle)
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
                            text = if (isBn) "শুরুর ক্যাশ (আগের ক্লোজিং)" else "Opening Cash",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = if (isBn) "আগের ক্লোজিং থেকে ড্রয়ারে রাখা খুচরো" else "Kept in drawer from last closing",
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
                        label = { Text(if (isBn) "আজকের শুরুর ক্যাশ (₹)" else "Override Starting Cash (₹)") },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "ড্রয়ারে নগদ এসেছে (+)" else "Cash In (+)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = appColors.successGreen
                    )
                    Text(
                        text = "+₹${formatGallaAmount(summary.totalCashIn)}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        color = appColors.successGreen
                    )
                }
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
                    category = GallaCategory.CUSTOMER_ADVANCE,
                    amount = summary.customerAdvanceCashTotal,
                    count = summary.itemsFor(GallaCategory.CUSTOMER_ADVANCE).size,
                    isPositive = true,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CUSTOMER_ADVANCE) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.FLOAT_IN,
                    amount = summary.cashAddedTotal,
                    count = summary.itemsFor(GallaCategory.FLOAT_IN).size,
                    isPositive = true,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.FLOAT_IN) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.SUPPLIER_REFUND,
                    amount = summary.supplierRefundCashTotal,
                    count = summary.itemsFor(GallaCategory.SUPPLIER_REFUND).size,
                    isPositive = true,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.SUPPLIER_REFUND) }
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "ড্রয়ার থেকে নগদ গেছে (−)" else "Cash Out (−)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = appColors.dangerAccent
                        )
                        Text(
                            text = "−₹${formatGallaAmount(summary.totalCashOut)}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = appColors.dangerAccent
                        )
                    }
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
                    category = GallaCategory.CASH_PURCHASES,
                    amount = summary.cashPurchasesTotal,
                    count = summary.itemsFor(GallaCategory.CASH_PURCHASES).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_PURCHASES) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.CASH_REFUNDS,
                    amount = summary.cashRefundsTotal,
                    count = summary.itemsFor(GallaCategory.CASH_REFUNDS).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.CASH_REFUNDS) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.UDHAR_GIVEN,
                    amount = summary.udharGivenTotal,
                    count = summary.itemsFor(GallaCategory.UDHAR_GIVEN).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.UDHAR_GIVEN) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.ADVANCE_RETURNED,
                    amount = summary.advanceReturnedTotal,
                    count = summary.itemsFor(GallaCategory.ADVANCE_RETURNED).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.ADVANCE_RETURNED) }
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
                    category = GallaCategory.PERSONAL_WITHDRAWAL,
                    amount = summary.personalWithdrawalTotal,
                    count = summary.itemsFor(GallaCategory.PERSONAL_WITHDRAWAL).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.PERSONAL_WITHDRAWAL) }
                )
                GallaTappableLedgerRow(
                    category = GallaCategory.BANK_DEPOSIT,
                    amount = summary.bankDepositTotal,
                    count = summary.itemsFor(GallaCategory.BANK_DEPOSIT).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.BANK_DEPOSIT) }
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
                    category = GallaCategory.SHOP2_CASH_OUT,
                    amount = summary.shop2CashOutTotal,
                    count = summary.itemsFor(GallaCategory.SHOP2_CASH_OUT).size,
                    isPositive = false,
                    isBn = isBn,
                    onClick = { onInspectCategory(GallaCategory.SHOP2_CASH_OUT) }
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
private fun GallaInfoReferencePill(
    label: String,
    amount: Double,
    accent: Color,
    bg: Color,
    border: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "₹${formatGallaAmount(amount)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = appColors.textPrimary
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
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
    hasEnteredCountedCash: Boolean,
    variance: Double,
    varianceStatus: GallaVarianceStatus,
    isBn: Boolean,
    onEntryModeChange: (GallaCashEntryMode) -> Unit,
    onDirectTotalChange: (String) -> Unit,
    onCoinsChange: (String) -> Unit,
    onDenomInteracted: (Boolean) -> Unit = {},
    onBackToReview: () -> Unit,
    onNextStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sticky Live Reconciliation Verdict Banner (neutral until user enters counted cash)
        GallaVarianceVerdictBanner(
            expectedCash = expectedCash,
            countedCash = countedCash,
            variance = variance,
            varianceStatus = varianceStatus,
            isBn = isBn,
            hasEnteredCountedCash = hasEnteredCountedCash,
            onInspectEntriesClick = if (hasEnteredCountedCash && varianceStatus != GallaVarianceStatus.MATCHED && countedCash > 0.0) {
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
                onCoinsChange = onCoinsChange,
                onDenomInteracted = onDenomInteracted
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
    onDenomInteracted: (Boolean) -> Unit = {},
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
                onDenomInteracted(true)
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
                        onDenomInteracted(false)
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
                                            onDenomInteracted(true)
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
                                        onClick = {
                                            denomCounts[denom] = count + 1
                                            onDenomInteracted(true)
                                        },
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
    hasEnteredCountedCash: Boolean = true,
    explainedLabel: String? = null,
    onInspectEntriesClick: (() -> Unit)? = null
) {
    val appColors = MaterialTheme.appColors
    if (!hasEnteredCountedCash) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = appColors.elevatedSurface,
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("galla_variance_banner_neutral")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Payments,
                        contentDescription = null,
                        tint = appColors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "পার্থক্য দেখতে গোনা নগদ টাকা লিখুন"
                        } else {
                            "Enter counted cash to see difference"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = appColors.textPrimary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${if (isBn) "থাকার কথা:" else "Should Be:"} ₹${formatGallaAmount(expectedCash)}",
                        fontSize = 12.sp,
                        color = appColors.textSecondary
                    )
                    Text(
                        text = "${if (isBn) "হাতে গোনা:" else "Counted:"} —",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textMuted
                    )
                }
            }
        }
        return
    }

    val (bg, accent, icon, statusTitle) = if (!explainedLabel.isNullOrBlank()) {
        Quadruple(
            appColors.lightGreenTint,
            appColors.successGreen,
            Icons.Default.CheckCircle,
            explainedLabel
        )
    } else {
        when (varianceStatus) {
            GallaVarianceStatus.MATCHED -> Quadruple(
                appColors.lightGreenTint,
                appColors.successGreen,
                Icons.Default.CheckCircle,
                if (isBn) "হিসাব মিলেছে (Difference ₹0)" else "Balanced & Matched (₹0)"
            )
            GallaVarianceStatus.EXCESS -> Quadruple(
                appColors.lightGoldTint,
                appColors.warningAccent,
                Icons.Default.Warning,
                if (isBn) "বেশি আছে: +₹${formatGallaAmount(abs(variance))}" else "Extra Cash: +₹${formatGallaAmount(abs(variance))}"
            )
            GallaVarianceStatus.SHORTAGE -> Quadruple(
                appColors.lightRedTint,
                appColors.dangerAccent,
                Icons.Default.Warning,
                if (isBn) "কম আছে (Short): −₹${formatGallaAmount(abs(variance))}" else "Cash Short: −₹${formatGallaAmount(abs(variance))}"
            )
        }
    }
    val diffText = when {
        abs(variance) <= 0.50 -> "₹0"
        variance > 0 -> "+₹${formatGallaAmount(abs(variance))}"
        else -> "−₹${formatGallaAmount(abs(variance))}"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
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
                    text = "${if (isBn) "থাকার কথা:" else "Should Be:"} ₹${formatGallaAmount(expectedCash)}",
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )
                Text(
                    text = "${if (isBn) "হাতে গোনা:" else "Counted:"} ₹${formatGallaAmount(countedCash)}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
            }
            Text(
                text = if (isBn) {
                    "পার্থক্য (গোনা − থাকার কথা): $diffText"
                } else {
                    "Difference (Counted − Should Be): $diffText"
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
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
    hasEnteredCountedCash: Boolean,
    variance: Double,
    varianceStatus: GallaVarianceStatus,
    retainedFloatText: String,
    moveToReserveText: String,
    handToOwnerText: String,
    retainedCappedWarning: Boolean,
    allocation: ClosingAllocationValidation,
    selectedVarianceReason: VarianceReason?,
    closingNotes: String,
    isSavingClosing: Boolean,
    isPrintingZReport: Boolean,
    lastSavedClosing: CashRegisterClosing?,
    isBn: Boolean,
    onRetainedFloatChange: (String) -> Unit,
    onMoveToReserveChange: (String) -> Unit,
    onHandToOwnerChange: (String) -> Unit,
    onFillRemainingToReserve: () -> Unit,
    onFillRemainingToOwner: () -> Unit,
    onSelectVarianceReason: (VarianceReason) -> Unit,
    onNotesChange: (String) -> Unit,
    onBackToCount: () -> Unit,
    onCloseRegister: () -> Unit,
    onPrintReport: () -> Unit,
    onShareReport: () -> Unit,
    modifier: Modifier = Modifier,
    creditGivenTodayTotal: Double = 0.0,
    creditSalesTotal: Double = 0.0,
    manualCreditGoodsTotal: Double = 0.0,
    udharGivenTotal: Double = 0.0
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
            isBn = isBn,
            hasEnteredCountedCash = hasEnteredCountedCash
        )

        // Split Card: Keep in Drawer + Move to Reserve + Hand to Owner = Counted Cash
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) {
                            "গোনা টাকা ভাগ করুন (₹${formatGallaAmount(countedCash)})"
                        } else {
                            "Split Counted Cash (₹${formatGallaAmount(countedCash)})"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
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
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (allocation.isBalanced) appColors.successGreen else appColors.dangerAccent,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("galla_allocation_remaining_badge")
                        )
                    }
                }

                // 1. Keep in Drawer for tomorrow
                OutlinedTextField(
                    value = retainedFloatText,
                    onValueChange = onRetainedFloatChange,
                    label = {
                        Text(
                            if (isBn) "কালকের জন্য ড্রয়ারে রাখুন (₹)"
                            else "Keep in Drawer for Tomorrow (₹)"
                        )
                    },
                    placeholder = { Text("0") },
                    supportingText = if (retainedCappedWarning) {
                        {
                            Text(
                                text = if (isBn) {
                                    "গোনা নগদ (₹${formatGallaAmount(countedCash)})-এর বেশি রাখা যাবে না"
                                } else {
                                    "Cannot exceed counted cash (₹${formatGallaAmount(countedCash)})"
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
                                text = if (isBn) "সব ড্রয়ারে" else "Keep All",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // 2. Move to Reserve & 3. Hand to Owner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = moveToReserveText,
                        onValueChange = onMoveToReserveChange,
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
                            .testTag("galla_move_to_reserve_input")
                    )
                    OutlinedTextField(
                        value = handToOwnerText,
                        onValueChange = onHandToOwnerChange,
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
                            .testTag("galla_hand_to_owner_input")
                    )
                }

                // One-tap remaining fill helpers when remaining != 0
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
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onFillRemainingToReserve)
                                .testTag("galla_fill_remaining_reserve_btn")
                        ) {
                            Text(
                                text = if (isBn) {
                                    "বাকি ₹${formatGallaAmount(allocation.remainingUnallocated)} → রিজার্ভ"
                                } else {
                                    "Rest ₹${formatGallaAmount(allocation.remainingUnallocated)} → Reserve"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.successGreen,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onFillRemainingToOwner)
                                .testTag("galla_fill_remaining_owner_btn")
                        ) {
                            Text(
                                text = if (isBn) {
                                    "বাকি ₹${formatGallaAmount(allocation.remainingUnallocated)} → মালিক"
                                } else {
                                    "Rest ₹${formatGallaAmount(allocation.remainingUnallocated)} → Owner"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = appColors.divider)

                // Summary Strip of Keep / Reserve / Owner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = if (isBn) "ড্রয়ার" else "Keep",
                                fontSize = 10.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = "₹${formatGallaAmount(allocation.keepInDrawer)}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.textPrimary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGreenTint,
                        border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.35f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = if (isBn) "রিজার্ভ" else "Reserve",
                                fontSize = 10.sp,
                                color = appColors.successGreen
                            )
                            Text(
                                text = "₹${formatGallaAmount(allocation.moveToReserve)}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = appColors.successGreen
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = if (isBn) "মালিক" else "Owner",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "₹${formatGallaAmount(allocation.handToOwner)}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Variance Reason Selector (required whenever Counted != Should Be)
                val isReasonRequired = hasEnteredCountedCash && allocation.requiresVarianceReason
                if (isReasonRequired) {
                    val availableReasons = VarianceReason.availableFor(variance)
                    HorizontalDivider(color = appColors.divider)
                    Text(
                        text = if (isBn) {
                            "হিসাবে পার্থক্যের কারণ * (আবশ্যিক)"
                        } else {
                            "Reason for Cash Difference * (Required)"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedVarianceReason == null || !allocation.isVarianceReasonProvided) {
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
                                    .clickable { onSelectVarianceReason(reason) }
                                    .testTag("galla_variance_reason_${reason.key}")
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

                    if (selectedVarianceReason != null && variance > 0.50) {
                        val isExplained = selectedVarianceReason.isExplainedAsCashIn
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isExplained) appColors.lightGreenTint else appColors.lightGoldTint,
                            border = BorderStroke(
                                1.dp,
                                if (isExplained) appColors.successGreen.copy(alpha = 0.4f) else appColors.accentGold.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val diffAmtText = formatGallaAmount(variance)
                            val helperText = when {
                                selectedVarianceReason == VarianceReason.OWNER_ADDED_CASH -> if (isBn) {
                                    "বন্ধ করার সময় এই শিফটে +₹$diffAmtText নগদ জমা (OWNER_ADDED) হিসেবে লেখা হবে এবং গাল্লার পার্থক্য ₹0 থাকবে।"
                                } else {
                                    "On Close, +₹$diffAmtText will be recorded as Cash In (OWNER_ADDED) in this shift and closing variance will be ₹0."
                                }
                                selectedVarianceReason == VarianceReason.BANK_WITHDRAWAL -> if (isBn) {
                                    "বন্ধ করার সময় ড্রয়ারে +₹$diffAmtText নগদ জমা ও UPI/ব্যাংক থেকে −₹$diffAmtText বাদ হবে এবং পার্থক্য ₹0 থাকবে।"
                                } else {
                                    "On Close, +₹$diffAmtText will be recorded as Cash In to Drawer and −₹$diffAmtText subtracted from Bank. Closing variance will be ₹0."
                                }
                                else -> if (isBn) {
                                    "হিসাবে আসল পার্থক্য (+₹$diffAmtText) এবং Net Var-এ দেখানো হবে।"
                                } else {
                                    "Will be saved as real variance (+₹$diffAmtText) in History and Net Var."
                                }
                            }
                            Text(
                                text = helperText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isExplained) appColors.successGreen else appColors.warningAccent,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = closingNotes,
                    onValueChange = onNotesChange,
                    label = {
                        Text(
                            if (isBn) "ক্লোজিং নোট (ঐচ্ছিক)" else "Closing Note (Optional)"
                        )
                    },
                    placeholder = {
                        Text(
                            if (isBn) "যেমন: খুচরো বা রিজার্ভ ট্রান্সফার"
                            else "e.g., Extra notes or shift remarks"
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_closing_notes_input")
                )
            }
        }

        // Closing Summary: Credit Given Today
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
            border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("galla_step3_credit_given_card")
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
                    Text(
                        text = if (isBn) "আজ মোট বাকি (Credit Given Today)" else "Credit Given Today",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = "₹${formatGallaAmount(creditGivenTodayTotal)}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = appColors.infoAccent
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.elevatedSurface,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                            Text(
                                text = if (isBn) "বাকি বিল" else "Credit Bills",
                                fontSize = 10.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "₹${formatGallaAmount(creditSalesTotal)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.infoTint,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                            Text(
                                text = if (isBn) "মাল বাকি" else "Goods Credit",
                                fontSize = 10.sp,
                                color = appColors.infoAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "₹${formatGallaAmount(manualCreditGoodsTotal)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.infoAccent
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.lightRedTint,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                            Text(
                                text = if (isBn) "নগদ ধার" else "Cash Udhar",
                                fontSize = 10.sp,
                                color = appColors.dangerAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "₹${formatGallaAmount(udharGivenTotal)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.dangerAccent
                            )
                        }
                    }
                }
            }
        }

        // Validation hint if blocked
        val canSubmitClose = hasEnteredCountedCash && allocation.canClose && !isSavingClosing
        if (hasEnteredCountedCash && !allocation.canClose) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = appColors.lightRedTint,
                border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("galla_close_blocked_banner")
            ) {
                Text(
                    text = when {
                        !allocation.isBalanced -> if (isBn) {
                            "রাখা + রিজার্ভ + মালিক অবশ্যই গোনা টাকা ₹${formatGallaAmount(countedCash)}-এর সমান হতে হবে (বাকি: ₹${formatGallaAmount(allocation.remainingUnallocated)})"
                        } else {
                            "Keep + Reserve + Owner must equal Counted ₹${formatGallaAmount(countedCash)} (Remaining: ₹${formatGallaAmount(allocation.remainingUnallocated)})"
                        }
                        else -> if (isBn) {
                            "বন্ধ করার আগে টাকার পার্থক্যের একটি কারণ নির্বাচন করুন"
                        } else {
                            "Select a reason above for the cash difference before closing"
                        }
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.dangerAccent,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Primary Action: Close Today's Galla (strictly blocked until balanced + reason)
        Button(
            onClick = onCloseRegister,
            enabled = canSubmitClose,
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
