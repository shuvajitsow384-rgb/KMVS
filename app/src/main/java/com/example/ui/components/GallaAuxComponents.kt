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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import com.example.util.BillDiscountCalculator
import com.example.util.GallaCashEntryMode
import com.example.util.GallaCategory
import com.example.util.GallaDenominationCount
import com.example.util.GallaDrilldownItem
import com.example.util.GallaHistoryDateFilter
import com.example.util.GallaRegisterCalculator
import com.example.util.GallaVarianceStatus
import com.example.data.model.Expense
import com.example.util.MissingGallaCreditCandidate
import com.example.util.OwnerPayoutCalculator
import com.example.util.PnlCalculations
import com.example.util.ReconcileGallaCreditChoice
import com.example.util.VarianceReason
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

internal fun formatGallaAmount(value: Double): String {
    val clean = BillDiscountCalculator.round2(value)
    return if (abs(clean - clean.toLong()) < 0.005) {
        clean.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", clean)
    }
}

internal fun gallaCategoryLabel(category: GallaCategory, isBn: Boolean): String = when (category) {
    GallaCategory.CASH_SALES -> if (isBn) "নগদ বিক্রি" else "Cash Sales"
    GallaCategory.KHATA_CASH -> if (isBn) "খাতা নগদ আদায়" else "Khata Cash Collected"
    GallaCategory.CUSTOMER_ADVANCE -> if (isBn) "কাস্টমার অগ্রিম জমা" else "Customer Advance"
    GallaCategory.FLOAT_IN -> if (isBn) "নগদ যোগ / ব্যাংক তোলা" else "Cash Added / Bank Withdrawal"
    GallaCategory.SUPPLIER_REFUND -> if (isBn) "সাপ্লায়ার রিফান্ড (নগদ)" else "Supplier Refund"
    GallaCategory.CASH_PURCHASES -> if (isBn) "সাপ্লায়ার পেমেন্ট (নগদ)" else "Supplier Payments (Cash)"
    GallaCategory.CASH_REFUNDS -> if (isBn) "কাস্টমার রিফান্ড (নগদ)" else "Customer Refunds"
    GallaCategory.UDHAR_GIVEN -> if (isBn) "নগদ ধার দেওয়া (উধার)" else "Udhar Given"
    GallaCategory.ADVANCE_RETURNED -> if (isBn) "অগ্রিম ফেরত (নগদ)" else "Advance Returned"
    GallaCategory.CASH_EXPENSES -> if (isBn) "দোকানের খরচ (নগদ)" else "Shop Expenses (Cash)"
    GallaCategory.PERSONAL_WITHDRAWAL -> if (isBn) "ব্যক্তিগত / ঘর খরচ তোলা" else "Personal Withdrawal"
    GallaCategory.BANK_DEPOSIT -> if (isBn) "ব্যাংকে জমা" else "Bank Deposit"
    GallaCategory.CASH_PAYROLL -> if (isBn) "কর্মী বেতন / অগ্রিম (নগদ)" else "Staff Salary / Advance"
    GallaCategory.UPI_SALES -> if (isBn) "UPI বিক্রি (ড্রয়ার নয়)" else "UPI Sales (Not in Drawer)"
    GallaCategory.CREDIT_SALES -> if (isBn) "বাকি / খাতা বিক্রি" else "Credit (Khata) Sales"
    GallaCategory.MANUAL_CREDIT_GOODS -> if (isBn) "বাকি দেওয়া (মাল / খাতা)" else "Goods Credit (Khata)"
    GallaCategory.UPI_PURCHASES -> if (isBn) "সাপ্লায়ার UPI / ব্যাংক" else "Supplier UPI / Bank"
    GallaCategory.UPI_EXPENSES -> if (isBn) "খরচ UPI / ব্যাংক" else "Expenses UPI / Bank"
    GallaCategory.SHOP2_CASH_OUT -> if (isBn) "দোকান ২ নগদ দেওয়া" else "Shop 2 Cash Given"
}

/**
 * Plain-language bilingual 3-step quick guide explaining Daily Galla in 10 seconds.
 */
@Composable
fun GallaQuickGuideDialog(
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .testTag("galla_quick_guide_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.HelpOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (isBn) "দৈনিক গাল্লা কীভাবে ব্যবহার করবেন" else "How Daily Galla Works",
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

                    GallaGuideStepCard(
                        stepNumber = "1",
                        title = if (isBn) "সহজ সূত্র ও ধারাবাহিক শিফট" else "Simple Formula & Continuous Shift",
                        body = if (isBn) {
                            "সূত্র: শুরুর খুচরো + নগদ এসেছে − নগদ বেরিয়েছে = ড্রয়ারে থাকার কথা। রাত ১২টার পর বন্ধ করলেও বা একদিন বাদ পড়লেও আগের ক্লোজিং থেকে সব নগদ বিল নিজে থেকেই ধরা থাকে।"
                        } else {
                            "Formula: Opening Chillar + Cash In − Cash Out = Should Be in Drawer. Even if you close past midnight or skip a day, every cash bill since your last closing stays included."
                        }
                    )
                    GallaGuideStepCard(
                        stepNumber = "2",
                        title = if (isBn) "মাঝপথে টাকা জমা বা তোলা" else "Mid-Day Cash In or Out",
                        body = if (isBn) {
                            "দিনের মাঝে মালিক ক্যাশ নিলে, সেফে রাখলে বা বাড়তি খুচরো দিলে 'ড্রয়ার লেনদেন' ট্যাবে লিখে দিন। যেকোনো হিসাবের লাইনে ট্যাপ করলে পুরো তালিকা দেখা যাবে।"
                        } else {
                            "If the owner withdraws cash, moves money to a safe, or adds extra change during the day, record it in Movements. Tap any ledger row to see the exact list of entries."
                        }
                    )
                    GallaGuideStepCard(
                        stepNumber = "3",
                        title = if (isBn) "গুনুন, ভাগ করুন ও পুরোনো হিসাব ঠিক করুন" else "Count, Split & Fix Past Closings",
                        body = if (isBn) {
                            "শেষে হাতে গোনা টাকা লিখুন বা নোট গুনুন, পরের শিফটের খুচরো ও মালিক/ব্যাংক জমা আলাদা করুন। পুরোনো কোনো ক্লোজিং ভুল থাকলে History থেকে 'Fix / Recalculate' দিয়ে ১ ট্যাপে ঠিক করতে পারবেন।"
                        } else {
                            "Count your drawer by total or notes, split Kept for Next Shift vs Owner/Bank cash, and save. If an older closing had a wrong window, tap Fix & Recalculate in History to repair it."
                        }
                    )

                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("galla_guide_got_it_btn")
                    ) {
                        Text(
                            text = if (isBn) "বুঝেছি, শুরু করুন" else "Got It",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GallaGuideStepCard(
    stepNumber: String,
    title: String,
    body: String
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stepNumber,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    color = appColors.textPrimary
                )
                Text(
                    text = body,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = appColors.textSecondary
                )
            }
        }
    }
}

/**
 * Interactive drill-down dialog showing exact timestamped entries behind any tapped ledger row.
 */
@Composable
fun GallaCategoryDrilldownDialog(
    category: GallaCategory,
    items: List<GallaDrilldownItem>,
    totalAmount: Double,
    isBn: Boolean,
    onLogMovementClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val isCashOutflow = category in setOf(
        GallaCategory.CASH_PURCHASES,
        GallaCategory.CASH_REFUNDS,
        GallaCategory.UDHAR_GIVEN,
        GallaCategory.ADVANCE_RETURNED,
        GallaCategory.CASH_EXPENSES,
        GallaCategory.PERSONAL_WITHDRAWAL,
        GallaCategory.BANK_DEPOSIT,
        GallaCategory.CASH_PAYROLL
    )
    val isNonCashInfo = category in setOf(
        GallaCategory.UPI_SALES,
        GallaCategory.CREDIT_SALES,
        GallaCategory.MANUAL_CREDIT_GOODS,
        GallaCategory.UPI_PURCHASES,
        GallaCategory.UPI_EXPENSES
    )
    val accentColor = when {
        isNonCashInfo -> appColors.infoAccent
        isCashOutflow -> appColors.dangerAccent
        else -> appColors.successGreen
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .heightIn(max = 620.dp)
                    .testTag("galla_drilldown_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = gallaCategoryLabel(category, isBn),
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "${items.size}টি এন্ট্রি • মোট ₹${formatGallaAmount(totalAmount)}"
                                } else {
                                    "${items.size} entries • Total ₹${formatGallaAmount(totalAmount)}"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accentColor
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("galla_drilldown_close_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    if (items.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ReceiptLong,
                                    contentDescription = null,
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = if (isBn) {
                                        "আজ এই বিভাগে কোনো এন্ট্রি নেই"
                                    } else {
                                        "No entries recorded in this category today"
                                    },
                                    fontSize = 13.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .heightIn(max = 360.dp)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(items, key = { it.id }) { entry ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${timeFmt.format(Date(entry.timestampMillis))} • ${entry.subtitle}",
                                                fontSize = 11.5.sp,
                                                color = appColors.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val sign = when {
                                            isNonCashInfo -> ""
                                            entry.isPositiveCashImpact -> "+"
                                            else -> "-"
                                        }
                                        Text(
                                            text = "${sign}₹${formatGallaAmount(entry.amount)}",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.sp,
                                            color = accentColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isMovementCategory = category in setOf(
                            GallaCategory.FLOAT_IN,
                            GallaCategory.CUSTOMER_ADVANCE,
                            GallaCategory.SUPPLIER_REFUND,
                            GallaCategory.PERSONAL_WITHDRAWAL,
                            GallaCategory.BANK_DEPOSIT,
                            GallaCategory.UDHAR_GIVEN,
                            GallaCategory.MANUAL_CREDIT_GOODS,
                            GallaCategory.ADVANCE_RETURNED,
                            GallaCategory.CASH_REFUNDS
                        )
                        if (onLogMovementClick != null && isMovementCategory) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onLogMovementClick()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "নতুন লেনদেন" else "Add Entry",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "ঠিক আছে" else "Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaMovementsTabPane(
    modifier: Modifier = Modifier,
    movements: List<CashDrawerMovement>,
    isBn: Boolean,
    onOpenAddMovementDialog: () -> Unit,
    onOpenAddCustomerCreditDialog: () -> Unit = {},
    onOpenReconcileCreditsDialog: () -> Unit = {},
    onRequestEdit: (CashDrawerMovement) -> Unit,
    onRequestDelete: (CashDrawerMovement) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("hh:mm a • dd MMM", Locale.getDefault()) }
    val totalInMovements = remember(movements) {
        BillDiscountCalculator.round2(
            movements.filter { GallaRegisterCalculator.isPositiveMovementType(it.type) }.sumOf { it.amount }
        )
    }
    val totalOutMovements = remember(movements) {
        BillDiscountCalculator.round2(
            movements.filter {
                !GallaRegisterCalculator.isPositiveMovementType(it.type) &&
                    GallaRegisterCalculator.isMovementAffectingDrawerCash(it.type)
            }.sumOf { it.amount }
        )
    }
    val totalGoodsCreditNonCash = remember(movements) {
        BillDiscountCalculator.round2(
            movements.filter { GallaRegisterCalculator.isGoodsCreditMovementType(it.type) }.sumOf { it.amount }
        )
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "ড্রয়ারে নগদ জমা / তোলা ও বাকি" else "Cash Drawer Movements & Credits",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "ব্যাংক জমা/তোলা, কাস্টমার বাকি (মাল/নগদ), রিফান্ড ও অগ্রিম"
                                } else {
                                    "Cash Added, Bank In/Out, Customer Credit (Goods/Cash), Refunds"
                                },
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightGreenTint,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                Text(
                                    text = if (isBn) "নগদ জমা (+)" else "Cash In (+)",
                                    fontSize = 10.5.sp,
                                    color = appColors.successGreen,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "+₹${formatGallaAmount(totalInMovements)}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = appColors.successGreen
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightRedTint,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                Text(
                                    text = if (isBn) "নগদ বেরোনো (−)" else "Cash Out (−)",
                                    fontSize = 10.5.sp,
                                    color = appColors.dangerAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "−₹${formatGallaAmount(totalOutMovements)}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = appColors.dangerAccent
                                )
                            }
                        }
                        if (totalGoodsCreditNonCash > 0.005) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.infoTint,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text(
                                        text = if (isBn) "মাল বাকি" else "Goods Credit",
                                        fontSize = 10.5.sp,
                                        color = appColors.infoAccent,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(totalGoodsCreditNonCash)}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = appColors.infoAccent
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenAddMovementDialog,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("galla_add_movement_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "লেনদেন" else "Add Movement",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenAddCustomerCreditDialog,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("galla_add_customer_credit_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "কাস্টমার বাকি" else "Customer Credit",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenReconcileCreditsDialog,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("galla_reconcile_credits_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "আগের খাতা বাকি গাল্লায় মেলাও (Reconcile)" else "Reconcile Missing Khata Credits",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (movements.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isBn) "এই শিফটে এখনো কোনো ড্রয়ার লেনদেন নেই" else "No cash drawer movements logged in this shift",
                        color = appColors.textSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(movements, key = { it.id }) { mv ->
                val isPositive = GallaRegisterCalculator.isPositiveMovementType(mv.type)
                val isGoodsCredit = GallaRegisterCalculator.isGoodsCreditMovementType(mv.type)
                val badgeColor = when {
                    isGoodsCredit -> appColors.infoAccent
                    isPositive -> appColors.successGreen
                    else -> appColors.dangerAccent
                }
                val typeTitle = GallaRegisterCalculator.movementTypeLabel(mv.type, isBn)
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = typeTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = badgeColor
                                )
                                val pocketBadge = when (mv.type.uppercase(Locale.ROOT)) {
                                    GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN ->
                                        if (isBn) "নগদ নয়" else "Not cash"
                                    GallaRegisterCalculator.MOVEMENT_BANK_WITHDRAWAL ->
                                        "BANK → ${mv.targetPocket.ifBlank { "DRAWER" }}"
                                    GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT,
                                    GallaRegisterCalculator.MOVEMENT_CASH_DROP ->
                                        "${mv.pocket.ifBlank { "DRAWER" }} → BANK"
                                    GallaRegisterCalculator.MOVEMENT_CASH_ADDED,
                                    GallaRegisterCalculator.MOVEMENT_FLOAT_IN ->
                                        mv.targetPocket.ifBlank { mv.pocket.ifBlank { "DRAWER" } }
                                    else -> ""
                                }
                                if (pocketBadge.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isGoodsCredit) appColors.infoTint else appColors.subtleSurface
                                    ) {
                                        Text(
                                            text = pocketBadge,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isGoodsCredit) appColors.infoAccent else appColors.textSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (mv.customerName.isNotBlank()) {
                                Text(
                                    text = "${if (isBn) "কাস্টমার:" else "Customer:"} ${mv.customerName}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (mv.note.isNotBlank()) {
                                Text(
                                    text = mv.note,
                                    fontSize = 12.sp,
                                    color = appColors.textPrimary
                                )
                            }
                            Text(
                                text = "${dateFmt.format(Date(mv.datetime))}${if (mv.staffName.isNotBlank()) " • ${mv.staffName}" else ""}",
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                        Text(
                            text = "${when {
                                isGoodsCredit -> ""
                                isPositive -> "+"
                                else -> "−"
                            }}₹${formatGallaAmount(mv.amount)}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = badgeColor
                        )
                        IconButton(
                            onClick = { onRequestEdit(mv) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("galla_move_edit_${mv.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = if (isBn) "সম্পাদনা" else "Edit movement",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { onRequestDelete(mv) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("galla_move_delete_${mv.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = if (isBn) "মুছুন" else "Delete movement",
                                tint = appColors.textSecondary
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
fun GallaClosingHistoryTabPane(
    modifier: Modifier = Modifier,
    closings: List<CashRegisterClosing>,
    movements: List<CashDrawerMovement> = emptyList(),
    expenses: List<Expense> = emptyList(),
    searchQuery: String,
    selectedFilter: GallaHistoryDateFilter,
    isOwnerOrAdmin: Boolean,
    isPrintingZReport: Boolean,
    isBn: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (GallaHistoryDateFilter) -> Unit,
    onOpenDetail: (CashRegisterClosing) -> Unit,
    onRecalculateClosing: (CashRegisterClosing) -> Unit,
    onEditClosing: (CashRegisterClosing) -> Unit,
    onDeleteClosing: (CashRegisterClosing) -> Unit,
    onPrintClosing: (CashRegisterClosing) -> Unit,
    onShareClosing: (CashRegisterClosing) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()) }
    val shortRangeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val filteredClosings = remember(closings, searchQuery, selectedFilter) {
        GallaRegisterCalculator.filterClosingsHistory(
            closings = closings,
            query = searchQuery,
            filter = selectedFilter
        )
    }
    val summaryTotals = remember(filteredClosings) {
        GallaRegisterCalculator.computeHistorySummaryTotals(filteredClosings)
    }
    val ownerWithdrawalsSummary = remember(movements, expenses, selectedFilter) {
        val now = System.currentTimeMillis()
        val todayStart = PnlCalculations.startOfTodayMillis(now)
        val minTs = when (selectedFilter) {
            GallaHistoryDateFilter.TODAY -> todayStart
            GallaHistoryDateFilter.THIS_MONTH -> OwnerPayoutCalculator.startOfMonthMillis(now)
            GallaHistoryDateFilter.LAST_7_DAYS -> todayStart - 6L * 86_400_000L
            GallaHistoryDateFilter.LAST_30_DAYS -> todayStart - 29L * 86_400_000L
            GallaHistoryDateFilter.ALL,
            GallaHistoryDateFilter.OWNER_PAYOUTS,
            GallaHistoryDateFilter.VARIANCE_ONLY -> Long.MIN_VALUE
        }
        OwnerPayoutCalculator.calculateSince(
            closings = emptyList(),
            movements = movements,
            expenses = expenses,
            minTimestampMillis = minTs,
            isBn = isBn
        )
    }
    val combinedOwnerPayout = BillDiscountCalculator.round2(
        summaryTotals.totalHandedOver + ownerWithdrawalsSummary.personalWithdrawalsTotal
    )

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Search + Date/Variance Filter Controls
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            text = if (isBn) "তারিখ, কর্মী, নোট বা টাকা খুঁজুন" else "Search date, staff, note, or ₹",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "মুছুন" else "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_history_search_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val filterOptions = listOf(
                        GallaHistoryDateFilter.ALL to (if (isBn) "সব" else "All"),
                        GallaHistoryDateFilter.TODAY to (if (isBn) "আজ" else "Today"),
                        GallaHistoryDateFilter.THIS_MONTH to (if (isBn) "এই মাস" else "This Month"),
                        GallaHistoryDateFilter.LAST_7_DAYS to (if (isBn) "৭ দিন" else "7 Days"),
                        GallaHistoryDateFilter.LAST_30_DAYS to (if (isBn) "৩০ দিন" else "30 Days"),
                        GallaHistoryDateFilter.OWNER_PAYOUTS to (if (isBn) "মালিকের টাকা" else "Owner Payouts"),
                        GallaHistoryDateFilter.VARIANCE_ONLY to (if (isBn) "পার্থক্য আছে" else "Short / Excess")
                    )
                    filterOptions.forEach { (filterKey, label) ->
                        val selected = selectedFilter == filterKey
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onFilterChange(filterKey) }
                                .testTag("galla_history_filter_${filterKey.name}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Summary Totals Bar across filtered History entries
        if (filteredClosings.isNotEmpty() || ownerWithdrawalsSummary.personalWithdrawalsTotal > 0.005) {
            item {
                val netVarStatus = GallaRegisterCalculator.classifyVariance(summaryTotals.netVariance)
                val netVarColor = when (netVarStatus) {
                    GallaVarianceStatus.MATCHED -> appColors.successGreen
                    GallaVarianceStatus.EXCESS -> appColors.warningAccent
                    GallaVarianceStatus.SHORTAGE -> appColors.dangerAccent
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = appColors.lightGoldTint,
                    border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("galla_history_summary_bar")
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
                            Text(
                                text = if (isBn) {
                                    "মোট ${summaryTotals.count}টি ক্লোজিং"
                                } else {
                                    "Summary (${summaryTotals.count} closings)"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.warningAccent
                            )
                            Text(
                                text = "${if (isBn) "নিট পার্থক্য:" else "Net Var:"} ${if (abs(summaryTotals.netVariance) <= 0.005) "₹0" else "${if (summaryTotals.netVariance > 0) "+" else "-"}₹${formatGallaAmount(abs(summaryTotals.netVariance))}"}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = netVarColor
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "মোট গোনা নগদ" else "Total Counted",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "₹${formatGallaAmount(summaryTotals.totalCounted)}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = appColors.textPrimary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "মোট মালিককে দেওয়া" else "Given to Owner",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "₹${formatGallaAmount(combinedOwnerPayout)}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (isBn) {
                                        "ক্লোজিং ₹${formatGallaAmount(summaryTotals.totalHandedOver)} + তোলা ₹${formatGallaAmount(ownerWithdrawalsSummary.personalWithdrawalsTotal)}"
                                    } else {
                                        "Handovers ₹${formatGallaAmount(summaryTotals.totalHandedOver)} + Withdrawals ₹${formatGallaAmount(ownerWithdrawalsSummary.personalWithdrawalsTotal)}"
                                    },
                                    fontSize = 10.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filteredClosings.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = appColors.textMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (closings.isEmpty()) {
                                if (isBn) "এখনো কোনো গাল্লা ক্লোজিং সংরক্ষিত হয়নি" else "No register closings recorded yet"
                            } else {
                                if (isBn) "ফিল্টার অনুযায়ী কোনো ক্লোজিং পাওয়া যায়নি" else "No closings match your filter"
                            },
                            fontSize = 13.5.sp,
                            color = appColors.textSecondary
                        )
                    }
                }
            }
        } else {
            items(filteredClosings, key = { it.id }) { closing ->
                val cardVariance = remember(closing.id, closing.countedCash, closing.expectedCash) {
                    GallaRegisterCalculator.effectiveVariance(closing)
                }
                val explainedLabel = remember(
                    closing.id,
                    closing.varianceReason,
                    closing.explainedDifferenceAmount,
                    closing.variance,
                    isBn
                ) {
                    GallaRegisterCalculator.explainedSummaryLabel(closing, isBn)
                }
                val status = GallaRegisterCalculator.classifyVariance(cardVariance)
                val (statusColor, statusText) = if (explainedLabel != null) {
                    appColors.successGreen to explainedLabel
                } else {
                    when (status) {
                        GallaVarianceStatus.MATCHED -> appColors.successGreen to (if (isBn) "মিলেছে" else "Balanced")
                        GallaVarianceStatus.EXCESS -> appColors.warningAccent to (if (isBn) "বেশি" else "Extra")
                        GallaVarianceStatus.SHORTAGE -> appColors.dangerAccent to (if (isBn) "কম" else "Short")
                    }
                }
                val parsedDenom = remember(closing.denominationsJson) {
                    GallaDenominationCount.fromJson(closing.denominationsJson)
                }
                val modeBadge = if (parsedDenom.entryMode == GallaCashEntryMode.DIRECT_TOTAL) {
                    if (isBn) "সরাসরি মোট" else "Quick Total"
                } else {
                    if (isBn) "নোট গণনা" else "Note Count"
                }
                val totalCashIn = BillDiscountCalculator.round2(
                    closing.cashSalesTotal +
                        closing.khataCashCollected +
                        closing.customerAdvanceCashTotal +
                        closing.cashAddedTotal +
                        closing.supplierRefundCashTotal
                )
                val splitDrops = closing.personalWithdrawalTotal + closing.bankDepositTotal
                val effectiveDrops = if (splitDrops > 0.005) splitDrops else closing.cashDroppedTotal
                val totalCashOut = BillDiscountCalculator.round2(
                    closing.cashPurchasesTotal +
                        closing.cashRefundsTotal +
                        closing.udharGivenTotal +
                        closing.advanceReturnedTotal +
                        closing.cashExpensesTotal +
                        effectiveDrops +
                        closing.cashPayrollTotal +
                        closing.shop2CashOutTotal
                )
                val isMidnightSuspect = remember(closing) {
                    GallaRegisterCalculator.isLikelyMidnightCutoffClosing(closing)
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenDetail(closing) }
                        .testTag("galla_history_card_${closing.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        // Top Header: Closing time + mode pill + status pill
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = timeFmt.format(Date(closing.closedAt)),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = appColors.textPrimary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = appColors.subtleSurface
                                    ) {
                                        Text(
                                            text = modeBadge,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.textSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (closing.openedAt > 0L && closing.openedAt < closing.closedAt) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Schedule,
                                            contentDescription = null,
                                            tint = appColors.textMuted,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "${shortRangeFmt.format(Date(closing.openedAt))} → ${shortRangeFmt.format(Date(closing.closedAt))}",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (closing.closedByStaffName.isNotBlank()) {
                                    Text(
                                        text = "${if (isBn) "বন্ধ করেছেন:" else "Closed by:"} ${closing.closedByStaffName}",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = statusColor.copy(alpha = 0.14f)
                                ) {
                                    val pillText = if (explainedLabel != null) {
                                        explainedLabel
                                    } else {
                                        "$statusText ${if (abs(cardVariance) <= 0.005) "₹0" else "${if (cardVariance > 0) "+" else "−"}₹${formatGallaAmount(abs(cardVariance))}"}"
                                    }
                                    Text(
                                        text = pillText,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = if (isBn) "বিস্তারিত দেখুন" else "View details",
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Smart Midnight-Cutoff Repair Banner for Owner/Admin
                        if (isOwnerOrAdmin && isMidnightSuspect) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightGoldTint,
                                border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onRecalculateClosing(closing) }
                                    .testTag("galla_history_fix_banner_${closing.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = appColors.warningAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "রাত ১২টার পর বন্ধ হওয়ায় আগের দিনের বিক্রি বাদ পড়তে পারে"
                                            } else {
                                                "Closed after midnight — previous day's sales may be missing"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.warningAccent
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Text(
                                            text = if (isBn) "ঠিক করুন" else "Fix Now",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Formula Strip: Opening | +Cash In | −Cash Out
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isBn) "শুরুর খুচরো" else "Opening",
                                        fontSize = 10.sp,
                                        color = appColors.textMuted
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.openingFloat)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = if (isBn) "+ নগদ এসেছে" else "+ Cash In",
                                        fontSize = 10.sp,
                                        color = appColors.successGreen
                                    )
                                    Text(
                                        text = "+₹${formatGallaAmount(totalCashIn)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.successGreen
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (isBn) "− নগদ গেছে" else "− Cash Out",
                                        fontSize = 10.sp,
                                        color = appColors.dangerAccent
                                    )
                                    Text(
                                        text = "−₹${formatGallaAmount(totalCashOut)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                            }
                        }

                        // Clear 2×2 Metrics Grid
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.subtleSurface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text(
                                        text = if (isBn) "ড্রয়ারে থাকার কথা" else "Should Be in Drawer",
                                        fontSize = 10.5.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.expectedCash)}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.subtleSurface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text(
                                        text = if (isBn) "হাতে গোনা টাকা" else "Actual Counted",
                                        fontSize = 10.5.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.countedCash)}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.subtleSurface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text(
                                        text = if (isBn) "পরের শিফটের খুচরো" else "Kept for Next Shift",
                                        fontSize = 10.5.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.retainedFloatForNextDay)}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text(
                                        text = if (isBn) "মালিক / ব্যাংক জমা" else "Owner / Bank Cash",
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.handedOverAmount)}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        val creditGivenTotal = GallaRegisterCalculator.creditGivenTodayForClosing(closing)
                        if (creditGivenTotal > 0.005) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.infoTint,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "মোট বাকি দেওয়া (Credit Given Today)" else "Credit Given Today",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.infoAccent
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(creditGivenTotal)}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = appColors.infoAccent
                                    )
                                }
                            }
                        }

                        if (closing.movedToReserveAmount > 0.005) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightGreenTint,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "রিজার্ভে স্থানান্তর" else "Moved to Reserve",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.successGreen
                                    )
                                    Text(
                                        text = "₹${formatGallaAmount(closing.movedToReserveAmount)}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = appColors.successGreen
                                    )
                                }
                            }
                        }

                        if (closing.varianceReason.isNotBlank() && explainedLabel == null) {
                            Text(
                                text = "${if (isBn) "পার্থক্যের কারণ:" else "Difference Reason:"} ${VarianceReason.displayLabel(closing.varianceReason, isBn)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.warningAccent
                            )
                        }

                        if (closing.notes.isNotBlank()) {
                            Text(
                                text = closing.notes,
                                fontSize = 11.5.sp,
                                color = appColors.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Crisp, High-Contrast Action Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onPrintClosing(closing) },
                                enabled = !isPrintingZReport,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = appColors.textPrimary
                                ),
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onShareClosing(closing) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.primary
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "শেয়ার" else "Share", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            if (isOwnerOrAdmin) {
                                IconButton(
                                    onClick = { onRecalculateClosing(closing) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("galla_history_recalc_${closing.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = if (isBn) "হিসাব পুনরায় মিলিয়ে ঠিক করুন" else "Recalculate from bills",
                                        tint = appColors.warningAccent
                                    )
                                }
                                IconButton(
                                    onClick = { onEditClosing(closing) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("galla_history_edit_${closing.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = if (isBn) "সম্পাদনা" else "Edit closing",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteClosing(closing) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("galla_history_delete_${closing.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = if (isBn) "মুছুন" else "Delete closing",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One-time Reconcile dialog: scans customer Khata credit entries missing from Galla (READ-ONLY)
 * and shows them cleanly for review. Zero database changes occur until the user explicitly confirms.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GallaReconcileCustomerCreditsDialog(
    isBn: Boolean,
    isSubmitting: Boolean,
    onScanMissingCredits: suspend () -> List<MissingGallaCreditCandidate>,
    onConfirmReconcile: (List<ReconcileGallaCreditChoice>) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()) }

    var isScanning by remember { mutableStateOf(true) }
    var candidates by remember { mutableStateOf<List<MissingGallaCreditCandidate>>(emptyList()) }
    var scanError by remember { mutableStateOf<String?>(null) }
    val selectedIds = remember { mutableStateMapOf<String, Boolean>() }
    val cashGivenMap = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(Unit) {
        isScanning = true
        scanError = null
        runCatching { onScanMissingCredits() }
            .onSuccess { list ->
                candidates = list
                selectedIds.clear()
                cashGivenMap.clear()
                list.forEach { cand ->
                    selectedIds[cand.ledgerEntryId] = true
                    cashGivenMap[cand.ledgerEntryId] = false
                }
            }
            .onFailure { err ->
                scanError = err.message ?: "Scan failed"
            }
        isScanning = false
    }

    val selectedChoices = candidates
        .filter { selectedIds[it.ledgerEntryId] == true }
        .map { cand ->
            ReconcileGallaCreditChoice(
                candidate = cand,
                isCashGiven = cashGivenMap[cand.ledgerEntryId] == true
            )
        }
    val selectedTotal = BillDiscountCalculator.round2(selectedChoices.sumOf { it.candidate.amount })

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .heightIn(max = 680.dp)
                    .testTag("galla_reconcile_credits_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "বাকি এন্ট্রি গাল্লায় মেলাও (Reconcile)" else "Reconcile Missing Customer Credits",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "আগে শুধু পরীক্ষা করা হচ্ছে — কনফার্ম করার আগে কিছুই বদলাবে না"
                                } else {
                                    "Read-only preview — nothing changes until you confirm"
                                },
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = { if (!isSubmitting) onDismiss() },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    when {
                        isScanning -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 44.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator()
                                    Text(
                                        text = if (isBn) "খাতার বাকি ও গাল্লা যাচাই করা হচ্ছে..." else "Scanning Khata & Daily Galla...",
                                        fontSize = 13.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                        }

                        scanError != null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = scanError!!,
                                    color = appColors.dangerAccent,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        candidates.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp, horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = appColors.successGreen,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "কোনো বাকি এন্ট্রি গাল্লা থেকে বাদ পড়েনি!"
                                        } else {
                                            "No missing customer credits found"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = appColors.textPrimary
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "খাতার সব কাস্টমার বাকি ইতিমধ্যেই গাল্লার সাথে মিলানো আছে।"
                                        } else {
                                            "All manual customer credits in Khata already match Daily Galla."
                                        },
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.infoTint,
                                    border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) {
                                                "${selectedChoices.size} / ${candidates.size} টি নির্বাচিত"
                                            } else {
                                                "${selectedChoices.size} of ${candidates.size} selected"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = appColors.infoAccent
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = "₹${formatGallaAmount(selectedTotal)}",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 13.5.sp,
                                                color = appColors.infoAccent
                                            )
                                            val allSelected = selectedChoices.size == candidates.size
                                            TextButton(
                                                onClick = {
                                                    val next = !allSelected
                                                    candidates.forEach { selectedIds[it.ledgerEntryId] = next }
                                                }
                                            ) {
                                                Text(
                                                    text = if (allSelected) {
                                                        if (isBn) "সব বাদ" else "Clear All"
                                                    } else {
                                                        if (isBn) "সব বেছে নিন" else "Select All"
                                                    },
                                                    fontSize = 11.5.sp
                                                )
                                            }
                                        }
                                    }
                                }

                                LazyColumn(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .heightIn(max = 360.dp)
                                        .fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(candidates, key = { it.ledgerEntryId }) { cand ->
                                        val isChecked = selectedIds[cand.ledgerEntryId] == true
                                        val isCash = cashGivenMap[cand.ledgerEntryId] == true
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isChecked) appColors.cardSurface else appColors.elevatedSurface.copy(alpha = 0.6f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChecked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else appColors.cardBorder
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Checkbox(
                                                        checked = isChecked,
                                                        onCheckedChange = { checked ->
                                                            selectedIds[cand.ledgerEntryId] = checked
                                                        }
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = cand.customerName,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.sp,
                                                            color = appColors.textPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = dateFmt.format(Date(cand.datetimeMs)) +
                                                                if (cand.note.isNotBlank()) " • ${cand.note}" else "",
                                                            fontSize = 11.sp,
                                                            color = appColors.textSecondary,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Text(
                                                        text = "₹${formatGallaAmount(cand.amount)}",
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 14.sp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                if (isChecked) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(start = 12.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = if (!isCash) appColors.infoTint else appColors.elevatedSurface,
                                                            border = BorderStroke(
                                                                1.dp,
                                                                if (!isCash) appColors.infoAccent else appColors.cardBorder
                                                            ),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .heightIn(min = 38.dp)
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { cashGivenMap[cand.ledgerEntryId] = false }
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                                                Text(
                                                                    text = if (isBn) "মাল বাকি (নগদ নয়)" else "Goods Credit (No Cash)",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = if (!isCash) FontWeight.Bold else FontWeight.Medium,
                                                                    color = if (!isCash) appColors.infoAccent else appColors.textSecondary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = if (isCash) appColors.lightRedTint else appColors.elevatedSurface,
                                                            border = BorderStroke(
                                                                1.dp,
                                                                if (isCash) appColors.dangerAccent else appColors.cardBorder
                                                            ),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .heightIn(min = 38.dp)
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { cashGivenMap[cand.ledgerEntryId] = true }
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                                                Text(
                                                                    text = if (isBn) "নগদ ধার (−ড্রয়ার)" else "Cash Given (−Drawer)",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = if (isCash) FontWeight.Bold else FontWeight.Medium,
                                                                    color = if (isCash) appColors.dangerAccent else appColors.textSecondary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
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
                    }

                    HorizontalDivider(color = appColors.divider)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { if (!isSubmitting) onDismiss() },
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
                        }
                        if (candidates.isNotEmpty()) {
                            Button(
                                onClick = { onConfirmReconcile(selectedChoices) },
                                enabled = selectedChoices.isNotEmpty() && !isScanning && !isSubmitting,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp)
                                    .testTag("galla_confirm_reconcile_btn")
                            ) {
                                if (isSubmitting) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = if (isBn) {
                                        "নিশ্চিত করে গাল্লায় যোগ করুন (${selectedChoices.size})"
                                    } else {
                                        "Confirm & Add (${selectedChoices.size})"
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
}
