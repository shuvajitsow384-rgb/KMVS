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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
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
import androidx.compose.runtime.remember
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
import com.example.util.BillDiscountCalculator
import com.example.util.GallaCashEntryMode
import com.example.util.GallaCategory
import com.example.util.GallaDenominationCount
import com.example.util.GallaDrilldownItem
import com.example.util.GallaHistoryDateFilter
import com.example.util.GallaRegisterCalculator
import com.example.util.GallaVarianceStatus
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
    GallaCategory.FLOAT_IN -> if (isBn) "ড্রয়ারে জমা (Float In)" else "Drawer Float Added"
    GallaCategory.CASH_REFUNDS -> if (isBn) "নগদ রিফান্ড / ফেরত" else "Cash Refunds"
    GallaCategory.CASH_EXPENSES -> if (isBn) "দোকানের নগদ খরচ" else "Cash Expenses"
    GallaCategory.CASH_PURCHASES -> if (isBn) "সাপ্লায়ার নগদ পেমেন্ট" else "Supplier Cash Paid"
    GallaCategory.CASH_PAYROLL -> if (isBn) "কর্মী নগদ বেতন" else "Staff Cash Salary"
    GallaCategory.CASH_DROPS -> if (isBn) "সেফ ড্রপ / মালিক তোলা" else "Safe Drops & Drawings"
    GallaCategory.UPI_SALES -> if (isBn) "UPI / অনলাইন বিক্রি" else "UPI / Digital Sales"
    GallaCategory.CREDIT_SALES -> if (isBn) "বাকি (খাতা) বিক্রি" else "Credit / Khata Sales"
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
                        title = if (isBn) "দিনভর স্বয়ংক্রিয় হিসাব" else "Automatic All-Day Tracking",
                        body = if (isBn) {
                            "প্রতিটি নগদ বিল, খাতা আদায়, খরচ ও সাপ্লায়ার পেমেন্ট স্বয়ংক্রিয়ভাবে গাল্লায় যোগ-বিয়োগ হয়। সকালের আলাদা ওপেনিং করার দরকার নেই — আগের দিনের রাখা খুচরো নিজে থেকেই চলে আসে।"
                        } else {
                            "Every cash bill, Khata cash collection, cash expense, and supplier payment updates automatically. No morning opening step needed — yesterday's leftover drawer change carries over automatically."
                        }
                    )
                    GallaGuideStepCard(
                        stepNumber = "2",
                        title = if (isBn) "মাঝপথে টাকা জমা বা তোলা" else "Mid-Day Cash In or Out",
                        body = if (isBn) {
                            "দিনের মাঝে মালিক ক্যাশ নিলে, সেফে রাখলে বা বাড়তি খুচরো দিলে 'ড্রয়ার লেনদেন' ট্যাবে লিখে দিন। যেকোনো হিসাবের লাইনে ট্যাপ করলে আজকের পুরো তালিকা দেখা যাবে।"
                        } else {
                            "If the owner withdraws cash, moves money to a safe, or adds extra change during the day, record it in Movements. Tap any ledger row to see the exact list of today's entries."
                        }
                    )
                    GallaGuideStepCard(
                        stepNumber = "3",
                        title = if (isBn) "রাতে গুনুন ও গাল্লা বন্ধ করুন" else "Quick Night Count & Close",
                        body = if (isBn) {
                            "রাতের শেষে সরাসরি মোট টাকা লিখুন অথবা নোট গুনে বসান। অ্যাপ সাথে সাথে মিলিয়ে দেখাবে টাকা সঠিক, কম না বেশি। কালকের খুচরো আলাদা করে Z-রিপোর্ট সেভ, প্রিন্ট বা WhatsApp করুন।"
                        } else {
                            "At closing time, either type the total cash directly or count note-by-note. The app instantly shows Matched, Short, or Excess, splits tomorrow's change, and saves/prints/shares your Z-Report."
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
        GallaCategory.CASH_REFUNDS,
        GallaCategory.CASH_EXPENSES,
        GallaCategory.CASH_PURCHASES,
        GallaCategory.CASH_PAYROLL,
        GallaCategory.CASH_DROPS
    )
    val isNonCashInfo = category == GallaCategory.UPI_SALES || category == GallaCategory.CREDIT_SALES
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
                        if (onLogMovementClick != null &&
                            (category == GallaCategory.FLOAT_IN || category == GallaCategory.CASH_DROPS)
                        ) {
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
    movementType: String,
    movementAmountText: String,
    movementNote: String,
    isSaving: Boolean,
    isBn: Boolean,
    onTypeChange: (String) -> Unit,
    onAmountChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSaveMovement: () -> Unit,
    onRequestEdit: (CashDrawerMovement) -> Unit,
    onRequestDelete: (CashDrawerMovement) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("hh:mm a • dd MMM", Locale.getDefault()) }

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
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isBn) "ড্রয়ারে টাকা জমা / তোলা লিখুন" else "Log Mid-Day Cash In / Out",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = appColors.textPrimary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val options = listOf(
                            Triple(GallaRegisterCalculator.MOVEMENT_FLOAT_IN, if (isBn) "জমা (+)" else "Float In (+)", appColors.successGreen),
                            Triple(GallaRegisterCalculator.MOVEMENT_CASH_DROP, if (isBn) "সেফ ড্রপ (-)" else "Safe Drop (-)", appColors.warningAccent),
                            Triple(GallaRegisterCalculator.MOVEMENT_OWNER_DRAWING, if (isBn) "মালিক তোলা (-)" else "Drawing (-)", appColors.dangerAccent)
                        )
                        options.forEach { (key, label, tint) ->
                            val selected = movementType == key
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) tint.copy(alpha = 0.16f) else appColors.elevatedSurface,
                                border = BorderStroke(1.dp, if (selected) tint else appColors.cardBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onTypeChange(key) }
                                    .testTag("galla_move_type_$key")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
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
                        value = movementAmountText,
                        onValueChange = onAmountChange,
                        label = { Text(if (isBn) "টাকার পরিমাণ (₹)" else "Cash Amount (₹)") },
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
                                    .clickable { onAmountChange(amt.toString()) }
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
                        value = movementNote,
                        onValueChange = onNoteChange,
                        label = { Text(if (isBn) "কারণ / নোট" else "Reason / Note") },
                        placeholder = { Text(if (isBn) "যেমন: খুচরো আনা বা ব্যাংক জমা" else "e.g., Added small change or Owner withdrawal") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("galla_move_note_input")
                    )

                    Button(
                        onClick = onSaveMovement,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("galla_save_movement_btn")
                    ) {
                        Text(
                            text = if (isBn) "ড্রয়ার লেনদেন সংরক্ষণ করুন" else "Record Drawer Entry",
                            fontWeight = FontWeight.Bold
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
                        text = if (isBn) "আজ এখনো কোনো ড্রয়ার লেনদেন নেই" else "No cash drawer movements logged today",
                        color = appColors.textSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(movements, key = { it.id }) { mv ->
                val isPositive = mv.type.equals(GallaRegisterCalculator.MOVEMENT_FLOAT_IN, ignoreCase = true)
                val badgeColor = if (isPositive) appColors.successGreen else appColors.dangerAccent
                val typeTitle = when {
                    isPositive -> if (isBn) "ড্রয়ারে জমা (Float In)" else "Float In"
                    mv.type.equals(GallaRegisterCalculator.MOVEMENT_OWNER_DRAWING, ignoreCase = true) ->
                        if (isBn) "মালিক উত্তোলন" else "Owner Drawing"
                    else -> if (isBn) "সেফ ক্যাশ ড্রপ" else "Safe Cash Drop"
                }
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = typeTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = badgeColor
                            )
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
                            text = "${if (isPositive) "+" else "-"}₹${formatGallaAmount(mv.amount)}",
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
    searchQuery: String,
    selectedFilter: GallaHistoryDateFilter,
    isOwnerOrAdmin: Boolean,
    isPrintingZReport: Boolean,
    isBn: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (GallaHistoryDateFilter) -> Unit,
    onOpenDetail: (CashRegisterClosing) -> Unit,
    onEditClosing: (CashRegisterClosing) -> Unit,
    onDeleteClosing: (CashRegisterClosing) -> Unit,
    onPrintClosing: (CashRegisterClosing) -> Unit,
    onShareClosing: (CashRegisterClosing) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()) }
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
                        GallaHistoryDateFilter.LAST_7_DAYS to (if (isBn) "৭ দিন" else "7 Days"),
                        GallaHistoryDateFilter.LAST_30_DAYS to (if (isBn) "৩০ দিন" else "30 Days"),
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
        if (filteredClosings.isNotEmpty()) {
            item {
                val netVarStatus = GallaRegisterCalculator.classifyVariance(summaryTotals.netVariance)
                val netVarColor = when (netVarStatus) {
                    GallaVarianceStatus.MATCHED -> appColors.successGreen
                    GallaVarianceStatus.EXCESS -> appColors.infoAccent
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
                                    text = if (isBn) "মালিক / ব্যাংক জমা" else "Total Handed Over",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "₹${formatGallaAmount(summaryTotals.totalHandedOver)}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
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
                val status = GallaRegisterCalculator.classifyVariance(closing.variance)
                val (statusColor, statusText) = when (status) {
                    GallaVarianceStatus.MATCHED -> appColors.successGreen to (if (isBn) "সঠিক" else "Matched")
                    GallaVarianceStatus.EXCESS -> appColors.infoAccent to (if (isBn) "বেশি" else "Excess")
                    GallaVarianceStatus.SHORTAGE -> appColors.dangerAccent to (if (isBn) "ঘাটতি" else "Shortage")
                }
                val parsedDenom = remember(closing.denominationsJson) {
                    GallaDenominationCount.fromJson(closing.denominationsJson)
                }
                val modeBadge = if (parsedDenom.entryMode == GallaCashEntryMode.DIRECT_TOTAL) {
                    if (isBn) "সরাসরি মোট" else "Quick Total"
                } else {
                    if (isBn) "নোট গণনা" else "Note Count"
                }

                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenDetail(closing) }
                        .testTag("galla_history_card_${closing.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = timeFmt.format(Date(closing.closedAt)),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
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
                                if (closing.closedByStaffName.isNotBlank()) {
                                    Text(
                                        text = "${if (isBn) "বন্ধ করেছেন:" else "Closed by:"} ${closing.closedByStaffName}",
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = statusColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = "$statusText ${if (abs(closing.variance) <= 0.005) "₹0" else "${if (closing.variance > 0) "+" else "-"}₹${formatGallaAmount(abs(closing.variance))}"}",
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${if (isBn) "প্রত্যাশিত" else "Expected"}: ₹${formatGallaAmount(closing.expectedCash)}",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = "${if (isBn) "গোনা" else "Counted"}: ₹${formatGallaAmount(closing.countedCash)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${if (isBn) "গাল্লায় রাখা" else "Retained"}: ₹${formatGallaAmount(closing.retainedFloatForNextDay)}",
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = "${if (isBn) "মালিক/ব্যাংক" else "Handed Over"}: ₹${formatGallaAmount(closing.handedOverAmount)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onPrintClosing(closing) },
                                enabled = !isPrintingZReport,
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 46.dp)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onShareClosing(closing) },
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 46.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "শেয়ার" else "Share", fontSize = 12.sp, maxLines = 1)
                            }
                            if (isOwnerOrAdmin) {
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
