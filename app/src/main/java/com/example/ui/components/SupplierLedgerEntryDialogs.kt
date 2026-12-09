package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.model.LedgerEntry
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PurchaseBillHelper
import com.example.util.SupplierKhataHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dialog for editing a Supplier Khata ledger entry (type, amount, and note).
 * Recalculates supplier balance and syncs via the caller's onConfirm callback.
 */
@Composable
fun EditSupplierLedgerEntryDialog(
    entry: LedgerEntry,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LedgerEntry) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    val initiallyDueIncrease = remember(entry.id, entry.type, entry.note) {
        SupplierKhataHelper.isSupplierDueIncrease(entry)
    }

    var isDueIncrease by remember(entry.id) { mutableStateOf(initiallyDueIncrease) }
    var amountText by remember(entry.id) {
        mutableStateOf(
            if (entry.amount == entry.amount.toLong().toDouble()) {
                entry.amount.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", entry.amount)
            }
        )
    }
    var noteText by remember(entry.id) { mutableStateOf(entry.note) }
    var errorMessage by remember(entry.id) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .testTag("edit_supplier_ledger_entry_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = appColors.background,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.primaryButtonBg.copy(alpha = 0.12f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                tint = appColors.primaryButtonBg,
                                modifier = Modifier.padding(9.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "লেনদেন এন্ট্রি সম্পাদনা" else "Edit Ledger Entry",
                                fontSize = adaptiveBodySize(16.sp, 18.sp),
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "পরিবর্তন করলে মহাজনের ব্যালেন্স স্বয়ংক্রিয়ভাবে আপডেট হবে"
                                } else {
                                    "Supplier balance will be recalculated automatically"
                                },
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }

                    // Entry Type Selection
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isBn) "লেনদেনের ধরন" else "Entry Type",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = isDueIncrease,
                                onClick = {
                                    isDueIncrease = true
                                    errorMessage = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("edit_supplier_ledger_type_credit"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.NorthEast,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (isBn) "বিল / বাকি (+)" else "Bill / Credit (+)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.accentMaroon,
                                    selectedLabelColor = Color.White,
                                    selectedLeadingIconColor = Color.White
                                )
                            )
                            FilterChip(
                                selected = !isDueIncrease,
                                onClick = {
                                    isDueIncrease = false
                                    errorMessage = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("edit_supplier_ledger_type_payment"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.SouthWest,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (isBn) "পরিশোধ (-)" else "Payment (-)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = appColors.successGreen,
                                    selectedLabelColor = Color.White,
                                    selectedLeadingIconColor = Color.White
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountText,
                        onValueChange = {
                            amountText = PurchaseBillHelper.sanitizeDecimalInput(it)
                            errorMessage = null
                        },
                        label = { Text(if (isBn) "টাকার পরিমাণ (₹)" else "Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = errorMessage != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_supplier_ledger_amount_input"),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = appColors.cardSurface,
                            unfocusedContainerColor = appColors.cardSurface
                        )
                    )

                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text(if (isBn) "বিবরণ / নোট" else "Note / Description") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_supplier_ledger_note_input"),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = appColors.cardSurface,
                            unfocusedContainerColor = appColors.cardSurface
                        )
                    )

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = if (isTablet) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("edit_supplier_ledger_cancel_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.SemiBold)
                        }

                        Button(
                            onClick = {
                                val parsedAmount = amountText.trim().toDoubleOrNull()
                                if (parsedAmount == null || parsedAmount <= 0.0) {
                                    errorMessage = if (isBn) {
                                        "সঠিক টাকার পরিমাণ লিখুন (০-এর বেশি)"
                                    } else {
                                        "Please enter a valid amount greater than 0"
                                    }
                                    return@Button
                                }
                                val resolvedType = when {
                                    isDueIncrease && initiallyDueIncrease -> entry.type.ifBlank { "PURCHASE_CREDIT" }
                                    isDueIncrease -> "PURCHASE_CREDIT"
                                    else -> "PAYMENT_MADE"
                                }
                                onConfirm(
                                    entry.copy(
                                        partyType = "SUPPLIER",
                                        type = resolvedType,
                                        amount = parsedAmount,
                                        note = noteText.trim(),
                                        needsSync = true
                                    )
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = if (isTablet) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("edit_supplier_ledger_save_btn"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = appColors.primaryButtonBg)
                        ) {
                            Text(
                                text = if (isBn) "সংরক্ষণ করুন" else "Save Changes",
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Confirmation disclaimer dialog before deleting a Supplier Khata ledger entry.
 */
@Composable
fun DeleteSupplierLedgerEntryDialog(
    entry: LedgerEntry,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirmDelete: (LedgerEntry) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isDueIncrease = remember(entry.id, entry.type, entry.note) {
        SupplierKhataHelper.isSupplierDueIncrease(entry)
    }
    val formattedDate = remember(entry.datetime) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(entry.datetime))
    }
    val signedAmount = "${if (isDueIncrease) "+" else "-"}₹${String.format(Locale.US, "%.2f", entry.amount)}"
    val typeLabel = if (isDueIncrease) {
        if (isBn) "মাল ক্রয় / বাকি বৃদ্ধি" else "Purchase Credit / Due Added"
    } else {
        if (isBn) "মহাজনকে পরিশোধ" else "Payment Made to Supplier"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("delete_supplier_ledger_entry_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = if (isBn) "লেনদেন এন্ট্রি মুছে ফেলবেন?" else "Delete Ledger Entry?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isBn) {
                        "সতর্কতা: এই এন্ট্রিটি স্থায়ীভাবে মুছে ফেলা হবে এবং মহাজনের বর্তমান ব্যালেন্স পুনরায় হিসাব করা হবে।"
                    } else {
                        "Warning: This entry will be permanently deleted and the supplier's balance will be recalculated automatically. This action cannot be undone."
                    },
                    fontSize = 13.sp,
                    color = appColors.textPrimary
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.cardSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = typeLabel,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = signedAmount,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (isDueIncrease) appColors.accentMaroon else appColors.successGreen
                            )
                        }
                        if (entry.note.isNotBlank()) {
                            Text(
                                text = entry.note,
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                        Text(
                            text = formattedDate,
                            fontSize = 10.sp,
                            color = appColors.textMuted
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(entry) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_delete_supplier_ledger_btn")
            ) {
                Text(
                    text = if (isBn) "মুছে ফেলুন" else "Delete",
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cancel_delete_supplier_ledger_btn")
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}
