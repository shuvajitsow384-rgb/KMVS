package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.data.model.Customer
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.ThemeCardBorder
import com.example.ui.theme.ThemeLightGreenTint
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.CustomerFormValidator
import com.example.util.CustomerPhonePhotoStatus
import java.util.UUID

@Composable
fun SelectCustomerDialog(
    customers: List<Customer>,
    selectedCustomer: Customer?,
    onSelectCustomer: (Customer) -> Unit,
    onAddNewCustomer: (Customer) -> Unit,
    onDismissRequest: () -> Unit,
    customerBalances: Map<String, Double>? = null,
    isAdmin: Boolean = true,
    onAddNewCustomerWithDue: ((customer: Customer, openingDue: Double, openingDueNote: String, proofPhotoUri: String) -> Unit)? = null
) {
    val isBn = LanguageManager.isBengali
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filteredCustomers = remember(customers, searchQuery) {
        if (searchQuery.isBlank()) customers
        else customers.filter {
            it.name.contains(searchQuery, ignoreCase = true) ||
                    it.phone.contains(searchQuery, ignoreCase = true)
        }
    }

    if (showAddDialog) {
        AddCustomerModal(
            isAdmin = isAdmin,
            onDismissRequest = { showAddDialog = false },
            onSaveCustomer = { newCust ->
                onAddNewCustomer(newCust)
                onSelectCustomer(newCust)
                showAddDialog = false
                onDismissRequest()
            },
            onSaveCustomerWithDue = if (onAddNewCustomerWithDue != null) {
                { newCust, openingDue, note, proofUri ->
                    onAddNewCustomerWithDue(newCust, openingDue, note, proofUri)
                    onSelectCustomer(newCust.copy(balance = openingDue))
                    showAddDialog = false
                    onDismissRequest()
                }
            } else null
        )
    }

    val appColors = MaterialTheme.appColors

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .heightIn(max = 640.dp)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.cardSurface,
                tonalElevation = 6.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "বাকির জন্য গ্রাহক নির্বাচন করুন" else "Select Customer for Credit Sale",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showAddDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = "Add Customer",
                                tint = appColors.navyPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(if (isBn) "নাম বা ফোন দিয়ে খুঁজুন..." else "Search by name or phone...", fontSize = 13.sp)
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = appColors.textMuted)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("customer_search_input"),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = appColors.elevatedSurface,
                        unfocusedContainerColor = appColors.elevatedSurface
                    )
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Customer List
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredCustomers, key = { it.id }) { customer ->
                        val isSelected = selectedCustomer?.id == customer.id
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectCustomer(customer)
                                    onDismissRequest()
                                }
                                .testTag("customer_item_${customer.id}"),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) appColors.lightGreenTint else appColors.elevatedSurface
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) appColors.successGreen else appColors.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = customer.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = appColors.textPrimary
                                    )
                                    if (customer.phone.isNotBlank()) {
                                        Text(
                                            text = customer.phone,
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                    if (customer.loyaltyPoints > 0.0 || customer.lifetimeLoyaltyPoints > 0.0) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        LoyaltyTierBadge(
                                            tier = com.example.util.LoyaltyCouponCalculator.resolveTier(customer),
                                            points = customer.loyaltyPoints,
                                            isBn = isBn,
                                            modifier = Modifier.testTag("select_customer_loyalty_${customer.id}")
                                        )
                                    }
                                }

                                val liveBalance = if (customerBalances != null) {
                                    customerBalances[customer.id] ?: 0.0
                                } else {
                                    customer.balance
                                }
                                val dueColor = if (liveBalance > 0.005) appColors.dangerAccent else appColors.successGreen
                                val formattedBal = com.example.util.PosKhataBreakdownCalculator.formatAmount(liveBalance)
                                val dueLabel = when {
                                    liveBalance > 0.005 -> if (isBn) "বাকি: ₹$formattedBal" else "Due: ₹$formattedBal"
                                    liveBalance < -0.005 -> if (isBn) "অগ্রিম: ₹$formattedBal" else "Adv: ₹$formattedBal"
                                    else -> if (isBn) "বাকি: ₹0" else "Due: ₹0"
                                }
                                Text(
                                    text = dueLabel,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = dueColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Close button (matching Screenshot)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.End)
                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                        .clickable { onDismissRequest() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isBn) "বন্ধ করুন" else "Close",
                            fontWeight = FontWeight.Bold,
                            fontSize = adaptiveBodySize(13.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
fun AddCustomerModal(
    onDismissRequest: () -> Unit,
    onSaveCustomer: (Customer) -> Unit,
    isAdmin: Boolean = true,
    onSaveCustomerWithDue: ((customer: Customer, openingDue: Double, openingDueNote: String, proofPhotoUri: String) -> Unit)? = null
) {
    val isBn = LanguageManager.isBengali
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf("") }
    var previousBalance by remember { mutableStateOf("") }
    var previousDueNote by remember { mutableStateOf("") }
    var proofPhotoUri by remember { mutableStateOf("") }
    var creditLimitText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val phonePhotoStatus = CustomerFormValidator.evaluatePhonePhotoStatus(phone, photoUri, isAdmin)
    val parsedDue = remember(previousBalance) { CustomerFormValidator.parsePreviousDue(previousBalance) }
    val showDueDetails = (parsedDue ?: 0.0) > 0.005

    val creditPresets = listOf(
        "₹1,000" to "1000",
        "₹2,000" to "2000",
        "₹5,000" to "5000",
        "₹10,000" to "10000",
        "No Limit" to "999999"
    )

    val appColors = MaterialTheme.appColors

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.cardSurface,
                tonalElevation = 6.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonAdd,
                        contentDescription = null,
                        tint = appColors.navyPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "নতুন গ্রাহক যোগ করুন" else "Add New Customer",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pos_add_customer_error")
                    ) {
                        Text(
                            text = errorMessage ?: "",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (phonePhotoStatus == CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH) {
                    AdminMissingPhonePhotoWarningBanner(
                        message = if (isBn) {
                            "সতর্কতা: মোবাইল নম্বর বা ছবি দেওয়া হয়নি। শনাক্তকরণের জন্য ছবি যোগ করা ভালো — তবে আপনি তবুও সেভ করতে পারবেন।"
                        } else {
                            "Warning: No mobile number or photo added. Adding a photo is recommended for identification — you can still save as Admin."
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                CustomerAvatarPhotoPicker(
                    photoUri = photoUri,
                    phonePhotoStatus = phonePhotoStatus,
                    isBn = isBn,
                    onPhotoChange = {
                        photoUri = it
                        errorMessage = null
                    },
                    testTagPrefix = "pos_customer_photo"
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Customer Name
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text(if (isBn) "গ্রাহকের নাম *" else "Customer Name *") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_customer_name_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Mobile Number
                OutlinedTextField(
                    value = phone,
                    onValueChange = {
                        phone = it
                        errorMessage = null
                    },
                    label = { Text(if (isBn) "মোবাইল নম্বর" else "Mobile Number") },
                    supportingText = {
                        Text(
                            if (isAdmin) {
                                if (isBn) "ঐচ্ছিক — না দিলে সতর্কতা দেখাবে" else "Optional — photo recommended if blank"
                            } else {
                                if (isBn) "ছবি যোগ করলে মোবাইল নম্বর ঐচ্ছিক" else "Optional if you add a customer photo"
                            }
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_customer_phone_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Previous Balance / Due
                OutlinedTextField(
                    value = previousBalance,
                    onValueChange = {
                        previousBalance = it
                        errorMessage = null
                    },
                    label = { Text(if (isBn) "পূর্বের বাকি / ব্যালেন্স (₹)" else "Previous Balance / Due (₹)") },
                    placeholder = { Text("0") },
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_customer_previous_due_input")
                )

                AnimatedVisibility(visible = showDueDetails) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = previousDueNote,
                            onValueChange = { previousDueNote = it },
                            label = { Text(if (isBn) "পূর্বের বাকির নোট (ঐচ্ছিক)" else "Previous Due Note (Optional)") },
                            placeholder = {
                                Text(if (isBn) "যেমন: পুরোনো খাতার বাকি" else "e.g., Old paper khata balance")
                            },
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pos_customer_previous_due_note_input")
                        )

                        PreviousDueProofPhotoSection(
                            proofPhotoUri = proofPhotoUri,
                            isBn = isBn,
                            onProofPhotoChange = { proofPhotoUri = it },
                            testTagPrefix = "pos_previous_due_proof"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Credit Limit
                OutlinedTextField(
                    value = creditLimitText,
                    onValueChange = { creditLimitText = it },
                    label = { Text(if (isBn) "বাকি সীমা (₹) - ঐচ্ছিক" else "Credit Limit (₹) - Optional") },
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Preset Chips for Credit Limit
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(creditPresets) { (label, value) ->
                        val isSelected = creditLimitText == value
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) appColors.primaryButtonBg else appColors.cardBorder
                            ),
                            modifier = Modifier.clickable { creditLimitText = value }
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismissRequest,
                        modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel", color = appColors.navyPrimary, fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(14.sp))
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            val validation = CustomerFormValidator.validateNewCustomer(
                                name = name,
                                phone = phone,
                                photoUri = photoUri,
                                previousDueText = previousBalance,
                                previousDueNote = previousDueNote,
                                isAdmin = isAdmin,
                                isBn = isBn
                            )
                            if (!validation.isValid) {
                                errorMessage = validation.errorMessage
                                return@Button
                            }
                            val openingDue = validation.parsedPreviousDue
                            val limitVal = creditLimitText.toDoubleOrNull() ?: 5000.0
                            val normalizedPhone = if (phone.isBlank()) {
                                ""
                            } else {
                                com.example.util.CustomerNotificationService.normalizePhoneNumber(phone) ?: phone.trim()
                            }
                            val newCust = Customer(
                                id = UUID.randomUUID().toString(),
                                name = name.trim(),
                                phone = normalizedPhone,
                                balance = if (onSaveCustomerWithDue != null) 0.0 else openingDue,
                                photoUri = photoUri,
                                creditLimit = limitVal,
                                dontSendSms = normalizedPhone.isBlank()
                            )
                            if (onSaveCustomerWithDue != null) {
                                onSaveCustomerWithDue(
                                    newCust,
                                    openingDue,
                                    validation.normalizedDueNote,
                                    if (openingDue > 0.005) proofPhotoUri else ""
                                )
                            } else {
                                onSaveCustomer(newCust)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                            .testTag("pos_save_customer_button")
                    ) {
                        Text(if (isBn) "সংরক্ষণ ও নির্বাচন" else "Save & Select", fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(14.sp))
                    }
                }
            }
        }
        }
    }
}
