package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import com.example.ui.theme.PosSuccessGreen
import com.example.ui.theme.appColors
import com.example.util.HardwareScannerManager
import com.example.util.PosCreditSaleLogic
import com.example.util.PosKhataBreakdown
import com.example.util.PosKhataBreakdownCalculator
import com.example.util.PosSavingsBreakdown
import com.example.util.RoundOffCalculator
import com.example.util.RoundOffMode
import com.example.util.RoundOffResult
import com.example.util.SmartCashChipCalculator
import com.example.util.SplitPaymentLogic
import kotlin.math.abs

private val CreditAccentOrange = Color(0xFFEA580C)

@Composable
fun PosCheckoutPaymentModeBar(
    visiblePaymentModes: List<PaymentModeOption>,
    selectedPaymentMode: String,
    isBn: Boolean,
    onSelectPaymentMode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val modesWithSplit = remember(visiblePaymentModes) {
        val splitOption = PaymentModeOption(
            id = PaymentModeRegistry.ID_SPLIT,
            nameEn = "Split",
            nameBn = "নগদ+UPI",
            behavior = PaymentModeBehavior.CASH_LIKE,
            isBuiltIn = true,
            isHidden = false,
            sortOrder = 2
        )
        val result = mutableListOf<PaymentModeOption>()
        var splitInserted = false
        for (opt in visiblePaymentModes) {
            if (!splitInserted && opt.id == PaymentModeRegistry.ID_CREDIT) {
                result.add(splitOption)
                splitInserted = true
            }
            if (!opt.id.equals(PaymentModeRegistry.ID_SPLIT, ignoreCase = true)) {
                result.add(opt)
            }
        }
        if (!splitInserted) {
            result.add(splitOption)
        }
        result
    }
    val columnsPerRow = if (modesWithSplit.size == 4) 4 else 3

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        modesWithSplit.chunked(columnsPerRow).forEach { rowModes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                rowModes.forEach { option ->
                    val modeKey = option.storageKey
                    val isSplitOption = option.id == PaymentModeRegistry.ID_SPLIT
                    val label = when {
                        option.id == PaymentModeRegistry.ID_CASH -> if (isBn) "নগদ" else "Cash"
                        option.id == PaymentModeRegistry.ID_UPI -> "UPI"
                        isSplitOption -> if (isBn) "নগদ+UPI" else "Split"
                        option.id == PaymentModeRegistry.ID_CREDIT -> if (isBn) "বাকি" else "Credit"
                        else -> option.displayLabel(isBn)
                    }
                    val icon = when {
                        isSplitOption -> Icons.AutoMirrored.Filled.CallSplit
                        option.behavior == PaymentModeBehavior.CREDIT -> Icons.Default.PointOfSale
                        option.id == PaymentModeRegistry.ID_UPI -> Icons.Default.QrCode
                        option.behavior == PaymentModeBehavior.UPI_LIKE -> Icons.Default.AccountBalance
                        else -> Icons.Default.Payments
                    }
                    val isSelected = selectedPaymentMode.equals(modeKey, ignoreCase = true)
                    val isCashLike = option.behavior == PaymentModeBehavior.CASH_LIKE && !isSplitOption
                    val isCreditOption = option.behavior == PaymentModeBehavior.CREDIT
                    val selectedColor = when {
                        isCashLike -> PosSuccessGreen
                        isCreditOption -> CreditAccentOrange
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val selectedContentColor = Color.White

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) selectedColor else appColors.elevatedSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) selectedColor else appColors.cardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectPaymentMode(modeKey) }
                            .testTag("pos_payment_mode_${option.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSelected) selectedContentColor else appColors.textPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = label,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isSelected) selectedContentColor else appColors.textPrimary
                            )
                        }
                    }
                }
                repeat(columnsPerRow - rowModes.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun PosSplitPaymentStrip(
    visible: Boolean,
    netPayable: Double,
    splitCashInput: String,
    splitUpiInput: String,
    isBn: Boolean,
    onSplitInputsChange: (cash: String, upi: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    var upiEditedManually by remember(netPayable) { mutableStateOf(false) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
        exit = fadeOut(tween(160)) + shrinkVertically(tween(180)),
        modifier = modifier
    ) {
        DisposableEffect(Unit) {
            onDispose {
                HardwareScannerManager.setOtherTextFieldFocused("POS_SPLIT_CASH", false)
                HardwareScannerManager.setOtherTextFieldFocused("POS_SPLIT_UPI", false)
            }
        }

        val settlement = SplitPaymentLogic.resolveSplitSettlement(
            cashInput = splitCashInput,
            upiInput = splitUpiInput,
            netPayable = netPayable
        )
        val remainingForUpi = SplitPaymentLogic.suggestComplementaryUpi(splitCashInput, netPayable)
        val needsUpiFill = abs(settlement.upiEntered - remainingForUpi) > 0.01 &&
            (settlement.cashEntered < netPayable - 0.01)

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = appColors.subtleSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .testTag("pos_split_payment_strip")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = splitCashInput,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() || it == '.' }
                            val updatedUpi = if (!upiEditedManually) {
                                SplitPaymentLogic.formatSplitInputValue(
                                    SplitPaymentLogic.suggestComplementaryUpi(clean, netPayable)
                                )
                            } else {
                                splitUpiInput
                            }
                            onSplitInputsChange(clean, updatedUpi)
                        },
                        label = {
                            Text(
                                text = if (isBn) "নগদ (Cash ₹)" else "Cash (₹)",
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = appColors.successGreen,
                            unfocusedBorderColor = appColors.cardBorder,
                            focusedContainerColor = appColors.elevatedSurface,
                            unfocusedContainerColor = appColors.elevatedSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged {
                                HardwareScannerManager.setOtherTextFieldFocused("POS_SPLIT_CASH", it.isFocused)
                            }
                            .testTag("pos_split_cash_input")
                    )

                    OutlinedTextField(
                        value = splitUpiInput,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() || it == '.' }
                            upiEditedManually = true
                            onSplitInputsChange(splitCashInput, clean)
                        },
                        label = {
                            Text(
                                text = if (isBn) "ইউপিআই (UPI ₹)" else "UPI (₹)",
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = appColors.cardBorder,
                            focusedContainerColor = appColors.elevatedSurface,
                            unfocusedContainerColor = appColors.elevatedSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged {
                                HardwareScannerManager.setOtherTextFieldFocused("POS_SPLIT_UPI", it.isFocused)
                            }
                            .testTag("pos_split_upi_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val splitStatusText = when {
                        settlement.hasDueToKhata -> if (isBn) {
                            "মোট: ₹${PosKhataBreakdownCalculator.formatAmount(settlement.totalEntered)} · বাকি ₹${PosKhataBreakdownCalculator.formatAmount(settlement.dueToKhata)}"
                        } else {
                            "Total: ₹${PosKhataBreakdownCalculator.formatAmount(settlement.totalEntered)} · Khata due ₹${PosKhataBreakdownCalculator.formatAmount(settlement.dueToKhata)}"
                        }
                        settlement.hasChangeToReturn -> if (isBn) {
                            "মোট: ₹${PosKhataBreakdownCalculator.formatAmount(settlement.totalEntered)} · ফেরত ₹${PosKhataBreakdownCalculator.formatAmount(settlement.changeToReturn)}"
                        } else {
                            "Total: ₹${PosKhataBreakdownCalculator.formatAmount(settlement.totalEntered)} · Change ₹${PosKhataBreakdownCalculator.formatAmount(settlement.changeToReturn)}"
                        }
                        else -> if (isBn) {
                            "মোট বিভাজিত: ₹${PosKhataBreakdownCalculator.formatAmount(settlement.totalEntered)}"
                        } else {
                            "Split total matches ₹${PosKhataBreakdownCalculator.formatAmount(settlement.totalEntered)}"
                        }
                    }
                    Text(
                        text = splitStatusText,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            settlement.hasDueToKhata -> appColors.dangerAccent
                            settlement.hasChangeToReturn -> appColors.successGreen
                            else -> MaterialTheme.colorScheme.primary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (needsUpiFill) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    upiEditedManually = false
                                    onSplitInputsChange(
                                        splitCashInput,
                                        SplitPaymentLogic.formatSplitInputValue(remainingForUpi)
                                    )
                                }
                                .testTag("pos_split_fill_upi_button")
                        ) {
                            Text(
                                text = if (isBn) "বাকি UPI ₹${PosKhataBreakdownCalculator.formatAmount(remainingForUpi)}"
                                else "Fill UPI ₹${PosKhataBreakdownCalculator.formatAmount(remainingForUpi)}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PosRecvAndCustomerRow(
    isCreditMode: Boolean,
    isSplitMode: Boolean,
    effectiveCashReceived: Double,
    finalTotal: Double,
    selectedCustomer: Customer?,
    selectedCustomerPreviousDue: Double,
    khataBreakdown: PosKhataBreakdown,
    depositExtraToKhata: Boolean,
    highlightCustomerError: Boolean,
    isBn: Boolean,
    onOpenCashCalculator: () -> Unit,
    onOpenSelectCustomer: () -> Unit,
    onClearCustomer: () -> Unit,
    onOpenAddCustomer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val due = (finalTotal - effectiveCashReceived).coerceAtLeast(0.0)
    val excess = (effectiveCashReceived - finalTotal).coerceAtLeast(0.0)
    val hasDue = due > 0.005
    val hasExcess = excess > 0.005
    val isDepositingExtra = selectedCustomer != null && hasExcess && depositExtraToKhata
    val effectiveChangeToReturn = if (isDepositingExtra) 0.0 else excess
    val projectedBalanceAfterSale = khataBreakdown.rawProjectedBalance
    val settlementPreview = PosCreditSaleLogic.calculateSettlementPreview(
        effectiveReceived = effectiveCashReceived,
        netPayable = finalTotal
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Entire Recv / Paid box is clickable to open Cash Calculator
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = appColors.elevatedSurface,
            border = BorderStroke(
                1.dp,
                when {
                    isCreditMode && hasDue -> CreditAccentOrange
                    settlementPreview.hasChangeToReturn -> appColors.successGreen
                    settlementPreview.hasBalanceDue -> appColors.dangerAccent
                    else -> appColors.cardBorder
                }
            ),
            modifier = Modifier
                .weight(1.35f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenCashCalculator() }
                .testTag("pos_recv_box")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Payments,
                        contentDescription = if (isBn) "টাকা হিসাব করুন" else "Open cash calculator",
                        tint = when {
                            isCreditMode -> CreditAccentOrange
                            settlementPreview.hasBalanceDue -> appColors.dangerAccent
                            else -> appColors.successGreen
                        },
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val recvPrefix = when {
                            isCreditMode -> if (isBn) "জমা:" else "Paid:"
                            isSplitMode -> if (isBn) "মোট:" else "Recv:"
                            else -> if (isBn) "প্রাপ্ত:" else "Recv:"
                        }
                        Text(
                            text = "$recvPrefix ₹${PosKhataBreakdownCalculator.formatAmount(effectiveCashReceived)}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        when {
                            isDepositingExtra -> {
                                val isAdvance = projectedBalanceAfterSale < -0.005
                                Text(
                                    text = if (isAdvance) {
                                        "${if (isBn) "নতুন অগ্রিম:" else "New Adv:"} ₹${PosKhataBreakdownCalculator.formatAmount(khataBreakdown.newAdvanceBalance)}"
                                    } else {
                                        "${if (isBn) "নতুন বাকি:" else "New Due:"} ₹${PosKhataBreakdownCalculator.formatAmount(khataBreakdown.newTotalDue)}"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isAdvance || !khataBreakdown.hasNewDue) appColors.successGreen else CreditAccentOrange,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("pos_recv_inline_change")
                                )
                            }
                            effectiveChangeToReturn > 0.005 -> {
                                Text(
                                    text = "${if (isBn) "ফেরত:" else "Change:"} ₹${PosKhataBreakdownCalculator.formatAmount(effectiveChangeToReturn)}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = appColors.successGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("pos_recv_inline_change")
                                )
                            }
                            hasDue || isCreditMode -> {
                                val dueHint = if (selectedCustomer != null) {
                                    "${if (isBn) "বাকি:" else "Due:"} ₹${PosKhataBreakdownCalculator.formatAmount(due)} → Khata"
                                } else {
                                    "${if (isBn) "বাকি:" else "Due:"} ₹${PosKhataBreakdownCalculator.formatAmount(due)}"
                                }
                                Text(
                                    text = dueHint,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isCreditMode) CreditAccentOrange else appColors.dangerAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("pos_recv_inline_due")
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = appColors.subtleSurface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "Calc",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        val showRedCustomerBorder = highlightCustomerError || (isCreditMode && selectedCustomer == null)
        val customerDueSuffix = selectedCustomer?.let {
            PosKhataBreakdownCalculator.formatDueSuffix(selectedCustomerPreviousDue, isBn)
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (showRedCustomerBorder) appColors.lightRedTint else appColors.elevatedSurface,
            border = BorderStroke(
                if (showRedCustomerBorder) 1.5.dp else 1.dp,
                if (showRedCustomerBorder) appColors.dangerAccent else appColors.cardBorder
            ),
            modifier = Modifier
                .weight(1.35f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenSelectCustomer() }
                .testTag("pos_customer_selector")
        ) {
            Row(
                modifier = Modifier.padding(
                    start = 8.dp,
                    end = if (selectedCustomer != null) 2.dp else 8.dp,
                    top = 4.dp,
                    bottom = 4.dp
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = if (selectedCustomerPreviousDue > 0.005 || showRedCustomerBorder) {
                        appColors.dangerAccent
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = selectedCustomer?.name ?: (if (isBn) "গ্রাহক" else "Customer"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (showRedCustomerBorder) appColors.dangerAccent else appColors.textPrimary,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (customerDueSuffix != null) {
                        Text(
                            text = customerDueSuffix,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false,
                            color = if (selectedCustomerPreviousDue > 0.005) appColors.dangerAccent else appColors.successGreen,
                            modifier = Modifier.testTag("pos_customer_selector_due_badge")
                        )
                    }
                }
                if (selectedCustomer != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onClearCustomer() }
                            .testTag("pos_customer_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "গ্রাহক সরান" else "Clear customer",
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = appColors.returnTint,
            border = BorderStroke(1.dp, appColors.returnBorder),
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenAddCustomer() }
                .testTag("pos_add_customer_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.PersonAdd,
                    contentDescription = if (isBn) "নতুন গ্রাহক যোগ করুন" else "Add Customer",
                    tint = appColors.returnBorder,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
fun PosSmartQuickCashRow(
    finalTotal: Double,
    effectiveCashReceived: Double,
    splitCashAmount: Double,
    isCreditMode: Boolean,
    isSplitMode: Boolean,
    isBn: Boolean,
    onSelectChipAmount: (amount: Double, isExact: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val chips = remember(finalTotal, isCreditMode, isBn) {
        SmartCashChipCalculator.generateChips(
            netPayable = finalTotal,
            isCreditMode = isCreditMode,
            isBn = isBn
        )
    }
    val compareAmount = if (isSplitMode) splitCashAmount else effectiveCashReceived

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(chips, key = { "${it.label}_${it.amount}" }) { chip ->
            val isSelected = abs(compareAmount - chip.amount) < 0.01
            val chipActiveBorder = if (isCreditMode) CreditAccentOrange else appColors.successGreen
            val chipActiveText = if (isCreditMode) CreditAccentOrange else appColors.successGreen
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) appColors.selectedQuickCashBg else appColors.elevatedSurface,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) chipActiveBorder else appColors.cardBorder
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelectChipAmount(chip.amount, chip.isExact) }
                    .testTag("pos_quick_cash_chip_${chip.amount.toInt()}")
            ) {
                Text(
                    text = chip.label,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) chipActiveText else appColors.textPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosDiscountRoundOffSavingsRow(
    calculatedDiscount: Double,
    roundOffResult: RoundOffResult,
    savingsBreakdown: PosSavingsBreakdown,
    rawSubtotal: Double,
    isBn: Boolean,
    onOpenDiscountDialog: () -> Unit,
    onClearDiscount: () -> Unit,
    onSelectRoundOffMode: (RoundOffMode) -> Unit,
    formatStockValue: (Double) -> String,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    var showRoundOffMenu by remember { mutableStateOf(false) }
    var showSavingsMenu by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // + Discount chip with quick clear (X) when discount > 0
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = if (calculatedDiscount > 0.005) appColors.lightRedTint else appColors.elevatedSurface,
                border = BorderStroke(
                    1.dp,
                    if (calculatedDiscount > 0.005) appColors.dangerAccent.copy(alpha = 0.5f) else appColors.cardBorder
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .clickable { onOpenDiscountDialog() }
                    .testTag("pos_discount_chip")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(
                        start = 7.dp,
                        end = if (calculatedDiscount > 0.005) 3.dp else 7.dp,
                        top = 4.dp,
                        bottom = 4.dp
                    )
                ) {
                    Text(
                        text = if (calculatedDiscount > 0.005) {
                            "-₹${"%.2f".format(calculatedDiscount)}"
                        } else {
                            if (isBn) "+ ছাড়" else "+ Discount"
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (calculatedDiscount > 0.005) appColors.dangerAccent else appColors.textPrimary
                    )
                    if (calculatedDiscount > 0.005) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .clickable { onClearDiscount() }
                                .testTag("pos_discount_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "ছাড় মুছুন" else "Clear discount",
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            // Smart Round Off chip + dropdown selector (Off / Nearest / Floor) with visible delta
            Box {
                val isRoundActive = roundOffResult.isActive
                val deltaText = RoundOffCalculator.formatSignedDelta(roundOffResult.delta, isBn)
                val roundChipText = when (roundOffResult.mode) {
                    RoundOffMode.OFF -> if (isBn) "রাউন্ড অফ" else "Round Off"
                    RoundOffMode.NEAREST -> if (roundOffResult.hasNonZeroDelta) {
                        "${if (isBn) "রাউন্ড" else "Round"} ($deltaText)"
                    } else {
                        if (isBn) "রাউন্ড (₹০)" else "Nearest (₹0)"
                    }
                    RoundOffMode.FLOOR -> if (roundOffResult.hasNonZeroDelta) {
                        "${if (isBn) "ফ্লোর" else "Floor"} ($deltaText)"
                    } else {
                        if (isBn) "ফ্লোর (₹০)" else "Floor (₹0)"
                    }
                    RoundOffMode.CEIL -> if (roundOffResult.hasNonZeroDelta) {
                        "${if (isBn) "সিল" else "Ceil"} ($deltaText)"
                    } else {
                        if (isBn) "সিল (₹০)" else "Ceil (₹0)"
                    }
                }
                val roundChipTint = when {
                    !isRoundActive -> appColors.textPrimary
                    roundOffResult.delta < -0.005 -> appColors.successGreen
                    roundOffResult.delta > 0.005 -> CreditAccentOrange
                    else -> MaterialTheme.colorScheme.primary
                }

                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (isRoundActive) appColors.subtleSurface else appColors.elevatedSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isRoundActive) roundChipTint.copy(alpha = 0.75f) else appColors.cardBorder
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable { showRoundOffMenu = true }
                        .testTag("pos_round_off_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 7.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = roundChipText,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = roundChipTint
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = if (isBn) "রাউন্ড অফ বিকল্প" else "Round off options",
                            tint = roundChipTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showRoundOffMenu,
                    onDismissRequest = { showRoundOffMenu = false }
                ) {
                    RoundOffMode.entries.forEach { optionMode ->
                        val preview = RoundOffCalculator.calculate(
                            amountBeforeRoundOff = roundOffResult.amountBeforeRoundOff,
                            mode = optionMode
                        )
                        val isOptionSelected = roundOffResult.mode == optionMode
                        val optionDelta = if (optionMode == RoundOffMode.OFF) {
                            ""
                        } else {
                            " (${RoundOffCalculator.formatSignedDelta(preview.delta, isBn)})"
                        }
                        val previewTotal = PosKhataBreakdownCalculator.formatAmount(preview.finalTotal)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${optionMode.label(isBn)}$optionDelta → ₹$previewTotal",
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isOptionSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (isOptionSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onSelectRoundOffMode(optionMode)
                                showRoundOffMenu = false
                            },
                            modifier = Modifier.testTag("pos_round_off_option_${optionMode.key}")
                        )
                    }
                }
            }

            // Total Save badge (MRP + Wholesale + Bill Discount + Downward Round Off)
            Box {
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = appColors.lightGreenTint,
                    border = BorderStroke(1.dp, appColors.selectedQuickCashBg),
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(enabled = savingsBreakdown.totalSaved > 0.005) {
                            showSavingsMenu = true
                        }
                        .testTag("pos_save_badge")
                ) {
                    Text(
                        text = "${if (isBn) "সাশ্রয়" else "Save"} ₹${formatStockValue(savingsBreakdown.totalSaved)}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.successGreen,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }

                DropdownMenu(
                    expanded = showSavingsMenu,
                    onDismissRequest = { showSavingsMenu = false }
                ) {
                    if (savingsBreakdown.mrpSavings > 0.005) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${if (isBn) "MRP ছাড়" else "MRP Savings"}: ₹${PosKhataBreakdownCalculator.formatAmount(savingsBreakdown.mrpSavings)}",
                                    fontSize = 12.sp
                                )
                            },
                            onClick = { showSavingsMenu = false }
                        )
                    }
                    if (savingsBreakdown.wholesaleSavings > 0.005) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${if (isBn) "পাইকারি সাশ্রয়" else "Wholesale Savings"}: ₹${PosKhataBreakdownCalculator.formatAmount(savingsBreakdown.wholesaleSavings)}",
                                    fontSize = 12.sp
                                )
                            },
                            onClick = { showSavingsMenu = false }
                        )
                    }
                    if (savingsBreakdown.billDiscountSavings > 0.005) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${if (isBn) "বিল ছাড়" else "Bill Discount"}: ₹${PosKhataBreakdownCalculator.formatAmount(savingsBreakdown.billDiscountSavings)}",
                                    fontSize = 12.sp
                                )
                            },
                            onClick = { showSavingsMenu = false }
                        )
                    }
                    if (savingsBreakdown.roundOffSavings > 0.005) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${if (isBn) "রাউন্ড অফ সাশ্রয়" else "Round-Off Saved"}: ₹${PosKhataBreakdownCalculator.formatAmount(savingsBreakdown.roundOffSavings)}",
                                    fontSize = 12.sp
                                )
                            },
                            onClick = { showSavingsMenu = false }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Text(
            text = "${if (isBn) "উপমোট" else "Subtotal"}: ₹${"%.2f".format(rawSubtotal)}",
            fontSize = 11.5.sp,
            color = appColors.textSecondary
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosCouponLoyaltyAndRepeatRow(
    selectedCustomer: Customer?,
    customerHasPriorBills: Boolean,
    appliedCouponCode: String,
    appliedCouponDiscount: Double,
    redeemedPoints: Double,
    loyaltyDiscountAmount: Double,
    isBn: Boolean,
    onOpenCouponLoyalty: () -> Unit,
    onRepeatLastBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val hasBenefit = appliedCouponDiscount > 0.005 || loyaltyDiscountAmount > 0.005
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (hasBenefit) appColors.lightGreenTint else appColors.elevatedSurface,
            border = BorderStroke(
                1.dp,
                if (hasBenefit) appColors.successGreen.copy(alpha = 0.6f) else appColors.cardBorder
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenCouponLoyalty() }
                .testTag("pos_points_coupon_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Payments,
                    contentDescription = null,
                    tint = if (hasBenefit) appColors.successGreen else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
                val label = buildString {
                    if (appliedCouponCode.isNotBlank() && appliedCouponDiscount > 0.005) {
                        append("$appliedCouponCode -₹${PosKhataBreakdownCalculator.formatAmount(appliedCouponDiscount)}")
                    }
                    if (redeemedPoints > 0.005 && loyaltyDiscountAmount > 0.005) {
                        if (isNotEmpty()) append(" • ")
                        append("${redeemedPoints.toLong()} ${if (isBn) "পয়েন্ট" else "pts"} -₹${PosKhataBreakdownCalculator.formatAmount(loyaltyDiscountAmount)}")
                    }
                    if (isEmpty()) {
                        append(if (isBn) "পয়েন্ট ও কুপন" else "Points & Coupon")
                    }
                }
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hasBenefit) appColors.successGreen else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (selectedCustomer != null && customerHasPriorBills) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = appColors.infoTint,
                border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onRepeatLastBill() }
                    .testTag("pos_repeat_last_bill_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PointOfSale,
                        contentDescription = null,
                        tint = appColors.infoAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isBn) "আগের বিল রিপিট" else "Repeat Last Bill",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.infoAccent,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

