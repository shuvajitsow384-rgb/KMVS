package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.util.CustomerFormValidator
import com.example.util.CustomerPhonePhotoStatus
import com.example.util.KhataUtils
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditCustomerDialog(
    customer: Customer? = null,
    onDismiss: () -> Unit,
    onSave: (Customer) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    isAdmin: Boolean = true,
    onSaveNewWithDue: ((customer: Customer, openingDue: Double, openingDueNote: String, proofPhotoUri: String) -> Unit)? = null
) {
    val isBn = LanguageState.currentLanguage == AppLanguage.BN

    var name by remember { mutableStateOf(customer?.name ?: "") }
    var phone by remember { mutableStateOf(customer?.phone ?: "") }
    var creditLimitText by remember {
        mutableStateOf(customer?.creditLimit?.toString() ?: "5000.0")
    }
    var interestExempt by remember { mutableStateOf(customer?.interestExempt ?: false) }
    var customRateText by remember {
        mutableStateOf(if ((customer?.customInterestRate ?: 0.0) > 0.0) customer?.customInterestRate.toString() else "")
    }
    var customGraceText by remember {
        mutableStateOf(if ((customer?.customGracePeriodDays ?: 0) > 0) customer?.customGracePeriodDays.toString() else "")
    }
    var shareToken by remember {
        mutableStateOf(
            customer?.shareToken?.ifBlank { KhataUtils.generateShareToken() }
                ?: KhataUtils.generateShareToken()
        )
    }
    var dontSendSms by remember {
        mutableStateOf(customer?.dontSendSms ?: false)
    }

    var photoUri by remember { mutableStateOf(customer?.photoUri ?: "") }
    var previousDueText by remember { mutableStateOf("") }
    var previousDueNote by remember { mutableStateOf("") }
    var proofPhotoUri by remember { mutableStateOf("") }

    val isNewCustomer = customer == null
    val phonePhotoStatus = if (isNewCustomer) {
        CustomerFormValidator.evaluatePhonePhotoStatus(phone, photoUri, isAdmin)
    } else {
        CustomerPhonePhotoStatus.OK
    }
    val parsedDue = remember(previousDueText) {
        CustomerFormValidator.parsePreviousDue(previousDueText)
    }
    val showDueDetails = isNewCustomer && (parsedDue ?: 0.0) > 0.005

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("add_edit_customer_dialog"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (customer == null) Icons.Default.PersonAdd else Icons.Default.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (customer == null) {
                            if (isBn) "নতুন গ্রাহক যোগ করুন" else "Add New Customer"
                        } else {
                            if (isBn) "গ্রাহক তথ্য সম্পাদনা" else "Edit Customer"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = errorMessage ?: "",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (isNewCustomer && phonePhotoStatus == CustomerPhonePhotoStatus.ADMIN_WARNING_MISSING_BOTH) {
                    AdminMissingPhonePhotoWarningBanner(
                        message = if (isBn) {
                            "সতর্কতা: মোবাইল নম্বর বা ছবি দেওয়া হয়নি। শনাক্তকরণের জন্য ছবি যোগ করা ভালো — তবে আপনি তবুও সেভ করতে পারবেন।"
                        } else {
                            "Warning: No mobile number or photo added. Adding a photo is recommended for identification — you can still save as Admin."
                        }
                    )
                }

                // Customer Photo Picker (Camera + Gallery)
                CustomerAvatarPhotoPicker(
                    photoUri = photoUri,
                    phonePhotoStatus = phonePhotoStatus,
                    isBn = isBn,
                    onPhotoChange = {
                        photoUri = it
                        errorMessage = null
                    },
                    testTagPrefix = "khata_customer_photo"
                )

                // Name field
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    label = { Text(if (isBn) "গ্রাহকের নাম *" else "Customer Name *") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_name_input")
                )

                // Phone field (optional in Add Customer mode)
                OutlinedTextField(
                    value = phone,
                    onValueChange = {
                        phone = it
                        errorMessage = null
                    },
                    label = {
                        Text(
                            if (isNewCustomer) {
                                if (isBn) "মোবাইল নম্বর" else "Mobile Number"
                            } else {
                                if (isBn) "মোবাইল নম্বর *" else "Mobile Number *"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_phone_input"),
                    supportingText = if (isNewCustomer) {
                        {
                            Text(
                                if (isAdmin) {
                                    if (isBn) "ঐচ্ছিক — না দিলে সতর্কতা দেখাবে" else "Optional — photo recommended if blank"
                                } else {
                                    if (isBn) "ছবি যোগ করলে মোবাইল নম্বর ঐচ্ছিক" else "Optional if you add a customer photo"
                                }
                            )
                        }
                    } else null
                )

                // Credit Limit
                OutlinedTextField(
                    value = creditLimitText,
                    onValueChange = { creditLimitText = it },
                    label = { Text(if (isBn) "ক্রেডিট লিমিট (₹)" else "Credit Limit (₹)") },
                    leadingIcon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_credit_limit_input"),
                    supportingText = {
                        Text(if (isBn) "ডিফল্ট সীমা ₹৫,০০০" else "Default credit limit ₹5,000")
                    }
                )

                // Previous Due (New Customer mode only)
                if (isNewCustomer) {
                    OutlinedTextField(
                        value = previousDueText,
                        onValueChange = {
                            previousDueText = it
                            errorMessage = null
                        },
                        label = { Text(if (isBn) "পূর্বের বাকি (₹) — ঐচ্ছিক" else "Previous Due (₹) — Optional") },
                        placeholder = { Text("0") },
                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_previous_due_input"),
                        supportingText = {
                            Text(
                                if (isBn) {
                                    "পুরোনো খাতার বাকি থাকলে লিখুন"
                                } else {
                                    "Enter any existing balance owed before adding to app"
                                }
                            )
                        }
                    )

                    AnimatedVisibility(visible = showDueDetails) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = previousDueNote,
                                onValueChange = { previousDueNote = it },
                                label = { Text(if (isBn) "পূর্বের বাকির নোট (ঐচ্ছিক)" else "Previous Due Note (Optional)") },
                                placeholder = {
                                    Text(if (isBn) "যেমন: পুরোনো খাতার বাকি" else "e.g., Old paper khata balance")
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("customer_previous_due_note_input")
                            )

                            PreviousDueProofPhotoSection(
                                proofPhotoUri = proofPhotoUri,
                                isBn = isBn,
                                onProofPhotoChange = { proofPhotoUri = it },
                                testTagPrefix = "khata_previous_due_proof"
                            )
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // Interest Rules Card
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isBn) "সুদ ও গ্রেস পিরিয়ড নিয়ম" else "Interest & Grace Period Rules",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        // Interest Exempt toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "সুদ ছাড় (Exempt)" else "Interest Exempt",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = if (isBn) "এই গ্রাহকের থেকে কখনো সুদ নেওয়া হবে না" else "Never charge interest on this customer's dues",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = interestExempt,
                                onCheckedChange = { interestExempt = it },
                                modifier = Modifier.testTag("customer_interest_exempt_switch")
                            )
                        }

                        if (!interestExempt) {
                            // Custom Interest Rate
                            OutlinedTextField(
                                value = customRateText,
                                onValueChange = { customRateText = it },
                                label = { Text(if (isBn) "কাস্টম মাসিক সুদ (%/মাস)" else "Custom Monthly Interest (%/mo)") },
                                placeholder = { Text(if (isBn) "ফাঁকা রাখলে গ্লোবাল সেটিং" else "Empty = Global setting") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("customer_custom_rate_input")
                            )

                            // Custom Grace Days
                            OutlinedTextField(
                                value = customGraceText,
                                onValueChange = { customGraceText = it },
                                label = { Text(if (isBn) "কাস্টম গ্রেস পিরিয়ড (দিন)" else "Custom Grace Period (days)") },
                                placeholder = { Text(if (isBn) "ফাঁকা রাখলে গ্লোবাল সেটিং" else "Empty = Global setting") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("customer_custom_grace_input")
                            )
                        }
                    }
                }

                // Per-customer SMS opt-out switch ("Don't send SMS to this customer")
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "এই গ্রাহককে SMS পাঠাবেন না" else "Don't send SMS to this customer",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = if (isBn) {
                                    "চালু থাকলে খাতা এন্ট্রি বা বাকি বিক্রির পর এই গ্রাহককে স্বয়ংক্রিয় SMS পাঠানো হবে না"
                                } else {
                                    "Skip automatic Khata & credit-sale SMS notifications for this customer"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = dontSendSms,
                            onCheckedChange = { dontSendSms = it },
                            modifier = Modifier.testTag("customer_dont_send_sms_switch")
                        )
                    }
                }

                // Public Web Share Link Token
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "ডিজিটাল খাতা শেয়ার টোকেন" else "Digital Khata Share Token",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = { shareToken = KhataUtils.generateShareToken() },
                                modifier = Modifier.testTag("regenerate_customer_token_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Regenerate Token", modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = KhataUtils.getWebKhataUrl(shareToken),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Delete option if editing
                if (customer != null && onDelete != null) {
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("delete_customer_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "গ্রাহক মুছে ফেলুন" else "Delete Customer")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val limit = creditLimitText.toDoubleOrNull() ?: 5000.0
                    val rate = customRateText.toDoubleOrNull() ?: 0.0
                    val grace = customGraceText.toIntOrNull() ?: 0

                    if (isNewCustomer) {
                        val validation = CustomerFormValidator.validateNewCustomer(
                            name = name,
                            phone = phone,
                            photoUri = photoUri,
                            previousDueText = previousDueText,
                            previousDueNote = previousDueNote,
                            isAdmin = isAdmin,
                            isBn = isBn
                        )
                        if (!validation.isValid) {
                            errorMessage = validation.errorMessage
                            return@Button
                        }
                        val normalizedPhone = if (phone.isBlank()) {
                            ""
                        } else {
                            com.example.util.CustomerNotificationService.normalizePhoneNumber(phone) ?: phone.trim()
                        }
                        val effectiveDontSendSms = if (normalizedPhone.isBlank()) true else dontSendSms
                        val openingDue = validation.parsedPreviousDue
                        val newCustomer = Customer(
                            id = UUID.randomUUID().toString(),
                            name = name.trim(),
                            phone = normalizedPhone,
                            balance = 0.0,
                            photoUri = photoUri,
                            creditLimit = limit,
                            shareToken = shareToken,
                            interestExempt = interestExempt,
                            customInterestRate = rate,
                            customGracePeriodDays = grace,
                            dontSendSms = effectiveDontSendSms,
                            needsSync = true
                        )
                        if (onSaveNewWithDue != null) {
                            onSaveNewWithDue(
                                newCustomer,
                                openingDue,
                                validation.normalizedDueNote,
                                if (openingDue > 0.005) proofPhotoUri else ""
                            )
                        } else {
                            onSave(newCustomer.copy(balance = openingDue))
                        }
                        onDismiss()
                    } else {
                        if (name.isBlank()) {
                            errorMessage = if (isBn) "গ্রাহকের নাম আবশ্যক" else "Customer name is required"
                            return@Button
                        }
                        if (phone.isBlank()) {
                            errorMessage = if (isBn) "মোবাইল নম্বর আবশ্যক" else "Phone number is required"
                            return@Button
                        }
                        val normalizedPhone = com.example.util.CustomerNotificationService.normalizePhoneNumber(phone) ?: phone.trim()
                        val updatedCustomer = Customer(
                            id = customer!!.id,
                            name = name.trim(),
                            phone = normalizedPhone,
                            balance = customer.balance,
                            photoUri = photoUri,
                            creditLimit = limit,
                            shareToken = shareToken,
                            interestExempt = interestExempt,
                            customInterestRate = rate,
                            customGracePeriodDays = grace,
                            dontSendSms = dontSendSms,
                            needsSync = true
                        )
                        onSave(updatedCustomer)
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("save_customer_button")
            ) {
                Text(if (isBn) "সংরক্ষণ করুন" else "Save Customer")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )

    if (showDeleteConfirm && customer != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(if (isBn) "গ্রাহক মুছতে নিশ্চিত?" else "Delete Customer?") },
            text = {
                Text(
                    if (isBn) {
                        "আপনি কি সত্যিই '${customer.name}' গ্রাহকটিকে মুছতে চান? তার বর্তমান বাকি ₹${customer.balance}।"
                    } else {
                        "Are you sure you want to delete customer '${customer.name}'? Current balance is Rs. ${customer.balance}."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(customer.id)
                        showDeleteConfirm = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isBn) "হ্যাঁ, মুছুন" else "Delete")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteConfirm = false }) {
                    Text(if (isBn) "না" else "Cancel")
                }
            }
        )
    }
}
