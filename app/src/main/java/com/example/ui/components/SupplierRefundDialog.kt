package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.LedgerEntry
import com.example.data.model.Supplier
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.BillDiscountCalculator
import com.example.util.CashPocket
import com.example.util.SupplierKhataHelper
import com.example.utils.LedgerCalculator
import java.util.Locale
import java.util.UUID

/**
 * Shared Supplier Refund screen used identically from both **Suppliers** and **Daily Galla**.
 * Always requires:
 * 1) A linked Supplier
 * 2) Payment mode: Cash (Drawer or Reserve) OR UPI / Bank
 * Uses a deterministic [refundId] generated once per dialog open so double-tapping Save
 * or retrying can never create duplicate ledger/money entries.
 */
@Composable
fun SupplierRefundDialog(
    suppliers: List<Supplier>,
    initialSupplierId: String = "",
    initialLedgerEntry: LedgerEntry? = null,
    initialAmount: Double = 0.0,
    initialNote: String = "",
    initialPocket: CashPocket = CashPocket.DRAWER,
    isSaving: Boolean = false,
    isBn: Boolean = false,
    onSave: (
        refundId: String,
        supplierId: String,
        amount: Double,
        pocket: CashPocket,
        note: String,
        datetimeMs: Long
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isEditing = initialLedgerEntry != null

    val refundId = remember(initialLedgerEntry?.id) {
        initialLedgerEntry?.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
    }
    val preservedDatetimeMs = remember(initialLedgerEntry?.id) {
        initialLedgerEntry?.datetime ?: 0L
    }

    val startingPocket = remember(initialLedgerEntry?.id, initialPocket) {
        val raw = initialLedgerEntry?.cashSource?.trim()?.uppercase(Locale.ROOT).orEmpty()
        CashPocket.fromKeyOrNull(raw) ?: initialPocket
    }

    var selectedSupplierId by remember(initialLedgerEntry?.id, initialSupplierId) {
        mutableStateOf(
            initialLedgerEntry?.partyId?.takeIf { it.isNotBlank() }
                ?: initialSupplierId.trim()
        )
    }
    var supplierSearch by remember(initialLedgerEntry?.id) { mutableStateOf("") }
    var showSupplierPicker by remember(initialLedgerEntry?.id) {
        mutableStateOf(selectedSupplierId.isBlank())
    }

    var isUpiBank by remember(initialLedgerEntry?.id, startingPocket) {
        mutableStateOf(startingPocket == CashPocket.BANK)
    }
    var selectedCashPocket by remember(initialLedgerEntry?.id, startingPocket) {
        mutableStateOf(
            if (startingPocket == CashPocket.RESERVE) CashPocket.RESERVE else CashPocket.DRAWER
        )
    }
    var amountText by remember(initialLedgerEntry?.id, initialAmount) {
        val seed = initialLedgerEntry?.amount ?: initialAmount
        mutableStateOf(
            if (seed > 0.005) {
                val rounded = BillDiscountCalculator.round2(seed)
                if (rounded % 1.0 == 0.0) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
            } else ""
        )
    }
    var noteText by remember(initialLedgerEntry?.id, initialNote) {
        mutableStateOf(initialLedgerEntry?.note?.takeIf { it.isNotBlank() } ?: initialNote)
    }

    val activeSuppliers = remember(suppliers) {
        suppliers.filter { it.name.isNotBlank() }.sortedBy { it.name.lowercase(Locale.ROOT) }
    }
    val selectedSupplier = remember(activeSuppliers, selectedSupplierId) {
        activeSuppliers.firstOrNull { it.id == selectedSupplierId }
    }
    val filteredSuppliers = remember(activeSuppliers, supplierSearch) {
        val q = supplierSearch.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) activeSuppliers.take(30)
        else activeSuppliers.filter {
            it.name.lowercase(Locale.ROOT).contains(q) || it.phone.contains(q)
        }.take(30)
    }

    val resolvedPocket = if (isUpiBank) CashPocket.BANK else selectedCashPocket
    val parsedAmount = BillDiscountCalculator.round2(amountText.trim().toDoubleOrNull() ?: 0.0)
    val isValidAmount = parsedAmount > 0.005
    val canSave = !isSaving && selectedSupplier != null && isValidAmount

    // Live balance preview (on edit, subtract the previous entry delta for the same supplier first)
    val baseBalanceForPreview = remember(selectedSupplier, initialLedgerEntry) {
        val curBal = selectedSupplier?.balance ?: 0.0
        if (initialLedgerEntry != null &&
            !initialLedgerEntry.isDeleted &&
            initialLedgerEntry.partyId == selectedSupplier?.id
        ) {
            LedgerCalculator.roundMoney(curBal - LedgerCalculator.supplierEntryDelta(initialLedgerEntry))
        } else {
            LedgerCalculator.roundMoney(curBal)
        }
    }
    val previewAfterBalance = LedgerCalculator.roundMoney(
        baseBalanceForPreview + if (isValidAmount) parsedAmount else 0.0
    )

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(0.90f)
                    .testTag("supplier_refund_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.lightGreenTint,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDownward,
                                        contentDescription = null,
                                        tint = appColors.successGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = if (isEditing) {
                                        if (isBn) "সাপ্লায়ার থেকে রিফান্ড সম্পাদনা" else "Edit Refund from Supplier"
                                    } else {
                                        if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "খাতা ও টাকার হিসাব একসাথে আপডেট হবে"
                                    } else {
                                        "Updates Supplier Khata & money ledger together"
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = { if (!isSaving) onDismiss() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("supplier_refund_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close"
                            )
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 1. Supplier Selector (Required)
                        Text(
                            text = if (isBn) "সাপ্লায়ার নির্বাচন করুন *" else "Supplier *",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        if (selectedSupplier != null && !showSupplierPicker) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("supplier_refund_selected_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Default.Storefront,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column {
                                            Text(
                                                text = selectedSupplier.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${if (isBn) "বর্তমান ব্যালেন্স: " else "Current: "}${SupplierKhataHelper.formatSupplierBalanceDisplay(selectedSupplier.balance)}",
                                                fontSize = 11.5.sp,
                                                color = if (selectedSupplier.balance < -0.005) {
                                                    appColors.infoAccent
                                                } else if (selectedSupplier.balance > 0.005) {
                                                    appColors.dangerAccent
                                                } else {
                                                    appColors.successGreen
                                                },
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { showSupplierPicker = true },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("supplier_refund_change_supplier_btn")
                                    ) {
                                        Text(if (isBn) "বদলান" else "Change", fontSize = 12.sp)
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = supplierSearch,
                                onValueChange = { supplierSearch = it },
                                placeholder = {
                                    Text(if (isBn) "সাপ্লায়ার খুঁজুন..." else "Search supplier by name or phone...")
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null)
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("supplier_refund_search_input")
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.cardSurface,
                                border = BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    if (filteredSuppliers.isEmpty()) {
                                        Text(
                                            text = if (isBn) "কোনো সাপ্লায়ার পাওয়া যায়নি" else "No suppliers found",
                                            fontSize = 12.5.sp,
                                            color = appColors.textSecondary,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    } else {
                                        filteredSuppliers.forEachIndexed { idx, sup ->
                                            val isSelected = sup.id == selectedSupplierId
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable {
                                                        selectedSupplierId = sup.id
                                                        showSupplierPicker = false
                                                        supplierSearch = ""
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                                    .testTag("supplier_refund_pick_${sup.id}"),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = sup.name,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                        fontSize = 13.5.sp,
                                                        color = appColors.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = SupplierKhataHelper.formatSupplierBalanceDisplay(sup.balance),
                                                        fontSize = 11.sp,
                                                        color = appColors.textSecondary
                                                    )
                                                }
                                                if (isSelected) {
                                                    Icon(
                                                        Icons.Default.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            if (idx < filteredSuppliers.lastIndex) {
                                                HorizontalDivider(color = appColors.divider.copy(alpha = 0.5f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 2. Payment Mode Selector: Cash vs UPI / Bank
                        Text(
                            text = if (isBn) "টাকা কীভাবে পেয়েছেন? *" else "How did you receive the refund? *",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RefundOptionTile(
                                title = if (isBn) "নগদ (Cash)" else "Cash",
                                icon = Icons.Default.Payments,
                                selected = !isUpiBank,
                                onClick = { isUpiBank = false },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("supplier_refund_mode_CASH")
                            )
                            RefundOptionTile(
                                title = if (isBn) "UPI / ব্যাংক" else "UPI / Bank",
                                icon = Icons.Default.AccountBalance,
                                selected = isUpiBank,
                                onClick = { isUpiBank = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("supplier_refund_mode_BANK")
                            )
                        }

                        // 3. When Cash -> Ask Drawer or Reserve
                        if (!isUpiBank) {
                            Text(
                                text = if (isBn) "নগদ টাকা কোথায় রেখেছেন? *" else "Where did you put the cash? *",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RefundOptionTile(
                                    title = if (isBn) "ড্রয়ার (গাল্লা)" else "Drawer (Galla)",
                                    icon = Icons.Default.PointOfSale,
                                    selected = selectedCashPocket == CashPocket.DRAWER,
                                    onClick = { selectedCashPocket = CashPocket.DRAWER },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("supplier_refund_pocket_DRAWER")
                                )
                                RefundOptionTile(
                                    title = if (isBn) "রিজার্ভ ক্যাশ" else "Reserve",
                                    icon = Icons.Default.Savings,
                                    selected = selectedCashPocket == CashPocket.RESERVE,
                                    onClick = { selectedCashPocket = CashPocket.RESERVE },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("supplier_refund_pocket_RESERVE")
                                )
                            }
                        }

                        // 4. Amount Input
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { raw ->
                                amountText = raw.filter { it.isDigit() || it == '.' }
                            },
                            label = { Text(if (isBn) "রিফান্ডের পরিমাণ (₹) *" else "Refund Amount (₹) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("supplier_refund_amount_input")
                        )

                        // 5. Optional Note
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text(if (isBn) "নোট (ঐচ্ছিক)" else "Note (optional)") },
                            placeholder = {
                                Text(if (isBn) "যেমন: অগ্রিম ফেরত / মাল ফেরত রিফান্ড" else "e.g., Advance refund / damaged goods return")
                            },
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("supplier_refund_note_input")
                        )

                        // Live Impact Preview Card
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.lightGreenTint.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = when (resolvedPocket) {
                                        CashPocket.DRAWER -> if (isBn) {
                                            "• দৈনিক গাল্লায় Cash In > Supplier Refund-এ +₹${formatGallaAmount(parsedAmount)} যোগ হবে।"
                                        } else {
                                            "• Adds +₹${formatGallaAmount(parsedAmount)} to Daily Galla (Cash In > Supplier Refund)."
                                        }
                                        CashPocket.RESERVE -> if (isBn) {
                                            "• রিজার্ভ ক্যাশ ব্যালেন্সে +₹${formatGallaAmount(parsedAmount)} যোগ হবে (ড্রয়ার বদলাবে না)।"
                                        } else {
                                            "• Adds +₹${formatGallaAmount(parsedAmount)} to Reserve Cash Balance (Drawer unchanged)."
                                        }
                                        CashPocket.BANK -> if (isBn) {
                                            "• UPI / ব্যাংক ব্যালেন্সে +₹${formatGallaAmount(parsedAmount)} যোগ হবে (ড্রয়ার বদলাবে না)।"
                                        } else {
                                            "• Adds +₹${formatGallaAmount(parsedAmount)} to UPI / Bank Balance (Drawer unchanged)."
                                        }
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.successGreen
                                )
                                if (selectedSupplier != null) {
                                    Text(
                                        text = if (isBn) {
                                            "• ${selectedSupplier.name} ব্যালেন্স: ${SupplierKhataHelper.formatSupplierBalanceDisplay(baseBalanceForPreview)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(previewAfterBalance)}"
                                        } else {
                                            "• ${selectedSupplier.name} balance: ${SupplierKhataHelper.formatSupplierBalanceDisplay(baseBalanceForPreview)} → ${SupplierKhataHelper.formatSupplierBalanceDisplay(previewAfterBalance)}"
                                        },
                                        fontSize = 11.5.sp,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    // Footer Buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { if (!isSaving) onDismiss() },
                            enabled = !isSaving,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("supplier_refund_cancel_btn")
                        ) {
                            Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = {
                                if (canSave && selectedSupplier != null) {
                                    onSave(
                                        refundId,
                                        selectedSupplier.id,
                                        parsedAmount,
                                        resolvedPocket,
                                        noteText.trim(),
                                        preservedDatetimeMs
                                    )
                                }
                            },
                            enabled = canSave,
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("supplier_refund_save_btn")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isBn) "সংরক্ষণ হচ্ছে..." else "Saving...")
                            } else {
                                Text(
                                    text = if (isEditing) {
                                        if (isBn) "আপডেট করুন" else "Update Refund"
                                    } else {
                                        if (isBn) "রিফান্ড সংরক্ষণ করুন" else "Save Refund"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RefundOptionTile(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else appColors.elevatedSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else appColors.cardBorder
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else appColors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else appColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
