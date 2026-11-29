package com.example.ui.screens.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUser
import com.example.data.firestore.BackfillResult
import com.example.data.firestore.CloudBackupSnapshotInfo
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.Supplier
import com.example.data.sync.SyncStatus
import com.example.ui.screens.StaffActivityLog
import com.example.ui.screens.StorePreferences
import com.example.ui.screens.auth.SignInDiagnosticsDialog
import com.example.ui.theme.AdaptiveTwoCardRow
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveCenteredPage
import com.example.ui.theme.adaptiveMaxControlWidth
import com.example.ui.theme.isTabletWidth
import com.example.util.BackupExporter
import com.example.util.RestoredBackupData
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CloudBackupTab(
    isBn: Boolean,
    storeName: String,
    currentUser: AuthUser?,
    authManager: AuthManager?,
    activityLogs: List<StaffActivityLog>,
    syncStatus: SyncStatus,
    pendingCount: Int,
    lastSyncTimestamp: Long?,
    lastError: String?,
    products: List<Product>,
    customers: List<Customer>,
    suppliers: List<Supplier>,
    sales: List<Sale>,
    expenses: List<Expense>,
    employees: List<Employee>,
    onSyncNow: () -> Unit,
    onOpenSyncDetails: () -> Unit,
    onClearSyncError: () -> Unit,
    onBackfillPublicKhata: suspend () -> Result<BackfillResult>,
    onUploadCloudSnapshot: suspend (backupId: String, accountEmail: String, folderName: String, json: String) -> Result<Unit>,
    onFetchCloudSnapshots: suspend () -> Result<List<CloudBackupSnapshotInfo>>,
    onRestoreBackup: (RestoredBackupData) -> Unit,
    onRecordActivity: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showAdminPrivilegesDialog by remember { mutableStateOf(false) }
    var showAllUsersAuditDialog by remember { mutableStateOf(false) }
    var showBackfillConfirmDialog by remember { mutableStateOf(false) }
    var showDriveConfigDialog by remember { mutableStateOf(false) }
    var showDriveBackupOptionsDialog by remember { mutableStateOf(false) }
    var showDriveRestoreOptionsDialog by remember { mutableStateOf(false) }
    var pendingRestoreData by remember { mutableStateOf<RestoredBackupData?>(null) }

    var isPasswordLinked by remember(currentUser?.uid) {
        mutableStateOf(authManager?.isPasswordProviderLinked() ?: false)
    }
    var isBackfilling by remember { mutableStateOf(false) }
    var lastBackfillSummary by remember { mutableStateOf<String?>(null) }

    var backupAccountEmail by remember(currentUser?.email) {
        val saved = StorePreferences.getBackupAccountEmail(context)
        mutableStateOf(
            saved.ifBlank { currentUser?.email?.ifBlank { null } ?: "Not configured" }
        )
    }
    var driveFolderName by remember { mutableStateOf(StorePreferences.getDriveFolderName(context)) }
    var lastBackupTs by remember { mutableStateOf(StorePreferences.getLastBackupTimestamp(context)) }

    var isUploadingCloudSnapshot by remember { mutableStateOf(false) }
    var isLoadingCloudSnapshots by remember { mutableStateOf(false) }
    var cloudSnapshots by remember { mutableStateOf<List<CloudBackupSnapshotInfo>>(emptyList()) }

    val dateFileStamp = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) }
    val diagnosticReport = authManager?.lastDiagnostic?.collectAsState()?.value

    fun buildBackupJson(): String = BackupExporter.buildFullBackupJson(
        storeName = storeName,
        products = products,
        customers = customers,
        suppliers = suppliers,
        sales = sales,
        expenses = expenses,
        employees = employees
    )

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = buildBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                val now = System.currentTimeMillis()
                StorePreferences.setLastBackupTimestamp(context, now)
                lastBackupTs = now
                onRecordActivity("Exported Drive/local JSON backup")
                Toast.makeText(
                    context,
                    if (isBn) "ব্যাকআপ সফলভাবে সংরক্ষিত হয়েছে!" else "Backup saved successfully!",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Backup failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val restoreJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                val parsed = BackupExporter.parseBackupJson(text)
                if (parsed.isSuccess) {
                    pendingRestoreData = parsed.getOrThrow()
                } else {
                    Toast.makeText(
                        context,
                        if (isBn) "অবৈধ ব্যাকআপ ফাইল" else "Invalid backup JSON: ${parsed.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Read failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val exportInventoryCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = BackupExporter.buildInventoryCsv(products)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(
                    context,
                    if (isBn) "ইনভেন্টরি CSV সংরক্ষণ হয়েছে" else "Inventory CSV saved",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "CSV export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val exportKhataCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = BackupExporter.buildKhataCsv(customers)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(
                    context,
                    if (isBn) "খাতা CSV সংরক্ষণ হয়েছে" else "Khata CSV saved",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "CSV export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val effectiveReconciliationTs = lastSyncTimestamp
        ?: StorePreferences.getLastFullReconciliationTimestamp(context).takeIf { it > 0L }
        ?: 0L

    val isTablet = isTabletWidth()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SettingsPalette.ScreenBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .adaptiveCenteredPage()
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Sign-In Diagnostics Card
            item {
                SettingsCardContainer(modifier = Modifier.testTag("sign_in_diagnostics_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SettingsPalette.SubtleSurface,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.BugReport,
                                contentDescription = null,
                                tint = SettingsPalette.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isBn) "সাইন-ইন ডায়াগনস্টিক" else "Sign-In Diagnostics",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) "প্যাকেজ, SHA-1/SHA-256 সার্টিফিকেট ও OAuth ক্লায়েন্ট আইডি" else "Package, SHA-1/SHA-256 Certificates & OAuth Client ID",
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedButton(
                    onClick = { showDiagnosticsDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                    modifier = Modifier
                        .adaptiveMaxControlWidth()
                        .fillMaxWidth()
                        .heightIn(min = if (isTablet) 48.dp else 44.dp)
                        .testTag("view_sign_in_diagnostics_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ManageSearch,
                        contentDescription = null,
                        tint = SettingsPalette.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "সাইন-ইন ডায়াগনস্টিক দেখুন" else "View Sign-In Diagnostics",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.TextPrimary
                    )
                }
            }
        }

        // 2 & 3. Account & Admin Controls + Firestore Cloud Synchronization (2 columns on Expanded tablet)
        item {
            val userDisplayName = currentUser?.displayName?.ifBlank { null }
                ?: if (isBn) "স্টোর মালিক" else "Store Owner"
            val userEmail = currentUser?.email?.ifBlank { null } ?: "Not signed in"
            val userRoleName = currentUser?.role?.name ?: "ADMIN"
            val uidPreview = currentUser?.uid?.takeIf { it.isNotBlank() }?.let {
                if (it.length > 6) "${it.take(6)}..." else it
            } ?: "Local"

            AdaptiveTwoCardRow(
                spacing = 14.dp,
                first = {

            SettingsCardContainer(modifier = Modifier.testTag("cloud_account_card")) {
                // Header row with Logout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsLeadingBadge(
                        icon = Icons.Outlined.PersonOutline,
                        bgColor = SettingsPalette.GreenSoftBg,
                        iconTint = SettingsPalette.Green
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = userEmail,
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            if (authManager != null) {
                                authManager.signOut()
                                onRecordActivity("Signed out of Cloud account")
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = if (isTablet) 48.dp else 38.dp)
                            .testTag("cloud_logout_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = "Logout",
                            tint = SettingsPalette.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "লগআউট" else "Logout",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Role + UID Strip
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SettingsPalette.SubtleSurface,
                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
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
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = SettingsPalette.Green,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Role: $userRoleName • UID: $uidPreview",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SettingsPalette.AmberBg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WorkspacePremium,
                                    contentDescription = null,
                                    tint = SettingsPalette.AmberText,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = userRoleName,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SettingsPalette.AmberText
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Email + Password Status Strip
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isPasswordLinked) SettingsPalette.GreenSoftBg else SettingsPalette.AmberBg,
                    border = BorderStroke(
                        1.dp,
                        if (isPasswordLinked) SettingsPalette.Green.copy(alpha = 0.35f) else SettingsPalette.AmberText.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isPasswordLinked) SettingsPalette.Green else SettingsPalette.AmberText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isPasswordLinked) {
                                    if (isBn) "ইমেইল + পাসওয়ার্ড: সক্রিয়" else "Email + Password: Set & Active"
                                } else {
                                    if (isBn) "ইমেইল + পাসওয়ার্ড: সেট করা নেই" else "Email + Password: Not Linked"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPasswordLinked) SettingsPalette.Green else SettingsPalette.AmberText
                            )
                            Text(
                                text = if (isBn) "যেকোনো সময় Google বা ইমেইল+পাসওয়ার্ডে লগইন করুন" else "Log in with Google or Email+Password anytime",
                                fontSize = 11.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { showChangePasswordDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = if (isTablet) 48.dp else 36.dp)
                                .testTag("change_password_button")
                        ) {
                            Text(
                                text = if (isPasswordLinked) {
                                    if (isBn) "পরিবর্তন" else "Change"
                                } else {
                                    if (isBn) "সেট" else "Set"
                                },
                                fontSize = adaptiveBodySize(12.sp, 14.sp),
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Admin Privileges & Lockout Recovery button
                OutlinedButton(
                    onClick = { showAdminPrivilegesDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (isTablet) 48.dp else 44.dp)
                        .testTag("admin_privileges_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = null,
                        tint = SettingsPalette.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "অ্যাডমিন অধিকার ও লকআউট পুনরুদ্ধার" else "Admin Privileges & Lockout Recovery",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // All App Users & Sign-In Audit button
                OutlinedButton(
                    onClick = { showAllUsersAuditDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SettingsPalette.Blue.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = SettingsPalette.BlueSoftBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (isTablet) 48.dp else 44.dp)
                        .testTag("all_app_users_audit_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Group,
                        contentDescription = null,
                        tint = SettingsPalette.Blue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "সকল অ্যাপ ব্যবহারকারী ও সাইন-ইন অডিট" else "All App Users & Sign-In Audit",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.Blue
                    )
                }
            }
                },
                second = {
            val isLive = syncStatus == SyncStatus.LIVE_ACTIVE
            val statusColor = when (syncStatus) {
                SyncStatus.LIVE_ACTIVE -> SettingsPalette.Green
                SyncStatus.SYNCING -> SettingsPalette.Blue
                SyncStatus.OFFLINE -> SettingsPalette.AmberText
                SyncStatus.ERROR -> Color(0xFFDC2626)
            }
            val statusLabel = when (syncStatus) {
                SyncStatus.LIVE_ACTIVE -> if (isBn) "লাইভ রিয়েল-টাইম মাল্টি-ডিভাইস সিঙ্ক সক্রিয়" else "Live Real-Time Multi-Device Sync Active"
                SyncStatus.SYNCING -> if (isBn) "ক্লাউড ডেটা সিঙ্ক হচ্ছে..." else "Synchronizing Cloud Records..."
                SyncStatus.OFFLINE -> if (isBn) "অফলাইন মোড ($pendingCount অপেক্ষমান)" else "Offline Mode • $pendingCount pending"
                SyncStatus.ERROR -> if (isBn) "সিঙ্ক সতর্কতা (ট্যাপ করে দেখুন)" else "Sync Attention Needed (Tap for details)"
            }

            SettingsCardContainer(modifier = Modifier.testTag("sync_settings_card")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSyncDetails() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsLeadingBadge(
                        icon = Icons.Default.CloudSync,
                        bgColor = SettingsPalette.GreenSoftBg,
                        iconTint = SettingsPalette.Green
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "ফায়ারস্টোর ক্লাউড সিনক্রোনাইজেশন" else "Firestore Cloud Synchronization",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isLive) SettingsPalette.Green else statusColor
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (isBn) {
                        "সমস্ত ইনভেন্টরি, বিক্রি, খাতা লেজার এবং কর্মী ডেটা ফায়ারস্টোর স্ন্যাপশট লিসেনারের মাধ্যমে সব ডিভাইসে স্বয়ংক্রিয়ভাবে সিঙ্ক হয়।"
                    } else {
                        "All inventory, sales, khata ledgers, and staff data synchronize automatically in real-time across all connected devices via Firestore snapshot listeners."
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = SettingsPalette.TextSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SettingsPalette.SubtleSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (isBn) "সর্বশেষ পূর্ণাঙ্গ সমন্বয়:" else "Last Full Reconciliation:",
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = StorePreferences.formatReconciliationTimestamp(effectiveReconciliationTs),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                }

                if (!lastError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SettingsPalette.MaroonSoftBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = lastError,
                                fontSize = 11.sp,
                                color = SettingsPalette.Maroon,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearSyncError) {
                                Text(if (isBn) "পরিষ্কার" else "Dismiss", fontSize = 11.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        onSyncNow()
                        onRecordActivity("Triggered Force Resync")
                    },
                    enabled = syncStatus != SyncStatus.SYNCING,
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (isTablet) 48.dp else 44.dp)
                        .testTag("settings_sync_now_button")
                ) {
                    if (syncStatus == SyncStatus.SYNCING) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isBn) "ফোর্স রিসিঙ্ক করুন" else "Force Resync",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
                }
            )
        }

        // 4 & 5. Backfill Public Khata History + Google Drive Cloud Backup (2 columns on Expanded tablet)
        item {
            AdaptiveTwoCardRow(
                spacing = 14.dp,
                first = {
            SettingsCardContainer(modifier = Modifier.testTag("backfill_public_khata_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsLeadingBadge(
                        icon = Icons.Outlined.ReceiptLong,
                        bgColor = SettingsPalette.AmberBg,
                        iconTint = Color(0xFFD97706)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isBn) "পাবলিক খাতা ইতিহাস ব্যাকফিল" else "Backfill Public Khata History",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) "এককালীন অ্যাডমিন মাইগ্রেশন" else "One-Time Admin Migration",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFD97706)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (isBn) {
                        "গ্রাহকদের পূর্ববর্তী সমস্ত লেজার এন্ট্রি প্রতিটি গ্রাহকের পৃথক public_ledger সাবকালেকশনে নিরাপদ ব্যাচে কপি করে। মূল লেজার এন্ট্রি অপরিবর্তিত থাকে।"
                    } else {
                        "Copies all past customer ledger entries into each customer's individual public_ledger subcollection in safe batches. Original ledger entries remain untouched."
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = SettingsPalette.TextSecondary
                )

                if (lastBackfillSummary != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SettingsPalette.AmberBg,
                        border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = lastBackfillSummary!!,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.AmberText,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = { showBackfillConfirmDialog = true },
                    enabled = !isBackfilling,
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.GoldButton),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (isTablet) 48.dp else 44.dp)
                        .testTag("backfill_khata_button")
                ) {
                    if (isBackfilling) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isBn) "পাবলিক খাতা ইতিহাস ব্যাকফিল করুন" else "Backfill Public Khata History",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
                },
                second = {
            SettingsCardContainer(modifier = Modifier.testTag("google_drive_backup_card")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsLeadingBadge(
                        icon = Icons.Default.CloudSync,
                        bgColor = SettingsPalette.GreenSoftBg,
                        iconTint = SettingsPalette.Green
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isBn) "গুগল ড্রাইভ ক্লাউড ব্যাকআপ" else "Google Drive Cloud Backup",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) "গুগল ড্রাইভে নিবেদিত অফ-সাইট ব্যাকআপ" else "Dedicated off-site backups in Google Drive",
                            fontSize = 12.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SettingsPalette.SubtleSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = SettingsPalette.TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = backupAccountEmail,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.TextPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isBn) "পরিবর্তন" else "Change",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showDriveConfigDialog = true }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testTag("change_drive_account_button")
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                tint = Color(0xFFEAB308),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Drive Folder: $driveFolderName",
                                fontSize = 12.sp,
                                color = Color(0xFF374151)
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = SettingsPalette.Green,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Last backed up: ${StorePreferences.formatTimestamp(lastBackupTs)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.TextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { showDriveBackupOptionsDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = if (isTablet) 48.dp else 44.dp)
                            .testTag("export_json_backup_button")
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "ব্যাকআপ নিন" else "Backup Now",
                            fontSize = adaptiveBodySize(12.sp, 14.sp),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            showDriveRestoreOptionsDialog = true
                            isLoadingCloudSnapshots = true
                            scope.launch {
                                val res = onFetchCloudSnapshots()
                                isLoadingCloudSnapshots = false
                                if (res.isSuccess) {
                                    cloudSnapshots = res.getOrDefault(emptyList())
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF9CA3AF)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = if (isTablet) 48.dp else 44.dp)
                            .testTag("restore_json_backup_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = SettingsPalette.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "রিস্টোর" else "Restore Backup",
                            fontSize = adaptiveBodySize(12.sp, 14.sp),
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                }
            }
                }
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    // Dialogs
    if (showDiagnosticsDialog) {
        SignInDiagnosticsDialog(
            diagnostic = diagnosticReport,
            isFirebaseInit = authManager?.isFirebaseInitialized() ?: false,
            onDismiss = { showDiagnosticsDialog = false },
            onRetry = {
                scope.launch {
                    authManager?.refreshCurrentRole()
                }
            }
        )
    }

    if (showChangePasswordDialog) {
        ChangeEmailPasswordDialog(
            isBn = isBn,
            userEmail = currentUser?.email ?: "",
            isAlreadyLinked = isPasswordLinked,
            authManager = authManager,
            onPasswordUpdated = {
                isPasswordLinked = authManager?.isPasswordProviderLinked() ?: true
                onRecordActivity("Updated Email+Password credential")
            },
            onDismiss = { showChangePasswordDialog = false }
        )
    }

    if (showAdminPrivilegesDialog) {
        AdminPrivilegesLockoutDialog(
            isBn = isBn,
            currentUser = currentUser,
            authManager = authManager,
            onActionComplete = { action -> onRecordActivity(action) },
            onDismiss = { showAdminPrivilegesDialog = false }
        )
    }

    if (showAllUsersAuditDialog) {
        AllAppUsersAuditDialog(
            isBn = isBn,
            currentUser = currentUser,
            authManager = authManager,
            activityLogs = activityLogs,
            onUserUpdated = { msg -> onRecordActivity(msg) },
            onDismiss = { showAllUsersAuditDialog = false }
        )
    }

    if (showBackfillConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showBackfillConfirmDialog = false },
            title = {
                Text(
                    text = if (isBn) "পাবলিক খাতা ব্যাকফিল নিশ্চিত করুন" else "Run Public Khata Backfill?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "এটি প্রতিটি গ্রাহকের public_ledger সাবকালেকশনে সমস্ত পূর্ববর্তী খাতা এন্ট্রি কপি করবে। মূল লেজার এন্ট্রি অক্ষত থাকবে।"
                    } else {
                        "This copies all historical customer ledger entries into each customer's public_ledger subcollection in Firestore in safe batches of 400."
                    },
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBackfillConfirmDialog = false
                        isBackfilling = true
                        scope.launch {
                            val res = onBackfillPublicKhata()
                            isBackfilling = false
                            if (res.isSuccess) {
                                val r = res.getOrThrow()
                                val summary = if (r.totalEntries == 0) {
                                    "No customer ledger entries needed backfill."
                                } else {
                                    "Migrated ${r.totalEntries} entries across ${r.customersProcessed} customers (${r.batchesCommitted} batch)."
                                }
                                lastBackfillSummary = summary
                                onRecordActivity(summary)
                                Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                            } else {
                                val errMsg = res.exceptionOrNull()?.message ?: "Backfill failed"
                                lastBackfillSummary = "Error: $errMsg"
                                Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.GoldButton)
                ) {
                    Text(if (isBn) "শুরু করুন" else "Start Migration", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackfillConfirmDialog = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    if (showDriveConfigDialog) {
        DriveBackupConfigDialog(
            isBn = isBn,
            initialEmail = backupAccountEmail,
            initialFolder = driveFolderName,
            onSave = { email, folder ->
                StorePreferences.setBackupAccountEmail(context, email)
                StorePreferences.setDriveFolderName(context, folder)
                backupAccountEmail = email
                driveFolderName = folder
                onRecordActivity("Updated Drive backup target ($email / $folder)")
                Toast.makeText(context, "Backup destination updated", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showDriveConfigDialog = false }
        )
    }

    if (showDriveBackupOptionsDialog) {
        DriveBackupOptionsDialog(
            isBn = isBn,
            accountEmail = backupAccountEmail,
            folderName = driveFolderName,
            isUploadingCloud = isUploadingCloudSnapshot,
            onSaveToDriveFile = {
                exportJsonLauncher.launch("amar_dukan_backup_$dateFileStamp.json")
            },
            onUploadCloudSnapshot = {
                isUploadingCloudSnapshot = true
                scope.launch {
                    val backupId = "backup_$dateFileStamp"
                    val json = buildBackupJson()
                    val res = onUploadCloudSnapshot(backupId, backupAccountEmail, driveFolderName, json)
                    isUploadingCloudSnapshot = false
                    if (res.isSuccess) {
                        val now = System.currentTimeMillis()
                        StorePreferences.setLastBackupTimestamp(context, now)
                        lastBackupTs = now
                        showDriveBackupOptionsDialog = false
                        onRecordActivity("Uploaded off-site cloud backup snapshot")
                        Toast.makeText(
                            context,
                            if (isBn) "ক্লাউড স্ন্যাপশট সফলভাবে আপলোড হয়েছে!" else "Off-site cloud snapshot uploaded!",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            "Cloud snapshot failed: ${res.exceptionOrNull()?.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onShareSnapshot = {
                val json = buildBackupJson()
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "$storeName Backup ($dateFileStamp)")
                    putExtra(Intent.EXTRA_TEXT, json)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Send Backup to Google Drive"))
            },
            onExportInventoryCsv = {
                exportInventoryCsvLauncher.launch("inventory_$dateFileStamp.csv")
            },
            onExportKhataCsv = {
                exportKhataCsvLauncher.launch("khata_dues_$dateFileStamp.csv")
            },
            onDismiss = { showDriveBackupOptionsDialog = false }
        )
    }

    if (showDriveRestoreOptionsDialog) {
        DriveRestoreOptionsDialog(
            isBn = isBn,
            snapshots = cloudSnapshots,
            isLoadingSnapshots = isLoadingCloudSnapshots,
            onPickDriveJsonFile = {
                restoreJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onSelectCloudSnapshot = { snap ->
                val parsed = BackupExporter.parseBackupJson(snap.payloadJson)
                if (parsed.isSuccess) {
                    pendingRestoreData = parsed.getOrThrow()
                } else {
                    Toast.makeText(
                        context,
                        "Invalid cloud snapshot: ${parsed.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onDismiss = { showDriveRestoreOptionsDialog = false }
        )
    }

    if (pendingRestoreData != null) {
        val data = pendingRestoreData!!
        AlertDialog(
            onDismissRequest = { pendingRestoreData = null },
            title = { Text(if (isBn) "ব্যাকআপ রিস্টোর নিশ্চিত করুন" else "Confirm Backup Restore") },
            text = {
                Text(
                    if (isBn) {
                        "${data.products.size}টি পণ্য, ${data.customers.size}জন গ্রাহক, ${data.suppliers.size}জন সাপ্লায়ার, ${data.expenses.size}টি খরচ এবং ${data.employees.size}জন কর্মচারী ইম্পোর্ট করা হবে।"
                    } else {
                        "Import ${data.products.size} products, ${data.customers.size} customers, ${data.suppliers.size} suppliers, ${data.expenses.size} expenses, and ${data.employees.size} staff profiles into your store?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRestoreBackup(data)
                        pendingRestoreData = null
                        Toast.makeText(
                            context,
                            if (isBn) "ব্যাকআপ সফলভাবে রিস্টোর হয়েছে" else "Backup restored & queued for sync",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Green)
                ) {
                    Text(if (isBn) "রিস্টোর করুন" else "Restore Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreData = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}
