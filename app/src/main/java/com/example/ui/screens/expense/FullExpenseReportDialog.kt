package com.example.ui.screens.expense

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Expense
import com.example.ui.screens.ExpenseCategory
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.isTabletWidth
import java.util.Locale

@Composable
fun FullExpenseReportDialog(
    expenses: List<Expense>,
    dateRangeLabel: String,
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val totalAmount = remember(expenses) { expenses.sumOf { it.amount } }
    val recurringTotal = remember(expenses) { expenses.filter { it.isRecurring }.sumOf { it.amount } }
    val oneTimeTotal = remember(expenses, totalAmount, recurringTotal) { (totalAmount - recurringTotal).coerceAtLeast(0.0) }

    // Category breakdown
    val categoryBreakdown = remember(expenses, totalAmount) {
        ExpenseCategory.entries.mapNotNull { cat ->
            val catExpenses = expenses.filter { exp ->
                val resolved = if (com.example.util.ExpenseDateUtils.isPersonalUseExpense(exp)) {
                    ExpenseCategory.PERSONAL_USE
                } else {
                    ExpenseCategory.fromKey(exp.category)
                }
                resolved == cat
            }
            val sum = catExpenses.sumOf { it.amount }
            if (sum > 0.0) {
                val percentage = if (totalAmount > 0) (sum / totalAmount) * 100 else 0.0
                CategoryExpenseStat(
                    category = cat,
                    total = sum,
                    count = catExpenses.size,
                    percentage = percentage
                )
            } else null
        }.sortedByDescending { it.total }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(
                        if (tabletWidth) Modifier.heightIn(max = 740.dp)
                        else Modifier.fillMaxHeight(0.85f)
                    )
                    .testTag("full_expense_report_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = BrandGreen.copy(alpha = 0.15f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.PieChart,
                                    contentDescription = null,
                                    tint = BrandGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (isBn) "সম্পূর্ণ খরচের রিপোর্ট" else "Full Expense Report",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = dateRangeLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_report_button")) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Summary Totals Banner
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "মোট খরচ ($dateRangeLabel)" else "Total Expense ($dateRangeLabel)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", totalAmount)}",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        text = if (isBn) "নিয়মিত খরচ" else "Recurring",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.2f", recurringTotal)}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        text = if (isBn) "অন্যান্য খরচ" else "One-Time",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.2f", oneTimeTotal)}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = if (isBn) "খাতভিত্তিক খরচের বিশ্লেষণ (${categoryBreakdown.size})" else "Category-wise Breakdown (${categoryBreakdown.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Breakdown list
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (categoryBreakdown.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBn) "এই সময়ের মধ্যে কোনো খরচ নেই" else "No expenses for this period",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(categoryBreakdown) { stat ->
                            CategoryProgressItem(stat = stat, isBn = isBn)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                    ) {
                        Text(if (isBn) "বন্ধ করুন" else "Close", fontSize = adaptiveBodySize(14.sp))
                    }

                    Button(
                        onClick = {
                            shareExpenseReport(
                                context = context,
                                isBn = isBn,
                                dateRange = dateRangeLabel,
                                total = totalAmount,
                                recurring = recurringTotal,
                                oneTime = oneTimeTotal,
                                breakdown = categoryBreakdown
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                            .testTag("share_expense_report_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "শেয়ার করুন" else "Share Report", fontSize = adaptiveBodySize(14.sp))
                    }
                }
            }
        }
        }
    }
}

data class CategoryExpenseStat(
    val category: ExpenseCategory,
    val total: Double,
    val count: Int,
    val percentage: Double
)

@Composable
fun CategoryProgressItem(stat: CategoryExpenseStat, isBn: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = stat.category.color.copy(alpha = 0.15f),
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = stat.category.icon,
                                contentDescription = null,
                                tint = stat.category.color,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) stat.category.bnLabel else stat.category.enLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "(${stat.count})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", stat.total)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "${String.format(Locale.US, "%.1f", stat.percentage)}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Linear Progress Indicator
            LinearProgressIndicator(
                progress = { (stat.percentage / 100f).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = stat.category.color,
                trackColor = stat.category.color.copy(alpha = 0.15f)
            )
        }
    }
}

fun shareExpenseReport(
    context: Context,
    isBn: Boolean,
    dateRange: String,
    total: Double,
    recurring: Double,
    oneTime: Double,
    breakdown: List<CategoryExpenseStat>
) {
    val itemsStr = breakdown.joinToString("\n") { stat ->
        val name = if (isBn) stat.category.bnLabel else stat.category.enLabel
        "• $name: ₹${String.format(Locale.US, "%.2f", stat.total)} (${String.format(Locale.US, "%.1f", stat.percentage)}%)"
    }

    val report = if (isBn) {
        """
        📋 কালীমাতা ভ্যারাইটি স্টোর - খরচের পূর্ণাঙ্গ রিপোর্ট
        📅 সময়কাল: $dateRange
        ------------------------------------
        💰 সর্বমোট খরচ: ₹${String.format(Locale.US, "%.2f", total)}
        🔄 নিয়মিত খরচ (ভাড়া/বেতন ইত্যাদি): ₹${String.format(Locale.US, "%.2f", recurring)}
        📦 অন্যান্য অনিয়মিত খরচ: ₹${String.format(Locale.US, "%.2f", oneTime)}
        
        📊 খাতভিত্তিক বিবরণ:
        $itemsStr
        ------------------------------------
        (KMVS পিওএস অ্যাপ দ্বারা প্রস্তুত)
        """.trimIndent()
    } else {
        """
        📋 Kali Mata Variety Store - Full Expense Report
        📅 Period: $dateRange
        ------------------------------------
        💰 Total Expense: ₹${String.format(Locale.US, "%.2f", total)}
        🔄 Recurring Expenses: ₹${String.format(Locale.US, "%.2f", recurring)}
        📦 One-Time Expenses: ₹${String.format(Locale.US, "%.2f", oneTime)}
        
        📊 Category Breakdown:
        $itemsStr
        ------------------------------------
        (Generated by KMVS POS)
        """.trimIndent()
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, report)
    }
    context.startActivity(Intent.createChooser(intent, if (isBn) "খরচের রিপোর্ট শেয়ার করুন" else "Share Expense Report"))
}
