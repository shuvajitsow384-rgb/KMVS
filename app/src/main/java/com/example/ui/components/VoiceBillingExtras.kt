package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.VoiceAliasEntry
import com.example.ui.model.CartItem
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.PosCartLogic
import com.example.util.VoiceBillCommand
import java.util.Locale

data class VoiceCommandExecutionResult(
    val success: Boolean,
    val message: String,
    val requiresClearConfirm: Boolean = false
)

data class VoiceFeedbackBannerState(
    val message: String,
    val isError: Boolean = false,
    val learnedAliasIdToUndo: String? = null
)

/**
 * 1-tap quick bill command chips so cashiers can trigger every voice action by voice OR tap.
 */
@Composable
fun VoiceQuickCommandStrip(
    hasCartItems: Boolean,
    selectedPaymentMode: String,
    discountLabel: String,
    canGiveDiscount: Boolean,
    showDiscountBar: Boolean,
    isBn: Boolean,
    onRemoveLast: () -> Unit,
    onToggleDiscountBar: () -> Unit,
    onCyclePaymentMode: () -> Unit,
    onHoldBill: () -> Unit,
    onRequestClearBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val paymentLabel = when (selectedPaymentMode.uppercase(Locale.ROOT)) {
        "UPI" -> "UPI"
        "CREDIT", "KHATA" -> if (isBn) "খাতা" else "Khata"
        else -> if (isBn) "ক্যাশ" else "Cash"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QuickCommandChip(
            label = if (isBn) "শেষটা বাদ" else "Remove Last",
            icon = Icons.AutoMirrored.Filled.Backspace,
            enabled = hasCartItems,
            highlighted = false,
            onClick = onRemoveLast,
            testTag = "voice_cmd_remove_last"
        )
        if (canGiveDiscount) {
            QuickCommandChip(
                label = if (discountLabel.isNotBlank()) {
                    "${if (isBn) "ছাড়" else "Disc"}: $discountLabel"
                } else {
                    if (isBn) "ছাড়" else "Discount"
                },
                icon = Icons.Default.LocalOffer,
                enabled = true,
                highlighted = showDiscountBar || discountLabel.isNotBlank(),
                onClick = onToggleDiscountBar,
                testTag = "voice_cmd_discount"
            )
        }
        QuickCommandChip(
            label = paymentLabel,
            icon = Icons.Default.Payments,
            enabled = true,
            highlighted = selectedPaymentMode.uppercase(Locale.ROOT) != "CASH",
            onClick = onCyclePaymentMode,
            testTag = "voice_cmd_payment_mode"
        )
        QuickCommandChip(
            label = if (isBn) "হোল্ড" else "Hold Bill",
            icon = Icons.Default.BookmarkAdd,
            enabled = hasCartItems,
            highlighted = false,
            onClick = onHoldBill,
            testTag = "voice_cmd_hold_bill"
        )
        QuickCommandChip(
            label = if (isBn) "ক্লিয়ার" else "Clear",
            icon = Icons.Default.DeleteSweep,
            enabled = hasCartItems,
            highlighted = false,
            isDanger = true,
            onClick = onRequestClearBill,
            testTag = "voice_cmd_clear_bill"
        )
    }
}

@Composable
private fun QuickCommandChip(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    highlighted: Boolean,
    isDanger: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val appColors = MaterialTheme.appColors
    val bgColor = when {
        !enabled -> appColors.elevatedSurface.copy(alpha = 0.55f)
        isDanger -> appColors.lightRedTint.copy(alpha = 0.7f)
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        else -> appColors.elevatedSurface
    }
    val borderColor = when {
        !enabled -> appColors.cardBorder.copy(alpha = 0.5f)
        isDanger -> appColors.dangerAccent.copy(alpha = 0.4f)
        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        else -> appColors.cardBorder
    }
    val contentColor = when {
        !enabled -> appColors.textMuted
        isDanger -> appColors.dangerAccent
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> appColors.textPrimary
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Expandable inline quick-discount preset bar inside the Smart Voice Billing dialog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceQuickDiscountBar(
    visible: Boolean,
    isBn: Boolean,
    onApplyDiscount: (Double, Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = appColors.elevatedSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("voice_quick_discount_bar")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "দ্রুত ছাড় দিন (বা বলুন \"১০% ছাড়\")" else "Quick Discount (or say \"10% discount\")",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                        tint = appColors.textSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onClose)
                    )
                }
                val presets = listOf(
                    Triple("5%", 5.0, true),
                    Triple("10%", 10.0, true),
                    Triple("₹10", 10.0, false),
                    Triple("₹20", 20.0, false),
                    Triple("₹50", 50.0, false),
                    Triple(if (isBn) "ছাড় মুছুন" else "Clear", 0.0, false)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (label, value, isPct) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (value == 0.0) appColors.lightRedTint else MaterialTheme.colorScheme.secondaryContainer,
                            border = BorderStroke(
                                1.dp,
                                if (value == 0.0) appColors.dangerAccent.copy(alpha = 0.35f)
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onApplyDiscount(value, isPct)
                                    onClose()
                                }
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (value == 0.0) appColors.dangerAccent else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Feedback banner for executed voice commands, newly learned pronunciations (with Undo),
 * and the 2-step Clear Bill safety confirmation.
 */
@Composable
fun VoiceCommandFeedbackBanner(
    feedback: VoiceFeedbackBannerState?,
    pendingClearBillConfirm: Boolean,
    isBn: Boolean,
    onUndoLearnedAlias: (String) -> Unit,
    onDismissFeedback: () -> Unit,
    onConfirmClearBill: () -> Unit,
    onCancelClearBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors

    AnimatedVisibility(
        visible = pendingClearBillConfirm,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = appColors.lightRedTint,
            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("voice_clear_bill_confirm_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
                    text = if (isBn) "পুরো বিল খালি করবেন?" else "Clear all items from this bill?",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.dangerAccent,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onCancelClearBill,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(if (isBn) "না" else "Cancel", fontSize = 12.sp)
                }
                Button(
                    onClick = onConfirmClearBill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.dangerAccent,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("voice_confirm_clear_bill_btn")
                ) {
                    Text(if (isBn) "ক্লিয়ার" else "Clear", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    AnimatedVisibility(
        visible = !pendingClearBillConfirm && feedback != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        if (feedback != null) {
            val containerColor = if (feedback.isError) appColors.lightGoldTint else appColors.infoTint
            val borderColor = if (feedback.isError) appColors.warningAccent.copy(alpha = 0.45f) else appColors.infoAccent.copy(alpha = 0.4f)
            val tintColor = if (feedback.isError) appColors.warningAccent else appColors.infoAccent
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = containerColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_command_feedback_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (feedback.isError) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = tintColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = feedback.message,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (feedback.learnedAliasIdToUndo != null) {
                        TextButton(
                            onClick = { onUndoLearnedAlias(feedback.learnedAliasIdToUndo) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("voice_undo_learned_alias_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(if (isBn) "আনডু" else "Undo", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = if (isBn) "বন্ধ করুন" else "Dismiss",
                        tint = appColors.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onDismissFeedback)
                    )
                }
            }
        }
    }
}

/**
 * Interactive zero-state card with tappable Bengali/Banglish order & command chips so users
 * can test or trigger common voice actions instantly without wasted whitespace.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceInteractiveExamplesCard(
    isBn: Boolean,
    onTapExampleOrder: (String) -> Unit,
    onTapExampleCommand: (VoiceBillCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val orderChips = if (isBn) {
        listOf(
            "২ কেজি আলু, ৫০ টাকার চিনি",
            "৫০০ গ্রাম সরিষার তেল",
            "১ ডজন ডিম আর ১ পিস সাবান"
        )
    } else {
        listOf(
            "2 kg potato, 50 takar sugar",
            "500gm mustard oil",
            "২ কেজি আলু আর ১ প্যাকেট বিস্কুট"
        )
    }

    val commandChips = if (isBn) {
        listOf(
            "\"১০% ছাড়\"" to VoiceBillCommand.ApplyDiscount(10.0, true),
            "\"UPI করো\"" to VoiceBillCommand.SetPaymentMode("UPI"),
            "\"শেষটা বাদ\"" to VoiceBillCommand.RemoveCartItem(removeLast = true),
            "\"বিল দেখাও\"" to VoiceBillCommand.OpenCheckout
        )
    } else {
        listOf(
            "\"10% discount\"" to VoiceBillCommand.ApplyDiscount(10.0, true),
            "\"payment UPI\"" to VoiceBillCommand.SetPaymentMode("UPI"),
            "\"remove last\"" to VoiceBillCommand.RemoveCartItem(removeLast = true),
            "\"checkout\"" to VoiceBillCommand.OpenCheckout
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isBn) "ট্যাপ করে চেষ্টা করুন বা বলুন" else "Tap to try or speak aloud",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = appColors.textPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                orderChips.forEach { sample ->
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onTapExampleOrder(sample) }
                    ) {
                        Text(
                            text = sample,
                            fontSize = 11.5.sp,
                            color = appColors.textPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.6f))
            Text(
                text = if (isBn) "ভয়েস বিল কমান্ড" else "Voice Bill Commands",
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = appColors.textSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                commandChips.forEach { (label, cmd) ->
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onTapExampleCommand(cmd) }
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Collapsible live bill summary bar docked inside the Smart Voice Billing dialog.
 * Shows live cart item count, active customer/payment/discount badges, payable total,
 * inline `- / +` & remove mini-cart drawer, and a primary "View Bill ->" action.
 */
@Composable
fun VoiceLiveBillBar(
    cartItems: List<CartItem>,
    selectedCustomerName: String,
    selectedPaymentMode: String,
    discountLabel: String,
    payableTotal: Double,
    isBn: Boolean,
    onAdjustCartItemQty: (CartItem, Int) -> Unit,
    onRemoveCartItem: (CartItem) -> Unit,
    onOpenViewBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    var expanded by remember { mutableStateOf(false) }

    if (cartItems.isEmpty() && selectedCustomerName.isBlank() && discountLabel.isBlank()) {
        return
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("voice_live_bill_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = cartItems.isNotEmpty()) { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ShoppingBag,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isBn) {
                                "${cartItems.size}টি আইটেম • ₹${PosCartLogic.formatCleanNumber(payableTotal)}"
                            } else {
                                "${cartItems.size} ${if (cartItems.size == 1) "item" else "items"} • ₹${PosCartLogic.formatCleanNumber(payableTotal)}"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (cartItems.isNotEmpty()) {
                            Icon(
                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (expanded) "Collapse bill" else "Expand bill",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    val metaParts = buildList {
                        add(
                            when (selectedPaymentMode.uppercase(Locale.ROOT)) {
                                "UPI" -> "UPI"
                                "CREDIT", "KHATA" -> if (isBn) "খাতা" else "Khata"
                                else -> if (isBn) "ক্যাশ" else "Cash"
                            }
                        )
                        if (discountLabel.isNotBlank()) {
                            add("${if (isBn) "ছাড়" else "Disc"} $discountLabel")
                        }
                        if (selectedCustomerName.isNotBlank()) {
                            add(selectedCustomerName)
                        }
                    }
                    Text(
                        text = metaParts.joinToString(" • "),
                        fontSize = 11.sp,
                        color = appColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onOpenViewBill,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("voice_view_bill_btn")
                ) {
                    Text(
                        text = if (isBn) "বিল দেখুন" else "View Bill",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded && cartItems.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(cartItems, key = { it.id }) { item ->
                            val displayName = if (isBn && item.product.nameBn.isNotBlank()) {
                                item.product.nameBn
                            } else {
                                item.product.nameEn.ifBlank { item.product.nameBn }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${PosCartLogic.formatCleanNumber(item.quantity)} ${item.unitType} • ₹${PosCartLogic.formatCleanNumber(item.subtotal)}",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = appColors.cardSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Remove,
                                            contentDescription = if (isBn) "কমান" else "Decrease quantity",
                                            tint = appColors.textPrimary,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clickable { onAdjustCartItemQty(item, -1) }
                                                .padding(5.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = if (isBn) "বাড়ান" else "Increase quantity",
                                            tint = appColors.textPrimary,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clickable { onAdjustCartItemQty(item, +1) }
                                                .padding(5.dp)
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "বাদ দিন" else "Remove from bill",
                                    tint = appColors.dangerAccent,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onRemoveCartItem(item) }
                                        .padding(5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact modal for viewing and managing synced shop item pronunciations ("Voice Aliases").
 */
@Composable
fun VoiceLearnedAliasesDialog(
    aliases: List<VoiceAliasEntry>,
    isBn: Boolean,
    onDeleteAlias: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .heightIn(max = 520.dp)
                    .testTag("voice_learned_aliases_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = if (isBn) "শেখা দোকানের শব্দ" else "Learned Shop Words",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) "সব ফোন ও ট্যাবলেটে সিঙ্ক হয়" else "Synced across your phone & tablet",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    if (aliases.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isBn) {
                                    "এখনও কোনো শব্দ শেখা হয়নি। যখন কোনো আইটেমের বিকল্প পণ্যে ট্যাপ করবেন, অ্যাপ সেটি মনে রাখবে।"
                                } else {
                                    "No words learned yet. Whenever you tap an alternate product match for a spoken item, the app remembers it automatically."
                                },
                                fontSize = 12.5.sp,
                                color = appColors.textSecondary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .heightIn(max = 320.dp)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(aliases, key = { it.id }) { alias ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "\"${alias.displayPhrase}\" → ${alias.productName}",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.textPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isBn) "ব্যবহৃত: ${alias.useCount} বার" else "Used ${alias.useCount}x",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteAlias(alias.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("voice_delete_alias_${alias.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = if (isBn) "মুছুন" else "Delete learned word",
                                                tint = appColors.dangerAccent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text(if (isBn) "সম্পন্ন" else "Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
