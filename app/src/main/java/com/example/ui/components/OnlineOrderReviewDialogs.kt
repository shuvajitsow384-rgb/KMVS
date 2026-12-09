package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalOffer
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentModeBehavior
import com.example.data.model.PaymentModeOption
import com.example.data.model.PaymentModeRegistry
import com.example.data.store.StoreInfoManager
import com.example.ui.theme.appColors
import com.example.util.BillDiscountCalculator
import com.example.util.BillDiscountType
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

