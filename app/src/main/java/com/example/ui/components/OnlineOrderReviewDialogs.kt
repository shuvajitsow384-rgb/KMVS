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
import androidx.compose.material.icons.filled.Edit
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
import com.example.data.model.Product
import com.example.data.store.StoreInfoManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.appColors
import com.example.util.BillDiscountCalculator
import com.example.util.BillDiscountType
import com.example.util.DeliveryChargePolicy
import com.example.util.OnlineOrderEditHelper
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
    productMap: Map<String, Product> = emptyMap(),
    onSaveOrderEdit: (OnlineOrder, (Result<OnlineOrder>) -> Unit) -> Unit = { _, cb ->
        cb(Result.failure(UnsupportedOperationException("Order edit unavailable")))
    },
    onDismiss: () -> Unit,
    onConfirmAccept: () -> Unit,
    onRejectInstead: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val orderLabel = OnlineOrderSaleHelper.formatOnlineOrderLabel(
        order.orderNumber.ifBlank { order.id }
    )
    var isEditMode by remember(order.id) { mutableStateOf(false) }
    var isSavingEdit by remember(order.id) { mutableStateOf(false) }
    var editError by remember(order.id) { mutableStateOf<String?>(null) }
    var draftLines by remember(order.id, order.updatedAt) {
        mutableStateOf(OnlineOrderEditHelper.createInitialDraftLines(order))
    }
    var editedNote by remember(order.id, order.updatedAt) { mutableStateOf(order.editedNote) }
    val deliveryPolicy = remember(order.id, context) {
        DeliveryChargePolicy(
            enabled = StorePreferences.isDeliveryChargeEnabled(context),
            chargePaise = StorePreferences.getDeliveryChargePaise(context),
            freeAbovePaise = StorePreferences.getFreeDeliveryAbovePaise(context)
        )
    }
    val editEvaluation = remember(order, draftLines, productMap, deliveryPolicy) {
        OnlineOrderEditHelper.evaluateDraft(
            order = order,
            lines = draftLines,
            productMap = productMap,
            deliveryPolicy = deliveryPolicy
        )
    }
    val busy = isUpdating || isSavingEdit

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = appColors.cardSurface,
        modifier = Modifier.testTag("accept_order_review_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isEditMode) {
                        if (isBn) "অর্ডার এডিট করুন" else "Edit Order"
                    } else {
                        if (isBn) "অর্ডার যাচাই ও গ্রহণ" else "Review & Accept Order"
                    },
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
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isEditMode) {
                    AcceptOrderEditModeContent(
                        evaluation = editEvaluation,
                        productMap = productMap,
                        editedNote = editedNote,
                        editError = editError,
                        isBn = isBn,
                        isSaving = isSavingEdit,
                        onStepLine = { lineId, delta ->
                            editError = null
                            draftLines = draftLines.map { line ->
                                if (line.lineId == lineId) {
                                    val maxQty = editEvaluation.lineMaxAllowedQty[lineId]
                                    OnlineOrderEditHelper.stepLineQuantity(line, delta, maxQty)
                                } else {
                                    line
                                }
                            }
                        },
                        onQtyInputChange = { lineId, raw ->
                            editError = null
                            draftLines = draftLines.map { line ->
                                if (line.lineId == lineId) {
                                    line.copy(qtyInput = OnlineOrderEditHelper.sanitizeQtyInput(raw, line.isLooseUnit))
                                } else {
                                    line
                                }
                            }
                        },
                        onRemoveLine = { lineId ->
                            editError = null
                            draftLines = draftLines.filterNot { it.lineId == lineId }
                        },
                        onEditedNoteChange = {
                            editError = null
                            editedNote = it
                        }
                    )
                } else {
                if (order.editedByStore) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGoldTint,
                        border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("accept_dialog_edited_badge")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (isBn) "দোকান থেকে পরিবর্তন করা হয়েছে" else "Updated by store",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.warningAccent
                            )
                            if (order.editedNote.isNotBlank()) {
                                Text(
                                    text = order.editedNote,
                                    fontSize = 11.5.sp,
                                    color = appColors.textPrimary
                                )
                            }
                        }
                    }
                }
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

                OutlinedButton(
                    onClick = {
                        draftLines = OnlineOrderEditHelper.createInitialDraftLines(order)
                        editedNote = order.editedNote
                        editError = null
                        isEditMode = true
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("accept_dialog_edit_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "অর্ডার এডিট করুন" else "Edit Order",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                }
            }
        },
        confirmButton = {
            if (isEditMode) {
                Button(
                    onClick = {
                        val reason = editEvaluation.blockingReason(isBn)
                        if (reason != null) {
                            editError = reason
                            return@Button
                        }
                        val updatedOrder = OnlineOrderEditHelper.buildEditedOrder(
                            originalOrder = order,
                            evaluation = editEvaluation,
                            editedNote = editedNote
                        )
                        isSavingEdit = true
                        editError = null
                        onSaveOrderEdit(updatedOrder) { res ->
                            isSavingEdit = false
                            res.onSuccess {
                                isEditMode = false
                                editError = null
                            }.onFailure { err ->
                                editError = err.message ?: (if (isBn) "পরিবর্তন সেভ করা যায়নি" else "Failed to save changes")
                            }
                        }
                    },
                    enabled = editEvaluation.canSave && !isSavingEdit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("edit_order_save_button")
                ) {
                    if (isSavingEdit) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = if (isBn) "পরিবর্তন সেভ করুন" else "Save Changes",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Button(
                    onClick = onConfirmAccept,
                    enabled = !busy,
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
            }
        },
        dismissButton = {
            if (isEditMode) {
                TextButton(
                    onClick = {
                        draftLines = OnlineOrderEditHelper.createInitialDraftLines(order)
                        editedNote = order.editedNote
                        editError = null
                        isEditMode = false
                    },
                    enabled = !isSavingEdit,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("edit_order_cancel_button")
                ) {
                    Text(
                        text = if (isBn) "এডিট বাতিল" else "Cancel Edit",
                        color = appColors.textSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onRejectInstead,
                        enabled = !busy,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("accept_dialog_reject_button")
                    ) {
                        Text(
                            text = if (isBn) "বাতিল করুন" else "Reject",
                            color = appColors.dangerAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        enabled = !busy,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(if (isBn) "বন্ধ করুন" else "Close", color = appColors.textSecondary)
                    }
                }
            }
        }
    )
}

