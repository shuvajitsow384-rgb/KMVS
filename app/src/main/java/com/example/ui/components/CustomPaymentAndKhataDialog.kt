package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillPhotoHelper
import com.example.util.CashPocketEngine
import com.example.util.CustomerCreditCashSource
import com.example.util.SupplierCashPaymentPlan
import com.example.util.SupplierCashSource
import com.example.util.SupplierPaymentModeHelper
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomPaymentAndKhataDialog(
    partyName: String,
    currentDueBalance: Double,
    isSupplier: Boolean = false,
    drawerAvailable: Double? = null,
    reserveAvailable: Double? = null,
    onDismissRequest: () -> Unit,
    onSavePaymentWithPlan: ((
        amount: Double,
        isCreditGiven: Boolean,
        paymentMode: String,
        note: String,
        cashSourcePlan: SupplierCashPaymentPlan?,
        includeOwnerAddedCash: Boolean,
        proofPhotoUri: String
    ) -> Unit)? = null,
    onSavePaymentWithCashSource: ((
        amount: Double,
        isCreditGiven: Boolean,
        paymentMode: String,
        note: String,
        cashSource: String,
        proofPhotoUri: String
    ) -> Unit)? = null,
    onSavePayment: (amount: Double, isCreditGiven: Boolean, paymentMode: String, note: String, proofPhotoUri: String) -> Unit,
    onSaveAdjustment: ((amount: Double, note: String, proofPhotoUri: String) -> Unit)? = null
) {
    val isBn = LanguageManager.isBengali

    // Entry type: 0 = Payment Received / Made (- Due), 1 = Give Credit / Due Added (+ Due), 2 = Manual Adjustment (- Due)
    var selectedEntryType by remember { mutableStateOf(0) }
    val isCreditEntry = selectedEntryType == 1
    val isAdjustmentEntry = selectedEntryType == 2

    var amountInputText by remember { mutableStateOf("") }
    var selectedPaymentMode by remember { mutableStateOf("CASH") }
    var splitCashInput by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var attachedPhotos by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedCashSource by remember { mutableStateOf(SupplierCashSource.DRAWER) }
    var selectedCustomerCreditSource by remember { mutableStateOf(CustomerCreditCashSource.DRAWER) }
    var pendingShortfallConfirm by remember {
        mutableStateOf<Triple<Double, String, SupplierCashPaymentPlan>?>(null)
    }

    val parsedAmount = amountInputText.trim().toDoubleOrNull() ?: 0.0
    val isAmountValid = parsedAmount > 0.0
    val isSupplierSplitActive = isSupplier &&
        !isCreditEntry &&
        !isAdjustmentEntry &&
        SupplierPaymentModeHelper.normalizeCanonicalMode(selectedPaymentMode) == SupplierPaymentModeHelper.MODE_SPLIT
    val supplierSplitCheck = SupplierPaymentModeHelper.computeSplitFromCash(parsedAmount, splitCashInput)
    val isCustomerCashCreditActive = !isSupplier &&
        isCreditEntry &&
        selectedPaymentMode.equals("CASH", ignoreCase = true)
    val customerCreditValidation = remember(
        isCustomerCashCreditActive,
        selectedCustomerCreditSource,
        parsedAmount,
        drawerAvailable,
        reserveAvailable
    ) {
        if (isCustomerCashCreditActive) {
            CashPocketEngine.validateCustomerCreditCashSource(
                source = selectedCustomerCreditSource,
                amount = parsedAmount,
                drawerAvailable = drawerAvailable,
                reserveAvailable = reserveAvailable
            )
        } else null
    }
    val isCustomerCreditBlocked = customerCreditValidation?.isInsufficient == true
    val isSaveEnabled = isAmountValid &&
        (!isSupplierSplitActive || (!supplierSplitCheck.isSplitBlank && !supplierSplitCheck.isCashExceedingTotal)) &&
        !isCustomerCreditBlocked

    val formattedDue = com.example.utils.LedgerCalculator.formatMoney(currentDueBalance)
    val fullDueChipLabel = "Full Due (₹$formattedDue)"

    val appColors = MaterialTheme.appColors

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        pendingShortfallConfirm?.let { (amt, resolvedMode, plan) ->
            SupplierCashShortfallConfirmDialog(
                plan = plan,
                isBn = isBn,
                onDismiss = { pendingShortfallConfirm = null },
                onConfirm = { confirmedPlan, includeOwnerAdded ->
                    pendingShortfallConfirm = null
                    val encodedPhotos = BillPhotoHelper.encodePhotosToJson(attachedPhotos)
                    if (onSavePaymentWithPlan != null) {
                        onSavePaymentWithPlan(
                            amt,
                            false,
                            resolvedMode,
                            noteText,
                            confirmedPlan,
                            includeOwnerAdded,
                            encodedPhotos
                        )
                    } else {
                        onSavePayment(amt, false, resolvedMode, noteText, encodedPhotos)
                    }
                }
            )
        }
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.background,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    // Dialog Title Header
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Payments,
                            contentDescription = null,
                            tint = appColors.successGreen,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${if (isBn) "কাস্টম পেমেন্ট ও খাতা" else "Custom Payment & Khata"} - $partyName",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Current Due Balance Banner Card
                    val roundedCurrentBalance = com.example.utils.LedgerCalculator.roundMoney(currentDueBalance)
                    val isAdvanceBalance = isSupplier && roundedCurrentBalance < 0.0
                    val isSettledBalance = com.example.utils.LedgerCalculator.isSettled(roundedCurrentBalance)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                isAdvanceBalance -> appColors.infoTint
                                isSettledBalance -> appColors.lightGreenTint
                                else -> appColors.lightRedTint
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            when {
                                isAdvanceBalance -> appColors.infoAccent.copy(alpha = 0.4f)
                                isSettledBalance -> appColors.successGreen.copy(alpha = 0.4f)
                                else -> appColors.dangerAccent.copy(alpha = 0.4f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = when {
                                        isAdvanceBalance -> if (isBn) "অগ্রিম জমা:" else "Advance Paid:"
                                        isSettledBalance -> if (isBn) "পরিশোধিত:" else "Settled Balance:"
                                        else -> if (isBn) "বর্তমান মোট বাকি:" else "Current Due Balance:"
                                    },
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isSupplier) {
                                        com.example.util.SupplierKhataHelper.formatSupplierBalanceDisplay(roundedCurrentBalance)
                                    } else {
                                        "₹$formattedDue"
                                    },
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        isAdvanceBalance -> appColors.infoAccent
                                        isSettledBalance -> appColors.successGreen
                                        else -> appColors.accentMaroon
                                    }
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (currentDueBalance > 0.0) appColors.successGreen else appColors.cardBorder
                                ),
                                modifier = Modifier.clickable(enabled = currentDueBalance > 0.0) {
                                    amountInputText = if (currentDueBalance % 1.0 == 0.0) {
                                        currentDueBalance.toInt().toString()
                                    } else {
                                        String.format(Locale.US, "%.2f", currentDueBalance)
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = appColors.successGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "সম্পূর্ণ পরিশোধ" else "Clear Full Due",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.successGreen
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Entry Type Segmented Toggle
                    Text(
                        text = if (isBn) "এন্ট্রি টাইপ:" else "Entry Type:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Option 1: Payment Received / Made (- Due)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedEntryType == 0) appColors.lightGreenTint else appColors.cardSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selectedEntryType == 0) appColors.successGreen else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { selectedEntryType = 0 }
                                .testTag("khata_entry_type_payment")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowDownward,
                                    contentDescription = null,
                                    tint = appColors.successGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isSupplier) (if (isBn) "পরিশোধ করা হলো (- বকেয়া)" else "Payment Made (- Due)")
                                    else (if (isBn) "জমা পাওয়া গেল (- বাকি)" else "Payment Received (- Due)"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.successGreen
                                )
                            }
                        }

                        // Option 2: Give Credit / Due Added (+ Due)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedEntryType == 1) appColors.lightRedTint else appColors.cardSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selectedEntryType == 1) appColors.dangerAccent else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable { selectedEntryType = 1 }
                                .testTag("khata_entry_type_debit")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = null,
                                    tint = appColors.dangerAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isSupplier) (if (isBn) "নতুন দেনা (+ বাকি)" else "Due Added (+ Due)")
                                    else (if (isBn) "বাকি দেওয়া হলো (+ বাকি)" else "Give Credit (+ Due)"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.dangerAccent
                                )
                            }
                        }
                    }

                    if (!isSupplier && onSaveAdjustment != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isAdjustmentEntry) appColors.navyPrimary.copy(alpha = 0.12f) else appColors.cardSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isAdjustmentEntry) appColors.navyPrimary else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { selectedEntryType = 2 }
                                .testTag("khata_entry_type_adjustment")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = appColors.navyPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "জমা / সমন্বয় (- বাকি)" else "Manual Credit / Adjustment (- Due)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.navyPrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Amount Field
                    OutlinedTextField(
                        value = amountInputText,
                        onValueChange = { amountInputText = it },
                        label = {
                            Text(
                                if (isBn) "টাকার পরিমাণ (₹) *"
                                else if (isCreditEntry) "Credit Amount (₹)"
                                else "Amount Received (₹)"
                            )
                        },
                        isError = amountInputText.isNotBlank() && !isAmountValid,
                        supportingText = if (!isAmountValid) {
                            {
                                Text(
                                    text = if (isBn) "টাকার পরিমাণ লিখুন" else "Enter an amount",
                                    color = appColors.dangerAccent,
                                    fontSize = 11.sp,
                                    modifier = Modifier.testTag("enter_amount_hint")
                                )
                            }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("payment_amount_input"),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = appColors.elevatedSurface,
                            unfocusedContainerColor = appColors.elevatedSurface,
                            focusedBorderColor = appColors.navyPrimary,
                            unfocusedBorderColor = appColors.cardBorder
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Quick Presets (Full Due, +₹100, +₹500, +₹1000, +₹2000, +₹5000)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val presets = listOf(
                            fullDueChipLabel to currentDueBalance,
                            "+₹100" to 100.0,
                            "+₹500" to 500.0,
                            "+₹1000" to 1000.0,
                            "+₹2000" to 2000.0,
                            "+₹5000" to 5000.0
                        )
                        presets.forEach { (label, valAmt) ->
                            val canClick = valAmt > 0.0
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (canClick) appColors.cardSurface else appColors.subtleSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier.clickable(enabled = canClick) {
                                    amountInputText = if (valAmt % 1.0 == 0.0) {
                                        valAmt.toInt().toString()
                                    } else {
                                        String.format(Locale.US, "%.2f", valAmt)
                                    }
                                }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (canClick) appColors.textPrimary else appColors.textMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Payment Mode / Channel Selection
                    if (isSupplier && !isCreditEntry && !isAdjustmentEntry) {
                        SupplierPaymentModeSelector(
                            selectedMode = selectedPaymentMode,
                            splitCashInput = splitCashInput,
                            totalPaid = parsedAmount,
                            isBn = isBn,
                            includeBank = true,
                            bankModeValue = SupplierPaymentModeHelper.MODE_BANK_TRANSFER,
                            includeChequeAndOther = true,
                            testTagPrefix = "custom_khata_supplier_pay",
                            selectedCashSource = selectedCashSource,
                            drawerAvailable = drawerAvailable,
                            reserveAvailable = reserveAvailable,
                            onCashSourceSelected = { selectedCashSource = it },
                            onModeSelected = { selectedPaymentMode = it },
                            onSplitCashChange = { splitCashInput = it }
                        )
                    } else {
                        Text(
                            text = if (isBn) "পেমেন্ট মোড / মাধ্যম:" else "Payment Mode / Channel:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("CASH", "UPI", "BANK TRANSFER", "CHEQUE", "OTHER").forEach { mode ->
                                val isSel = selectedPaymentMode.equals(mode, ignoreCase = true)
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedPaymentMode = mode },
                                    label = { Text(mode, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.accentGold,
                                        selectedLabelColor = if (appColors.isDark) Color(0xFF1F1600) else Color.White,
                                        containerColor = appColors.cardSurface,
                                        labelColor = appColors.textPrimary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSel,
                                        borderColor = appColors.cardBorder,
                                        selectedBorderColor = appColors.accentGold
                                    )
                                )
                            }
                        }

                        if (isCustomerCashCreditActive) {
                            Spacer(modifier = Modifier.height(12.dp))
                            CustomerCreditCashSourceSelector(
                                selectedSource = selectedCustomerCreditSource,
                                drawerAvailable = drawerAvailable,
                                reserveAvailable = reserveAvailable,
                                amount = parsedAmount,
                                isBn = isBn,
                                onSourceSelected = { selectedCustomerCreditSource = it }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Real Multi-Photo Bill / Receipt Attachment (Camera + Gallery, up to 4 photos)
                    BillPhotoAttachmentsSection(
                        photos = attachedPhotos,
                        onPhotosChange = { attachedPhotos = it },
                        isBn = isBn,
                        labelText = if (isBn) {
                            "বিল / রসিদের ছবি (ক্যামেরা / গ্যালারি):"
                        } else {
                            "Bill / Receipt Photos (Camera / Gallery):"
                        },
                        viewerTitlePrefix = if (isBn) "রসিদের ছবি" else "Receipt Photo",
                        modifier = Modifier.testTag("khata_payment_photo_attachments")
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Note Field
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text(if (isBn) "মন্তব্য / রেফারেন্স / বিল নং (ঐচ্ছিক)" else "Note / Ref / Bill No. (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = appColors.elevatedSurface,
                            unfocusedContainerColor = appColors.elevatedSurface,
                            focusedBorderColor = appColors.navyPrimary,
                            unfocusedBorderColor = appColors.cardBorder
                        )
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Bottom Actions: Cancel & Save Payment
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismissRequest,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary),
                            modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                        ) {
                            Text(if (isBn) "বাতিল" else "Cancel", fontSize = adaptiveBodySize(14.sp))
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Button(
                            onClick = {
                                val amt = amountInputText.trim().toDoubleOrNull() ?: 0.0
                                if (amt <= 0.0) {
                                    return@Button
                                }
                                val encodedPhotos = BillPhotoHelper.encodePhotosToJson(attachedPhotos)
                                if (isAdjustmentEntry && onSaveAdjustment != null) {
                                    onSaveAdjustment(amt, noteText, encodedPhotos)
                                } else {
                                    val resolvedMode = if (isSupplierSplitActive) {
                                        val check = SupplierPaymentModeHelper.computeSplitFromCash(amt, splitCashInput)
                                        if (check.isSplitBlank || check.isCashExceedingTotal) {
                                            return@Button
                                        }
                                        SupplierPaymentModeHelper.formatPaidViaStorage(
                                            selectedMode = selectedPaymentMode,
                                            totalPaid = amt,
                                            cashAmount = check.cashAmount
                                        )
                                    } else {
                                        selectedPaymentMode
                                    }
                                    val cashPayout = if (isSupplier && !isCreditEntry) {
                                        SupplierPaymentModeHelper.extractCashPayout(resolvedMode, amt)
                                    } else 0.0
                                    if (isSupplier && !isCreditEntry && cashPayout > 0.005 && drawerAvailable != null && reserveAvailable != null) {
                                        val plan = CashPocketEngine.planSupplierCashPayment(
                                            requestedCash = cashPayout,
                                            drawerAvailable = drawerAvailable,
                                            reserveAvailable = reserveAvailable,
                                            preferredSource = selectedCashSource
                                        )
                                        if (plan.needsReserveConfirm || plan.needsOwnerAddedOption) {
                                            pendingShortfallConfirm = Triple(amt, resolvedMode, plan)
                                            return@Button
                                        }
                                        if (onSavePaymentWithPlan != null) {
                                            onSavePaymentWithPlan(amt, false, resolvedMode, noteText, plan, false, encodedPhotos)
                                            return@Button
                                        }
                                    }
                                    if (isCustomerCashCreditActive) {
                                        val check = CashPocketEngine.validateCustomerCreditCashSource(
                                            source = selectedCustomerCreditSource,
                                            amount = amt,
                                            drawerAvailable = drawerAvailable,
                                            reserveAvailable = reserveAvailable
                                        )
                                        if (check.isInsufficient) {
                                            return@Button
                                        }
                                        if (onSavePaymentWithCashSource != null) {
                                            onSavePaymentWithCashSource(
                                                amt,
                                                true,
                                                resolvedMode,
                                                noteText,
                                                selectedCustomerCreditSource.key,
                                                encodedPhotos
                                            )
                                            return@Button
                                        }
                                    }
                                    if (onSavePaymentWithPlan != null) {
                                        onSavePaymentWithPlan(amt, isCreditEntry, resolvedMode, noteText, null, false, encodedPhotos)
                                    } else {
                                        onSavePayment(amt, isCreditEntry, resolvedMode, noteText, encodedPhotos)
                                    }
                                }
                            },
                            enabled = isSaveEnabled,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF15803D),
                                contentColor = Color.White,
                                disabledContainerColor = appColors.subtleSurface,
                                disabledContentColor = appColors.textMuted
                            ),
                            modifier = Modifier
                                .testTag("save_payment_button")
                                .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                        ) {
                            Text(
                                text = if (isBn) "পেমেন্ট সেভ করুন" else "Save Payment",
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(14.sp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CustomerCreditCashSourceSelector(
    selectedSource: CustomerCreditCashSource,
    drawerAvailable: Double?,
    reserveAvailable: Double?,
    amount: Double,
    isBn: Boolean,
    drawerAddBack: Double = 0.0,
    reserveAddBack: Double = 0.0,
    testTagPrefix: String = "cust_credit_source",
    onSourceSelected: (CustomerCreditCashSource) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val displayDrawer = drawerAvailable?.let { com.example.util.BillDiscountCalculator.round2(it + drawerAddBack) }
    val displayReserve = reserveAvailable?.let { com.example.util.BillDiscountCalculator.round2(it + reserveAddBack) }
    val validation = CashPocketEngine.validateCustomerCreditCashSource(
        source = selectedSource,
        amount = amount,
        drawerAvailable = drawerAvailable,
        reserveAvailable = reserveAvailable,
        drawerAddBack = drawerAddBack,
        reserveAddBack = reserveAddBack
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (isBn) "ক্যাশ কোথা থেকে নেওয়া হবে:" else "Take cash from:",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = appColors.textSecondary
        )

        val options = listOf(
            Triple(CustomerCreditCashSource.DRAWER, displayDrawer, "${testTagPrefix}_drawer"),
            Triple(CustomerCreditCashSource.RESERVE, displayReserve, "${testTagPrefix}_reserve"),
            Triple(CustomerCreditCashSource.NONE, null, "${testTagPrefix}_none")
        )

        options.forEach { (option, bal, tag) ->
            val isSelected = selectedSource == option
            val optionInsufficient = option != CustomerCreditCashSource.NONE &&
                bal != null &&
                amount > 0.005 &&
                amount > bal + 0.005
            val borderColor = when {
                isSelected && optionInsufficient -> appColors.dangerAccent
                isSelected -> appColors.navyPrimary
                else -> appColors.cardBorder
            }
            val bgColor = when {
                isSelected && optionInsufficient -> appColors.lightRedTint
                isSelected -> appColors.navyPrimary.copy(alpha = 0.10f)
                else -> appColors.cardSurface
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bgColor,
                border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onSourceSelected(option) }
                    .testTag(tag)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = isSelected,
                            onClick = null,
                            colors = androidx.compose.material3.RadioButtonDefaults.colors(
                                selectedColor = if (optionInsufficient) appColors.dangerAccent else appColors.navyPrimary,
                                unselectedColor = appColors.textSecondary
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = option.label(isBn),
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected && optionInsufficient) appColors.dangerAccent else appColors.textPrimary
                        )
                    }
                    if (bal != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "₹${com.example.utils.LedgerCalculator.formatMoney(bal)}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (optionInsufficient) appColors.dangerAccent else appColors.successGreen
                        )
                    }
                }
            }
        }

        if (validation.isInsufficient && validation.availableBalance != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = appColors.lightRedTint,
                border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_insufficient_warning")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = appColors.dangerAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val availText = com.example.utils.LedgerCalculator.formatMoney(validation.availableBalance)
                    Text(
                        text = if (isBn) {
                            "${selectedSource.label(true)}-এ পর্যাপ্ত ব্যালেন্স নেই (উপলব্ধ: ₹$availText)।"
                        } else {
                            "Insufficient balance in ${selectedSource.label(false)}. Available: ₹$availText."
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.dangerAccent
                    )
                }
            }
        }
    }
}
