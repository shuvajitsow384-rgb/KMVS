package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Product
import com.example.ui.theme.appColors
import com.example.util.EditableOrderLine
import com.example.util.OnlineOrderEditEvaluation
import com.example.util.OnlineOrderEditHelper
import com.example.util.PosCartLogic
import java.util.Locale

@Composable
internal fun AcceptOrderEditModeContent(
    evaluation: OnlineOrderEditEvaluation,
    productMap: Map<String, Product>,
    editedNote: String,
    editError: String?,
    isBn: Boolean,
    isSaving: Boolean,
    onStepLine: (String, Int) -> Unit,
    onQtyInputChange: (String, String) -> Unit,
    onRemoveLine: (String) -> Unit,
    onEditedNoteChange: (String) -> Unit
) {
    val appColors = MaterialTheme.appColors

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (editError != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = editError,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (evaluation.isEmpty) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_order_empty_warning")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isBn) "কোনো আইটেম বাকি নেই" else "No items left in this order",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = if (isBn) {
                            "খালি অর্ডার সেভ করা যাবে না। তার বদলে বাতিল (Reject) করুন বা Edit বাতিল করুন।"
                        } else {
                            "Empty orders cannot be saved. Cancel Edit and use Reject instead."
                        },
                        fontSize = 11.5.sp,
                        color = appColors.textPrimary
                    )
                }
            }
        } else {
            evaluation.lines.forEachIndexed { idx, line ->
                EditableOrderLineCard(
                    index = idx,
                    line = line,
                    product = productMap[line.item.productId],
                    maxAllowedQty = evaluation.lineMaxAllowedQty[line.lineId] ?: 0.0,
                    lineSubtotalPaise = OnlineOrderEditHelper.computeLineSubtotalPaise(
                        unitPrice = line.item.unitPrice,
                        quantity = line.parsedQuantity ?: 0.0
                    ),
                    isStockExceeded = line.lineId in evaluation.stockExceededLineIds,
                    isInvalidQty = line.lineId in evaluation.invalidQtyLineIds,
                    isBn = isBn,
                    enabled = !isSaving,
                    onStepDown = { onStepLine(line.lineId, -1) },
                    onStepUp = { onStepLine(line.lineId, 1) },
                    onQtyInputChange = { raw -> onQtyInputChange(line.lineId, raw) },
                    onRemove = { onRemoveLine(line.lineId) }
                )
            }
        }

        OutlinedTextField(
            value = editedNote,
            onValueChange = { onEditedNoteChange(it.take(OnlineOrderEditHelper.MAX_EDITED_NOTE_LENGTH)) },
            enabled = !isSaving,
            singleLine = true,
            label = {
                Text(if (isBn) "গ্রাহকের জন্য নোট (ঐচ্ছিক)" else "Note for customer (optional)")
            },
            placeholder = {
                Text(
                    if (isBn) "যেমন: স্টক কম ছিল" else "e.g. Low stock on Rice",
                    fontSize = 12.5.sp
                )
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = appColors.elevatedSurface,
                unfocusedContainerColor = appColors.elevatedSurface
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("edit_order_note_input")
        )

        HorizontalDivider(color = appColors.divider)

        // Live Totals Breakdown
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SummaryAmountRow(
                label = if (isBn) "পণ্যের মোট" else "Items total",
                value = "₹${formatPaiseAmount(evaluation.itemsSubtotalPaise)}",
                isBold = false
            )
            if (evaluation.discountPaise > 0L) {
                SummaryAmountRow(
                    label = if (isBn) "ছাড়" else "Discount",
                    value = "-₹${formatPaiseAmount(evaluation.discountPaise)}",
                    valueColor = appColors.successGreen,
                    isBold = false
                )
            }
            if (evaluation.deliveryChargePaise > 0L || evaluation.freeDeliveryApplied) {
                SummaryAmountRow(
                    label = if (isBn) "ডেলিভারি চার্জ" else "Delivery charge",
                    value = if (evaluation.freeDeliveryApplied) {
                        if (isBn) "ফ্রি" else "Free"
                    } else {
                        "₹${formatPaiseAmount(evaluation.deliveryChargePaise)}"
                    },
                    valueColor = if (evaluation.freeDeliveryApplied) appColors.successGreen else appColors.textPrimary,
                    isBold = false
                )
            }
            if (evaluation.lostFreeDelivery) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = appColors.lightGoldTint,
                    border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = appColors.warningAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isBn) {
                                "মোট কমে যাওয়ায় ফ্রি ডেলিভারি প্রযোজ্য নয় — চার্জ যোগ হয়েছে।"
                            } else {
                                "Subtotal fell below free-delivery threshold — delivery fee added."
                            },
                            fontSize = 11.sp,
                            color = appColors.warningAccent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            if (evaluation.roundOffPaise != 0L) {
                val sign = if (evaluation.roundOffPaise > 0L) "+" else "-"
                SummaryAmountRow(
                    label = if (isBn) "রাউন্ড অফ" else "Round off",
                    value = "${sign}₹${formatPaiseAmount(kotlin.math.abs(evaluation.roundOffPaise))}",
                    isBold = false
                )
            }
            HorizontalDivider(color = appColors.divider)
            SummaryAmountRow(
                label = if (isBn) "নতুন মোট প্রদেয়" else "New Total",
                value = "₹${formatPaiseAmount(evaluation.totalPaise)}",
                isBold = true,
                valueColor = appColors.textPrimary,
                testTagValue = "edit_order_new_total"
            )
            if (evaluation.originalTotalPaise > 0L && evaluation.originalTotalPaise != evaluation.totalPaise) {
                SummaryAmountRow(
                    label = if (isBn) "আগের মোট" else "Original Total",
                    value = "₹${formatPaiseAmount(evaluation.originalTotalPaise)}",
                    isBold = false,
                    valueColor = appColors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun EditableOrderLineCard(
    index: Int,
    line: EditableOrderLine,
    product: Product?,
    maxAllowedQty: Double,
    lineSubtotalPaise: Long,
    isStockExceeded: Boolean,
    isInvalidQty: Boolean,
    isBn: Boolean,
    enabled: Boolean,
    onStepDown: () -> Unit,
    onStepUp: () -> Unit,
    onQtyInputChange: (String) -> Unit,
    onRemove: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val hasIssue = isStockExceeded || isInvalidQty
    val borderColor = when {
        hasIssue -> MaterialTheme.colorScheme.error
        else -> appColors.cardBorder
    }
    val bgColor = if (hasIssue) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
    } else {
        appColors.elevatedSurface
    }
    val itemTitle = if (isBn) {
        line.item.nameBn.ifBlank { line.item.nameEn }
    } else {
        line.item.nameEn.ifBlank { line.item.nameBn }
    }
    val unitLabel = line.item.unitType.ifBlank { "unit" }
    val currentQty = line.parsedQuantity ?: 0.0
    val stepMin = if (line.isLooseUnit) 0.05 else 1.0
    val canStepDown = enabled && currentQty > stepMin + 1e-6
    val canStepUp = enabled && product != null && currentQty + 1e-6 < maxAllowedQty

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_order_line_$index")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = itemTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", line.item.unitPrice)} / $unitLabel",
                        fontSize = 11.5.sp,
                        color = appColors.textSecondary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "₹${formatPaiseAmount(lineSubtotalPaise)}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary,
                    modifier = Modifier.testTag("edit_order_line_subtotal_$index")
                )
                IconButton(
                    onClick = onRemove,
                    enabled = enabled,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("edit_order_remove_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = if (isBn) "আইটেম সরান" else "Remove item",
                        tint = appColors.dangerAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = onStepDown,
                        enabled = canStepDown,
                        shape = RoundedCornerShape(8.dp),
                        color = if (canStepDown) appColors.cardSurface else appColors.cardSurface.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_order_minus_$index")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = if (isBn) "পরিমাণ কমান" else "Decrease quantity",
                            tint = if (canStepDown) appColors.textPrimary else appColors.textMuted,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .size(18.dp)
                        )
                    }

                    if (line.isLooseUnit) {
                        OutlinedTextField(
                            value = line.qtyInput,
                            onValueChange = onQtyInputChange,
                            enabled = enabled,
                            singleLine = true,
                            isError = hasIssue,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            ),
                            suffix = {
                                Text(
                                    text = unitLabel,
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .width(116.dp)
                                .testTag("edit_order_qty_input_$index")
                        )
                    } else {
                        Text(
                            text = "${line.qtyInput.ifBlank { "0" }} $unitLabel",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .testTag("edit_order_qty_text_$index")
                        )
                    }

                    Surface(
                        onClick = onStepUp,
                        enabled = canStepUp,
                        shape = RoundedCornerShape(8.dp),
                        color = if (canStepUp) MaterialTheme.colorScheme.primary else appColors.cardSurface.copy(alpha = 0.5f),
                        border = BorderStroke(
                            1.dp,
                            if (canStepUp) MaterialTheme.colorScheme.primary else appColors.cardBorder
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_order_plus_$index")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = if (isBn) "পরিমাণ বাড়ান" else "Increase quantity",
                            tint = if (canStepUp) MaterialTheme.colorScheme.onPrimary else appColors.textMuted,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .size(18.dp)
                        )
                    }
                }
            }

            val stockHint = when {
                product == null -> if (isBn) "পণ্যটি ক্যাটালগে নেই — এটি সরিয়ে দিন" else "Missing from catalog — remove this item"
                isInvalidQty -> if (isBn) "সঠিক পরিমাণ লিখুন (> ০)" else "Enter a quantity greater than 0"
                isStockExceeded -> if (isBn) {
                    "সর্বোচ্চ স্টক: ${PosCartLogic.formatCleanNumber(maxAllowedQty)} $unitLabel"
                } else {
                    "Exceeds stock • Max ${PosCartLogic.formatCleanNumber(maxAllowedQty)} $unitLabel"
                }
                else -> if (isBn) {
                    "উপলব্ধ স্টক: ${PosCartLogic.formatCleanNumber(maxAllowedQty)} $unitLabel"
                } else {
                    "Available: ${PosCartLogic.formatCleanNumber(maxAllowedQty)} $unitLabel"
                }
            }
            Text(
                text = stockHint,
                fontSize = 11.sp,
                fontWeight = if (hasIssue || product == null) FontWeight.Bold else FontWeight.Medium,
                color = if (hasIssue || product == null) MaterialTheme.colorScheme.error else appColors.textSecondary
            )
        }
    }
}

@Composable
private fun SummaryAmountRow(
    label: String,
    value: String,
    isBold: Boolean,
    valueColor: androidx.compose.ui.graphics.Color? = null,
    testTagValue: String? = null
) {
    val appColors = MaterialTheme.appColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = if (isBold) 13.5.sp else 12.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium,
            color = if (isBold) appColors.textPrimary else appColors.textSecondary
        )
        Text(
            text = value,
            fontSize = if (isBold) 14.sp else 12.5.sp,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor ?: appColors.textPrimary,
            modifier = if (testTagValue != null) Modifier.testTag(testTagValue) else Modifier
        )
    }
}

private fun formatPaiseAmount(paise: Long): String =
    String.format(Locale.US, "%.2f", paise.coerceAtLeast(0L) / 100.0)
