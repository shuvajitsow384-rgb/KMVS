package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.StockOutEntry
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PnlCalculations
import com.example.util.StockOutAccountingHelper
import com.example.util.StockOutReasonType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun StockOutReportDialog(
    entries: List<StockOutEntry>,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    var selectedTimeframe by remember { mutableStateOf("All Time") }
    var selectedReasonFilter by remember { mutableStateOf<String?>(null) }

    val now = Calendar.getInstance()
    val todayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val weekStart = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val monthStart = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val filteredEntries = entries.filter { entry ->
        val timeMatches = when (selectedTimeframe) {
            "Today" -> entry.datetime >= todayStart
            "This Week" -> entry.datetime >= weekStart
            "This Month" -> entry.datetime >= monthStart
            else -> true
        }
        val reasonMatches = selectedReasonFilter == null ||
            entry.reason.equals(selectedReasonFilter, ignoreCase = true) ||
            (StockOutReasonType.fromIdOrLabel(selectedReasonFilter) != null &&
                StockOutReasonType.fromIdOrLabel(entry.reason) == StockOutReasonType.fromIdOrLabel(selectedReasonFilter))
        timeMatches && reasonMatches
    }

    val totalLostUnits = filteredEntries.sumOf { it.quantity }
    val totalCostLoss = filteredEntries
        .filter { !PnlCalculations.isPersonalUseStockOut(it) && !PnlCalculations.isShopExpenseStockOut(it) && it.countAsExpense }
        .sumOf { if (it.costValue > 0.0) it.costValue else it.quantity * it.costPrice }
    val totalShopExpenseUse = filteredEntries
        .filter { PnlCalculations.isShopExpenseStockOut(it) }
        .sumOf { if (it.costValue > 0.0) it.costValue else it.quantity * it.costPrice }
    val shopExpenseAccent = if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
    val shopExpenseTint = if (appColors.isDark) Color(0xFF132F2C) else Color(0xFFCCFBF1)
    val personalAccent = if (appColors.isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)
    val personalTint = if (appColors.isDark) Color(0xFF2B2340) else Color(0xFFEDE9FE)

    val dateFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(if (tabletWidth) Modifier.heightIn(max = 740.dp) else Modifier)
                    .padding(vertical = 20.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.appColors.background,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = appColors.dangerAccent,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (LanguageManager.isBengali) "স্টক-আউট ও নষ্ট রিপোর্ট" else "Stock-Out & Loss Report",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                    }

                    IconButton(
                        onClick = onDismissRequest,
                        modifier = if (tabletWidth) Modifier.size(48.dp) else Modifier
                    ) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Timeframe Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val timeframes = listOf(
                        "Today" to if (LanguageManager.isBengali) "আজ" else "Today",
                        "This Week" to if (LanguageManager.isBengali) "এই সপ্তাহ" else "This Week",
                        "This Month" to if (LanguageManager.isBengali) "এই মাস" else "This Month",
                        "All Time" to if (LanguageManager.isBengali) "সর্বদা" else "All Time"
                    )

                    timeframes.forEach { (key, label) ->
                        val isSelected = selectedTimeframe == key
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedTimeframe = key },
                            color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) Color.White else appColors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Metric Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = appColors.lightRedTint),
                        border = androidx.compose.foundation.BorderStroke(1.dp, appColors.returnBorder),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (LanguageManager.isBengali) "স্টক ক্ষতি (Stock Loss)" else "Stock Loss",
                                fontSize = 11.sp,
                                color = appColors.dangerAccent
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "₹${"%.2f".format(totalCostLoss)}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.dangerAccent
                            )
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = shopExpenseTint),
                        border = androidx.compose.foundation.BorderStroke(1.dp, shopExpenseAccent.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (LanguageManager.isBengali) "দোকান খরচ (Shop Use)" else "Shop Expense Use",
                                fontSize = 11.sp,
                                color = shopExpenseAccent
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "₹${"%.2f".format(totalShopExpenseUse)}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = shopExpenseAccent
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${if (LanguageManager.isBengali) "মোট বাদ পরিমাণ:" else "Total Removed:"} ${StockOutAccountingHelper.formatCleanQty(totalLostUnits)} units",
                    fontSize = 11.5.sp,
                    color = appColors.textSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))
                Divider()
                Spacer(modifier = Modifier.height(8.dp))

                // Reason Filter Chips
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedReasonFilter == null,
                            onClick = { selectedReasonFilter = null },
                            label = { Text(if (LanguageManager.isBengali) "সব কারণ" else "All Reasons") }
                        )
                    }
                    val reasonKeys = listOf(
                        "Damaged" to if (LanguageManager.isBengali) "ক্ষতিগ্রস্ত" else "Damaged",
                        "Expired" to if (LanguageManager.isBengali) "মেয়াদ উত্তীর্ণ" else "Expired",
                        "Wastage" to if (LanguageManager.isBengali) "অপচয়" else "Wastage",
                        "Personal Use" to if (LanguageManager.isBengali) "নিজস্ব ব্যবহার" else "Personal Use",
                        "SHOP_EXPENSE" to if (LanguageManager.isBengali) "দোকান খরচ" else "Shop Expense Use",
                        "Other" to if (LanguageManager.isBengali) "অন্যান্য" else "Other"
                    )
                    items(reasonKeys) { (rKey, rLabel) ->
                        FilterChip(
                            selected = selectedReasonFilter == rKey,
                            onClick = { selectedReasonFilter = if (selectedReasonFilter == rKey) null else rKey },
                            label = { Text(rLabel) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // List of entries
                if (filteredEntries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (LanguageManager.isBengali) "কোনো স্টক-আউট রেকর্ড পাওয়া যায়নি" else "No stock-out records in this period",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredEntries, key = { it.id }) { entry ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    val isShopExp = PnlCalculations.isShopExpenseStockOut(entry)
                                    val isPersonal = PnlCalculations.isPersonalUseStockOut(entry)
                                    val entryBadgeBg = when {
                                        isShopExp -> shopExpenseTint
                                        isPersonal -> personalTint
                                        else -> appColors.lightRedTint
                                    }
                                    val entryBadgeFg = when {
                                        isShopExp -> shopExpenseAccent
                                        isPersonal -> personalAccent
                                        else -> appColors.dangerAccent
                                    }
                                    val entryReasonDisplay = when {
                                        isShopExp -> if (LanguageManager.isBengali) "দোকান খরচ" else "Shop Expense Use"
                                        isPersonal -> if (LanguageManager.isBengali) "নিজস্ব ব্যবহার" else "Personal Use"
                                        else -> entry.reason
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.productName,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = appColors.textPrimary
                                        )
                                        Surface(
                                            color = entryBadgeBg,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = entryReasonDisplay,
                                                color = entryBadgeFg,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${if (LanguageManager.isBengali) "পরিমাণ:" else "Qty:"} ${StockOutAccountingHelper.formatCleanQty(entry.quantity)}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.textPrimary
                                        )
                                        val entryVal = if (entry.costValue > 0.0) entry.costValue else entry.quantity * entry.costPrice
                                        if (entryVal > 0.0) {
                                            val valueLabel = when {
                                                isShopExp -> if (LanguageManager.isBengali) "খরচ:" else "Shop Exp:"
                                                isPersonal -> if (LanguageManager.isBengali) "উত্তোলন:" else "Drawing:"
                                                else -> if (LanguageManager.isBengali) "ক্ষতি:" else "Loss:"
                                            }
                                            Text(
                                                text = "$valueLabel ₹${"%.2f".format(entryVal)}",
                                                fontSize = 12.sp,
                                                color = entryBadgeFg,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = dateFormat.format(Date(entry.datetime)),
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                        if (entry.staffName.isNotBlank()) {
                                            Text(
                                                text = "By: ${entry.staffName}",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                    }

                                    if (entry.note.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Note: ${entry.note}",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary,
                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = onDismissRequest,
                        modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier,
                        colors = ButtonDefaults.buttonColors(containerColor = appColors.elevatedSurface)
                    ) {
                        Text(
                            if (LanguageManager.isBengali) "বন্ধ করুন" else "Close",
                            fontSize = adaptiveBodySize(14.sp),
                            color = appColors.textPrimary
                        )
                    }
                }
            }
            }
        }
    }
}
