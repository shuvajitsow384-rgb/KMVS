package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.data.model.OnlineOrder
import com.example.ui.theme.appColors
import com.example.util.OnlineOrderReview
import com.example.util.OnlineOrderSaleHelper
import com.example.util.PosCartLogic
import com.example.util.PosCreditSaleLogic
import java.util.Locale

@Composable
fun AcceptOrderReviewDialog(
    order: OnlineOrder,
    review: OnlineOrderReview,
    isBn: Boolean,
    isUpdating: Boolean,
    onDismiss: () -> Unit,
    onConfirmAccept: () -> Unit,
    onRejectInstead: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val orderLabel = OnlineOrderSaleHelper.formatOnlineOrderLabel(
        order.orderNumber.ifBlank { order.id }
    )
    AlertDialog(
        onDismissRequest = { if (!isUpdating) onDismiss() },
        containerColor = appColors.cardSurface,
        modifier = Modifier.testTag("accept_order_review_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isBn) "অর্ডার যাচাই ও গ্রহণ" else "Review & Accept Order",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = appColors.textPrimary
                )
                Text(
                    text = "$orderLabel • ${order.customerName}",
                    fontSize = 12.5.sp,
                    color = appColors.textSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (review.hasAnyWarning) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGoldTint,
                        border = BorderStroke(1.dp, appColors.warningAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("accept_dialog_warning_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = OnlineOrderSaleHelper.WARNING_BADGE_LABEL,
                                tint = appColors.warningAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = review.warningBadgeText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.warningAccent
                                )
                                Text(
                                    text = if (isBn) {
                                        "অনলাইন মূল্য বা স্টকের পার্থক্য পাওয়া গেছে। গ্রহণ করার আগে নিচের পণ্যগুলো যাচাই করুন।"
                                    } else {
                                        "One or more items differ from current catalog selling price or available stock. Review carefully before accepting."
                                    },
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGreenTint,
                        border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = appColors.successGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "সব পণ্যের দাম ও স্টক বর্তমান ক্যাটালগের সাথে মিলেছে।"
                                } else {
                                    "All item prices and stock match your current catalog."
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.successGreen
                            )
                        }
                    }
                }

                // Itemized verification list
                review.items.forEach { itemReview ->
                    val item = itemReview.item
                    val qtyText = PosCartLogic.formatCleanNumber(item.quantity)
                    val borderColor = if (itemReview.hasIssue) appColors.warningAccent else appColors.cardBorder
                    val bgColor = if (itemReview.hasIssue) appColors.lightGoldTint else appColors.elevatedSurface

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = item.nameEn.ifBlank { item.nameBn },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "$qtyText ${item.unitType}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textSecondary
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Ordered: ₹${String.format(Locale.US, "%.2f", item.unitPrice)}",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                                val catalogPriceText = itemReview.currentCatalogUnitPrice?.let {
                                    "Catalog: ₹${String.format(Locale.US, "%.2f", it)}"
                                } ?: "Not in catalog"
                                Text(
                                    text = catalogPriceText,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (itemReview.isPriceChanged || itemReview.isMissingProduct) FontWeight.Bold else FontWeight.Medium,
                                    color = if (itemReview.isPriceChanged || itemReview.isMissingProduct) appColors.warningAccent else appColors.successGreen
                                )
                            }

                            if (itemReview.isMissingProduct) {
                                Text(
                                    text = if (isBn) "পণ্যটি ক্যাটালগে পাওয়া যায়নি" else "Product missing from catalog",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.dangerAccent
                                )
                            } else {
                                val baseUnit = itemReview.product?.unitType.orEmpty().ifBlank { "unit" }
                                if (itemReview.isOutOfStock) {
                                    Text(
                                        text = "Out of stock: need ${PosCartLogic.formatCleanNumber(itemReview.requestedBaseQty)} $baseUnit, available ${PosCartLogic.formatCleanNumber(itemReview.availableBaseStock)} $baseUnit",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.dangerAccent
                                    )
                                }
                                if (itemReview.isHiddenOnline) {
                                    Text(
                                        text = if (isBn) "অনলাইন স্টোরে লুকানো রয়েছে" else "Currently hidden from online store",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.warningAccent
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = appColors.divider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isBn) "অর্ডার মোট" else "Order Total",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textSecondary
                    )
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", review.orderedTotal)}",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary
                    )
                }
                if (review.hasPriceChanged && !review.hasUnavailableProduct) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isBn) "বর্তমান ক্যাটালগ মোট" else "Current Catalog Total",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.warningAccent
                        )
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", review.expectedCatalogTotal)}",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.warningAccent
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmAccept,
                enabled = !isUpdating,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF15803D),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("accept_dialog_confirm_button")
            ) {
                if (isUpdating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (isBn) "গ্রহণ নিশ্চিত করুন" else "Confirm Accept",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onRejectInstead,
                    enabled = !isUpdating,
                    modifier = Modifier.testTag("accept_dialog_reject_button")
                ) {
                    Text(
                        text = if (isBn) "বাতিল করুন" else "Reject",
                        color = appColors.dangerAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isUpdating
                ) {
                    Text(if (isBn) "বন্ধ করুন" else "Close", color = appColors.textSecondary)
                }
            }
        }
    )
}

@Composable
fun CompleteOnlineOrderDialog(
    order: OnlineOrder,
    customers: List<Customer>,
    isBn: Boolean,
    isSubmitting: Boolean,
    preselectedCustomer: Customer? = null,
    onDismiss: () -> Unit,
    onAddNewCustomer: () -> Unit,
    onConfirmComplete: (paymentMode: String, selectedCustomer: Customer?) -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val initialMode = when (order.paymentMode.trim().uppercase(Locale.ROOT)) {
        PosCreditSaleLogic.PAYMENT_MODE_UPI -> PosCreditSaleLogic.PAYMENT_MODE_UPI
        PosCreditSaleLogic.PAYMENT_MODE_CREDIT -> PosCreditSaleLogic.PAYMENT_MODE_CREDIT
        else -> PosCreditSaleLogic.PAYMENT_MODE_CASH
    }
    var selectedMode by remember(order.id) { mutableStateOf(initialMode) }
    var selectedCustomer by remember(order.id) {
        mutableStateOf(
            preselectedCustomer ?: OnlineOrderSaleHelper.findMatchingKhataCustomer(order, customers)
        )
    }
    var customerSearch by remember(order.id) { mutableStateOf("") }
    var showCustomerError by remember(order.id) { mutableStateOf(false) }

    LaunchedEffect(preselectedCustomer) {
        if (preselectedCustomer != null) {
            selectedCustomer = preselectedCustomer
            showCustomerError = false
        }
    }

    val filteredCustomers = remember(customers, customerSearch) {
        val q = customerSearch.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            customers.take(20)
        } else {
            customers.filter {
                it.name.lowercase(Locale.ROOT).contains(q) ||
                    it.phone.lowercase(Locale.ROOT).contains(q)
            }.take(20)
        }
    }

    val orderLabel = OnlineOrderSaleHelper.formatOnlineOrderLabel(
        order.orderNumber.ifBlank { order.id }
    )

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = appColors.cardSurface,
        modifier = Modifier.testTag("complete_online_order_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isBn) "অর্ডার সম্পন্ন ও বিল তৈরি" else "Complete Order & Record Sale",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = appColors.textPrimary
                )
                Text(
                    text = "$orderLabel • ₹${String.format(Locale.US, "%.2f", order.totalAmount)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = appColors.successGreen
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isBn) {
                        "পেমেন্ট মাধ্যম নির্বাচন করুন (স্টক অটো বাদ যাবে এবং POS বিল তৈরি হবে):"
                    } else {
                        "Choose payment method to deduct stock and record this as a POS sale:"
                    },
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )

                // Payment mode selector: Cash | UPI | Credit
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentModeOptionChip(
                        label = if (isBn) "নগদ" else "Cash",
                        icon = Icons.Default.Payments,
                        selected = selectedMode == PosCreditSaleLogic.PAYMENT_MODE_CASH,
                        activeColor = appColors.successGreen,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("complete_mode_cash"),
                        onClick = {
                            selectedMode = PosCreditSaleLogic.PAYMENT_MODE_CASH
                            showCustomerError = false
                        }
                    )
                    PaymentModeOptionChip(
                        label = "UPI",
                        icon = Icons.Default.QrCode2,
                        selected = selectedMode == PosCreditSaleLogic.PAYMENT_MODE_UPI,
                        activeColor = appColors.infoAccent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("complete_mode_upi"),
                        onClick = {
                            selectedMode = PosCreditSaleLogic.PAYMENT_MODE_UPI
                            showCustomerError = false
                        }
                    )
                    PaymentModeOptionChip(
                        label = if (isBn) "বাকি" else "Credit",
                        icon = Icons.Default.AccountBalanceWallet,
                        selected = selectedMode == PosCreditSaleLogic.PAYMENT_MODE_CREDIT,
                        activeColor = appColors.dangerAccent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("complete_mode_credit"),
                        onClick = {
                            selectedMode = PosCreditSaleLogic.PAYMENT_MODE_CREDIT
                            showCustomerError = selectedCustomer == null
                        }
                    )
                }

                // Khata customer picker when Credit is selected
                if (selectedMode == PosCreditSaleLogic.PAYMENT_MODE_CREDIT) {
                    HorizontalDivider(color = appColors.divider)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "বাকি খাতা গ্রাহক নির্বাচন করুন *" else "Select Khata Customer *",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (showCustomerError) appColors.dangerAccent else appColors.textPrimary
                        )
                        TextButton(
                            onClick = onAddNewCustomer,
                            enabled = !isSubmitting,
                            modifier = Modifier.testTag("complete_order_add_customer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = null,
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) "নতুন" else "+ New",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.infoAccent
                            )
                        }
                    }

                    if (selectedCustomer != null) {
                        val cust = selectedCustomer!!
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cust.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                    val sub = buildString {
                                        if (cust.phone.isNotBlank()) append("${cust.phone} • ")
                                        append("Due: ₹${String.format(Locale.US, "%.2f", cust.balance)}")
                                    }
                                    Text(
                                        text = sub,
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { selectedCustomer = null },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = if (isBn) "গ্রাহক সরান" else "Clear customer",
                                        tint = appColors.dangerAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    } else if (showCustomerError) {
                        Text(
                            text = if (isBn) {
                                PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_BN
                            } else {
                                PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.dangerAccent
                        )
                    }

                    OutlinedTextField(
                        value = customerSearch,
                        onValueChange = { customerSearch = it },
                        placeholder = {
                            Text(
                                text = if (isBn) "নাম বা ফোন নম্বর খুঁজুন..." else "Search customer name or phone...",
                                fontSize = 12.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = appColors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = appColors.elevatedSurface,
                            unfocusedContainerColor = appColors.elevatedSurface,
                            focusedBorderColor = appColors.navyPrimary,
                            unfocusedBorderColor = appColors.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("complete_order_customer_search")
                    )

                    if (filteredCustomers.isEmpty()) {
                        Text(
                            text = if (isBn) "কোনো গ্রাহক পাওয়া যায়নি। '+ নতুন' বাটনে ট্যাপ করুন।" else "No customers found. Tap '+ New' to add one.",
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            filteredCustomers.forEach { customer ->
                                val isPicked = selectedCustomer?.id == customer.id
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isPicked) appColors.infoTint else appColors.elevatedSurface,
                                    border = BorderStroke(
                                        width = if (isPicked) 1.5.dp else 1.dp,
                                        color = if (isPicked) appColors.infoAccent else appColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            selectedCustomer = customer
                                            showCustomerError = false
                                        }
                                        .testTag("complete_order_customer_${customer.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                tint = appColors.navyPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    text = customer.name,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = appColors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (customer.phone.isNotBlank()) {
                                                    Text(
                                                        text = customer.phone,
                                                        fontSize = 11.sp,
                                                        color = appColors.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.0f", customer.balance)}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (customer.balance > 0.0) appColors.dangerAccent else appColors.successGreen
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedMode == PosCreditSaleLogic.PAYMENT_MODE_CREDIT && selectedCustomer == null) {
                        showCustomerError = true
                        Toast.makeText(
                            context,
                            if (isBn) {
                                PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_BN
                            } else {
                                PosCreditSaleLogic.CREDIT_CUSTOMER_REQUIRED_MESSAGE_EN
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                        return@Button
                    }
                    onConfirmComplete(
                        selectedMode,
                        if (selectedMode == PosCreditSaleLogic.PAYMENT_MODE_CREDIT) selectedCustomer else null
                    )
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF15803D),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("complete_order_confirm_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (isBn) "বিল তৈরি ও সম্পন্ন করুন" else "Complete & Create Bill",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting
            ) {
                Text(if (isBn) "বাতিল" else "Cancel", color = appColors.textSecondary)
            }
        }
    )
}

@Composable
private fun PaymentModeOptionChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) activeColor.copy(alpha = if (appColors.isDark) 0.22f else 0.14f) else appColors.elevatedSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) activeColor else appColors.cardBorder
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) activeColor else appColors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) activeColor else appColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
