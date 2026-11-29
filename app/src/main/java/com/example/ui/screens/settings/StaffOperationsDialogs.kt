package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Employee
import com.example.data.sync.SyncLog
import com.example.ui.screens.StaffActivityLog
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.util.PinLockoutPolicy
import com.example.util.PinVerificationResult
import com.example.util.StaffAccessEngine
import kotlinx.coroutines.delay

@Composable
fun StaffActivityLogsDialog(
    isBn: Boolean,
    activityLogs: List<StaffActivityLog>,
    syncLogs: List<SyncLog>,
    canClearLogs: Boolean = true,
    onClearLogs: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf("ALL") }

    val filteredActivity = remember(activityLogs, selectedFilter) {
        when (selectedFilter) {
            "ALL" -> activityLogs
            "SYNC" -> emptyList()
            else -> activityLogs.filter { it.category.equals(selectedFilter, ignoreCase = true) }
        }
    }
    val showSyncEntries = selectedFilter == "ALL" || selectedFilter == "SYNC"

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
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.History, contentDescription = null, tint = SettingsPalette.NavyIcon)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "অ্যাক্সেস ও কার্যক্রম লগ" else "Access & Activity Logs",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (canClearLogs && activityLogs.isNotEmpty()) {
                                IconButton(onClick = onClearLogs) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteSweep,
                                        contentDescription = "Clear Logs",
                                        tint = SettingsPalette.RedText
                                    )
                                }
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, contentDescription = "Close")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val filters = listOf(
                            "ALL" to (if (isBn) "সব" else "All"),
                            "ACCESS" to (if (isBn) "অ্যাক্সেস ও পিন" else "Access & PIN"),
                            "PAYROLL" to (if (isBn) "বেতন ও কর্মী" else "Staff & Payroll"),
                            "OPERATIONS" to (if (isBn) "বিক্রি ও বিল" else "Operations"),
                            "SYNC" to (if (isBn) "সিঙ্ক" else "Cloud Sync")
                        )
                        items(filters, key = { it.first }) { (key, label) ->
                            FilterChip(
                                selected = selectedFilter == key,
                                onClick = { selectedFilter = key },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 400.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (filteredActivity.isEmpty() && (!showSyncEntries || syncLogs.isEmpty())) {
                            item {
                                Text(
                                    text = if (isBn) "এই বিভাগে কোনো লগ রেকর্ড নেই।" else "No logs recorded in this category yet.",
                                    fontSize = 13.sp,
                                    color = SettingsPalette.TextSecondary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            items(filteredActivity) { log ->
                                val badgeColor = when (log.category.uppercase()) {
                                    "ACCESS" -> SettingsPalette.Maroon
                                    "PAYROLL" -> Color(0xFFB45309)
                                    "OPERATIONS" -> SettingsPalette.Blue
                                    else -> SettingsPalette.NavyIcon
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SettingsPalette.SubtleSurface,
                                    border = BorderStroke(1.dp, SettingsPalette.CardBorder)
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(log.actor, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = badgeColor)
                                            Text(StorePreferences.formatTimestamp(log.timestamp), fontSize = 10.sp, color = SettingsPalette.TextSecondary)
                                        }
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(log.action, fontSize = adaptiveBodySize(12.sp), color = SettingsPalette.TextPrimary)
                                    }
                                }
                            }
                            if (showSyncEntries) {
                                items(syncLogs.take(15)) { slog ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (slog.isError) SettingsPalette.RedSoftBg else SettingsPalette.GreenSoftBg
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = if (slog.isError) "SYNC ERROR" else "CLOUD SYNC",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    color = if (slog.isError) SettingsPalette.RedText else SettingsPalette.Green
                                                )
                                                Text(StorePreferences.formatTimestamp(slog.timestamp), fontSize = 10.sp, color = SettingsPalette.TextSecondary)
                                            }
                                            Text(slog.message, fontSize = adaptiveBodySize(12.sp), color = SettingsPalette.TextPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OwnerPinDialog(
    isBn: Boolean,
    currentlyEnabled: Boolean,
    currentPin: String,
    onSavePin: (enabled: Boolean, newPin: String) -> Unit,
    onFailedAttempt: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var verifyCurrentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var showPins by remember { mutableStateOf(false) }
    var pinEnabled by remember { mutableStateOf(currentlyEnabled) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var lockoutRemainingSec by remember {
        val (_, until) = StorePreferences.getPinLockoutStatus(context)
        mutableLongStateOf(PinLockoutPolicy.remainingLockoutSeconds(until))
    }

    LaunchedEffect(lockoutRemainingSec) {
        while (lockoutRemainingSec > 0L) {
            delay(1000L)
            val (_, until) = StorePreferences.getPinLockoutStatus(context)
            lockoutRemainingSec = PinLockoutPolicy.remainingLockoutSeconds(until)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = SettingsPalette.Green)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "মালিক পিন সুরক্ষা" else "Owner PIN Protection",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "পিন সুরক্ষা চালু রাখুন" else "Enable Owner PIN Protection",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Switch(checked = pinEnabled, onCheckedChange = { pinEnabled = it; errorMsg = null })
                }

                if (lockoutRemainingSec > 0L) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SettingsPalette.RedSoftBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isBn) {
                                "পিন লকআউট সক্রিয় (${lockoutRemainingSec} সেকেন্ড বাকি)"
                            } else {
                                "PIN lockout active. Try again in ${lockoutRemainingSec}s."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.RedText,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                val pinTransformation = if (showPins) VisualTransformation.None else PasswordVisualTransformation()
                val toggleIcon: @Composable () -> Unit = {
                    IconButton(onClick = { showPins = !showPins }) {
                        Icon(
                            imageVector = if (showPins) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPins) "Hide PIN" else "Show PIN"
                        )
                    }
                }

                if (currentlyEnabled) {
                    OutlinedTextField(
                        value = verifyCurrentPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { verifyCurrentPin = it; errorMsg = null } },
                        enabled = lockoutRemainingSec <= 0L,
                        label = { Text(if (isBn) "বর্তমান পিন (ডিফল্ট 1234)" else "Current PIN (default: 1234)") },
                        visualTransformation = pinTransformation,
                        trailingIcon = toggleIcon,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (pinEnabled) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { newPin = it; errorMsg = null } },
                        enabled = lockoutRemainingSec <= 0L,
                        label = { Text(if (isBn) "নতুন ৪-৬ সংখ্যার পিন" else "New PIN (4-6 digits)") },
                        visualTransformation = pinTransformation,
                        trailingIcon = toggleIcon,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (errorMsg != null) {
                    Text(errorMsg!!, fontSize = 12.sp, color = SettingsPalette.RedText)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = lockoutRemainingSec <= 0L,
                onClick = {
                    if (currentlyEnabled) {
                        val (attempts, until) = StorePreferences.getPinLockoutStatus(context)
                        val (res, next) = PinLockoutPolicy.evaluateAttempt(
                            enteredPin = verifyCurrentPin,
                            expectedPin = currentPin,
                            currentFailedAttempts = attempts,
                            lockoutUntilMs = until
                        )
                        StorePreferences.savePinLockoutStatus(context, next.first, next.second)
                        when (res) {
                            is PinVerificationResult.Success -> Unit
                            is PinVerificationResult.InvalidPin -> {
                                verifyCurrentPin = ""
                                errorMsg = if (isBn) {
                                    "বর্তমান পিন সঠিক নয় (${res.attemptsRemaining} বার বাকি)"
                                } else {
                                    "Current PIN does not match (${res.attemptsRemaining} attempt(s) left)"
                                }
                                onFailedAttempt("Failed current Owner PIN check in Change PIN")
                                return@Button
                            }
                            is PinVerificationResult.LockedOut -> {
                                verifyCurrentPin = ""
                                lockoutRemainingSec = res.remainingSeconds
                                errorMsg = null
                                onFailedAttempt("Owner PIN locked out for ${res.remainingSeconds}s")
                                return@Button
                            }
                        }
                    }

                    if (pinEnabled) {
                        val finalPin = if (newPin.isNotBlank()) newPin else currentPin
                        if (finalPin.length < 4) {
                            errorMsg = if (isBn) "কমপক্ষে ৪ সংখ্যার পিন দিন" else "Enter at least a 4-digit PIN"
                            return@Button
                        }
                        onSavePin(true, finalPin)
                    } else {
                        onSavePin(false, currentPin)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy)
            ) {
                Text(if (isBn) "সংরক্ষণ" else "Save PIN")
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
fun SwitchStaffProfileDialog(
    isBn: Boolean,
    activeStaffId: String,
    employees: List<Employee>,
    ownerPinEnabled: Boolean,
    ownerPin: String,
    onSwitchProfile: (id: String, name: String, roleLabel: String) -> Unit,
    onFailedAttempt: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pendingTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var expectedPin by remember { mutableStateOf("") }
    var enteredPin by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }

    var lockoutRemainingSec by remember {
        val (_, until) = StorePreferences.getPinLockoutStatus(context)
        mutableLongStateOf(PinLockoutPolicy.remainingLockoutSeconds(until))
    }

    LaunchedEffect(lockoutRemainingSec) {
        while (lockoutRemainingSec > 0L) {
            delay(1000L)
            val (_, until) = StorePreferences.getPinLockoutStatus(context)
            lockoutRemainingSec = PinLockoutPolicy.remainingLockoutSeconds(until)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SwitchAccount, contentDescription = null, tint = SettingsPalette.NavyIcon)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "সক্রিয় প্রোফাইল নির্বাচন" else "Switch Active Profile",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (lockoutRemainingSec > 0L) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SettingsPalette.RedSoftBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isBn) {
                                "ভুল পিনের কারণে ${lockoutRemainingSec} সেকেন্ডের জন্য লক।"
                            } else {
                                "PIN entry locked for ${lockoutRemainingSec}s due to failed attempts."
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.RedText,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Store Owner option
                val isOwnerActive = activeStaffId == StaffAccessEngine.OWNER_PROFILE_ID
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isOwnerActive) SettingsPalette.GreenSoftBg else SettingsPalette.SubtleSurface,
                    border = BorderStroke(1.dp, if (isOwnerActive) SettingsPalette.Green else SettingsPalette.CardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (isOwnerActive) {
                                onDismiss()
                            } else if (ownerPinEnabled) {
                                pendingTarget = Triple(StaffAccessEngine.OWNER_PROFILE_ID, "Store Owner", "Full Access")
                                expectedPin = ownerPin
                                enteredPin = ""
                                pinError = null
                            } else {
                                onSwitchProfile(StaffAccessEngine.OWNER_PROFILE_ID, "Store Owner", "Full Access")
                                onDismiss()
                            }
                        }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Store Owner (Full Access)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Text(
                            text = when {
                                isOwnerActive -> if (isBn) "বর্তমানে সক্রিয়" else "Currently Active"
                                ownerPinEnabled -> if (isBn) "আনলক করতে মালিক পিন লাগবে" else "Requires Owner PIN to unlock"
                                else -> if (isBn) "মালিক প্রোফাইলে যেতে ট্যাপ করুন" else "Tap to switch to Store Owner"
                            },
                            fontSize = 11.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                val activeEmployees = employees.filter { it.isActive }
                if (activeEmployees.isEmpty()) {
                    Text(
                        text = if (isBn) "কোনো সক্রিয় কর্মী নেই। 'কর্মী তালিকা' থেকে কর্মী যোগ করুন।" else "No active staff profiles yet. Add staff in 'Staff List'.",
                        fontSize = 12.sp,
                        color = SettingsPalette.TextSecondary,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                activeEmployees.forEach { emp ->
                    val isSelected = activeStaffId == emp.id
                    val permText = remember(emp) { StaffAccessEngine.summarizePermissions(emp).joinToString(" • ") }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) SettingsPalette.GreenSoftBg else SettingsPalette.SubtleSurface,
                        border = BorderStroke(1.dp, if (isSelected) SettingsPalette.Green else SettingsPalette.CardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isSelected) {
                                    onDismiss()
                                } else {
                                    pendingTarget = Triple(emp.id, emp.name, emp.role.replace("_", " "))
                                    expectedPin = emp.pin
                                    enteredPin = ""
                                    pinError = null
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${emp.name} (${emp.role.replace("_", " ")})", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text(
                                text = permText,
                                fontSize = 10.5.sp,
                                color = SettingsPalette.NavyIcon,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (isSelected) {
                                    if (isBn) "বর্তমানে সক্রিয়" else "Currently Active"
                                } else {
                                    if (isBn) "কর্মী পিন দিয়ে স্যুইচ করুন" else "Tap to unlock with Staff PIN"
                                },
                                fontSize = 11.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }
                    }
                }

                if (pendingTarget != null) {
                    HorizontalDivider()
                    Text(
                        text = if (isBn) "${pendingTarget!!.second} এর পিন লিখুন:" else "Enter PIN for ${pendingTarget!!.second}:",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = enteredPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { enteredPin = it; pinError = null } },
                        enabled = lockoutRemainingSec <= 0L,
                        label = { Text("PIN") },
                        visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPin = !showPin }) {
                                Icon(
                                    imageVector = if (showPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPin) "Hide PIN" else "Show PIN"
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pinError != null) {
                        Text(pinError!!, fontSize = 11.5.sp, color = SettingsPalette.RedText)
                    }
                    Button(
                        enabled = lockoutRemainingSec <= 0L && enteredPin.length >= 4,
                        onClick = {
                            val (attempts, until) = StorePreferences.getPinLockoutStatus(context)
                            val (res, next) = PinLockoutPolicy.evaluateAttempt(
                                enteredPin = enteredPin,
                                expectedPin = expectedPin,
                                currentFailedAttempts = attempts,
                                lockoutUntilMs = until
                            )
                            StorePreferences.savePinLockoutStatus(context, next.first, next.second)
                            when (res) {
                                is PinVerificationResult.Success -> {
                                    val t = pendingTarget!!
                                    onSwitchProfile(t.first, t.second, t.third)
                                    onDismiss()
                                }
                                is PinVerificationResult.InvalidPin -> {
                                    enteredPin = ""
                                    pinError = if (isBn) {
                                        "ভুল পিন! আর ${res.attemptsRemaining} বার চেষ্টা বাকি।"
                                    } else {
                                        "Incorrect PIN (${res.attemptsRemaining} attempt(s) left)"
                                    }
                                    onFailedAttempt("Failed PIN switch attempt for ${pendingTarget!!.second}")
                                }
                                is PinVerificationResult.LockedOut -> {
                                    enteredPin = ""
                                    lockoutRemainingSec = res.remainingSeconds
                                    pinError = null
                                    onFailedAttempt("PIN lockout triggered (${res.remainingSeconds}s) during profile switch")
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "নিশ্চিত করুন" else "Verify & Switch")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বন্ধ করুন" else "Close")
            }
        }
    )
}
