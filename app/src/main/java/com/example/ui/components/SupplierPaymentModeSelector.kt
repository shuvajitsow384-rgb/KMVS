package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import com.example.ui.theme.appColors
import com.example.util.CashPocketEngine
import com.example.util.PurchaseBillHelper
import com.example.util.SupplierCashPaymentPlan
import com.example.util.SupplierCashSource
import com.example.util.SupplierPaymentModeHelper

private data class SupplierModeOptionUi(
    val mode: String,
    val label: String,
    val icon: ImageVector
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupplierPaymentModeSelector(
    selectedMode: String,
    splitCashInput: String,
    totalPaid: Double,
    isBn: Boolean,
    modifier: Modifier = Modifier,
    includeBank: Boolean = false,
    bankModeValue: String = SupplierPaymentModeHelper.MODE_BANK,
    includeChequeAndOther: Boolean = false,
    enabled: Boolean = true,
    testTagPrefix: String = "supplier_pay",
    selectedCashSource: SupplierCashSource = SupplierCashSource.DRAWER,
    drawerAvailable: Double? = null,
    reserveAvailable: Double? = null,
    onCashSourceSelected: ((SupplierCashSource) -> Unit)? = null,
    onModeSelected: (String) -> Unit,
    onSplitCashChange: (String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val canonicalSelected = SupplierPaymentModeHelper.normalizeCanonicalMode(selectedMode)
    val breakdown = SupplierPaymentModeHelper.computeSplitFromCash(
        totalPaid = totalPaid,
        cashInput = splitCashInput
    )

    val options = buildList {
        add(
            SupplierModeOptionUi(
                mode = SupplierPaymentModeHelper.MODE_CASH,
                label = if (isBn) "নগদ (Cash)" else "Cash",
                icon = Icons.Default.Payments
            )
        )
        add(
            SupplierModeOptionUi(
                mode = SupplierPaymentModeHelper.MODE_UPI,
                label = "UPI",
                icon = Icons.Default.QrCode2
            )
        )
        add(
            SupplierModeOptionUi(
                mode = SupplierPaymentModeHelper.MODE_SPLIT,
                label = if (isBn) "স্প্লিট (নগদ+UPI)" else "Split",
                icon = Icons.Default.CallSplit
            )
        )
        if (includeBank) {
            add(
                SupplierModeOptionUi(
                    mode = bankModeValue,
                    label = if (isBn) "ব্যাংক (Bank)" else "Bank",
                    icon = Icons.Default.AccountBalance
                )
            )
        }
        if (includeChequeAndOther) {
            add(
                SupplierModeOptionUi(
                    mode = SupplierPaymentModeHelper.MODE_CHEQUE,
                    label = if (isBn) "চেক (Cheque)" else "Cheque",
                    icon = Icons.Default.Receipt
                )
            )
            add(
                SupplierModeOptionUi(
                    mode = "OTHER",
                    label = if (isBn) "অন্যান্য" else "Other",
                    icon = Icons.Default.Receipt
                )
            )
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (isBn) "পরিশোধের মাধ্যম (Paid Via)" else "Paid Via",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = appColors.textSecondary
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                val isSelected = canonicalSelected.equals(
                    SupplierPaymentModeHelper.normalizeCanonicalMode(option.mode),
                    ignoreCase = true
                )
                val (selectedBg, selectedBorder, selectedContent) = when (SupplierPaymentModeHelper.normalizeCanonicalMode(option.mode)) {
                    SupplierPaymentModeHelper.MODE_CASH -> Triple(
                        appColors.lightGreenTint,
                        appColors.successGreen,
                        appColors.successGreen
                    )
                    SupplierPaymentModeHelper.MODE_UPI -> Triple(
                        appColors.infoTint,
                        appColors.infoAccent,
                        appColors.infoAccent
                    )
                    SupplierPaymentModeHelper.MODE_SPLIT -> Triple(
                        appColors.lightGoldTint,
                        appColors.warningAccent,
                        appColors.warningAccent
                    )
                    else -> Triple(
                        appColors.subtleSurface,
                        appColors.navyPrimary,
                        appColors.navyPrimary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) selectedBg else appColors.cardSurface,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) selectedBorder else appColors.cardBorder
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = enabled) {
                            onModeSelected(option.mode)
                        }
                        .testTag("${testTagPrefix}_mode_${option.mode.lowercase().replace(' ', '_')}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = option.label,
                            tint = if (isSelected) selectedContent else appColors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = option.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) selectedContent else appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = canonicalSelected == SupplierPaymentModeHelper.MODE_SPLIT && totalPaid > 0.005,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_split_card"),
                shape = RoundedCornerShape(12.dp),
                color = appColors.elevatedSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (breakdown.isCashExceedingTotal) {
                        appColors.dangerAccent
                    } else {
                        appColors.warningAccent.copy(alpha = 0.45f)
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) {
                                "নগদ লিখুন, UPI অটো হিসাব হবে"
                            } else {
                                "Enter Cash, UPI auto-calculates"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.warningAccent,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = appColors.lightGoldTint,
                            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled && totalPaid > 0.005) {
                                    val halfCash = SupplierPaymentModeHelper.round2(totalPaid / 2.0)
                                    onSplitCashChange(SupplierPaymentModeHelper.formatCompactRupees(halfCash))
                                }
                                .testTag("${testTagPrefix}_split_half_chip")
                        ) {
                            Text(
                                text = "50 / 50",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.warningAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = splitCashInput,
                            onValueChange = { raw ->
                                val sanitized = PurchaseBillHelper.sanitizeDecimalInput(
                                    raw = raw,
                                    maxDecimals = PurchaseBillHelper.MAX_PRICE_DECIMALS,
                                    maxIntegerDigits = PurchaseBillHelper.MAX_PAID_INTEGER_DIGITS
                                )
                                onSplitCashChange(sanitized)
                            },
                            enabled = enabled,
                            label = {
                                Text(
                                    text = if (isBn) "নগদ (Cash ₹)" else "Cash Paid (₹)",
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            placeholder = { Text("0") },
                            isError = breakdown.isCashExceedingTotal,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface,
                                focusedBorderColor = appColors.successGreen,
                                errorBorderColor = appColors.dangerAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("${testTagPrefix}_split_cash_input")
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(appColors.infoTint)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("${testTagPrefix}_split_upi_display"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (isBn) "বাকি UPI (অটো)" else "Remaining UPI",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.infoAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "₹${PurchaseBillHelper.formatCurrency(breakdown.upiAmount)}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }

                    if (breakdown.isCashExceedingTotal) {
                        Text(
                            text = if (isBn) {
                                "নগদ টাকা মোট পরিশোধ ₹${PurchaseBillHelper.formatCurrency(totalPaid)}-এর বেশি হতে পারবে না"
                            } else {
                                "Cash cannot exceed total paid ₹${PurchaseBillHelper.formatCurrency(totalPaid)}"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.dangerAccent,
                            modifier = Modifier.testTag("${testTagPrefix}_split_error")
                        )
                    } else {
                        val cashFmt = SupplierPaymentModeHelper.formatCompactRupees(breakdown.cashAmount)
                        val upiFmt = SupplierPaymentModeHelper.formatCompactRupees(breakdown.upiAmount)
                        Text(
                            text = if (isBn) {
                                "দৈনিক গাল্লা থেকে বাদ যাবে: নগদ ₹$cashFmt • UPI ₹$upiFmt গাল্লায় প্রভাব ফেলবে না"
                            } else {
                                "Galla cash out: -₹$cashFmt • UPI ₹$upiFmt won't reduce drawer cash"
                            },
                            fontSize = 11.sp,
                            color = appColors.textSecondary
                        )
                    }
                }
            }
        }

        val cashPayoutAmount = when (canonicalSelected) {
            SupplierPaymentModeHelper.MODE_CASH -> totalPaid
            SupplierPaymentModeHelper.MODE_SPLIT -> breakdown.cashAmount
            else -> 0.0
        }

        if (onCashSourceSelected != null && cashPayoutAmount > 0.005) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isBn) "নগদ টাকা কোন পকেট থেকে দেওয়া হবে (Paid from)" else "Paid from",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.textSecondary
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackVertically = maxWidth < 290.dp
                if (stackVertically) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SupplierCashSource.entries.forEach { source ->
                            val chosen = selectedCashSource == source
                            val avail = if (source == SupplierCashSource.DRAWER) drawerAvailable else reserveAvailable
                            val labelText = buildString {
                                append(source.label(isBn))
                                if (avail != null) {
                                    append(" (₹${PurchaseBillHelper.formatCurrency(avail)})")
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (chosen) appColors.lightGoldTint else appColors.cardSurface,
                                border = BorderStroke(
                                    width = if (chosen) 1.5.dp else 1.dp,
                                    color = if (chosen) appColors.warningAccent else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = enabled) { onCashSourceSelected(source) }
                                    .testTag("${testTagPrefix}_source_${source.key}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = labelText,
                                        fontSize = 12.sp,
                                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (chosen) appColors.warningAccent else appColors.textPrimary,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SupplierCashSource.entries.forEach { source ->
                            val chosen = selectedCashSource == source
                            val avail = if (source == SupplierCashSource.DRAWER) drawerAvailable else reserveAvailable
                            val labelText = buildString {
                                append(source.label(isBn))
                                if (avail != null) {
                                    append(" (₹${PurchaseBillHelper.formatCurrency(avail)})")
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (chosen) appColors.lightGoldTint else appColors.cardSurface,
                                border = BorderStroke(
                                    width = if (chosen) 1.5.dp else 1.dp,
                                    color = if (chosen) appColors.warningAccent else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = enabled) { onCashSourceSelected(source) }
                                    .testTag("${testTagPrefix}_source_${source.key}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = labelText,
                                        fontSize = 12.sp,
                                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (chosen) appColors.warningAccent else appColors.textPrimary,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (drawerAvailable != null && reserveAvailable != null) {
                val previewPlan = CashPocketEngine.planSupplierCashPayment(
                    requestedCash = cashPayoutAmount,
                    drawerAvailable = drawerAvailable,
                    reserveAvailable = reserveAvailable,
                    preferredSource = selectedCashSource
                )
                val reserveShortFallback = previewPlan.preferredSource == SupplierCashSource.RESERVE &&
                    previewPlan.drawerPart > 0.005
                if (previewPlan.needsReserveConfirm || previewPlan.needsOwnerAddedOption || reserveShortFallback) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (previewPlan.needsOwnerAddedOption) appColors.lightRedTint else appColors.lightGoldTint,
                        border = BorderStroke(
                            1.dp,
                            if (previewPlan.needsOwnerAddedOption) appColors.dangerAccent.copy(alpha = 0.45f)
                            else appColors.warningAccent.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val hintText = when {
                            previewPlan.needsOwnerAddedOption -> if (isBn) {
                                "ড্রয়ার (₹${PurchaseBillHelper.formatCurrency(drawerAvailable)}) + রিজার্ভ (₹${PurchaseBillHelper.formatCurrency(reserveAvailable)}) কম পড়ছে — বাকি ₹${PurchaseBillHelper.formatCurrency(previewPlan.ownerAddedPart)} মালিকের নগদ হিসেবে যোগ করতে হবে"
                            } else {
                                "Drawer (₹${PurchaseBillHelper.formatCurrency(drawerAvailable)}) + Reserve (₹${PurchaseBillHelper.formatCurrency(reserveAvailable)}) short by ₹${PurchaseBillHelper.formatCurrency(previewPlan.ownerAddedPart)} — Owner added cash option will appear"
                            }
                            reserveShortFallback -> if (isBn) {
                                "রিজার্ভ থেকে ₹${PurchaseBillHelper.formatCurrency(previewPlan.reservePart)} এবং বাকি ₹${PurchaseBillHelper.formatCurrency(previewPlan.drawerPart)} ড্রয়ার থেকে নেওয়া হবে"
                            } else {
                                "Reserve pays ₹${PurchaseBillHelper.formatCurrency(previewPlan.reservePart)}; remaining ₹${PurchaseBillHelper.formatCurrency(previewPlan.drawerPart)} will be taken from Drawer"
                            }
                            else -> if (isBn) {
                                "ড্রয়ার থেকে ₹${PurchaseBillHelper.formatCurrency(previewPlan.drawerPart)} এবং বাকি ₹${PurchaseBillHelper.formatCurrency(previewPlan.reservePart)} রিজার্ভ থেকে নেওয়া হবে"
                            } else {
                                "Drawer pays ₹${PurchaseBillHelper.formatCurrency(previewPlan.drawerPart)}; remaining ₹${PurchaseBillHelper.formatCurrency(previewPlan.reservePart)} will be taken from Reserve"
                            }
                        }
                        Text(
                            text = hintText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (previewPlan.needsOwnerAddedOption) appColors.dangerAccent else appColors.warningAccent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        if (canonicalSelected != SupplierPaymentModeHelper.MODE_SPLIT && totalPaid > 0.005) {
            val totalFmt = SupplierPaymentModeHelper.formatCompactRupees(totalPaid)
            val isCashMode = canonicalSelected == SupplierPaymentModeHelper.MODE_CASH
            val pocketLabel = selectedCashSource.label(isBn)
            Text(
                text = when {
                    isCashMode && isBn -> "$pocketLabel থেকে নগদ ₹$totalFmt বাদ যাবে"
                    isCashMode -> "Deducts ₹$totalFmt from $pocketLabel"
                    isBn -> "ডিজিটাল/ব্যাংক পেমেন্ট — ব্যাংক ব্যালেন্স থেকে বাদ যাবে"
                    else -> "Non-cash mode — deducts from UPI / Bank balance"
                },
                fontSize = 11.sp,
                color = if (isCashMode) appColors.successGreen else appColors.infoAccent
            )
        }
    }
}

@Composable
fun SupplierCashShortfallConfirmDialog(
    plan: SupplierCashPaymentPlan?,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (plan: SupplierCashPaymentPlan, includeOwnerAddedCash: Boolean) -> Unit
) {
    if (plan == null) return
    val appColors = MaterialTheme.appColors
    val isReserveShortFallback = !plan.needsOwnerAddedOption &&
        plan.preferredSource == SupplierCashSource.RESERVE &&
        plan.drawerPart > 0.005
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    plan.needsOwnerAddedOption -> if (isBn) "ড্রয়ার ও রিজার্ভে নগদ কম আছে" else "Use Owner Added Cash?"
                    isReserveShortFallback -> if (isBn) "ড্রয়ার থেকে বাকি টাকা নেবেন?" else "Take Shortfall from Drawer?"
                    else -> if (isBn) "রিজার্ভ ক্যাশ ব্যবহার করবেন?" else "Take Shortfall from Reserve?"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = when {
                        plan.needsOwnerAddedOption -> if (isBn) {
                            "মোট নগদ পরিশোধ ₹${PurchaseBillHelper.formatCurrency(plan.requestedCash)}। ড্রয়ার (₹${PurchaseBillHelper.formatCurrency(plan.drawerPart)}) ও রিজার্ভ (₹${PurchaseBillHelper.formatCurrency(plan.reservePart)}) নেওয়ার পরও ₹${PurchaseBillHelper.formatCurrency(plan.ownerAddedPart)} কম পড়ছে। ড্রয়ার মাইনাসে না গিয়ে বাকি টাকা 'Owner added cash' হিসেবে যোগ করে পেমেন্ট করবেন?"
                        } else {
                            "Cash payment is ₹${PurchaseBillHelper.formatCurrency(plan.requestedCash)}. Drawer has ₹${PurchaseBillHelper.formatCurrency(plan.drawerAvailable)} and Reserve has ₹${PurchaseBillHelper.formatCurrency(plan.reserveAvailable)}, leaving ₹${PurchaseBillHelper.formatCurrency(plan.ownerAddedPart)} short. Add ₹${PurchaseBillHelper.formatCurrency(plan.ownerAddedPart)} as Owner added cash so Drawer never goes negative?"
                        }
                        isReserveShortFallback -> if (isBn) {
                            "রিজার্ভে আছে ₹${PurchaseBillHelper.formatCurrency(plan.reserveAvailable)}। রিজার্ভ থেকে ₹${PurchaseBillHelper.formatCurrency(plan.reservePart)} দিয়ে বাকি ₹${PurchaseBillHelper.formatCurrency(plan.drawerPart)} ড্রয়ার থেকে নিতে চান?"
                        } else {
                            "Reserve has ₹${PurchaseBillHelper.formatCurrency(plan.reserveAvailable)}. Pay ₹${PurchaseBillHelper.formatCurrency(plan.reservePart)} from Reserve and take the shortfall of ₹${PurchaseBillHelper.formatCurrency(plan.drawerPart)} from Drawer?"
                        }
                        else -> if (isBn) {
                            "ড্রয়ারে আছে ₹${PurchaseBillHelper.formatCurrency(plan.drawerAvailable)}। ড্রয়ার থেকে ₹${PurchaseBillHelper.formatCurrency(plan.drawerPart)} দিয়ে বাকি ₹${PurchaseBillHelper.formatCurrency(plan.reservePart)} রিজার্ভ ক্যাশ থেকে নিতে চান?"
                        } else {
                            "Drawer has ₹${PurchaseBillHelper.formatCurrency(plan.drawerAvailable)}. Pay ₹${PurchaseBillHelper.formatCurrency(plan.drawerPart)} from Drawer and take the shortfall of ₹${PurchaseBillHelper.formatCurrency(plan.reservePart)} from Reserve?"
                        }
                    },
                    fontSize = 13.sp,
                    color = appColors.textPrimary
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("supplier_shortfall_cancel_btn")
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(plan, plan.needsOwnerAddedOption) },
                modifier = Modifier.testTag("supplier_shortfall_confirm_btn")
            ) {
                Text(
                    text = when {
                        plan.needsOwnerAddedOption -> if (isBn) {
                            "মালিকের ₹${PurchaseBillHelper.formatCurrency(plan.ownerAddedPart)} যোগ করে দিন"
                        } else {
                            "Owner Added Cash (₹${PurchaseBillHelper.formatCurrency(plan.ownerAddedPart)})"
                        }
                        isReserveShortFallback -> if (isBn) {
                            "ড্রয়ার থেকে ₹${PurchaseBillHelper.formatCurrency(plan.drawerPart)} নিন"
                        } else {
                            "Take ₹${PurchaseBillHelper.formatCurrency(plan.drawerPart)} from Drawer"
                        }
                        else -> if (isBn) {
                            "রিজার্ভ থেকে ₹${PurchaseBillHelper.formatCurrency(plan.reservePart)} নিন"
                        } else {
                            "Take ₹${PurchaseBillHelper.formatCurrency(plan.reservePart)} from Reserve"
                        }
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
