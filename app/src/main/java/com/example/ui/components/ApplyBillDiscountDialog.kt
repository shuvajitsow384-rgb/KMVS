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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.appColors
import com.example.util.AppliedBillDiscount
import com.example.util.BillDiscountCalculator
import com.example.util.BillDiscountType
import com.example.util.EvaluatedDiscountPreset
import com.example.util.ProfitStatus
import com.example.util.RoundOffCalculator
import com.example.util.RoundOffMode
import kotlin.math.abs

private val ProfitAmberBorder = Color(0xFFD97706)
private val ProfitRedBorder = Color(0xFFFCA5A5)
private val LossActionRed = Color(0xFFDC2626)
private val LossActionArmedRed = Color(0xFF991B1B)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApplyBillDiscountDialog(
    rawSubtotal: Double,
    totalCost: Double,
    initialDiscount: String,
    initialIsPercent: Boolean,
    hasAppliedDiscount: Boolean = (initialDiscount.toDoubleOrNull() ?: 0.0) > 0.0,
    roundOffMode: RoundOffMode = RoundOffMode.OFF,
    isBn: Boolean,
    onDismissRequest: () -> Unit,
    onRemoveDiscount: () -> Unit = {},
    onApply: (AppliedBillDiscount) -> Unit
) {
    var selectedMode by remember {
        mutableStateOf(if (initialIsPercent) BillDiscountType.PERCENT else BillDiscountType.AMOUNT)
    }
    var discountText by remember {
        val initNum = initialDiscount.trim().toDoubleOrNull() ?: 0.0
        mutableStateOf(
            if (initNum > 0.0) BillDiscountCalculator.formatInputNumber(initNum) else ""
        )
    }
    var capNotice by remember { mutableStateOf<String?>(null) }
    var lossConfirmArmed by remember { mutableStateOf(false) }

    val evaluation = remember(rawSubtotal, totalCost, discountText, selectedMode, isBn, roundOffMode) {
        BillDiscountCalculator.evaluate(
            rawSubtotal = rawSubtotal,
            rawTotalCost = totalCost,
            inputText = discountText,
            mode = selectedMode,
            isBn = isBn,
            roundOffMode = roundOffMode
        )
    }

    val evaluatedRupeePresets = remember(rawSubtotal, totalCost) {
        BillDiscountCalculator.evaluatePresets(
            presets = BillDiscountCalculator.RUPEE_PRESETS,
            rawSubtotal = rawSubtotal,
            rawTotalCost = totalCost
        )
    }
    val evaluatedPercentPresets = remember(rawSubtotal, totalCost) {
        BillDiscountCalculator.evaluatePresets(
            presets = BillDiscountCalculator.PERCENT_PRESETS,
            rawSubtotal = rawSubtotal,
            rawTotalCost = totalCost
        )
    }

    // Disarm 2-tap loss confirmation whenever value, mode, or loss state changes
    LaunchedEffect(discountText, selectedMode, evaluation.isLoss) {
        lossConfirmArmed = false
    }

    val appColors = MaterialTheme.appColors
    val (profitFg, profitBg) = when (evaluation.profitStatus) {
        ProfitStatus.POSITIVE -> appColors.successGreen to appColors.lightGreenTint
        ProfitStatus.BREAKEVEN_LOW -> appColors.warningAccent to appColors.lightGoldTint
        ProfitStatus.NEGATIVE -> appColors.dangerAccent to appColors.lightRedTint
    }

    val formattedProfit = if (evaluation.profitAfterDiscount < 0.0) {
        "-₹${BillDiscountCalculator.format2(abs(evaluation.profitAfterDiscount))}"
    } else {
        "₹${BillDiscountCalculator.format2(evaluation.profitAfterDiscount)}"
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = 540.dp)
                    .imePadding()
                    .padding(vertical = 12.dp)
                    .testTag("apply_bill_discount_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.LocalOffer,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (isBn) "বিল ছাড় দিন" else "Apply Bill Discount",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close dialog"
                            )
                        }
                    }

                    // 1. SUMMARY CARD (always shown consistently for every bill)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bill_discount_summary_card"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${if (isBn) "উপ-মোট:" else "Subtotal:"} ₹${BillDiscountCalculator.format2(evaluation.subtotal)}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${if (isBn) "মোট কেনা দাম:" else "Total Cost:"} ₹${BillDiscountCalculator.format2(evaluation.totalCost)}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            val safePctStr = BillDiscountCalculator.formatInputNumber(evaluation.safeDiscountPercent)
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable(enabled = evaluation.safeDiscountLimit > 0.0) {
                                        selectedMode = BillDiscountType.AMOUNT
                                        discountText = BillDiscountCalculator.formatInputNumber(evaluation.safeDiscountLimit)
                                        capNotice = null
                                        lossConfirmArmed = false
                                    }
                                    .testTag("max_safe_discount_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "নিরাপদ ছাড়ের সীমা:" else "Safe discount limit:",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "₹${BillDiscountCalculator.format2(evaluation.safeDiscountLimit)} ($safePctStr%)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))

                            if (roundOffMode != RoundOffMode.OFF) {
                                val deltaText = RoundOffCalculator.formatSignedDelta(evaluation.roundOffDelta, isBn)
                                val deltaColor = when {
                                    evaluation.roundOffDelta > 0.005 -> appColors.successGreen
                                    evaluation.roundOffDelta < -0.005 -> appColors.warningAccent
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("discount_round_off_adjustment_row"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "রাউন্ড-অফ প্রভাব (${roundOffMode.label(true)}):"
                                        } else {
                                            "Round-Off impact (${roundOffMode.label(false)}):"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$deltaText → ₹${BillDiscountCalculator.format2(evaluation.finalTotalAfterRoundOff)}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = deltaColor
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profit_after_discount_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "ছাড়ের পর লাভ:" else "Profit after discount:",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = profitBg
                                ) {
                                    Text(
                                        text = formattedProfit,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = profitFg,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .testTag("profit_after_discount_value")
                                    )
                                }
                            }
                        }
                    }

                    // 2. PRESETS (both ₹ presets and % presets — consistent for every bill)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isBn) "দ্রুত প্রিসেট" else "Quick Presets",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            evaluatedRupeePresets.forEach { item ->
                                DiscountPresetChip(
                                    evaluated = item,
                                    isSelected = selectedMode == item.preset.type &&
                                        evaluation.parsedValue != null &&
                                        abs(evaluation.parsedValue - item.preset.value) < 0.001,
                                    onClick = {
                                        selectedMode = item.preset.type
                                        discountText = BillDiscountCalculator.formatInputNumber(item.preset.value)
                                        capNotice = null
                                        lossConfirmArmed = false
                                    }
                                )
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            evaluatedPercentPresets.forEach { item ->
                                DiscountPresetChip(
                                    evaluated = item,
                                    isSelected = selectedMode == item.preset.type &&
                                        evaluation.parsedValue != null &&
                                        abs(evaluation.parsedValue - item.preset.value) < 0.001,
                                    onClick = {
                                        selectedMode = item.preset.type
                                        discountText = BillDiscountCalculator.formatInputNumber(item.preset.value)
                                        capNotice = null
                                        lossConfirmArmed = false
                                    }
                                )
                            }
                        }
                    }

                    // 3. MODE TOGGLE (Clear segmented control with filled primary + check)
                    DiscountModeSegmentedControl(
                        selectedMode = selectedMode,
                        isBn = isBn,
                        onSelectMode = { targetMode ->
                            if (targetMode != selectedMode) {
                                discountText = BillDiscountCalculator.convertModeValue(
                                    currentInput = discountText,
                                    fromMode = selectedMode,
                                    toMode = targetMode,
                                    subtotal = rawSubtotal
                                )
                                selectedMode = targetMode
                                capNotice = null
                                lossConfirmArmed = false
                            }
                        }
                    )

                    // 4. INPUT FIELD + LIVE PREVIEW
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val isErrorState = evaluation.errorMessage != null
                        OutlinedTextField(
                            value = discountText,
                            onValueChange = { raw ->
                                val sanitized = BillDiscountCalculator.sanitizeAndCapInput(
                                    rawInput = raw,
                                    previousInput = discountText,
                                    mode = selectedMode,
                                    subtotal = rawSubtotal,
                                    isBn = isBn
                                )
                                discountText = sanitized.text
                                capNotice = sanitized.capNotice
                                lossConfirmArmed = false
                            },
                            label = {
                                Text(
                                    text = if (selectedMode == BillDiscountType.PERCENT) {
                                        if (isBn) "ছাড় (%)" else "Discount (%)"
                                    } else {
                                        if (isBn) "ছাড় (₹)" else "Discount (₹)"
                                    }
                                )
                            },
                            suffix = {
                                Text(
                                    text = if (selectedMode == BillDiscountType.PERCENT) "%" else "₹",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            },
                            isError = isErrorState,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = if (isErrorState) appColors.dangerAccent else MaterialTheme.colorScheme.primary,
                                errorBorderColor = appColors.dangerAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bill_discount_input")
                        )

                        if (evaluation.errorMessage != null) {
                            Text(
                                text = evaluation.errorMessage,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.dangerAccent,
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .testTag("bill_discount_error_text")
                            )
                        } else if (!capNotice.isNullOrBlank()) {
                            Text(
                                text = capNotice!!,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.warningAccent,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }

                        // Live Preview under input: "Discount: ₹1.08 -> New total: ₹25.92"
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (evaluation.canApply) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discount_live_preview")
                        ) {
                            val roundSuffix = if (roundOffMode != RoundOffMode.OFF && abs(evaluation.roundOffDelta) >= 0.005) {
                                val deltaText = RoundOffCalculator.formatSignedDelta(evaluation.roundOffDelta, isBn)
                                if (isBn) " (রাউন্ড $deltaText → ₹${BillDiscountCalculator.format2(evaluation.finalTotalAfterRoundOff)})"
                                else " (Round $deltaText → ₹${BillDiscountCalculator.format2(evaluation.finalTotalAfterRoundOff)})"
                            } else {
                                ""
                            }
                            Text(
                                text = if (isBn) {
                                    "ছাড়: ₹${BillDiscountCalculator.format2(evaluation.discountAmount)} -> নতুন মোট: ₹${BillDiscountCalculator.format2(evaluation.newTotal)}$roundSuffix"
                                } else {
                                    "Discount: ₹${BillDiscountCalculator.format2(evaluation.discountAmount)} -> New total: ₹${BillDiscountCalculator.format2(evaluation.newTotal)}$roundSuffix"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (evaluation.canApply) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // 5. LOSS PROTECTION RED WARNING (never blocks; requires 2nd tap on Apply anyway (loss))
                    AnimatedVisibility(visible = evaluation.isLoss) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("below_cost_warning_banner"),
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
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
                                            "এই বিলে ₹${BillDiscountCalculator.format2(evaluation.lossAmount)} ক্ষতি হবে"
                                        } else {
                                            "This bill will sell at a loss of ₹${BillDiscountCalculator.format2(evaluation.lossAmount)}"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                                if (lossConfirmArmed) {
                                    Text(
                                        text = if (isBn) {
                                            "নিশ্চিত করতে আবার 'তবুও প্রয়োগ করুন (ক্ষতি)' ট্যাপ করুন।"
                                        } else {
                                            "Tap 'Apply anyway (loss)' again to confirm."
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.dangerAccent,
                                        modifier = Modifier.testTag("loss_second_tap_prompt")
                                    )
                                }
                            }
                        }
                    }

                    // 6. REMOVE DISCOUNT ACTION (only when a discount is already applied on the bill)
                    if (hasAppliedDiscount) {
                        OutlinedButton(
                            onClick = onRemoveDiscount,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = appColors.dangerAccent,
                                containerColor = appColors.lightRedTint.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("discount_remove_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "ছাড় সরান" else "Remove discount",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                    // Bottom Cancel & Apply Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("discount_cancel_button")
                        ) {
                            Text(
                                text = if (isBn) "বাতিল" else "Cancel",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        val applyBg = when {
                            !evaluation.canApply -> appColors.subtleSurface
                            evaluation.isLoss && lossConfirmArmed -> LossActionArmedRed
                            evaluation.isLoss -> LossActionRed
                            else -> appColors.primaryButtonBg
                        }
                        val applyLabel = when {
                            evaluation.isLoss -> if (isBn) "তবুও প্রয়োগ করুন (ক্ষতি)" else "Apply anyway (loss)"
                            else -> if (isBn) "প্রয়োগ করুন" else "Apply"
                        }

                        Button(
                            onClick = {
                                if (!evaluation.canApply) return@Button
                                if (evaluation.isLoss && !lossConfirmArmed) {
                                    lossConfirmArmed = true
                                    return@Button
                                }
                                val value = evaluation.parsedValue ?: return@Button
                                onApply(
                                    AppliedBillDiscount(
                                        type = selectedMode,
                                        value = BillDiscountCalculator.round2(value),
                                        amount = evaluation.discountAmount
                                    )
                                )
                            },
                            enabled = evaluation.canApply,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = applyBg,
                                contentColor = Color.White,
                                disabledContainerColor = appColors.subtleSurface,
                                disabledContentColor = appColors.textMuted
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("discount_apply_button")
                        ) {
                            Text(
                                text = applyLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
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

@Composable
private fun DiscountPresetChip(
    evaluated: EvaluatedDiscountPreset,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isDisabled = !evaluated.isEnabled
    val isAboveSafe = evaluated.isAboveSafeLimit

    val bgColor = when {
        isDisabled -> appColors.subtleSurface
        isSelected && isAboveSafe -> appColors.lightGoldTint
        isSelected -> MaterialTheme.colorScheme.primary
        isAboveSafe -> appColors.lightGoldTint.copy(alpha = 0.65f)
        else -> appColors.cardSurface
    }
    val borderColor = when {
        isDisabled -> appColors.cardBorder
        isAboveSafe -> appColors.warningAccent
        isSelected -> MaterialTheme.colorScheme.primary
        else -> appColors.cardBorder
    }
    val borderWidth = if (isAboveSafe && !isDisabled) 1.5.dp else 1.dp
    val textColor = when {
        isDisabled -> appColors.textMuted
        isSelected && isAboveSafe -> appColors.warningAccent
        isSelected -> MaterialTheme.colorScheme.onPrimary
        isAboveSafe -> appColors.warningAccent
        else -> appColors.textPrimary
    }

    Surface(
        modifier = Modifier
            .defaultMinSize(minWidth = 52.dp, minHeight = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !isDisabled, onClick = onClick)
            .testTag(evaluated.preset.testTag),
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isSelected && !isDisabled) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = evaluated.preset.label,
                fontSize = 13.sp,
                fontWeight = if (isSelected || isAboveSafe) FontWeight.Bold else FontWeight.SemiBold,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DiscountModeSegmentedControl(
    selectedMode: BillDiscountType,
    isBn: Boolean,
    onSelectMode: (BillDiscountType) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discount_mode_segmented_control"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val rupeeSelected = selectedMode == BillDiscountType.AMOUNT
            val percentSelected = selectedMode == BillDiscountType.PERCENT

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (rupeeSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectMode(BillDiscountType.AMOUNT) }
                    .testTag("discount_mode_rupee")
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (rupeeSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (isBn) "₹ টাকা" else "₹ Amount",
                        fontSize = 13.5.sp,
                        fontWeight = if (rupeeSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (rupeeSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (percentSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectMode(BillDiscountType.PERCENT) }
                    .testTag("discount_mode_percent")
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (percentSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (isBn) "% শতাংশ" else "% Percent",
                        fontSize = 13.5.sp,
                        fontWeight = if (percentSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (percentSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
