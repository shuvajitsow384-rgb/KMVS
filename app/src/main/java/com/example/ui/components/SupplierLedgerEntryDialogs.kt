package com.example.ui.components

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.example.util.BillPhotoHelper
import com.example.util.PurchaseBillHelper
import com.example.util.SupplierKhataHelper
import com.example.util.SupplierPaymentModeHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Dialog for editing a Supplier Khata ledger entry (type, amount, payment mode, date/time, and note).
 * Recalculates supplier balance, updates Daily Galla, and syncs any linked Purchase bill.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSupplierLedgerEntryDialog(
    entry: LedgerEntry,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LedgerEntry) -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    val initiallyDueIncrease = remember(entry.id, entry.type, entry.note) {
        SupplierKhataHelper.isSupplierDueIncrease(entry)
    }
    val initialPaymentInfo = remember(entry.id, entry.note, entry.amount) {
        SupplierPaymentModeHelper.parseLedgerPaymentForEdit(entry.note, entry.amount)
    }
    val linkedPurchaseId = remember(entry.id, entry.referenceId, entry.type) {
        when {
            entry.id.startsWith("purch_pay_") -> entry.id.removePrefix("purch_pay_").takeIf { it.isNotBlank() }
            entry.id.startsWith("purch_credit_") -> entry.id.removePrefix("purch_credit_").takeIf { it.isNotBlank() }
            entry.referenceId.isNotBlank() &&
                !entry.referenceId.equals("OPENING", ignoreCase = true) &&
                !entry.type.equals("OPENING_BALANCE", ignoreCase = true) -> entry.referenceId
            else -> null
        }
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
    var selectedPayMode by remember(entry.id) {
        mutableStateOf(initialPaymentInfo.selectedMode)
    }
    var splitCashInput by remember(entry.id) {
        mutableStateOf(initialPaymentInfo.splitCashInput)
    }
    var entryDateMillis by remember(entry.id) {
        mutableLongStateOf(entry.datetime.takeIf { it > 0L } ?: System.currentTimeMillis())
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var noteText by remember(entry.id) {
        mutableStateOf(if (initiallyDueIncrease) entry.note else initialPaymentInfo.cleanMemo)
    }
    var attachedPhotos by remember(entry.id, entry.proofPhotoUri) {
        mutableStateOf(BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri))
    }
    var errorMessage by remember(entry.id) { mutableStateOf<String?>(null) }

    val parsedAmountForSelector = PurchaseBillHelper.parseDecimalOrZero(amountText)
    val formattedDateLabel = remember(entryDateMillis) {
        SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(entryDateMillis))
    }
    val formattedTimeLabel = remember(entryDateMillis) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(entryDateMillis))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = 720.dp)
                    .imePadding()
                    .testTag("edit_supplier_ledger_entry_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = appColors.background,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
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

                    if (linkedPurchaseId != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.infoTint,
                            border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("edit_supplier_ledger_linked_bill_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = appColors.infoAccent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (isBn) {
                                        "বিল #${linkedPurchaseId.takeLast(6).uppercase()}-এর সাথে যুক্ত • বিল ও গাল্লা সিঙ্ক হবে"
                                    } else {
                                        "Linked to Bill #${linkedPurchaseId.takeLast(6).uppercase()} • Syncs Bill & Galla"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.infoAccent
                                )
                            }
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

                    // Date & Time Picker Row
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isBn) "তারিখ ও সময়" else "Date & Time",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showDatePicker = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("edit_supplier_ledger_date_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CalendarToday,
                                    contentDescription = if (isBn) "তারিখ পরিবর্তন" else "Change Date",
                                    tint = appColors.navyPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = formattedDateLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    val cal = Calendar.getInstance().apply { timeInMillis = entryDateMillis }
                                    TimePickerDialog(
                                        context,
                                        { _, hourOfDay, minute ->
                                            val updated = Calendar.getInstance().apply {
                                                timeInMillis = entryDateMillis
                                                set(Calendar.HOUR_OF_DAY, hourOfDay)
                                                set(Calendar.MINUTE, minute)
                                                set(Calendar.SECOND, 0)
                                                set(Calendar.MILLISECOND, 0)
                                            }.timeInMillis
                                            entryDateMillis = updated
                                        },
                                        cal.get(Calendar.HOUR_OF_DAY),
                                        cal.get(Calendar.MINUTE),
                                        false
                                    ).show()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("edit_supplier_ledger_time_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccessTime,
                                    contentDescription = if (isBn) "সময় পরিবর্তন" else "Change Time",
                                    tint = appColors.navyPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = formattedTimeLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary
                                )
                            }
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

                    AnimatedVisibility(visible = !isDueIncrease) {
                        SupplierPaymentModeSelector(
                            selectedMode = selectedPayMode,
                            splitCashInput = splitCashInput,
                            totalPaid = parsedAmountForSelector,
                            isBn = isBn,
                            includeBank = true,
                            testTagPrefix = "edit_supplier_ledger_pay",
                            onModeSelected = { mode ->
                                selectedPayMode = mode
                                errorMessage = null
                            },
                            onSplitCashChange = { cash ->
                                splitCashInput = cash
                                errorMessage = null
                            }
                        )
                    }

                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text(if (isBn) "বিবরণ / নোট" else "Note / Description") },
                        placeholder = {
                            if (!isDueIncrease) {
                                Text(
                                    text = if (isBn) "ঐচ্ছিক মন্তব্য (পেমেন্ট মাধ্যম স্বয়ংক্রিয় যুক্ত হবে)" else "Optional note (payment mode added automatically)",
                                    fontSize = 12.sp
                                )
                            }
                        },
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

                    BillPhotoAttachmentsSection(
                        photos = attachedPhotos,
                        onPhotosChange = { attachedPhotos = it },
                        isBn = isBn,
                        labelText = if (isBn) {
                            "রসিদ / প্রমাণের ছবি (সর্বোচ্চ ৪টি):"
                        } else {
                            "Receipt / Proof Photos (Up to 4):"
                        },
                        viewerTitlePrefix = if (isBn) "রসিদের ছবি" else "Receipt Photo",
                        modifier = Modifier.testTag("edit_supplier_ledger_photos_section")
                    )

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("edit_supplier_ledger_error_text")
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

                                val canonicalPayMode = SupplierPaymentModeHelper.normalizeCanonicalMode(selectedPayMode)
                                val splitCashAmt = if (!isDueIncrease && canonicalPayMode == SupplierPaymentModeHelper.MODE_SPLIT) {
                                    val splitCheck = SupplierPaymentModeHelper.computeSplitFromCash(
                                        totalPaid = parsedAmount,
                                        cashInput = splitCashInput
                                    )
                                    if (splitCheck.isSplitBlank) {
                                        errorMessage = if (isBn) {
                                            "স্প্লিট পেমেন্টের নগদ টাকার পরিমাণ লিখুন"
                                        } else {
                                            "Please enter Cash amount for Split payment"
                                        }
                                        return@Button
                                    }
                                    if (splitCheck.isCashExceedingTotal) {
                                        errorMessage = if (isBn) {
                                            "নগদ টাকা মোট পরিশোধের বেশি হতে পারবে না"
                                        } else {
                                            "Cash amount cannot exceed total payment"
                                        }
                                        return@Button
                                    }
                                    splitCheck.cashAmount
                                } else {
                                    0.0
                                }

                                val finalNote = SupplierPaymentModeHelper.buildLedgerNoteWithPaymentMode(
                                    rawMemo = noteText,
                                    isDueIncrease = isDueIncrease,
                                    selectedMode = canonicalPayMode,
                                    totalAmount = parsedAmount,
                                    cashAmount = splitCashAmt
                                )

                                val resolvedType = when {
                                    entry.type.trim().equals("SUPPLIER_REFUND", ignoreCase = true) && isDueIncrease -> "SUPPLIER_REFUND"
                                    isDueIncrease && initiallyDueIncrease -> entry.type.ifBlank { "PURCHASE_CREDIT" }
                                    isDueIncrease -> "PURCHASE_CREDIT"
                                    else -> "PAYMENT_MADE"
                                }
                                onConfirm(
                                    entry.copy(
                                        partyType = "SUPPLIER",
                                        type = resolvedType,
                                        amount = parsedAmount,
                                        datetime = entryDateMillis,
                                        note = finalNote,
                                        proofPhotoUri = BillPhotoHelper.encodePhotosToJson(attachedPhotos),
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

    if (showDatePicker) {
        val localCal = remember(entryDateMillis) {
            Calendar.getInstance().apply { timeInMillis = entryDateMillis }
        }
        val initialUtcMillis = remember(entryDateMillis) {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    localCal.get(Calendar.YEAR),
                    localCal.get(Calendar.MONTH),
                    localCal.get(Calendar.DAY_OF_MONTH)
                )
            }.timeInMillis
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedUtc = datePickerState.selectedDateMillis
                        if (selectedUtc != null) {
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = selectedUtc
                            }
                            val merged = Calendar.getInstance().apply {
                                timeInMillis = entryDateMillis
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            }.timeInMillis
                            entryDateMillis = merged
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(if (isBn) "নিশ্চিত করুন" else "OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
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
    val isRefund = remember(entry.id, entry.type) {
        SupplierKhataHelper.isSupplierRefundEntry(entry)
    }
    val formattedDate = remember(entry.datetime) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(entry.datetime))
    }
    val signedAmount = "${if (isDueIncrease) "+" else "-"}₹${String.format(Locale.US, "%.2f", entry.amount)}"
    val typeLabel = when {
        isRefund -> if (isBn) "সাপ্লায়ার থেকে রিফান্ড" else "Refund from Supplier"
        isDueIncrease -> if (isBn) "মাল ক্রয় / বাকি বৃদ্ধি" else "Purchase Credit / Due Added"
        else -> if (isBn) "মহাজনকে পরিশোধ" else "Payment Made to Supplier"
    }
    val amountColor = when {
        isRefund -> Color(0xFF0369A1)
        isDueIncrease -> appColors.accentMaroon
        else -> appColors.successGreen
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
                text = if (isRefund) {
                    if (isBn) "রিফান্ড এন্ট্রি মুছে ফেলবেন?" else "Delete Supplier Refund?"
                } else {
                    if (isBn) "লেনদেন এন্ট্রি মুছে ফেলবেন?" else "Delete Ledger Entry?"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isRefund) {
                        if (isBn) {
                            "সতর্কতা: এই রিফান্ডটি মুছে ফেললে সাপ্লায়ারের ব্যালেন্স ও যুক্ত থাকা টাকার হিসাব উভয়ই আগের অবস্থায় ফিরে যাবে।"
                        } else {
                            "Warning: Deleting this refund will reverse the supplier balance and any linked money ledger entry automatically."
                        }
                    } else if (isBn) {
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
                                color = amountColor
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
