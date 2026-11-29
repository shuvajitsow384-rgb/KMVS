package com.example.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthManager
import com.example.data.auth.UserRole
import com.example.data.model.Employee
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.isTabletWidth
import com.example.util.QrCodeGenerator
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun EditStoreInformationDialog(
    isBn: Boolean,
    initialName: String,
    initialProprietor: String,
    initialPhone: String,
    initialAddress: String,
    initialUpi: String,
    initialFooter: String,
    initialSlug: String,
    onDismiss: () -> Unit,
    onSave: (name: String, proprietor: String, phone: String, address: String, upiId: String, footer: String, slug: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var proprietor by remember { mutableStateOf(initialProprietor) }
    var phone by remember { mutableStateOf(initialPhone) }
    var address by remember { mutableStateOf(initialAddress) }
    var upiId by remember { mutableStateOf(initialUpi) }
    var footer by remember { mutableStateOf(initialFooter) }
    var slug by remember { mutableStateOf(initialSlug) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isBn) "দোকানের তথ্য সম্পাদনা" else "Edit Store Information",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isBn) "দোকানের নাম *" else "Store Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = proprietor,
                    onValueChange = { proprietor = it },
                    label = { Text(if (isBn) "মালিকের নাম" else "Owner / Proprietor") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(if (isBn) "ফোন নম্বর" else "Contact Phone") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(if (isBn) "দোকানের ঠিকানা" else "Store Address") },
                    modifier = Modifier.fillMaxWidth()
                )
                val trimmedUpi = upiId.trim()
                val isUpiValidOrBlank = trimmedUpi.isBlank() || com.example.util.UpiQrUrlBuilder.isValidUpiVpa(trimmedUpi)
                OutlinedTextField(
                    value = upiId,
                    onValueChange = { upiId = it },
                    label = { Text(if (isBn) "স্টোর UPI আইডি" else "Store UPI ID (for Bill QR)") },
                    placeholder = { Text("yourname@okaxis") },
                    isError = !isUpiValidOrBlank,
                    supportingText = {
                        Text(
                            text = when {
                                !isUpiValidOrBlank -> if (isBn) "সঠিক UPI ID (name@handle) দিন" else "Enter a valid UPI ID (name@handle)"
                                trimmedUpi.isBlank() -> if (isBn) "পেমেন্ট QR কোড প্রিন্ট করতে আপনার UPI ID সেট করুন" else "Set your UPI ID to print payment QR codes"
                                else -> if (isBn) "রসিদে QR প্রিন্ট হবে" else "Used for receipt payment QR codes"
                            },
                            fontSize = 11.sp
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = slug,
                    onValueChange = { slug = it.lowercase().replace(" ", "-") },
                    label = { Text(if (isBn) "অনলাইন শপ লিঙ্ক স্লাগ" else "Online Store Handle") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = footer,
                    onValueChange = { footer = it },
                    label = { Text(if (isBn) "রসিদের ফুটার বার্তা" else "Receipt Footer Message") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val canSave = name.isNotBlank() &&
                (upiId.trim().isBlank() || com.example.util.UpiQrUrlBuilder.isValidUpiVpa(upiId.trim()))
            Button(
                onClick = {
                    if (!canSave) return@Button
                    onSave(name, proprietor, phone, address, upiId.trim(), footer, slug)
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon)
            ) {
                Text(if (isBn) "সংরক্ষণ" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun StoreQrCodeDialog(
    isBn: Boolean,
    storeName: String,
    storeUrl: String,
    onlineOrderingEnabled: Boolean,
    homeDeliveryEnabled: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val qrBitmap = remember(storeUrl) { QrCodeGenerator.generateBitmap(storeUrl, pixelSize = 560) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(22.dp),
                color = SettingsPalette.CardSurface,
                tonalElevation = 6.dp
            ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, tint = SettingsPalette.Blue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "অনলাইন স্টোর QR কোড" else "Online Store QR Code",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = storeName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.Maroon
                )
                Text(
                    text = buildString {
                        append(if (onlineOrderingEnabled) "Ordering Active" else "Ordering Paused")
                        append(" • ")
                        append(if (homeDeliveryEnabled) "Home Delivery + Pickup" else "Store Pickup Only")
                    },
                    fontSize = 11.sp,
                    color = SettingsPalette.TextSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                    modifier = Modifier.padding(4.dp)
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "Online Store QR Code",
                        modifier = Modifier
                            .size(220.dp)
                            .padding(12.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = storeUrl,
                    fontSize = 11.sp,
                    color = SettingsPalette.Blue,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Store URL", storeUrl))
                            Toast.makeText(
                                context,
                                if (isBn) "স্টোর লিঙ্ক কপি হয়েছে" else "Store link copied",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "লিঙ্ক কপি" else "Copy Link", fontSize = adaptiveBodySize(12.sp))
                    }

                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Order online from $storeName: $storeUrl"
                                )
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Store Link"))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Blue)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "শেয়ার" else "Share", fontSize = adaptiveBodySize(12.sp))
                    }
                }
            }
        }
        }
    }
}

@Composable
fun StaffListManagementDialog(
    isBn: Boolean,
    employees: List<Employee>,
    activeStaffId: String = "OWNER",
    onAddEmployee: (Employee) -> Unit,
    onDeleteEmployee: (Employee) -> Unit,
    onDismiss: () -> Unit
) {
    var showAddEdit by remember { mutableStateOf(false) }
    var editingEmployee by remember { mutableStateOf<Employee?>(null) }
    var revealedPinIds by remember { mutableStateOf(setOf<String>()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .padding(vertical = 20.dp),
                shape = RoundedCornerShape(22.dp),
                color = SettingsPalette.CardSurface
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "কর্মচারী তালিকা ও অনুমতি" else "Staff List & Permissions",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val activeCount = employees.count { it.isActive }
                            Text(
                                text = if (isBn) {
                                    "সক্রিয়: $activeCount / মোট ${employees.size} জন"
                                } else {
                                    "$activeCount active of ${employees.size} staff profile(s)"
                                },
                                fontSize = 12.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = {
                                    editingEmployee = null
                                    showAddEdit = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                                shape = RoundedCornerShape(10.dp),
                                modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "যোগ করুন" else "Add Staff", fontSize = adaptiveBodySize(12.sp))
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "Close")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (employees.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SettingsPalette.SubtleSurface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isBn) {
                                    "কোনো কর্মী যোগ করা হয়নি। ক্যাশিয়ার বা ম্যানেজার পিন তৈরি করতে 'যোগ করুন' চাপুন।"
                                } else {
                                    "No staff members added yet. Tap 'Add Staff' to create cashier or manager profiles with PINs and custom permissions."
                                },
                                fontSize = 12.5.sp,
                                color = SettingsPalette.TextSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(employees, key = { it.id }) { emp ->
                                val isPinVisible = emp.id in revealedPinIds
                                val permSummary = remember(emp) {
                                    com.example.util.StaffAccessEngine.summarizePermissions(emp).joinToString(" • ")
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (emp.id == activeStaffId) SettingsPalette.GreenSoftBg else SettingsPalette.SubtleSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (emp.id == activeStaffId) SettingsPalette.Green else SettingsPalette.CardBorder
                                    )
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (emp.isActive) SettingsPalette.Maroon.copy(alpha = 0.12f) else Color(0xFFE2E8F0),
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = emp.name.take(1).uppercase().ifBlank { "S" },
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (emp.isActive) SettingsPalette.Maroon else SettingsPalette.TextSecondary
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(emp.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                    if (!emp.isActive) {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = SettingsPalette.RedSoftBg
                                                        ) {
                                                            Text(
                                                                text = if (isBn) "নিষ্ক্রিয়" else "INACTIVE",
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = SettingsPalette.RedText,
                                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    } else if (emp.id == activeStaffId) {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = SettingsPalette.Green
                                                        ) {
                                                            Text(
                                                                text = if (isBn) "সক্রিয়" else "ACTIVE",
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White,
                                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                val pinLabel = if (isPinVisible) emp.pin else "•".repeat(emp.pin.length.coerceAtLeast(4))
                                                Text(
                                                    text = "${emp.role.replace("_", " ")} • PIN: $pinLabel • ₹${emp.baseSalary.toInt()}/mo",
                                                    fontSize = 11.5.sp,
                                                    color = SettingsPalette.TextSecondary,
                                                    modifier = Modifier.clickable {
                                                        revealedPinIds = if (isPinVisible) revealedPinIds - emp.id else revealedPinIds + emp.id
                                                    }
                                                )
                                            }
                                            IconButton(onClick = {
                                                editingEmployee = emp
                                                showAddEdit = true
                                            }) {
                                                Icon(Icons.Outlined.Edit, contentDescription = "Edit", tint = SettingsPalette.NavyIcon)
                                            }
                                            IconButton(onClick = { onDeleteEmployee(emp) }) {
                                                Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = permSummary,
                                            fontSize = 10.5.sp,
                                            color = SettingsPalette.NavyIcon,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddEdit) {
        AddEditStaffDialog(
            isBn = isBn,
            existingEmployee = editingEmployee,
            allEmployees = employees,
            onDismiss = {
                showAddEdit = false
                editingEmployee = null
            },
            onSave = { saved ->
                onAddEmployee(saved)
                showAddEdit = false
                editingEmployee = null
            }
        )
    }
}

@Composable
fun AddEditStaffDialog(
    isBn: Boolean,
    existingEmployee: Employee?,
    allEmployees: List<Employee> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (Employee) -> Unit
) {
    var name by remember { mutableStateOf(existingEmployee?.name ?: "") }
    var phone by remember { mutableStateOf(existingEmployee?.phone ?: "") }
    var email by remember { mutableStateOf(existingEmployee?.email ?: "") }
    var pin by remember { mutableStateOf(existingEmployee?.pin ?: "") }
    var salaryText by remember {
        mutableStateOf(
            if ((existingEmployee?.baseSalary ?: 0.0) > 0.0) existingEmployee!!.baseSalary.toInt().toString() else ""
        )
    }
    var role by remember { mutableStateOf(existingEmployee?.role ?: "EMPLOYEE") }
    var isActive by remember { mutableStateOf(existingEmployee?.isActive ?: true) }
    var canMakeSales by remember { mutableStateOf(existingEmployee?.canMakeSales ?: true) }
    var canViewKhata by remember { mutableStateOf(existingEmployee?.canViewKhata ?: false) }
    var canManageInventory by remember { mutableStateOf(existingEmployee?.canManageInventory ?: false) }
    var canManageExpenses by remember { mutableStateOf(existingEmployee?.canManageExpenses ?: false) }
    var canGiveDiscount by remember { mutableStateOf(existingEmployee?.canGiveDiscount ?: false) }
    var canDeleteSales by remember { mutableStateOf(existingEmployee?.canDeleteSales ?: false) }
    var canViewCostPrice by remember { mutableStateOf(existingEmployee?.canViewCostPrice ?: false) }
    var canViewReports by remember { mutableStateOf(existingEmployee?.canViewReports ?: false) }
    var canAccessSettings by remember { mutableStateOf(existingEmployee?.canAccessSettings ?: false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (existingEmployee == null) {
                    if (isBn) "নতুন কর্মী যোগ করুন" else "Add Staff Member"
                } else {
                    if (isBn) "কর্মীর তথ্য সম্পাদনা" else "Edit Staff Details"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; validationError = null },
                    label = { Text(if (isBn) "কর্মীর নাম *" else "Staff Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text(if (isBn) "মোবাইল" else "Phone") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = salaryText,
                        onValueChange = { if (it.all { ch -> ch.isDigit() || ch == '.' }) salaryText = it },
                        label = { Text(if (isBn) "মাসিক বেতন (₹)" else "Salary (₹/mo)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { pin = it; validationError = null } },
                        label = { Text(if (isBn) "পিন (৪-৬ সংখ্যা) *" else "PIN (4-6 digits) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text(if (isBn) "ইমেইল (ঐচ্ছিক)" else "Email (Optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }

                Text(
                    text = if (isBn) "ভূমিকা প্রিসেট" else "Role Preset",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("EMPLOYEE" to "Cashier", "STORE_MANAGER" to "Manager", "ADMIN" to "Admin").forEach { (r, label) ->
                        FilterChip(
                            selected = role == r,
                            onClick = {
                                role = r
                                when (r) {
                                    "EMPLOYEE" -> {
                                        canMakeSales = true
                                        canViewKhata = false
                                        canManageInventory = false
                                        canManageExpenses = false
                                        canGiveDiscount = false
                                        canDeleteSales = false
                                        canViewCostPrice = false
                                        canViewReports = false
                                        canAccessSettings = false
                                    }
                                    "STORE_MANAGER" -> {
                                        canMakeSales = true
                                        canViewKhata = true
                                        canManageInventory = true
                                        canManageExpenses = true
                                        canGiveDiscount = true
                                        canDeleteSales = false
                                        canViewCostPrice = true
                                        canViewReports = false
                                        canAccessSettings = false
                                    }
                                    "ADMIN" -> {
                                        canMakeSales = true
                                        canViewKhata = true
                                        canManageInventory = true
                                        canManageExpenses = true
                                        canGiveDiscount = true
                                        canDeleteSales = true
                                        canViewCostPrice = true
                                        canViewReports = true
                                        canAccessSettings = true
                                    }
                                }
                            },
                            label = { Text(label, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "সক্রিয় প্রোফাইল" else "Active Staff Profile",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    androidx.compose.material3.Switch(
                        checked = isActive,
                        onCheckedChange = { isActive = it }
                    )
                }

                HorizontalDivider()

                Text(
                    text = if (isBn) "অনুমতিসমূহ (বিস্তারিত)" else "Granular Permissions",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                StaffPermissionRow(if (isBn) "বিলিং ও বিক্রি (POS)" else "Make Sales & POS Billing", canMakeSales) { canMakeSales = it }
                StaffPermissionRow(if (isBn) "বাকি খাতা ও কালেকশন" else "View Khata & Collect Due", canViewKhata) { canViewKhata = it }
                StaffPermissionRow(if (isBn) "স্টক ও পণ্য পরিচালনা" else "Manage Inventory & Stock", canManageInventory) { canManageInventory = it }
                StaffPermissionRow(if (isBn) "দৈনিক খরচ এন্ট্রি" else "Record Purchases & Expenses", canManageExpenses) { canManageExpenses = it }
                StaffPermissionRow(if (isBn) "বিলে ছাড় দেওয়া" else "Apply Bill Discounts", canGiveDiscount) { canGiveDiscount = it }
                StaffPermissionRow(if (isBn) "বিক্রি মুছে ফেলা / রিফান্ড" else "Delete / Void Past Sales", canDeleteSales) { canDeleteSales = it }
                StaffPermissionRow(if (isBn) "ক্রয়মূল্য ও মার্জিন দেখা" else "View Cost Price & Margins", canViewCostPrice) { canViewCostPrice = it }
                StaffPermissionRow(if (isBn) "লাভ-ক্ষতি রিপোর্ট (P&L)" else "View Profit & Loss Reports", canViewReports) { canViewReports = it }
                StaffPermissionRow(if (isBn) "স্টোর সেটিংস ও ব্যাকআপ" else "Access Store Settings", canAccessSettings) { canAccessSettings = it }

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.RedText
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        validationError = if (isBn) "কর্মীর নাম লিখুন" else "Staff name is required"
                        return@Button
                    }
                    val pinErr = com.example.util.StaffAccessEngine.isPinValidForStaff(
                        pin = pin,
                        editingEmployeeId = existingEmployee?.id,
                        employees = allEmployees
                    )
                    if (pinErr != null) {
                        validationError = pinErr
                        return@Button
                    }
                    val emp = (existingEmployee ?: Employee(id = UUID.randomUUID().toString())).copy(
                        name = name.trim(),
                        phone = phone.trim(),
                        email = email.trim().lowercase(),
                        pin = pin.trim(),
                        role = role,
                        baseSalary = salaryText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                        canMakeSales = canMakeSales,
                        canViewKhata = canViewKhata,
                        canManageInventory = canManageInventory,
                        canManageExpenses = canManageExpenses,
                        canGiveDiscount = canGiveDiscount,
                        canDeleteSales = canDeleteSales,
                        canViewCostPrice = canViewCostPrice,
                        canViewReports = canViewReports,
                        canAccessSettings = canAccessSettings,
                        isActive = isActive,
                        needsSync = true
                    )
                    onSave(emp)
                },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen)
            ) {
                Text(if (isBn) "সংরক্ষণ করুন" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
private fun StaffPermissionRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun StaffApprovalRequestsDialog(
    isBn: Boolean,
    authManager: AuthManager?,
    pendingRequests: List<com.example.data.auth.StaffAccessRequest> = emptyList(),
    onApproved: (email: String, role: UserRole) -> Unit,
    onRejected: (email: String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(UserRole.EMPLOYEE) }
    var roleByRequestEmail by remember { mutableStateOf<Map<String, UserRole>>(emptyMap()) }
    var busyEmail by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isSubmittingManual by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .padding(vertical = 20.dp),
                shape = RoundedCornerShape(22.dp),
                color = SettingsPalette.CardSurface
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.HowToReg, contentDescription = null, tint = SettingsPalette.Maroon)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isBn) "কর্মী অ্যাক্সেস অনুরোধ" else "Staff Access Requests",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isBn) {
                                        "অপেক্ষমাণ অনুরোধ: ${pendingRequests.size}"
                                    } else {
                                        "${pendingRequests.size} pending cloud request(s)"
                                    },
                                    fontSize = 11.5.sp,
                                    color = SettingsPalette.TextSecondary
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    // Live Pending Requests List
                    if (pendingRequests.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SettingsPalette.SubtleSurface,
                            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isBn) {
                                    "এই মুহূর্তে কোনো অপেক্ষমাণ অনুরোধ নেই। নতুন কর্মীরা গুগল দিয়ে সাইন ইন করে 'স্টোর অ্যাক্সেস অনুরোধ' পাঠালে এখানে দেখাবে।"
                                } else {
                                    "No pending requests right now. When team members sign in with Google and tap 'Request Store Access', they will appear here live."
                                },
                                fontSize = 12.sp,
                                color = SettingsPalette.TextSecondary,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            pendingRequests.forEach { req ->
                                val reqRole = roleByRequestEmail[req.email] ?: UserRole.EMPLOYEE
                                val isBusy = busyEmail == req.email
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SettingsPalette.SubtleSurface,
                                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                                    modifier = Modifier.fillMaxWidth()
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
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = req.displayName.ifBlank { req.email.substringBefore("@") },
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                                Text(
                                                    text = req.email,
                                                    fontSize = 11.5.sp,
                                                    color = SettingsPalette.TextSecondary
                                                )
                                                if (req.requestedAt > 0L) {
                                                    Text(
                                                        text = com.example.ui.screens.StorePreferences.formatTimestamp(req.requestedAt),
                                                        fontSize = 10.sp,
                                                        color = SettingsPalette.TextSecondary
                                                    )
                                                }
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = SettingsPalette.AmberSoftBg
                                            ) {
                                                Text(
                                                    text = if (isBn) "অপেক্ষমাণ" else "PENDING",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SettingsPalette.AmberText,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf(
                                                UserRole.EMPLOYEE to (if (isBn) "কর্মচারী" else "Employee"),
                                                UserRole.STORE_MANAGER to (if (isBn) "ম্যানেজার" else "Manager")
                                            ).forEach { (rOpt, rLabel) ->
                                                FilterChip(
                                                    selected = reqRole == rOpt,
                                                    onClick = { roleByRequestEmail = roleByRequestEmail + (req.email to rOpt) },
                                                    label = { Text(rLabel, fontSize = 11.sp) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                enabled = !isBusy && authManager != null,
                                                onClick = {
                                                    if (authManager == null) return@OutlinedButton
                                                    busyEmail = req.email
                                                    statusMessage = null
                                                    scope.launch {
                                                        val res = authManager.rejectAccessRequest(req.email)
                                                        busyEmail = null
                                                        if (res.isSuccess) {
                                                            Toast.makeText(
                                                                context,
                                                                if (isBn) "অনুরোধ প্রত্যাখ্যান করা হয়েছে" else "Rejected ${req.email}",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                            onRejected(req.email)
                                                        } else {
                                                            statusMessage = res.exceptionOrNull()?.message ?: "Rejection failed"
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = if (isBn) "প্রত্যাখ্যান" else "Reject",
                                                    color = SettingsPalette.RedText,
                                                    fontSize = 12.sp
                                                )
                                            }

                                            Button(
                                                enabled = !isBusy && authManager != null,
                                                onClick = {
                                                    if (authManager == null) return@Button
                                                    busyEmail = req.email
                                                    statusMessage = null
                                                    scope.launch {
                                                        val res = authManager.approveAccessRequest(req.email, reqRole)
                                                        busyEmail = null
                                                        if (res.isSuccess) {
                                                            Toast.makeText(
                                                                context,
                                                                if (isBn) "অনুমোদন সফল হয়েছে!" else "Approved ${req.email} as ${reqRole.name}",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                            onApproved(req.email, reqRole)
                                                        } else {
                                                            statusMessage = res.exceptionOrNull()?.message ?: "Approval failed"
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Green),
                                                modifier = Modifier.weight(1.2f)
                                            ) {
                                                Text(
                                                    text = if (isBusy) "..." else if (isBn) "অনুমোদন দিন" else "Approve",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    // Manual Email Approval / Pre-Assign Section
                    Text(
                        text = if (isBn) "ইমেইল দিয়ে সরাসরি অনুমোদন / প্রি-অ্যাপ্রুভ" else "Manual Email Approval / Pre-Assign",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; statusMessage = null },
                        label = { Text(if (isBn) "কর্মীর Google ইমেইল *" else "Staff Google Email *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            UserRole.EMPLOYEE to (if (isBn) "কর্মচারী" else "Employee"),
                            UserRole.STORE_MANAGER to (if (isBn) "স্টোর ম্যানেজার" else "Store Manager")
                        ).forEach { (roleOption, title) ->
                            FilterChip(
                                selected = selectedRole == roleOption,
                                onClick = { selectedRole = roleOption },
                                label = { Text(title, fontSize = 12.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (statusMessage != null) {
                        Text(
                            text = statusMessage!!,
                            fontSize = 12.sp,
                            color = SettingsPalette.RedText
                        )
                    }

                    Button(
                        enabled = !isSubmittingManual && email.trim().contains("@"),
                        onClick = {
                            if (authManager == null) {
                                statusMessage = if (isBn) "ফায়ারবেস অথেনটিকেশন সক্রিয় নেই" else "Authentication manager unavailable"
                                return@Button
                            }
                            isSubmittingManual = true
                            statusMessage = null
                            scope.launch {
                                val trimmed = email.trim()
                                val res = authManager.approveAccessRequest(trimmed, selectedRole)
                                isSubmittingManual = false
                                if (res.isSuccess) {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "অনুমোদন সফল হয়েছে!" else "Approved $trimmed as ${selectedRole.name}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onApproved(trimmed, selectedRole)
                                    email = ""
                                } else {
                                    statusMessage = res.exceptionOrNull()?.message ?: "Approval failed"
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (isSubmittingManual) "..." else if (isBn) "ইমেইল অনুমোদন দিন" else "Approve Staff Email",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
