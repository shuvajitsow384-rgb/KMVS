package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AppUserRecord
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.firestore.CloudBackupSnapshotInfo
import com.example.ui.screens.StaffActivityLog
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.isTabletWidth
import kotlinx.coroutines.launch

@Composable
fun ChangeEmailPasswordDialog(
    isBn: Boolean,
    userEmail: String,
    isAlreadyLinked: Boolean,
    authManager: AuthManager?,
    onPasswordUpdated: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = SettingsPalette.Green)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isAlreadyLinked) {
                        if (isBn) "ইমেইল ও পাসওয়ার্ড পরিবর্তন" else "Change Login Password"
                    } else {
                        if (isBn) "ইমেইল পাসওয়ার্ড সেট করুন" else "Set Email + Password Login"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "অ্যাকাউন্ট: $userEmail"
                    } else {
                        "Account: $userEmail\nLog in with Google or Email+Password anytime."
                    },
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )

                if (isAlreadyLinked) {
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it; statusError = null },
                        label = { Text(if (isBn) "বর্তমান পাসওয়ার্ড (ঐচ্ছিক)" else "Current Password (for verification)") },
                        singleLine = true,
                        visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; statusError = null },
                    label = { Text(if (isBn) "নতুন পাসওয়ার্ড (কমপক্ষে ৬ অক্ষর)" else "New Password (min 6 chars)") },
                    singleLine = true,
                    visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPasswords = !showPasswords }) {
                            Icon(
                                imageVector = if (showPasswords) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; statusError = null },
                    label = { Text(if (isBn) "পাসওয়ার্ড নিশ্চিত করুন" else "Confirm Password") },
                    singleLine = true,
                    visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                if (statusError != null) {
                    Text(statusError!!, fontSize = 12.sp, color = SettingsPalette.RedText)
                }

                TextButton(
                    onClick = {
                        if (authManager == null || userEmail.isBlank()) return@TextButton
                        scope.launch {
                            val res = authManager.sendPasswordResetEmail(userEmail)
                            if (res.isSuccess) {
                                Toast.makeText(
                                    context,
                                    if (isBn) "পাসওয়ার্ড রিসেট ইমেইল পাঠানো হয়েছে" else "Reset link sent to $userEmail",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                statusError = res.exceptionOrNull()?.message ?: "Reset failed"
                            }
                        }
                    },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                ) {
                    Text(
                        text = if (isBn) "ইমেইলে পাসওয়ার্ড রিসেট লিংক পাঠান" else "Send password reset email instead",
                        fontSize = 12.sp,
                        color = SettingsPalette.Blue
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && newPassword.length >= 6 && newPassword == confirmPassword,
                onClick = {
                    if (authManager == null) {
                        statusError = "Auth manager unavailable"
                        return@Button
                    }
                    isSaving = true
                    scope.launch {
                        val res = authManager.setOrUpdatePassword(
                            newPassword = newPassword,
                            currentPassword = currentPassword
                        )
                        isSaving = false
                        if (res.isSuccess) {
                            Toast.makeText(
                                context,
                                if (isBn) "পাসওয়ার্ড সফলভাবে আপডেট হয়েছে" else "Email + Password login updated",
                                Toast.LENGTH_SHORT
                            ).show()
                            onPasswordUpdated()
                            onDismiss()
                        } else {
                            statusError = res.exceptionOrNull()?.message ?: "Update failed"
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy)
            ) {
                Text(if (isSaving) "..." else if (isBn) "সংরক্ষণ" else "Save")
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
fun AdminPrivilegesLockoutDialog(
    isBn: Boolean,
    currentUser: AuthUser?,
    authManager: AuthManager?,
    onActionComplete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isHealing by remember { mutableStateOf(false) }
    var lockoutStatus by remember { mutableStateOf(StorePreferences.getPinLockoutStatus(context)) }
    var pinEnabled by remember { mutableStateOf(StorePreferences.isOwnerPinEnabled(context)) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .padding(vertical = 16.dp)
                    .testTag("admin_privileges_dialog"),
                shape = RoundedCornerShape(22.dp),
                color = SettingsPalette.CardSurface
            ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = SettingsPalette.NavyIcon)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "অ্যাডমিন অধিকার ও লকআউট পুনরুদ্ধার" else "Admin Privileges & Lockout Recovery",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SettingsPalette.GreenSoftBg,
                    border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Active Role: ${currentUser?.role?.name ?: "ADMIN"}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = SettingsPalette.Green
                        )
                        Text(
                            text = "Permanent Admin Safeguard: ${AuthUser.PERMANENT_ADMIN_EMAILS.joinToString(", ")}",
                            fontSize = 11.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (isBn) "কার্যকরী অনুমতি" else "Effective Account Permissions",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))

                val permItems = listOf(
                    "POS Sales & Billing" to (currentUser?.canMakeSales ?: true),
                    "View Cost & Margins" to (currentUser?.canViewCostPrice ?: true),
                    "Manage Inventory & Batches" to (currentUser?.canManageInventory ?: true),
                    "Customer Khata & Credit" to (currentUser?.canViewKhata ?: true),
                    "Purchases & Expenses" to (currentUser?.canManageExpenses ?: true),
                    "P&L Financial Reports" to (currentUser?.canViewReports ?: true),
                    "Settings, Cloud & Staff" to (currentUser?.canAccessSettings ?: true),
                    "Apply Custom Discounts" to (currentUser?.canGiveDiscount ?: true),
                    "Delete Sales / Voids" to (currentUser?.canDeleteSales ?: true)
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SettingsPalette.SubtleSurface,
                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        permItems.forEach { (label, allowed) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(label, fontSize = 12.sp, color = SettingsPalette.TextPrimary)
                                Text(
                                    text = if (allowed) "Granted" else "Restricted",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (allowed) SettingsPalette.Green else SettingsPalette.RedText
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Owner PIN / Lockout Recovery section
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SettingsPalette.AmberBg.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.LockReset, contentDescription = null, tint = SettingsPalette.AmberText, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "পিন ও লকআউট পুনরুদ্ধার" else "Owner PIN & Lockout Recovery",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = SettingsPalette.AmberText
                            )
                        }
                        Text(
                            text = "PIN Protection: ${if (pinEnabled) "Active" else "Disabled"} • Failed attempts: ${lockoutStatus.first}",
                            fontSize = 11.sp,
                            color = SettingsPalette.TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    StorePreferences.resetAdminLockouts(context)
                                    StorePreferences.setOwnerPin(context, "1234")
                                    pinEnabled = true
                                    lockoutStatus = 0 to 0L
                                    feedbackMsg = "Owner PIN reset to 1234 & lockouts cleared."
                                    onActionComplete("Reset Owner PIN & lockouts")
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reset PIN (1234)", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    StorePreferences.setOwnerPinEnabled(context, false)
                                    StorePreferences.resetAdminLockouts(context)
                                    pinEnabled = false
                                    lockoutStatus = 0 to 0L
                                    feedbackMsg = "Owner PIN lock disabled for emergency recovery."
                                    onActionComplete("Disabled Owner PIN lock")
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Disable PIN Lock", fontSize = 11.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (feedbackMsg != null) {
                    Text(
                        text = feedbackMsg!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.Green,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                Button(
                    onClick = {
                        if (authManager == null) return@Button
                        isHealing = true
                        scope.launch {
                            val res = authManager.selfHealAdminPrivileges()
                            isHealing = false
                            if (res.isSuccess) {
                                feedbackMsg = "Admin role & permissions synced and verified in Firestore."
                                onActionComplete("Self-healed admin privileges")
                            } else {
                                feedbackMsg = res.exceptionOrNull()?.message ?: "Recovery failed"
                            }
                        }
                    },
                    enabled = !isHealing,
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                ) {
                    if (isHealing) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isBn) "অ্যাডমিন অধিকার সিঙ্ক ও পুনরুদ্ধার করুন" else "Restore / Self-Heal Admin Privileges",
                        fontSize = adaptiveBodySize(12.sp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        }
    }
}

@Composable
fun AllAppUsersAuditDialog(
    isBn: Boolean,
    currentUser: AuthUser?,
    authManager: AuthManager?,
    activityLogs: List<StaffActivityLog>,
    onUserUpdated: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var users by remember { mutableStateOf<List<AppUserRecord>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var userToEditRole by remember { mutableStateOf<AppUserRecord?>(null) }

    fun reloadUsers(forceRefresh: Boolean = false) {
        scope.launch {
            isLoading = true
            loadError = null
            val res = authManager?.fetchAllAppUsers(forceRefresh = forceRefresh)
            isLoading = false
            if (res == null) {
                users = emptyList()
            } else if (res.isSuccess) {
                users = res.getOrDefault(emptyList())
            } else {
                loadError = res.exceptionOrNull()?.message ?: "Failed to load users"
            }
        }
    }

    LaunchedEffect(Unit) {
        reloadUsers(forceRefresh = false)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .padding(vertical = 18.dp)
                    .testTag("all_app_users_audit_dialog"),
                shape = RoundedCornerShape(22.dp),
                color = SettingsPalette.CardSurface
            ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Group, contentDescription = null, tint = SettingsPalette.Blue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "সকল ব্যবহারকারী ও সাইন-ইন অডিট" else "All App Users & Sign-In Audit",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { reloadUsers(forceRefresh = true) },
                            enabled = !isLoading,
                            modifier = Modifier.testTag("refresh_app_users_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = if (isBn) "রিফ্রেশ" else "Refresh users",
                                tint = SettingsPalette.Blue
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("App Users (${users.size})", fontSize = 12.sp) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Sign-In Audit", fontSize = 12.sp) }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (selectedTab == 0) {
                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = SettingsPalette.Blue)
                        }
                    } else if (loadError != null) {
                        Text(loadError!!, fontSize = 12.sp, color = SettingsPalette.RedText)
                    } else if (users.isEmpty()) {
                        Text(
                            text = if (isBn) "কোনো ব্যবহারকারী পাওয়া যায়নি।" else "No Firestore users recorded yet.",
                            fontSize = 13.sp,
                            color = SettingsPalette.TextSecondary,
                            modifier = Modifier.padding(12.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(users, key = { it.email }) { u ->
                                val isCurrent = u.email.equals(currentUser?.email, ignoreCase = true)
                                val roleColor = when (u.role) {
                                    UserRole.ADMIN -> SettingsPalette.AmberText
                                    UserRole.STORE_MANAGER -> SettingsPalette.Blue
                                    UserRole.EMPLOYEE -> SettingsPalette.Green
                                    else -> SettingsPalette.TextSecondary
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SettingsPalette.SubtleSurface,
                                    border = BorderStroke(1.dp, SettingsPalette.CardBorder)
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = u.displayName.ifBlank { u.email } + if (isCurrent) " (You)" else "",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = SettingsPalette.TextPrimary
                                                )
                                                Text(u.email, fontSize = 11.sp, color = SettingsPalette.TextSecondary)
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = roleColor.copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    text = u.role.name,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = roleColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "UID: ${u.uid.ifBlank { "Pending" }.take(12)} • Last Sign-In: ${StorePreferences.formatTimestamp(u.lastSignInAt)}",
                                            fontSize = 10.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                        if (currentUser?.role == UserRole.ADMIN && !u.isPermanentAdmin) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                TextButton(onClick = { userToEditRole = u }) {
                                                    Text("Manage Role", fontSize = 11.sp, color = SettingsPalette.Blue)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(users, key = { "audit_${it.email}" }) { u ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SettingsPalette.GreenSoftBg,
                                border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.3f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SettingsPalette.Green, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(u.email, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(
                                            text = "Role: ${u.role.name}" + if (u.approvedBy.isNotBlank()) " • Approved by ${u.approvedBy}" else "",
                                            fontSize = 11.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                    }
                                    Text(
                                        text = StorePreferences.formatTimestamp(maxOf(u.lastSignInAt, u.updatedAt, u.createdAt)),
                                        fontSize = 10.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                            }
                        }
                        items(activityLogs.take(15)) { log ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SettingsPalette.SubtleSurface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = null, tint = SettingsPalette.NavyIcon, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(log.action, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(log.actor, fontSize = 10.sp, color = SettingsPalette.TextSecondary)
                                    }
                                    Text(StorePreferences.formatTimestamp(log.timestamp), fontSize = 10.sp, color = SettingsPalette.TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (userToEditRole != null) {
        val target = userToEditRole!!
        var pickedRole by remember(target.email) { mutableStateOf(target.role) }
        AlertDialog(
            onDismissRequest = { userToEditRole = null },
            title = { Text("Assign Role: ${target.displayName.ifBlank { target.email }}", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(UserRole.ADMIN, UserRole.STORE_MANAGER, UserRole.EMPLOYEE, UserRole.UNASSIGNED).forEach { r ->
                        FilterChip(
                            selected = pickedRole == r,
                            onClick = { pickedRole = r },
                            label = { Text(r.name, fontSize = 12.sp) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val res = authManager?.updateUserRoleAndPermissions(target.email, pickedRole)
                            if (res?.isSuccess == true) {
                                Toast.makeText(context, "Updated ${target.email} -> ${pickedRole.name}", Toast.LENGTH_SHORT).show()
                                onUserUpdated("Updated ${target.email} role to ${pickedRole.name}")
                                userToEditRole = null
                                reloadUsers()
                            } else {
                                Toast.makeText(context, res?.exceptionOrNull()?.message ?: "Failed", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy)
                ) {
                    Text("Save Role")
                }
            },
            dismissButton = {
                TextButton(onClick = { userToEditRole = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun DriveBackupConfigDialog(
    isBn: Boolean,
    initialEmail: String,
    initialFolder: String,
    onSave: (email: String, folder: String) -> Unit,
    onDismiss: () -> Unit
) {
    var email by remember { mutableStateOf(initialEmail) }
    var folder by remember { mutableStateOf(initialFolder) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFFEAB308))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "গুগল ড্রাইভ ব্যাকআপ সেটিংস" else "Google Drive Backup Config",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(if (isBn) "গুগল অ্যাকাউন্ট ইমেইল" else "Backup Google Account") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text(if (isBn) "ড্রাইভ ফোল্ডারের নাম" else "Drive Folder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = email.contains("@"),
                onClick = {
                    onSave(email.trim(), folder.trim().ifBlank { "Amar Dukan Backups" })
                    onDismiss()
                },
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
fun DriveBackupOptionsDialog(
    isBn: Boolean,
    accountEmail: String,
    folderName: String,
    isUploadingCloud: Boolean,
    onSaveToDriveFile: () -> Unit,
    onUploadCloudSnapshot: () -> Unit,
    onShareSnapshot: () -> Unit,
    onExportInventoryCsv: () -> Unit,
    onExportKhataCsv: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, tint = SettingsPalette.Maroon)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "ব্যাকআপ গন্তব্য নির্বাচন করুন" else "Create Store Backup",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$accountEmail • $folderName",
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )

                Button(
                    onClick = {
                        onDismiss()
                        onSaveToDriveFile()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isBn) "গুগল ড্রাইভ / ডিভাইসে সেভ (.json)" else "Save to Google Drive / Device (.json)", fontSize = 12.sp)
                }

                Button(
                    onClick = onUploadCloudSnapshot,
                    enabled = !isUploadingCloud,
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isUploadingCloud) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isBn) "ক্লাউড স্ন্যাপশট আপলোড করুন" else "Upload Off-Site Cloud Snapshot", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onShareSnapshot()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isBn) "ড্রাইভ বা অ্যাপে শেয়ার করুন" else "Send via Drive / Share Sheet", fontSize = 12.sp)
                }

                HorizontalDivider()

                Text(
                    text = if (isBn) "স্প্রেডশিট (CSV) এক্সপোর্ট:" else "Spreadsheet CSV Exports:",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onExportInventoryCsv()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stock CSV", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onExportKhataCsv()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Khata CSV", fontSize = 11.sp)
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

@Composable
fun DriveRestoreOptionsDialog(
    isBn: Boolean,
    snapshots: List<CloudBackupSnapshotInfo>,
    isLoadingSnapshots: Boolean,
    onPickDriveJsonFile: () -> Unit,
    onSelectCloudSnapshot: (CloudBackupSnapshotInfo) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = SettingsPalette.NavyIcon)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "ব্যাকআপ রিস্টোর করুন" else "Restore Store Backup",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickDriveJsonFile()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFFEAB308), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isBn) "গুগল ড্রাইভ / ফাইল (.json) বেছে নিন" else "Pick .json File from Google Drive / Storage", fontSize = 12.sp)
                }

                HorizontalDivider()

                Text(
                    text = if (isBn) "ক্লাউড স্ন্যাপশট ইতিহাস:" else "Recent Off-Site Cloud Snapshots:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )

                if (isLoadingSnapshots) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Checking cloud snapshots...", fontSize = 12.sp, color = SettingsPalette.TextSecondary)
                    }
                } else if (snapshots.isEmpty()) {
                    Text(
                        text = if (isBn) "কোনো ক্লাউড স্ন্যাপশট পাওয়া যায়নি।" else "No cloud snapshots uploaded yet.",
                        fontSize = 12.sp,
                        color = SettingsPalette.TextSecondary
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 210.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(snapshots, key = { it.id }) { snap ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SettingsPalette.SubtleSurface,
                                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onSelectCloudSnapshot(snap)
                                    }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${snap.storeName} (${snap.sizeBytes / 1024} KB)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${StorePreferences.formatTimestamp(snap.createdAt)} • ${snap.folderName}",
                                        fontSize = 11.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                            }
                        }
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
