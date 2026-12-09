package com.example.ui.screens.expense

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Expense
import com.example.data.model.StockOutEntry
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.ThemeAccentMaroon
import com.example.ui.theme.ThemeCardBorder
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.ExpenseDateUtils
import com.example.util.StockOutAccountingHelper

@Composable
fun StockOutExpenseDetailDialog(
    expense: Expense,
    linkedStockOut: StockOutEntry?,
    isBn: Boolean,
    onUndoStockOut: (Expense, (Result<Unit>) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isOwnersDrawing = ExpenseDateUtils.isPersonalUseExpense(expense)
    val isShopUse = ExpenseDateUtils.isShopUseExpense(expense)
    val badgeBg = when {
        isOwnersDrawing -> if (appColors.isDark) Color(0xFF2B2340) else Color(0xFFEDE9FE)
        isShopUse -> if (appColors.isDark) Color(0xFF132F2C) else Color(0xFFCCFBF1)
        else -> appColors.lightRedTint
    }
    val badgeFg = when {
        isOwnersDrawing -> if (appColors.isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)
        isShopUse -> if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
        else -> appColors.dangerAccent
    }
    val badgeLabel = when {
        isOwnersDrawing -> if (isBn) "মালিকের উত্তোলন (Owner's Drawing)" else "Owner's Drawing"
        isShopUse -> if (isBn) "দোকান খরচ (Shop Use)" else "Shop Use"
        else -> if (isBn) "স্টক ক্ষতি (Stock Loss)" else "Stock Loss"
    }

    val productName = expense.productName.ifBlank { linkedStockOut?.productName ?: "" }
        .ifBlank { expense.note.ifBlank { "Product" } }
    val quantity = expense.quantity.takeIf { it > 0.0 } ?: (linkedStockOut?.quantity ?: 0.0)
    val unitType = expense.unitType.ifBlank { linkedStockOut?.unitType ?: "" }
    val reasonLabel = expense.subReason.ifBlank {
        val rawReason = linkedStockOut?.reason ?: ""
        if (rawReason.equals("SHOP_EXPENSE", ignoreCase = true)) "Shop Expense Use" else rawReason
    }.ifBlank {
        when {
            isOwnersDrawing -> "Personal Use"
            isShopUse -> "Shop Expense Use"
            else -> "Stock Loss"
        }
    }
    val notesText = expense.stockOutNotes.ifBlank { linkedStockOut?.note ?: "" }
        .ifBlank { expense.note }

    var showUndoConfirm by remember(expense.id) { mutableStateOf(false) }
    var isUndoing by remember(expense.id) { mutableStateOf(false) }
    var undoError by remember(expense.id) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!isUndoing) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isUndoing,
            dismissOnClickOutside = !isUndoing
        )
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .testTag("stock_out_expense_detail_dialog"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.appColors.cardSurface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = badgeBg,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when {
                                            isOwnersDrawing -> Icons.Default.Person
                                            isShopUse -> Icons.Default.Storefront
                                            else -> Icons.Default.Warning
                                        },
                                        contentDescription = badgeLabel,
                                        tint = badgeFg,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = badgeBg
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = productName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                            }
                        }

                        IconButton(
                            onClick = { if (!isUndoing) onDismiss() },
                            enabled = !isUndoing,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    // Details Grid
                    DetailRow(
                        label = if (isBn) "পরিমাণ" else "Quantity",
                        value = if (quantity > 0.0) {
                            "${StockOutAccountingHelper.formatCleanQty(quantity)} ${unitType.ifBlank { "units" }}".trim()
                        } else {
                            "—"
                        }
                    )
                    DetailRow(
                        label = if (isBn) "কারণ" else "Reason",
                        value = reasonLabel
                    )
                    DetailRow(
                        label = when {
                            isOwnersDrawing -> if (isBn) "ক্রয়মূল্য (উত্তোলন)" else "Cost Value (Drawing)"
                            isShopUse -> if (isBn) "দোকান খরচ (ক্রয়মূল্যে)" else "Shop Expense (at cost)"
                            else -> if (isBn) "ক্ষতির পরিমাণ (ক্রয়মূল্যে)" else "Loss Value (at cost)"
                        },
                        value = "₹${ExpenseDateUtils.formatMoney(expense.amount)}",
                        valueColor = badgeFg
                    )
                    DetailRow(
                        label = if (isBn) "তারিখ ও সময়" else "Date & Time",
                        value = expense.date.ifBlank { "—" }
                    )
                    DetailRow(
                        label = if (isBn) "নোট" else "Notes",
                        value = notesText.ifBlank { if (isBn) "কোনো নোট নেই" else "No notes" }
                    )

                    // Read-only notice
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = appColors.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "স্টক-আউট থেকে স্বয়ংক্রিয়ভাবে তৈরি। পরিমাণ পরিবর্তন করা যাবে না; বাতিল করতে 'Undo stock-out' ব্যবহার করুন।"
                                } else {
                                    "Auto-generated from Stock-OUT. Amount cannot be edited — use 'Undo stock-out' to restore stock and delete this entry."
                                },
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    if (undoError != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = appColors.dangerAccent, modifier = Modifier.size(18.dp))
                                Text(
                                    text = undoError ?: "",
                                    fontSize = 12.sp,
                                    color = appColors.dangerAccent,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    if (showUndoConfirm) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.lightGoldTint,
                            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val restoreQtyStr = if (quantity > 0.0) {
                                    "${StockOutAccountingHelper.formatCleanQty(quantity)} ${unitType.ifBlank { "units" }}".trim()
                                } else {
                                    "the removed stock"
                                }
                                Text(
                                    text = if (isBn) {
                                        "এটি $productName-এর $restoreQtyStr স্টকে ফিরিয়ে আনবে এবং এই খরচটি মুছে ফেলবে।"
                                    } else {
                                        "This will restore $restoreQtyStr to $productName and delete this entry in one batch."
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.warningAccent
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { showUndoConfirm = false },
                                        enabled = !isUndoing,
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text(if (isBn) "থাক" else "Keep")
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Button(
                                        onClick = {
                                            if (isUndoing) return@Button
                                            isUndoing = true
                                            undoError = null
                                            onUndoStockOut(expense) { result ->
                                                isUndoing = false
                                                if (result.isFailure) {
                                                    undoError = result.exceptionOrNull()?.message
                                                        ?: "Failed to undo stock-out."
                                                }
                                            }
                                        },
                                        enabled = !isUndoing,
                                        colors = ButtonDefaults.buttonColors(containerColor = appColors.accentMaroon),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("confirm_undo_stock_out_btn")
                                    ) {
                                        if (isUndoing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Reversing...")
                                        } else {
                                            Text(if (isBn) "নিশ্চিত করুন" else "Confirm Undo")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { showUndoConfirm = true },
                                border = BorderStroke(1.dp, appColors.accentMaroon),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.accentMaroon),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("undo_stock_out_btn")
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "স্টক-আউট বাতিল করুন" else "Undo stock-out",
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

@Composable
private fun DetailRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.appColors.textPrimary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.appColors.textSecondary,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}
