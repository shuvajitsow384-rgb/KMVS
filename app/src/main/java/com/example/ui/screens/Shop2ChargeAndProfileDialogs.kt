package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Shop2Charge
import com.example.ui.theme.appColors
import com.example.util.Shop2ChargeKind
import com.example.util.Shop2ChargeSource
import com.example.util.StockTransferEngine
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordShop2ChargeDialog(
    shop2Name: String,
    drawerAvailable: Double,
    bankAvailable: Double,
    reserveAvailable: Double,
    isBusy: Boolean,
    isBn: Boolean,
    initialMode: Int = 0, // 0 = Opening Due, 1 = Give Money
    onDismiss: () -> Unit,
    onSaveOpeningDue: (chargeId: String, amount: Double, datetimeMs: Long, note: String) -> Unit,
    onSaveCashGiven: (chargeId: String, amount: Double, sourcePocket: String, note: String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val targetShop = shop2Name.trim().ifBlank { if (isBn) "দোকান ২" else "Shop 2" }
    val chargeId = remember { UUID.randomUUID().toString() }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

    var activeMode by remember { mutableIntStateOf(initialMode.coerceIn(0, 1)) }
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var selectedDateMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var selectedPocket by remember { mutableStateOf(Shop2ChargeSource.DRAWER) }

    val parsedAmount = amountText.toDoubleOrNull() ?: 0.0
    val isValidAmount = parsedAmount > 0.005

    if (showDatePicker) {
        val initialUtcMillis = remember(selectedDateMs) { localToUtcMidnightMillis(selectedDateMs) }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { pickedUtc ->
                            val merged = mergePickedUtcDateWithLocalTime(pickedUtc, selectedDateMs)
                            selectedDateMs = minOf(merged, System.currentTimeMillis())
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "নির্বাচন করুন" else "Select")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = if (isBn) "$targetShop — বাকি / টাকা দেওয়া" else "$targetShop — Old Due / Give Money",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeMode == 0,
                        onClick = { activeMode = 0 },
                        label = {
                            Text(
                                text = if (isBn) "আগের বকেয়া" else "Old / Opening Due",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = appColors.primaryButtonBg,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("shop2_charge_mode_opening_due")
                    )
                    FilterChip(
                        selected = activeMode == 1,
                        onClick = { activeMode = 1 },
                        label = {
                            Text(
                                text = if (isBn) "টাকা দিন (Out)" else "Give Money (Out)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = appColors.primaryButtonBg,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("shop2_charge_mode_cash_given")
                    )
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(if (isBn) "টাকার পরিমাণ (₹)" else "Amount (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shop2_charge_amount_input")
                )

                if (activeMode == 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isBusy) { showDatePicker = true }
                            .testTag("shop2_opening_due_date_button")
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.CalendarToday,
                                    contentDescription = "Select opening due date",
                                    tint = appColors.navyPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = if (isBn) "তারিখ (ঐচ্ছিক পুরনো তারিখ)" else "As of Date",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = dateFmt.format(Date(selectedDateMs)),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                            Text(
                                text = if (isBn) "বদলান" else "Change",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.navyPrimary
                            )
                        }
                    }

                    Surface(
                        color = appColors.bottomBarSelectedPill.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.navyPrimary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = appColors.navyPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "এটি শুধুমাত্র $targetShop-এর আগের বকেয়া হিসাবে যোগ হবে। মূল স্টক, বিক্রি, লাভ, গাল্লা বা কাস্টমার খাতায় কোনো পরিবর্তন হবে না।"
                                } else {
                                    "Adds only to $targetShop's Due balance. Does NOT change Stock, Sales, Profit, Galla Drawer, Bank, Reserve, or Customer Khata."
                                },
                                fontSize = 11.sp,
                                color = appColors.textPrimary
                            )
                        }
                    }
                } else {
                    Text(
                        text = if (isBn) "কোন উৎস থেকে টাকা দিচ্ছেন?" else "Which money source?",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary
                    )

                    val pocketOptions = listOf(
                        ChargePocketOption(
                            key = Shop2ChargeSource.DRAWER,
                            title = if (isBn) "দৈনিক গাল্লা ড্রয়ার" else "Daily Galla Drawer",
                            subtitle = if (isBn) {
                                "গাল্লায় নগদ কমবে • আছে ₹${StockTransferEngine.formatRupees(drawerAvailable)}"
                            } else {
                                "Cash out from Drawer • Avail: ₹${StockTransferEngine.formatRupees(drawerAvailable)}"
                            },
                            available = drawerAvailable,
                            icon = Icons.Default.PointOfSale,
                            testTag = "shop2_source_pocket_drawer"
                        ),
                        ChargePocketOption(
                            key = Shop2ChargeSource.BANK,
                            title = if (isBn) "UPI / ব্যাংক" else "UPI / Bank",
                            subtitle = if (isBn) {
                                "ব্যাংক ব্যালেন্স কমবে • আছে ₹${StockTransferEngine.formatRupees(bankAvailable)}"
                            } else {
                                "Deducts Bank balance • Avail: ₹${StockTransferEngine.formatRupees(bankAvailable)}"
                            },
                            available = bankAvailable,
                            icon = Icons.Default.AccountBalance,
                            testTag = "shop2_source_pocket_bank"
                        ),
                        ChargePocketOption(
                            key = Shop2ChargeSource.RESERVE,
                            title = if (isBn) "ক্যাশ রিজার্ভ" else "Cash Reserve",
                            subtitle = if (isBn) {
                                "রিজার্ভ কমবে • আছে ₹${StockTransferEngine.formatRupees(reserveAvailable)}"
                            } else {
                                "Deducts Reserve pocket • Avail: ₹${StockTransferEngine.formatRupees(reserveAvailable)}"
                            },
                            available = reserveAvailable,
                            icon = Icons.Default.AccountBalanceWallet,
                            testTag = "shop2_source_pocket_reserve"
                        ),
                        ChargePocketOption(
                            key = Shop2ChargeSource.OUTSIDE,
                            title = if (isBn) "বাইরের / ব্যক্তিগত টাকা" else "Outside / Personal Cash",
                            subtitle = if (isBn) {
                                "গাল্লা, ব্যাংক বা রিজার্ভে কোনো পরিবর্তন নয়"
                            } else {
                                "No change to Galla Drawer, Bank, or Reserve"
                            },
                            available = null,
                            icon = Icons.Default.Payments,
                            testTag = "shop2_source_pocket_outside"
                        )
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pocketOptions.forEach { opt ->
                            val isSelected = selectedPocket == opt.key
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) appColors.bottomBarSelectedPill else appColors.cardSurface,
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) appColors.navyPrimary else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !isBusy) { selectedPocket = opt.key }
                                    .testTag(opt.testTag)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = opt.icon,
                                        contentDescription = null,
                                        tint = if (isSelected) appColors.navyPrimary else appColors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = opt.title,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSelected) appColors.navyPrimary else appColors.textPrimary
                                        )
                                        Text(
                                            text = opt.subtitle,
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = appColors.navyPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val selectedAvail = pocketOptions.firstOrNull { it.key == selectedPocket }?.available
                    if (selectedAvail != null && isValidAmount && parsedAmount > selectedAvail + 0.005) {
                        Surface(
                            color = appColors.lightGoldTint,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = appColors.warningAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isBn) {
                                        "সতর্কতা: পরিমাণটি বর্তমান ব্যালেন্স (₹${StockTransferEngine.formatRupees(selectedAvail)})-এর চেয়ে বেশি, তবুও চাইলে সেভ করতে পারবেন।"
                                    } else {
                                        "Heads up: Amount exceeds current balance (₹${StockTransferEngine.formatRupees(selectedAvail)}), you can still save if needed."
                                    },
                                    fontSize = 11.sp,
                                    color = appColors.textPrimary
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = {
                        Text(
                            if (activeMode == 0) {
                                if (isBn) "নোট (যেমন: পুরনো খাতার বাকি)" else "Note (e.g. Old khata balance)"
                            } else {
                                if (isBn) "নোট (যেমন: কর্মী বেতন / ভাড়া / জরুরি)" else "Note (e.g. Rent, supplier, cash need)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shop2_charge_note_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (activeMode == 0) {
                        onSaveOpeningDue(chargeId, parsedAmount, selectedDateMs, noteText.trim())
                    } else {
                        onSaveCashGiven(chargeId, parsedAmount, selectedPocket, noteText.trim())
                    }
                },
                enabled = !isBusy && isValidAmount,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_shop2_charge_button")
            ) {
                Text(
                    text = if (activeMode == 0) {
                        if (isBn) "বকেয়া সেভ করুন" else "Save Opening Due"
                    } else {
                        if (isBn) "টাকা দেওয়া সেভ করুন" else "Give Money"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isBusy) onDismiss() },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun ReverseShop2ChargeConfirmDialog(
    charge: Shop2Charge,
    shop2Name: String,
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirmReverse: (reason: String) -> Unit
) {
    val targetShop = shop2Name.trim().ifBlank { if (isBn) "দোকান ২" else "Shop 2" }
    var reason by remember { mutableStateOf("") }
    val isOpening = charge.entryKind.equals(Shop2ChargeKind.OPENING_DUE, ignoreCase = true)
    val restoreHint = when (charge.sourcePocket.trim().uppercase(Locale.ROOT)) {
        Shop2ChargeSource.DRAWER -> if (isBn) "দৈনিক গাল্লা ড্রয়ারে ₹${StockTransferEngine.formatRupees(charge.amount)} ফেরত যোগ হবে।" else "Restores ₹${StockTransferEngine.formatRupees(charge.amount)} to Daily Galla Drawer."
        Shop2ChargeSource.BANK -> if (isBn) "UPI / ব্যাংক ব্যালেন্সে ₹${StockTransferEngine.formatRupees(charge.amount)} ফেরত যোগ হবে।" else "Restores ₹${StockTransferEngine.formatRupees(charge.amount)} to UPI / Bank."
        Shop2ChargeSource.RESERVE -> if (isBn) "ক্যাশ রিজার্ভে ₹${StockTransferEngine.formatRupees(charge.amount)} ফেরত যোগ হবে।" else "Restores ₹${StockTransferEngine.formatRupees(charge.amount)} to Cash Reserve."
        else -> if (isBn) "গাল্লা, ব্যাংক বা রিজার্ভে কোনো পরিবর্তন হবে না।" else "No Galla, Bank, or Reserve change needed."
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = if (isOpening) {
                    if (isBn) "আগের বকেয়া রিভার্স করবেন?" else "Reverse Opening Due?"
                } else {
                    if (isBn) "টাকা দেওয়া রিভার্স করবেন?" else "Reverse Money Given?"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isBn) {
                        "$targetShop-এর ₹${StockTransferEngine.formatRupees(charge.amount)} (${StockTransferEngine.chargeSourceLabel(charge.sourcePocket, true)}) বাতিল হয়ে হিসাব আপডেট হবে। $restoreHint"
                    } else {
                        "Reversing ₹${StockTransferEngine.formatRupees(charge.amount)} (${StockTransferEngine.chargeSourceLabel(charge.sourcePocket, false)}) will deduct it from $targetShop's due balance. $restoreHint"
                    },
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(if (isBn) "কারণ (ঐচ্ছিক)" else "Reason (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmReverse(reason.trim()) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.appColors.dangerAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_reverse_shop2_charge_button")
            ) {
                Text(if (isBn) "হ্যাঁ, রিভার্স করুন" else "Yes, Reverse")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isBusy) onDismiss() },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "না" else "Keep")
            }
        }
    )
}

@Composable
fun EditShop2ProfileDialog(
    initialName: String,
    initialPhone: String,
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    var nameText by remember(initialName) { mutableStateOf(initialName) }
    var phoneText by remember(initialPhone) { mutableStateOf(initialPhone) }
    val normalizedPreview = remember(phoneText) { StockTransferEngine.normalizeWhatsAppPhone(phoneText) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = if (isBn) "দ্বিতীয় দোকানের নাম ও ফোন" else "Shop 2 Name & WhatsApp",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text(if (isBn) "দোকানের নাম (ফাঁকা থাকলে Shop 2)" else "Shop 2 Name") },
                    placeholder = { Text("Shop 2") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shop2_profile_name_input")
                )
                OutlinedTextField(
                    value = phoneText,
                    onValueChange = { phoneText = it },
                    label = { Text(if (isBn) "WhatsApp / ফোন নম্বর (ঐচ্ছিক)" else "WhatsApp / Phone Number (optional)") },
                    placeholder = { Text("9876543210") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shop2_profile_phone_input")
                )
                if (phoneText.isNotBlank()) {
                    Text(
                        text = if (normalizedPreview.isNotBlank()) {
                            if (isBn) "WhatsApp লিংক: +$normalizedPreview" else "Direct WhatsApp target: +$normalizedPreview"
                        } else {
                            if (isBn) "সঠিক ১০ সংখ্যার মোবাইল নম্বর দিন (শেয়ার করতে)" else "Enter a valid 10-digit mobile number for direct WhatsApp"
                        },
                        fontSize = 11.sp,
                        color = if (normalizedPreview.isNotBlank()) appColors.successGreen else appColors.warningAccent
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(nameText.trim(), phoneText.trim()) },
                enabled = !isBusy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_shop2_profile_button")
            ) {
                Text(if (isBn) "সেভ করুন" else "Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isBusy) onDismiss() },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Shop2CustomDateRangeDialog(
    initialStartMs: Long?,
    initialEndMs: Long?,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onApply: (startMs: Long?, endMs: Long?) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
    var startMs by remember(initialStartMs) {
        mutableLongStateOf(initialStartMs ?: StockTransferEngine.startOfDayMillis(System.currentTimeMillis() - 6L * 86_400_000L))
    }
    var endMs by remember(initialEndMs) {
        mutableLongStateOf(initialEndMs ?: System.currentTimeMillis())
    }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    if (pickingStart || pickingEnd) {
        val seed = if (pickingStart) startMs else endMs
        val initialUtcMillis = remember(seed) { localToUtcMidnightMillis(seed) }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = {
                pickingStart = false
                pickingEnd = false
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { pickedUtc ->
                            val merged = mergePickedUtcDateWithLocalTime(pickedUtc, seed)
                            if (pickingStart) {
                                startMs = merged
                                if (endMs < startMs) endMs = startMs
                            } else {
                                endMs = merged
                                if (startMs > endMs) startMs = endMs
                            }
                        }
                        pickingStart = false
                        pickingEnd = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "ঠিক আছে" else "OK")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pickingStart = false
                        pickingEnd = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = state)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isBn) "তারিখের সীমা বাছাই করুন" else "Custom Date Range",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { pickingStart = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp), tint = appColors.navyPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("${if (isBn) "শুরু:" else "From:"} ${dateFmt.format(Date(startMs))}")
                }
                OutlinedButton(
                    onClick = { pickingEnd = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp), tint = appColors.navyPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("${if (isBn) "শেষ:" else "To:"} ${dateFmt.format(Date(endMs))}")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val low = StockTransferEngine.startOfDayMillis(minOf(startMs, endMs))
                    val high = StockTransferEngine.endOfDayMillis(maxOf(startMs, endMs))
                    onApply(low, high)
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "ফিল্টার দিন" else "Apply")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

private data class ChargePocketOption(
    val key: String,
    val title: String,
    val subtitle: String,
    val available: Double?,
    val icon: ImageVector,
    val testTag: String
)

private fun localToUtcMidnightMillis(localMs: Long): Long {
    val localCal = Calendar.getInstance().apply { timeInMillis = localMs }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            localCal.get(Calendar.YEAR),
            localCal.get(Calendar.MONTH),
            localCal.get(Calendar.DAY_OF_MONTH),
            0,
            0,
            0
        )
    }.timeInMillis
}

private fun mergePickedUtcDateWithLocalTime(pickedUtcMillis: Long, seedLocalMs: Long): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = pickedUtcMillis
    }
    val mergedCal = Calendar.getInstance().apply {
        timeInMillis = seedLocalMs
        set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
        set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
    }
    return mergedCal.timeInMillis
}
