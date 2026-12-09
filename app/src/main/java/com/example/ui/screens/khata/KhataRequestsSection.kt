package com.example.ui.screens.khata

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.data.model.CustomerAccountLink
import com.example.data.model.KhataPhoneMatcher
import com.example.data.model.KhataRequest
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.appColors
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KhataRequestItemCard(
    request: KhataRequest,
    customers: List<Customer>,
    approvedAccounts: List<CustomerAccountLink>,
    isBn: Boolean,
    isBusy: Boolean,
    onApproveLink: (KhataRequest, Customer) -> Unit,
    onCreateCustomerAndApprove: (KhataRequest, name: String, phone: String, creditLimit: Double) -> Unit,
    onReject: (KhataRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    val matchedCustomers = remember(request.phone, customers) {
        KhataPhoneMatcher.findCustomersByLast10Digits(request.phone, customers)
    }

    var selectedCustomerId by remember(request.uid, matchedCustomers) {
        mutableStateOf(matchedCustomers.firstOrNull()?.id.orEmpty())
    }
    val selectedCustomer = remember(selectedCustomerId, matchedCustomers) {
        matchedCustomers.firstOrNull { it.id == selectedCustomerId } ?: matchedCustomers.firstOrNull()
    }

    val existingLinksForSelected = remember(selectedCustomer?.id, approvedAccounts, request.uid) {
        val targetId = selectedCustomer?.id ?: return@remember emptyList()
        approvedAccounts.filter { it.linkedCustomerId == targetId && it.uid != request.uid }
    }

    var showApproveConfirm by remember(request.uid) { mutableStateOf(false) }
    var showRejectConfirm by remember(request.uid) { mutableStateOf(false) }
    var showCreateCustomerDialog by remember(request.uid) { mutableStateOf(false) }

    val normalized10 = remember(request.phone) { KhataPhoneMatcher.normalizeLast10Digits(request.phone) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("khata_request_card_${request.uid}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.2.dp, appColors.warningAccent.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Name + Pending badge + timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.name.ifBlank { "Customer" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (request.email.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = null,
                                tint = appColors.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = request.email,
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (request.requestedAt > 0L) {
                        Text(
                            text = dateFmt.format(Date(request.requestedAt)),
                            fontSize = 11.sp,
                            color = appColors.textMuted
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = appColors.lightGoldTint,
                    border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = if (isBn) "অপেক্ষমাণ" else "PENDING",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = appColors.warningAccent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Typed phone row marked "not verified" + Call / WhatsApp buttons
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = appColors.elevatedSurface,
                border = BorderStroke(1.dp, appColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = appColors.navyPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = request.phone.ifBlank { if (isBn) "নম্বর নেই" else "No phone" },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = if (isBn) "যাচাইকৃত নয়" else "Not verified",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.dangerAccent,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (normalized10.isNotBlank()) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$normalized10"))
                                        )
                                    }
                                } else {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "সঠিক ফোন নম্বর নেই" else "No valid phone number",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("khata_req_call_${request.uid}")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "কল করুন" else "Call", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                if (normalized10.isNotBlank()) {
                                    val msg = if (isBn) {
                                        "নমস্কার ${request.name}, কালী মাতা ভ্যারাইটি স্টোর থেকে বলছি। আপনার অনলাইন খাতা অ্যাক্সেস অনুরোধটি যাচাই করছি।"
                                    } else {
                                        "Hello ${request.name}, this is Kali Mata Variety Store verifying your Online Khata access request."
                                    }
                                    val url = "https://wa.me/91$normalized10?text=${URLEncoder.encode(msg, "UTF-8")}"
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }.onFailure {
                                        Toast.makeText(context, "WhatsApp not available", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.55f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("khata_req_whatsapp_${request.uid}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                tint = appColors.successGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "WhatsApp",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.successGreen
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = appColors.divider)

            // Local Customer Match Section (by last 10 digits)
            when {
                matchedCustomers.size == 1 -> {
                    val cust = matchedCustomers.first()
                    Text(
                        text = if (isBn) "মিল পাওয়া খাতা গ্রাহক:" else "Matched Khata Customer:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textSecondary
                    )
                    MatchedCustomerBox(
                        customer = cust,
                        isBn = isBn,
                        selected = true,
                        showRadio = false,
                        onSelect = {}
                    )
                }

                matchedCustomers.size > 1 -> {
                    Text(
                        text = if (isBn) {
                            "এই নম্বরে ${matchedCustomers.size} জন গ্রাহক পাওয়া গেছে — সঠিক জন নির্বাচন করুন:"
                        } else {
                            "${matchedCustomers.size} customers match this phone — pick one to link:"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.warningAccent
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        matchedCustomers.forEach { cust ->
                            MatchedCustomerBox(
                                customer = cust,
                                isBn = isBn,
                                selected = selectedCustomer?.id == cust.id,
                                showRadio = true,
                                onSelect = { selectedCustomerId = cust.id }
                            )
                        }
                    }
                }

                else -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.subtleSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isBn) "কোনো বিদ্যমান গ্রাহকের সাথে নম্বর মেলেনি" else "No existing customer matches this phone",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "আপনি এই নম্বর দিয়ে নতুন খাতা গ্রাহক তৈরি করে অনুমোদন করতে পারেন অথবা বাতিল করতে পারেন।"
                                } else {
                                    "You can create a new Khata customer with this number & approve, or reject the request."
                                },
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }
                }
            }

            // Already-linked warning banner
            if (existingLinksForSelected.isNotEmpty()) {
                val otherLabels = existingLinksForSelected.joinToString(", ") {
                    it.email.ifBlank { it.name.ifBlank { it.uid.take(8) } }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightRedTint,
                    border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = appColors.dangerAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isBn) {
                                "সতর্কতা: এই গ্রাহক ইতিমধ্যে অন্য Google অ্যাকাউন্টের সাথে লিঙ্ক করা আছে ($otherLabels)।"
                            } else {
                                "Warning: This customer is already linked to another Google account ($otherLabels)."
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.dangerAccent
                        )
                    }
                }
            }

            // Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showRejectConfirm = true },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(0.42f)
                        .heightIn(min = 48.dp)
                        .testTag("khata_req_reject_${request.uid}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = appColors.dangerAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isBn) "বাতিল" else "Reject",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.dangerAccent
                    )
                }

                if (selectedCustomer != null) {
                    Button(
                        onClick = { showApproveConfirm = true },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ThemeSuccessGreen,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(0.58f)
                            .heightIn(min = 48.dp)
                            .testTag("khata_req_approve_${request.uid}")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "অনুমোদন ও লিঙ্ক" else "Approve & Link",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Button(
                        onClick = { showCreateCustomerDialog = true },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(0.58f)
                            .heightIn(min = 48.dp)
                            .testTag("khata_req_create_customer_${request.uid}")
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "নতুন গ্রাহক তৈরি" else "Create Customer",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // Explicit Approve & Link confirmation dialog
    if (showApproveConfirm && selectedCustomer != null) {
        val target = selectedCustomer
        AlertDialog(
            onDismissRequest = { if (!isBusy) showApproveConfirm = false },
            containerColor = appColors.cardSurface,
            icon = {
                Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = ThemeSuccessGreen
                )
            },
            title = {
                Text(
                    text = if (isBn) "খাতা লিঙ্ক নিশ্চিত করুন" else "Confirm Khata Linking",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) {
                            "আপনি কি নিশ্চিত যে আপনি এই Google অ্যাকাউন্টটিকে নিচের খাতা গ্রাহকের সাথে লিঙ্ক করতে চান?"
                        } else {
                            "Link this Google customer account to the following Khata customer? They will be able to view their full private ledger online."
                        },
                        fontSize = 13.sp,
                        color = appColors.textSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Google: ${request.name} (${request.email.ifBlank { request.phone }})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = "Khata: ${target.name} • ${target.phone}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.navyPrimary
                            )
                            Text(
                                text = "Due: ₹${String.format(Locale.US, "%.2f", target.balance)} • Limit: ₹${target.creditLimit.toInt()}",
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }
                    if (existingLinksForSelected.isNotEmpty()) {
                        Text(
                            text = if (isBn) {
                                "⚠ সতর্কতা: এই গ্রাহক ইতিমধ্যে অন্য Google অ্যাকাউন্টের সাথে লিঙ্ক করা আছে। তবুও লিঙ্ক করতে চান?"
                            } else {
                                "⚠ Warning: This customer is already linked to another Google account. Proceed anyway?"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showApproveConfirm = false
                        onApproveLink(request, target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ThemeSuccessGreen),
                    modifier = Modifier.testTag("confirm_approve_khata_request_${request.uid}")
                ) {
                    Text(if (isBn) "নিশ্চিত করুন ও অনুমোদন" else "Confirm & Approve", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showApproveConfirm = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Reject confirmation dialog
    if (showRejectConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showRejectConfirm = false },
            containerColor = appColors.cardSurface,
            title = {
                Text(
                    text = if (isBn) "অনুরোধ বাতিল করবেন?" else "Reject Khata Request?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "${request.name} (${request.phone})-এর অনুরোধ বাতিল করা হবে। গ্রাহক 'অনুগ্রহ করে দোকানে যোগাযোগ করুন' বার্তা দেখবেন।"
                    } else {
                        "Reject access request from ${request.name} (${request.phone})? The customer will see 'Please contact the store'."
                    },
                    fontSize = 13.sp,
                    color = appColors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRejectConfirm = false
                        onReject(request)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.dangerAccent),
                    modifier = Modifier.testTag("confirm_reject_khata_request_${request.uid}")
                ) {
                    Text(if (isBn) "বাতিল করুন" else "Reject", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRejectConfirm = false }) {
                    Text(if (isBn) "ফিরে যান" else "Cancel")
                }
            }
        )
    }

    // Create new customer with request phone & approve dialog
    if (showCreateCustomerDialog) {
        var newName by remember(request.uid) { mutableStateOf(request.name) }
        var newLimitText by remember(request.uid) { mutableStateOf("5000") }
        AlertDialog(
            onDismissRequest = { if (!isBusy) showCreateCustomerDialog = false },
            containerColor = appColors.cardSurface,
            title = {
                Text(
                    text = if (isBn) "নতুন গ্রাহক তৈরি ও লিঙ্ক" else "Create Customer & Link",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isBn) {
                            "ফোন নম্বর ${normalized10.ifBlank { request.phone }} দিয়ে নতুন গ্রাহক তৈরি হয়ে অনলাইন খাতায় লিঙ্ক হয়ে যাবে।"
                        } else {
                            "Creates a new Khata customer with phone ${normalized10.ifBlank { request.phone }} and approves online Khata access."
                        },
                        fontSize = 12.5.sp,
                        color = appColors.textSecondary
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(if (isBn) "গ্রাহকের নাম *" else "Customer Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newLimitText,
                        onValueChange = { newLimitText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text(if (isBn) "ক্রেডিট সীমা (₹)" else "Credit Limit (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmedName = newName.trim()
                        if (trimmedName.isNotBlank()) {
                            val parsedLimit = newLimitText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 5000.0
                            showCreateCustomerDialog = false
                            onCreateCustomerAndApprove(
                                request,
                                trimmedName,
                                normalized10.ifBlank { request.phone },
                                parsedLimit
                            )
                        }
                    },
                    enabled = newName.isNotBlank() && !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = ThemeSuccessGreen)
                ) {
                    Text(if (isBn) "তৈরি ও অনুমোদন" else "Create & Approve", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateCustomerDialog = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun MatchedCustomerBox(
    customer: Customer,
    isBn: Boolean,
    selected: Boolean,
    showRadio: Boolean,
    onSelect: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val avail = (customer.creditLimit - customer.balance).coerceAtLeast(0.0)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) appColors.lightGreenTint else appColors.elevatedSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) appColors.successGreen else appColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = showRadio, onClick = onSelect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showRadio) {
                RadioButton(selected = selected, onClick = onSelect)
                Spacer(modifier = Modifier.width(4.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = customer.name,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                Text(
                    text = if (isBn) {
                        "ফোন: ${customer.phone} • সীমা: ₹${customer.creditLimit.toInt()} • বাকি সীমা: ₹${avail.toInt()}"
                    } else {
                        "Phone: ${customer.phone} • Limit: ₹${customer.creditLimit.toInt()} • Avail: ₹${avail.toInt()}"
                    },
                    fontSize = 11.5.sp,
                    color = appColors.textSecondary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (isBn) "বকেয়া" else "Due",
                    fontSize = 10.sp,
                    color = appColors.textMuted
                )
                Text(
                    text = "₹${String.format(Locale.US, "%.2f", customer.balance)}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (customer.balance > 0.01) appColors.dangerAccent else appColors.successGreen
                )
            }
        }
    }
}

@Composable
fun ClosedKhataRequestCard(
    request: KhataRequest,
    isBn: Boolean,
    isBusy: Boolean,
    onResetRequest: (KhataRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    var showResetConfirm by remember(request.uid) { mutableStateOf(false) }

    val isRevoked = request.isRevoked
    val badgeText = when {
        isRevoked && isBn -> "প্রত্যাহৃত"
        isRevoked -> "REVOKED"
        isBn -> "বাতিল"
        else -> "REJECTED"
    }
    val timestampMs = if (request.reviewedAt > 0L) request.reviewedAt else request.requestedAt

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("closed_khata_request_card_${request.uid}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.dp, appColors.cardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = request.name.ifBlank { "Customer" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (request.phone.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = appColors.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = request.phone,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.textSecondary
                            )
                        }
                    }
                    if (request.email.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Email,
                                contentDescription = null,
                                tint = appColors.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = request.email,
                                fontSize = 11.5.sp,
                                color = appColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (timestampMs > 0L) {
                        val reviewerSuffix = if (request.reviewedBy.isNotBlank()) " • ${request.reviewedBy}" else ""
                        Text(
                            text = "${dateFmt.format(Date(timestampMs))}$reviewerSuffix",
                            fontSize = 11.sp,
                            color = appColors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = appColors.lightRedTint,
                    border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = appColors.dangerAccent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = { showResetConfirm = true },
                enabled = !isBusy,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, appColors.navyPrimary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("khata_req_reset_${request.uid}")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = appColors.navyPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = appColors.navyPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "অনুরোধ রিসেট করুন" else "Reset request",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.navyPrimary
                )
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showResetConfirm = false },
            containerColor = appColors.cardSurface,
            icon = {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = appColors.navyPrimary
                )
            },
            title = {
                Text(
                    text = if (isBn) "খাতা অনুরোধ রিসেট করবেন?" else "Reset Khata Request?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "${request.name.ifBlank { request.email }}-এর বাতিল/প্রত্যাহৃত অনুরোধ মুছে ফেলা হবে যাতে গ্রাহক অনলাইন স্টোর থেকে আবার খাতা অ্যাক্সেসের অনুরোধ পাঠাতে পারেন।"
                    } else {
                        "Delete the ${if (isRevoked) "revoked" else "rejected"} request for ${request.name.ifBlank { request.email }} so the customer can request Khata access again from the web store?"
                    },
                    fontSize = 13.sp,
                    color = appColors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetRequest(request)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = appColors.primaryButtonBg),
                    modifier = Modifier.testTag("confirm_reset_khata_request_${request.uid}")
                ) {
                    Text(if (isBn) "রিসেট করুন" else "Reset request", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}
