package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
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
import com.example.data.model.Customer
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import com.example.ui.model.CartItem
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.PosSuccessGreen
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.PosCartLogic
import com.example.util.PosCreditSaleLogic
import com.example.util.PosKhataBreakdown
import com.example.util.PosKhataBreakdownCalculator
import com.example.util.PosSavingsBreakdown
import com.example.util.RoundOffMode
import com.example.util.RoundOffResult
import com.example.util.SplitPaymentLogic
import java.util.Locale
import kotlin.math.abs

private val CreditAccentOrange = Color(0xFFEA580C)

@Composable
fun PosPhoneBottomBillBar(
    itemCount: Int,
    totalAmount: Double,
    isBn: Boolean,
    onViewBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primary,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onViewBill() }
            .testTag("floating_cart_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.ShoppingBag,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                val formattedTotal = "₹${PosCartLogic.formatCleanNumber(totalAmount)}"
                val countLabel = if (isBn) {
                    "$itemCount টি পণ্য • $formattedTotal"
                } else {
                    "$itemCount ${if (itemCount == 1) "item" else "items"} • $formattedTotal"
                }
                Text(
                    text = countLabel,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(9.dp))
                    .clickable { onViewBill() }
                    .testTag("pos_bottom_view_bill_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isBn) "বিল দেখুন" else "View Bill",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PosCompactTabletCartRow(
    item: CartItem,
    isBn: Boolean,
    onUpdateItemQty: (String, Double) -> Unit,
    onTapItemQuantity: (CartItem) -> Unit,
    onEditItemPrice: (CartItem) -> Unit,
    onToggleWholesale: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    var showRowMenu by remember(item.id) { mutableStateOf(false) }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onRemoveItem(item.id)
                true
            } else {
                false
            }
        }
    )

    val displayName = if (isBn && item.product.nameBn.isNotBlank()) {
        item.product.nameBn
    } else {
        item.product.nameEn.ifBlank { item.product.nameBn }
    }
    val qtyLabel = PosCartLogic.formatCleanNumber(item.quantity)
    val canWholesale = item.product.wholesalePrice > 0.0 &&
        item.variantBarcode.isBlank() &&
        !PosCartLogic.isFreeGiftLine(item)

    Box(modifier = modifier.fillMaxWidth()) {
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = false,
            enableDismissFromEndToStart = true,
            backgroundContent = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(appColors.dangerAccent)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = if (isBn) "মুছুন" else "Delete",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        ) {
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                border = BorderStroke(1.dp, appColors.cardBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        onClick = { onTapItemQuantity(item) },
                        onLongClick = { showRowMenu = true }
                    )
                    .testTag("cart_row_${item.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Item Name + Rate
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            lineHeight = 14.sp,
                            color = appColors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "₹${PosCartLogic.formatCleanNumber(item.unitPrice)}/${item.unitType}${if (item.isWholesaleApplied) " • WS" else ""}",
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            color = if (item.isWholesaleApplied) appColors.successGreen else appColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Compact Qty Stepper [−] qty [+]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = appColors.lightRedTint,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onUpdateItemQty(
                                        item.id,
                                        PosCartLogic.nextDecrementQty(item.quantity, item.unitType)
                                    )
                                }
                                .testTag("cart_qty_dec_${item.id}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = "Decrease quantity",
                                    tint = appColors.dangerAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier
                                .heightIn(min = 26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onTapItemQuantity(item) }
                                .testTag("cart_qty_box_${item.id}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = qtyLabel,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = PosSuccessGreen,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onUpdateItemQty(
                                        item.id,
                                        PosCartLogic.nextIncrementQty(item.quantity, item.unitType)
                                    )
                                }
                                .testTag("cart_qty_inc_${item.id}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Increase quantity",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }

                    // Line Total
                    Text(
                        text = "₹${"%.2f".format(item.subtotal)}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("cart_line_total_${item.id}")
                    )
                }
            }
        }

        DropdownMenu(
            expanded = showRowMenu,
            onDismissRequest = { showRowMenu = false },
            modifier = Modifier.testTag("cart_row_menu_${item.id}")
        ) {
            DropdownMenuItem(
                text = { Text(if (isBn) "দাম পরিবর্তন (Edit Price)" else "Edit Price") },
                leadingIcon = {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    showRowMenu = false
                    onEditItemPrice(item)
                },
                modifier = Modifier.testTag("cart_menu_edit_price_${item.id}")
            )
            DropdownMenuItem(
                text = { Text(if (isBn) "পরিমাণ / একক" else "Edit Quantity / Unit") },
                leadingIcon = {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                onClick = {
                    showRowMenu = false
                    onTapItemQuantity(item)
                }
            )
            if (canWholesale) {
                DropdownMenuItem(
                    text = {
                        Text(
                            if (item.isWholesaleApplied) {
                                if (isBn) "খুচরা দামে ফিরুন" else "Switch to Retail Price"
                            } else {
                                if (isBn) "পাইকারি দাম প্রয়োগ" else "Apply Wholesale Price"
                            }
                        )
                    },
                    onClick = {
                        showRowMenu = false
                        onToggleWholesale(item.id)
                    }
                )
            }
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isBn) "মুছে ফেলুন" else "Delete Line",
                        color = appColors.dangerAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = null,
                        tint = appColors.dangerAccent,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    showRowMenu = false
                    onRemoveItem(item.id)
                },
                modifier = Modifier.testTag("cart_menu_delete_${item.id}")
            )
        }
    }
}

@Composable
fun PosEditLinePriceDialog(
    item: CartItem,
    isBn: Boolean,
    onDismissRequest: () -> Unit,
    onSavePrice: (Double) -> Unit
) {
    var priceText by remember(item.id, item.unitPrice) {
        mutableStateOf(PosCartLogic.formatCleanNumber(item.unitPrice))
    }
    val itemName = if (isBn && item.product.nameBn.isNotBlank()) item.product.nameBn else item.product.nameEn.ifBlank { item.product.nameBn }
    val parsed = priceText.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.testTag("pos_edit_price_dialog"),
        title = {
            Text(
                text = if (isBn) "দাম পরিবর্তন করুন" else "Edit Unit Price",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "$itemName (${PosCartLogic.formatCleanNumber(item.quantity)} ${item.unitType})",
                    fontSize = 13.sp,
                    color = MaterialTheme.appColors.textSecondary
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { raw ->
                        priceText = raw.filter { it.isDigit() || it == '.' }
                    },
                    label = { Text(if (isBn) "নতুন দর (₹ / ${item.unitType})" else "New Rate (₹ / ${item.unitType})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_edit_price_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        },
        confirmButton = {
            Button(
                enabled = parsed != null && parsed >= 0.0,
                onClick = {
                    if (parsed != null && parsed >= 0.0) {
                        onSavePrice(parsed)
                    }
                },
                modifier = Modifier.testTag("pos_edit_price_save")
            ) {
                Text(if (isBn) "সংরক্ষণ" else "Save")
            }
        }
    )
}

@Composable
fun PosTabletBillFooter(
    visiblePaymentModes: List<PaymentModeOption>,
    selectedPaymentMode: String,
    splitCashInput: String,
    splitUpiInput: String,
    effectiveCashReceived: Double,
    finalTotal: Double,
    rawSubtotal: Double,
    calculatedDiscount: Double,
    roundOffResult: RoundOffResult,
    savingsBreakdown: PosSavingsBreakdown,
    appliedCouponCode: String,
    appliedCouponDiscount: Double,
    redeemedLoyaltyPoints: Double,
    loyaltyDiscountAmount: Double,
    selectedCustomer: Customer?,
    selectedCustomerPreviousDue: Double,
    khataBreakdown: PosKhataBreakdown,
    depositExtraToKhata: Boolean,
    customerHasPriorBills: Boolean,
    highlightCustomerError: Boolean,
    isCompletingSale: Boolean,
    isBn: Boolean,
    onSelectPaymentMode: (String) -> Unit,
    onCashReceivedChange: (String?) -> Unit,
    onSplitInputsChange: (String, String) -> Unit,
    onToggleDepositExtraToKhata: (Boolean) -> Unit,
    onOpenCashCalculator: () -> Unit,
    onOpenSelectCustomer: () -> Unit,
    onClearCustomer: () -> Unit,
    onOpenAddCustomer: () -> Unit,
    onOpenDiscountDialog: () -> Unit,
    onClearDiscount: () -> Unit,
    onSelectRoundOffMode: (RoundOffMode) -> Unit,
    onOpenCouponLoyalty: () -> Unit,
    onRepeatLastBill: () -> Unit,
    onClearCart: () -> Unit,
    onCompleteSale: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val isCreditMode = selectedPaymentMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true)
    val isSplitMode = selectedPaymentMode.equals(PosCreditSaleLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)
    val due = (finalTotal - effectiveCashReceived).coerceAtLeast(0.0)
    val excess = (effectiveCashReceived - finalTotal).coerceAtLeast(0.0)
    val hasDue = due > 0.005
    val isDepositingExtra = selectedCustomer != null && excess > 0.005 && depositExtraToKhata
    val displayChangeToReturn = if (isDepositingExtra) 0.0 else excess
    var showMoreDialog by remember { mutableStateOf(false) }

    Surface(
        color = appColors.cardSurface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("pos_tablet_bill_footer")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
            // Row 1: Cash | UPI | Split | Credit segmented control
            TabletPaymentSegmentedRow(
                visiblePaymentModes = visiblePaymentModes,
                selectedPaymentMode = selectedPaymentMode,
                isBn = isBn,
                onSelectPaymentMode = onSelectPaymentMode
            )

            PosSplitPaymentStrip(
                visible = isSplitMode,
                netPayable = finalTotal,
                splitCashInput = splitCashInput,
                splitUpiInput = splitUpiInput,
                isBn = isBn,
                onSplitInputsChange = onSplitInputsChange
            )

            // Row 2: Received + Calc AND Customer picker + Add Customer in ONE row
            PosRecvAndCustomerRow(
                isCreditMode = isCreditMode,
                isSplitMode = isSplitMode,
                effectiveCashReceived = effectiveCashReceived,
                finalTotal = finalTotal,
                selectedCustomer = selectedCustomer,
                selectedCustomerPreviousDue = selectedCustomerPreviousDue,
                khataBreakdown = khataBreakdown,
                depositExtraToKhata = depositExtraToKhata,
                highlightCustomerError = highlightCustomerError,
                isBn = isBn,
                onOpenCashCalculator = onOpenCashCalculator,
                onOpenSelectCustomer = onOpenSelectCustomer,
                onClearCustomer = onClearCustomer,
                onOpenAddCustomer = onOpenAddCustomer
            )

            if (selectedCustomer != null) {
                PosKhataSummaryCard(
                    breakdown = khataBreakdown,
                    isBn = isBn,
                    onToggleDepositExtraToKhata = onToggleDepositExtraToKhata
                )
            }

            // Row 3: Quick cash chips (Exact, 20, 50, 100, 200, 500) in ONE horizontal row
            TabletQuickCashRow(
                finalTotal = finalTotal,
                effectiveCashReceived = effectiveCashReceived,
                splitCashAmount = splitCashInput.toDoubleOrNull() ?: 0.0,
                isCreditMode = isCreditMode,
                isSplitMode = isSplitMode,
                isBn = isBn,
                onSelectChipAmount = { amount, isExact ->
                    val formatted = if (amount % 1.0 == 0.0) {
                        "${amount.toInt()}"
                    } else {
                        String.format(Locale.US, "%.2f", amount)
                    }
                    if (isSplitMode) {
                        val remainingUpi = SplitPaymentLogic.suggestComplementaryUpi(formatted, finalTotal)
                        onSplitInputsChange(formatted, SplitPaymentLogic.formatSplitInputValue(remainingUpi))
                    } else if (!isCreditMode && isExact) {
                        onCashReceivedChange(null)
                    } else {
                        onCashReceivedChange(formatted)
                    }
                }
            )

            // Row 4: Discount / Rounding / Points & Coupon collapsed behind one "More" chip
            val hasMoreActive = calculatedDiscount > 0.005 ||
                roundOffResult.isActive ||
                appliedCouponDiscount > 0.005 ||
                loyaltyDiscountAmount > 0.005
            val moreActiveSummary = remember(
                calculatedDiscount,
                roundOffResult,
                appliedCouponDiscount,
                loyaltyDiscountAmount,
                savingsBreakdown.totalSaved,
                rawSubtotal,
                isBn
            ) {
                val parts = mutableListOf<String>()
                if (calculatedDiscount > 0.005) {
                    parts.add("-₹${PosCartLogic.formatCleanNumber(calculatedDiscount)}")
                }
                if (appliedCouponDiscount > 0.005 || loyaltyDiscountAmount > 0.005) {
                    parts.add(
                        "${if (isBn) "কুপন/পয়েন্ট" else "Offer"} -₹${
                            PosCartLogic.formatCleanNumber(appliedCouponDiscount + loyaltyDiscountAmount)
                        }"
                    )
                }
                if (roundOffResult.isActive && roundOffResult.hasNonZeroDelta) {
                    parts.add(roundOffResult.mode.label(isBn))
                }
                if (parts.isEmpty()) {
                    if (savingsBreakdown.totalSaved > 0.005) {
                        "${if (isBn) "উপমোট" else "Sub"} ₹${"%.0f".format(rawSubtotal)} • ${if (isBn) "সাশ্রয়" else "Save"} ₹${PosCartLogic.formatCleanNumber(savingsBreakdown.totalSaved)}"
                    } else {
                        "${if (isBn) "উপমোট" else "Subtotal"}: ₹${"%.2f".format(rawSubtotal)}"
                    }
                } else {
                    parts.joinToString(" • ")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (hasMoreActive) MaterialTheme.colorScheme.primaryContainer else appColors.elevatedSurface,
                    border = BorderStroke(
                        1.dp,
                        if (hasMoreActive) MaterialTheme.colorScheme.primary else appColors.cardBorder
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showMoreDialog = true }
                        .testTag("pos_tablet_more_options_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = if (hasMoreActive) MaterialTheme.colorScheme.onPrimaryContainer else appColors.textPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isBn) "আরও (ছাড়/রাউন্ড/কুপন)" else "More",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasMoreActive) MaterialTheme.colorScheme.onPrimaryContainer else appColors.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = if (hasMoreActive) MaterialTheme.colorScheme.onPrimaryContainer else appColors.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = moreActiveSummary,
                    fontSize = 11.sp,
                    color = if (hasMoreActive) MaterialTheme.colorScheme.primary else appColors.textSecondary,
                    fontWeight = if (hasMoreActive) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            }

            // Row 5: Net Payable (large) and "Change to return" (large, green, visible whenever Received > total)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = if (isBn) "মোট প্রদেয়:" else "Net Payable:",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "₹${"%.2f".format(finalTotal)}",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("pos_tablet_net_payable")
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                when {
                    displayChangeToReturn > 0.005 -> {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.lightGreenTint,
                            border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("pos_change_to_return_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isBn) "ফেরত:" else "Change to return:",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = appColors.successGreen,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = "₹${"%.2f".format(displayChangeToReturn)}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.5.sp,
                                    color = appColors.successGreen,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    selectedCustomer == null && hasDue -> {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenSelectCustomer() }
                                .testTag("pos_balance_due_banner")
                        ) {
                            Text(
                                text = "${if (isBn) "বাকি:" else "Due:"} ₹${"%.2f".format(due)}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.5.sp,
                                color = if (isCreditMode) CreditAccentOrange else appColors.dangerAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Row 6: Cancel and Pay buttons, always visible
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    enabled = !isCompletingSale,
                    onClick = onClearCart,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, appColors.dangerAccent),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .testTag("pos_cancel_button")
                ) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isBn) "বাতিল" else "Cancel",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    enabled = !isCompletingSale,
                    onClick = onCompleteSale,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            isCreditMode -> CreditAccentOrange
                            hasDue && selectedCustomer != null -> CreditAccentOrange
                            else -> MaterialTheme.colorScheme.primary
                        },
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1.8f)
                        .heightIn(min = 46.dp)
                        .testTag("pos_pay_button")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when {
                                isCompletingSale -> if (isBn) "সংরক্ষণ হচ্ছে..." else "Saving..."
                                isCreditMode -> "✓ ₹${"%.2f".format(finalTotal)} Credit Sale"
                                isSplitMode && hasDue && selectedCustomer != null ->
                                    "✓ ₹${"%.2f".format(finalTotal)} Split + Khata"
                                hasDue && selectedCustomer != null ->
                                    "✓ ₹${"%.2f".format(finalTotal)} Pay + Khata"
                                isSplitMode ->
                                    "✓ ₹${"%.2f".format(finalTotal)} Split Pay"
                                else -> "✓ ₹${"%.2f".format(finalTotal)} Pay"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if ((isCreditMode || hasDue) && !isCompletingSale && selectedCustomer != null) {
                            Text(
                                text = PosKhataBreakdownCalculator.formatCreditButtonDueSubLine(
                                    newTotalDue = khataBreakdown.newTotalDue,
                                    isBn = isBn
                                ),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("pos_credit_button_due_subline")
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMoreDialog) {
        PosBillMoreOptionsDialog(
            calculatedDiscount = calculatedDiscount,
            roundOffResult = roundOffResult,
            savingsBreakdown = savingsBreakdown,
            rawSubtotal = rawSubtotal,
            selectedCustomer = selectedCustomer,
            customerHasPriorBills = customerHasPriorBills,
            appliedCouponCode = appliedCouponCode,
            appliedCouponDiscount = appliedCouponDiscount,
            redeemedLoyaltyPoints = redeemedLoyaltyPoints,
            loyaltyDiscountAmount = loyaltyDiscountAmount,
            isBn = isBn,
            onOpenDiscountDialog = {
                showMoreDialog = false
                onOpenDiscountDialog()
            },
            onClearDiscount = onClearDiscount,
            onSelectRoundOffMode = onSelectRoundOffMode,
            onOpenCouponLoyalty = {
                showMoreDialog = false
                onOpenCouponLoyalty()
            },
            onRepeatLastBill = {
                showMoreDialog = false
                onRepeatLastBill()
            },
            onDismissRequest = { showMoreDialog = false }
        )
    }
}

@Composable
private fun TabletPaymentSegmentedRow(
    visiblePaymentModes: List<PaymentModeOption>,
    selectedPaymentMode: String,
    isBn: Boolean,
    onSelectPaymentMode: (String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val coreModes = remember(visiblePaymentModes) {
        val findOrDefault = { id: String, fallback: PaymentModeOption ->
            visiblePaymentModes.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: fallback
        }
        listOf(
            findOrDefault(
                PaymentModeRegistry.ID_CASH,
                PaymentModeOption(PaymentModeRegistry.ID_CASH, "Cash", "নগদ", PaymentModeBehavior.CASH_LIKE, true, false, 0)
            ),
            findOrDefault(
                PaymentModeRegistry.ID_UPI,
                PaymentModeOption(PaymentModeRegistry.ID_UPI, "UPI", "UPI", PaymentModeBehavior.UPI_LIKE, true, false, 1)
            ),
            PaymentModeOption(PaymentModeRegistry.ID_SPLIT, "Split", "নগদ+UPI", PaymentModeBehavior.CASH_LIKE, true, false, 2),
            findOrDefault(
                PaymentModeRegistry.ID_CREDIT,
                PaymentModeOption(PaymentModeRegistry.ID_CREDIT, "Credit", "বাকি", PaymentModeBehavior.CREDIT, true, false, 3)
            )
        )
    }
    val customModes = remember(visiblePaymentModes) {
        visiblePaymentModes.filter {
            !it.id.equals(PaymentModeRegistry.ID_CASH, ignoreCase = true) &&
                !it.id.equals(PaymentModeRegistry.ID_UPI, ignoreCase = true) &&
                !it.id.equals(PaymentModeRegistry.ID_SPLIT, ignoreCase = true) &&
                !it.id.equals(PaymentModeRegistry.ID_CREDIT, ignoreCase = true)
        }
    }
    var showCustomMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            coreModes.forEach { option ->
                val modeKey = option.storageKey
                val isSelected = selectedPaymentMode.equals(modeKey, ignoreCase = true)
                val label = when (option.id) {
                    PaymentModeRegistry.ID_CASH -> if (isBn) "নগদ" else "Cash"
                    PaymentModeRegistry.ID_UPI -> "UPI"
                    PaymentModeRegistry.ID_SPLIT -> if (isBn) "নগদ+UPI" else "Split"
                    PaymentModeRegistry.ID_CREDIT -> if (isBn) "বাকি" else "Credit"
                    else -> option.displayLabel(isBn)
                }
                val selectedBg = when (option.id) {
                    PaymentModeRegistry.ID_CASH -> PosSuccessGreen
                    PaymentModeRegistry.ID_CREDIT -> CreditAccentOrange
                    else -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (isSelected) selectedBg else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .clickable { onSelectPaymentMode(modeKey) }
                        .testTag("pos_payment_mode_${option.id}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) Color.White else appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (customModes.isNotEmpty()) {
                val isCustomSelected = customModes.any { selectedPaymentMode.equals(it.storageKey, ignoreCase = true) }
                Box {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = if (isCustomSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .clickable { showCustomMenu = true }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = if (isBn) "অন্য পেমেন্ট" else "Custom modes",
                                tint = if (isCustomSelected) Color.White else appColors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showCustomMenu,
                        onDismissRequest = { showCustomMenu = false }
                    ) {
                        customModes.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.displayLabel(isBn)) },
                                onClick = {
                                    showCustomMenu = false
                                    onSelectPaymentMode(opt.storageKey)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletQuickCashRow(
    finalTotal: Double,
    effectiveCashReceived: Double,
    splitCashAmount: Double,
    isCreditMode: Boolean,
    isSplitMode: Boolean,
    isBn: Boolean,
    onSelectChipAmount: (amount: Double, isExact: Boolean) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val compareAmount = if (isSplitMode) splitCashAmount else effectiveCashReceived
    val exactLabel = if (isCreditMode) {
        if (isBn) "সম্পূর্ণ বাকি" else "Full Credit"
    } else {
        if (isBn) "সঠিক" else "Exact"
    }
    val exactAmount = if (isCreditMode) 0.0 else finalTotal
    val presets = remember(exactAmount, exactLabel) {
        listOf(Triple(exactLabel, exactAmount, true)) +
            listOf(20.0, 50.0, 100.0, 200.0, 500.0).map { Triple("₹${it.toInt()}", it, false) }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("pos_tablet_quick_cash_row"),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEach { (label, amount, isExact) ->
            val isSelected = abs(compareAmount - amount) < 0.01
            val activeAccent = if (isCreditMode) CreditAccentOrange else appColors.successGreen
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = if (isSelected) appColors.selectedQuickCashBg else appColors.elevatedSurface,
                border = BorderStroke(1.dp, if (isSelected) activeAccent else appColors.cardBorder),
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .clickable { onSelectChipAmount(amount, isExact) }
                    .testTag(if (isExact) "pos_quick_cash_chip_exact" else "pos_quick_cash_chip_${amount.toInt()}")
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) activeAccent else appColors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun PosBillMoreOptionsDialog(
    calculatedDiscount: Double,
    roundOffResult: RoundOffResult,
    savingsBreakdown: PosSavingsBreakdown,
    rawSubtotal: Double,
    selectedCustomer: Customer?,
    customerHasPriorBills: Boolean,
    appliedCouponCode: String,
    appliedCouponDiscount: Double,
    redeemedLoyaltyPoints: Double,
    loyaltyDiscountAmount: Double,
    isBn: Boolean,
    onOpenDiscountDialog: () -> Unit,
    onClearDiscount: () -> Unit,
    onSelectRoundOffMode: (RoundOffMode) -> Unit,
    onOpenCouponLoyalty: () -> Unit,
    onRepeatLastBill: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.9f)
                    .padding(16.dp)
                    .testTag("pos_bill_more_options_dialog"),
                shape = RoundedCornerShape(18.dp),
                color = appColors.cardSurface,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isBn) "বিল সমন্বয় (ছাড়, রাউন্ড অফ, কুপন)" else "Bill Adjustments (Discount, Rounding, Points)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = appColors.textPrimary
                    )

                    PosDiscountRoundOffSavingsRow(
                        calculatedDiscount = calculatedDiscount,
                        roundOffResult = roundOffResult,
                        savingsBreakdown = savingsBreakdown,
                        rawSubtotal = rawSubtotal,
                        isBn = isBn,
                        onOpenDiscountDialog = onOpenDiscountDialog,
                        onClearDiscount = onClearDiscount,
                        onSelectRoundOffMode = onSelectRoundOffMode,
                        formatStockValue = { PosCartLogic.formatCleanNumber(it) }
                    )

                    PosCouponLoyaltyAndRepeatRow(
                        selectedCustomer = selectedCustomer,
                        customerHasPriorBills = customerHasPriorBills,
                        appliedCouponCode = appliedCouponCode,
                        appliedCouponDiscount = appliedCouponDiscount,
                        redeemedPoints = redeemedLoyaltyPoints,
                        loyaltyDiscountAmount = loyaltyDiscountAmount,
                        isBn = isBn,
                        onOpenCouponLoyalty = onOpenCouponLoyalty,
                        onRepeatLastBill = onRepeatLastBill
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = onDismissRequest,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text(if (isBn) "ঠিক আছে" else "Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
