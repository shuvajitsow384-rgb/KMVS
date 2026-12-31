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
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Description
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
import com.example.data.auth.UserRole
import com.example.data.firestore.BackfillResult
import com.example.data.firestore.CloudBackupSnapshotInfo
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.LegacyAuthAccount
import com.example.data.firestore.LegacyFirebaseConfig
import com.example.data.firestore.ServiceAccountSummary
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.Expense
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.Supplier
import com.example.data.repository.StoreRepository
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncStatus
import com.example.ui.components.DefaultDbMigrationProgressCard
import com.example.ui.components.MissingLocalBillsCard
import com.example.ui.components.RawFirestoreErrorCard
import com.example.ui.components.resolveRawSyncErrorDetails
import com.example.ui.screens.StaffActivityLog
import com.example.ui.screens.StorePreferences
import com.example.ui.screens.auth.SignInDiagnosticsDialog
import com.example.ui.theme.AdaptiveTwoCardRow
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveCenteredPage
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreMigrationUiState
import com.example.util.BackupExporter
import com.example.util.FirestoreReadTelemetry
import com.example.util.FirestoreSyncErrorHelper
import com.example.util.MergeConflictPolicy
import com.example.util.QuotaCircuitBreaker
import com.example.util.QuotaResetCalculator
import com.example.util.RestoredBackupData
import com.example.util.TransferScopeSelection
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
    onRetryAfterQuotaError: () -> Unit = onSyncNow,
    onOpenSyncDetails: () -> Unit,
    onClearSyncError: () -> Unit,
    onBackfillPublicKhata: suspend () -> Result<BackfillResult>,
    onUploadCloudSnapshot: suspend (backupId: String, accountEmail: String, folderName: String, json: String) -> Result<Unit>,
    onFetchCloudSnapshots: suspend () -> Result<List<CloudBackupSnapshotInfo>>,
    onRestoreBackup: (RestoredBackupData) -> Unit,
    onRecordActivity: (String) -> Unit,
    isOwnerProfile: Boolean = true,
    onlineOrdersCount: Int = 0,
    isWipingStoreData: Boolean = false,
    wipeProgressMessage: String = "",
    onWipeAllStoreData: (onResult: (Result<StoreRepository.WipeStoreDataResult>) -> Unit) -> Unit = {},
    onWipeLocalDeviceOnly: (onResult: (Result<StoreRepository.WipeStoreDataResult>) -> Unit) -> Unit = {},
    onClearCacheAndPullCloud: (onResult: (Result<Int>) -> Unit) -> Unit = {},
    onForceUploadToCloud: (onResult: (Result<String>) -> Unit) -> Unit = {},
    onPullFromCloud: (onResult: (Result<StoreRepository.CloudPullSummary>) -> Unit) -> Unit = {},
    isDirectionalSyncBusy: Boolean = false,
    onBuildFullBackupJson: suspend () -> String = {
        BackupExporter.buildFullBackupJson(
            storeName = storeName,
            products = products,
            customers = customers,
            suppliers = suppliers,
            sales = sales,
            expenses = expenses,
            employees = employees
        )
    },
    migrationState: StoreMigrationUiState = StoreMigrationUiState.Idle,
    legacyConfig: LegacyFirebaseConfig = LegacyFirebaseConfig(),
    legacySignedInAccount: LegacyAuthAccount? = null,
    legacyServiceAccount: ServiceAccountSummary? = null,
    onUpdateLegacyConfig: (LegacyFirebaseConfig) -> Unit = {},
    onLoadGoogleServicesJson: (String, onResult: (Result<LegacyFirebaseConfig>) -> Unit) -> Unit = { _, _ -> },
    onLoadServiceAccountJson: (String, onResult: (Result<ServiceAccountSummary>) -> Unit) -> Unit = { _, _ -> },
    onClearServiceAccount: () -> Unit = {},
    onSignInToLegacyFirebase: (onResult: (Result<LegacyAuthAccount>) -> Unit) -> Unit = {},
    onFetchLegacyFirebasePreview: (TransferScopeSelection) -> Unit = {},
    onLoadBackupJsonForTransfer: (String) -> Unit = {},
    onExecuteTransfer: (TransferScopeSelection, MergeConflictPolicy) -> Unit = { _, _ -> },
    onFinishTransferLocally: () -> Unit = {},
    onClearTransferPreview: () -> Unit = {},
    onResetTransferWizard: () -> Unit = {},
    isRepairingProducts: Boolean = false,
    recoverableProductsCount: Int = 0,
    dismissedRecoveryCount: Int = 0,
    onOpenRecoveryReview: (initialShowDismissed: Boolean) -> Unit = {},
    onRepairBlankOrZeroProducts: (onResult: (Result<com.example.util.ProductRecoveryReport>) -> Unit) -> Unit = {},
    defaultDbMigrationProgress: StoreRepository.DefaultDbMigrationProgress = StoreRepository.DefaultDbMigrationProgress(),
    onResumeDefaultDbMigration: ((onResult: (Result<String>) -> Unit) -> Unit)? = null,
    onTestDefaultDbWriteRead: ((onResult: (Result<com.example.data.firestore.DefaultDbPreflightResult>) -> Unit) -> Unit)? = null,
    onExportFullLocalDatabaseToUri: ((android.net.Uri, onResult: (Result<com.example.util.FullLocalExportSummary>) -> Unit) -> Unit)? = null,
    isExportingFullLocalDb: Boolean = false,
    missingBillsReport: com.example.data.sync.MissingSalesReconciler.MissingBillsReport =
        com.example.data.sync.MissingSalesReconciler.MissingBillsReport(),
    isCheckingMissingBills: Boolean = false,
    onCheckMissingBills: ((onResult: (Result<com.example.data.sync.MissingSalesReconciler.MissingBillsReport>) -> Unit) -> Unit)? = null,
    onUploadMissingBills: ((List<String>, onResult: (Result<String>) -> Unit) -> Unit)? = null,
    onCheckTabletMigrationStatus: ((onResult: (Result<Boolean>) -> Unit) -> Unit)? = null,
    onUnlockPhoneAfterTabletMigration: ((onResult: (Result<String>) -> Unit) -> Unit)? = null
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
    var showTransferWizardDialog by remember { mutableStateOf(false) }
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
    var isRefreshingFromCloud by remember { mutableStateOf(false) }
    var cloudSnapshots by remember { mutableStateOf<List<CloudBackupSnapshotInfo>>(emptyList()) }

    val dateFileStamp = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) }
    val diagnosticReport = authManager?.lastDiagnostic?.collectAsState()?.value

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = onBuildFullBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    val now = System.currentTimeMillis()
                    StorePreferences.setLastBackupTimestamp(context, now)
                    lastBackupTs = now
                    onRecordActivity("Exported full V2 local JSON backup")
                    Toast.makeText(
                        context,
                        if (isBn) "ব্যাকআপ সফলভাবে সংরক্ষিত হয়েছে!" else "Local JSON backup saved!",
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "Export failed", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val exportFullLocalDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportFullLocalDatabaseToUri?.invoke(uri) { res ->
                val msg = res.fold(
                    onSuccess = { summary ->
                        if (isBn) {
                            "সম্পূর্ণ লোকাল ডাটাবেজ সেভ হয়েছে: ${summary.tableCount}টি টেবিল, ${summary.totalRecords}টি রেকর্ড"
                        } else {
                            "Full local database saved: ${summary.totalRecords} records across ${summary.tableCount} tables"
                        }
                    },
                    onFailure = { it.message ?: if (isBn) "ডাটাবেজ এক্সপোর্ট ব্যর্থ হয়েছে" else "Full local DB export failed" }
                )
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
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

    fun saveDirectCloudSnapshot() {
        if (isUploadingCloudSnapshot) return
        isUploadingCloudSnapshot = true
        scope.launch {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val backupId = "backup_$stamp"
            val json = onBuildFullBackupJson()
            val res = onUploadCloudSnapshot(backupId, backupAccountEmail, driveFolderName, json)
            isUploadingCloudSnapshot = false
            if (res.isSuccess) {
                val now = System.currentTimeMillis()
                StorePreferences.setLastBackupTimestamp(context, now)
                lastBackupTs = now
                onRecordActivity("Saved compressed Cloud Snapshot backup ($backupId)")
                Toast.makeText(
                    context,
                    if (isBn) "ক্লাউড স্ন্যাপশট সফলভাবে সংরক্ষিত হয়েছে!" else "Cloud Snapshot saved to kmvs-49221!",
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
    }

    fun openCloudSnapshotPicker() {
        showDriveRestoreOptionsDialog = true
        isLoadingCloudSnapshots = true
        scope.launch {
            val res = onFetchCloudSnapshots()
            isLoadingCloudSnapshots = false
            if (res.isSuccess) {
                cloudSnapshots = res.getOrDefault(emptyList())
            }
        }
    }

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
            // 1. Account & Live Cloud Sync Controls (2 columns on Tablet)
            item {
                val userDisplayName = currentUser?.displayName?.ifBlank { null }
                    ?: if (isBn) "স্টোর মালিক" else "Store Owner"
                val userEmail = currentUser?.email?.ifBlank { null } ?: "Not signed in"
                val userRoleName = currentUser?.role?.name ?: "ADMIN"

                AdaptiveTwoCardRow(
                    spacing = 14.dp,
                    first = {
                        val isLive = syncStatus == SyncStatus.LIVE_ACTIVE
                        val statusColor = when (syncStatus) {
                            SyncStatus.LIVE_ACTIVE -> SettingsPalette.Green
                            SyncStatus.SYNCING -> SettingsPalette.Blue
                            SyncStatus.OFFLINE -> SettingsPalette.AmberText
                            SyncStatus.ERROR -> Color(0xFFDC2626)
                        }
                        val statusLabel = when (syncStatus) {
                            SyncStatus.LIVE_ACTIVE -> if (isBn) "লাইভ ক্লাউড সিঙ্ক সক্রিয়" else "Live Cloud Sync Active"
                            SyncStatus.SYNCING -> if (isBn) "ক্লাউড ডেটা সিঙ্ক হচ্ছে..." else "Syncing Cloud Data..."
                            SyncStatus.OFFLINE -> if (isBn) "অফলাইন মোড ($pendingCount অপেক্ষমান)" else "Offline Mode • $pendingCount pending"
                            SyncStatus.ERROR -> if (isBn) "সিঙ্ক স্ট্যাটাস দেখুন" else "Tap to check Cloud Sync"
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
                                    bgColor = if (isLive) SettingsPalette.GreenSoftBg else SettingsPalette.AmberBg,
                                    iconTint = statusColor
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isBn) "লাইভ ক্লাউড সিঙ্ক" else "Live Cloud Sync",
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

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = if (isBn) {
                                    "পণ্য, স্টক ব্যাচ, গ্রাহক খাতা এবং সাম্প্রতিক ৩০ দিনের বিল রিয়েল-টাইমে সব ডিভাইসে সিঙ্ক হয়।"
                                } else {
                                    "Products, stock batches, customers, and recent 30-day POS bills sync live in real time across devices."
                                },
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = SettingsPalette.TextSecondary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            val quotaState by QuotaCircuitBreaker.state.collectAsState()
                            val telemetryState by FirestoreReadTelemetry.state.collectAsState()
                            val activeProjectId = remember { FirestoreProvider.getConnectedProjectId() }
                            val activeDatabaseId = remember { FirestoreProvider.resolveDatabaseId(context) }
                            val activeDatabaseLabel = remember(isBn, activeDatabaseId) {
                                FirestoreProvider.formatDatabaseBadgeLabel(activeDatabaseId, isBn)
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SettingsPalette.SubtleSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isBn) "ফায়ারবেস প্রজেক্ট:" else "Firebase Project:",
                                            fontSize = 12.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                        Text(
                                            text = "$activeProjectId • $activeDatabaseLabel",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SettingsPalette.TextPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isBn) "সর্বশেষ সিঙ্ক:" else "Last Synced:",
                                            fontSize = 12.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                        Text(
                                            text = StorePreferences.formatReconciliationTimestamp(effectiveReconciliationTs),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SettingsPalette.TextPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isBn) "সেশন রিডস:" else "Session Reads:",
                                            fontSize = 12.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                        Text(
                                            text = "${telemetryState.totalReadsSession} (L:${telemetryState.listenerReadsSession} • G:${telemetryState.getDocumentReadsSession} • Q:${telemetryState.queryGetReadsSession})",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SettingsPalette.TextPrimary,
                                            modifier = Modifier.testTag("settings_reads_session_text")
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isBn) "আজকের রিডস:" else "Reads Today:",
                                            fontSize = 12.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                        Text(
                                            text = "${telemetryState.totalReadsToday} (L:${telemetryState.listenerReadsToday} • G:${telemetryState.getDocumentReadsToday} • Q:${telemetryState.queryGetReadsToday})",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SettingsPalette.TextPrimary,
                                            modifier = Modifier.testTag("settings_reads_today_text")
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "getDocument() Lookups:",
                                            fontSize = 12.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                        Text(
                                            text = "${telemetryState.getDocumentLookupsToday}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SettingsPalette.TextPrimary,
                                            modifier = Modifier.testTag("settings_get_doc_lookups_text")
                                        )
                                    }
                                }
                            }

                            if (telemetryState.isHighReadWarning) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SettingsPalette.MaroonSoftBg,
                                    border = BorderStroke(1.dp, SettingsPalette.Maroon.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_high_read_warning_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = if (isBn) "অতিরিক্ত রিড সতর্কতা" else "High Firestore read warning",
                                            tint = SettingsPalette.Maroon,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isBn) {
                                                "সতর্কতা: ৩০,০০০ রিড সীমা অতিক্রম করেছে (${telemetryState.totalReadsSession} সেশন • ${telemetryState.totalReadsToday} আজ)। লিসেনার রিস্টার্ট যাচাই করুন।"
                                            } else {
                                                "High Read Warning: Exceeded 30,000 reads (${telemetryState.totalReadsSession} session • ${telemetryState.totalReadsToday} today). Inspect listener restarts below."
                                            },
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SettingsPalette.Maroon,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            val restartTimeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SettingsPalette.SubtleSurface,
                                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("telemetry_summary_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (isBn) "লিসেনার প্রতি রিডস (সেশন ও আজ)" else "Reads per Listener (Session & Today)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                    val sessionListeners = telemetryState.topListenersSession
                                    val displayListeners = if (sessionListeners.isNotEmpty()) {
                                        sessionListeners
                                    } else {
                                        telemetryState.topListenersToday
                                    }
                                    if (displayListeners.isEmpty()) {
                                        Text(
                                            text = if (isBn) "কোনো লিসেনার রিড রেকর্ড হয়নি" else "No listener server reads recorded yet.",
                                            fontSize = 11.5.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                    } else {
                                        displayListeners.forEachIndexed { idx, stat ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("top_listener_row_${idx + 1}"),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${idx + 1}. ${stat.listenerName}",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = SettingsPalette.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "S:${stat.readsSession} (${stat.startsSession}x) • T:${stat.readsToday}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = SettingsPalette.Navy
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isBn) "সাম্প্রতিক লিসেনার রিস্টার্ট কারণ" else "Recent Listener (Re)Starts",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                    val recentRestarts = telemetryState.recentRestarts.take(6)
                                    if (recentRestarts.isEmpty()) {
                                        Text(
                                            text = if (isBn) "এখনো কোনো লিসেনার চালু হয়নি" else "No listener (re)starts logged yet.",
                                            fontSize = 11.5.sp,
                                            color = SettingsPalette.TextSecondary
                                        )
                                    } else {
                                        recentRestarts.forEachIndexed { idx, evt ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("listener_restart_row_$idx"),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${evt.listenerName} • ${restartTimeFmt.format(Date(evt.timestampMillis))}",
                                                    fontSize = 11.sp,
                                                    color = SettingsPalette.TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = SettingsPalette.BlueSoftBg
                                                ) {
                                                    Text(
                                                        text = evt.reason.label,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = SettingsPalette.Blue,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (quotaState.isQuotaPaused) {
                                val countdown = remember(quotaState.pausedUntilMillis) {
                                    QuotaResetCalculator.computeNextReset()
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SettingsPalette.AmberBg,
                                    border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_quota_paused_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) {
                                                "দৈনিক কোটা বিরতি (${countdown.formattedHms} পর রিসেট)"
                                            } else {
                                                "Daily Quota Pause (resets in ${countdown.formattedHms})"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SettingsPalette.AmberText
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                exportJsonLauncher.launch("kmvs_backup_$dateFileStamp.json")
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.6f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 44.dp)
                                                .testTag("quota_export_json_button")
                                        ) {
                                            Text(
                                                text = if (isBn) "Backup JSON এক্সপোর্ট (০ কোটা)" else "Export Backup JSON (0 Quota)",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = SettingsPalette.AmberText
                                            )
                                        }
                                    }
                                }
                            }

                            val observedErrorDetails by DataSyncManager.lastErrorDetails.collectAsState()
                            val rawBackupErrorDetails = resolveRawSyncErrorDetails(
                                lastError = lastError,
                                explicitDetails = observedErrorDetails
                            )
                            if (rawBackupErrorDetails != null && !quotaState.isQuotaPaused) {
                                Spacer(modifier = Modifier.height(10.dp))
                                RawFirestoreErrorCard(
                                    details = rawBackupErrorDetails,
                                    projectId = activeProjectId,
                                    databaseId = FirestoreProvider.resolveDatabaseId(context),
                                    isBn = isBn,
                                    onClearError = onClearSyncError
                                )
                            }

                            if (defaultDbMigrationProgress.isMigrationPending ||
                                defaultDbMigrationProgress.isUploading ||
                                defaultDbMigrationProgress.isPreflightRunning ||
                                defaultDbMigrationProgress.isBillingRequired ||
                                (defaultDbMigrationProgress.isTabletDevice &&
                                    defaultDbMigrationProgress.totalRecords > 0 &&
                                    defaultDbMigrationProgress.remainingRecords > 0)
                            ) {
                                Spacer(modifier = Modifier.height(10.dp))
                                DefaultDbMigrationProgressCard(
                                    progress = defaultDbMigrationProgress,
                                    isBn = isBn,
                                    isBusy = isDirectionalSyncBusy,
                                    onStartOrResume = onResumeDefaultDbMigration?.let { resumeFn ->
                                        {
                                            resumeFn { res ->
                                                val msg = res.fold(
                                                    onSuccess = { it },
                                                    onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                                                )
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    onTestDefaultDbWriteRead = onTestDefaultDbWriteRead?.let { testFn ->
                                        {
                                            testFn { res ->
                                                val msg = res.fold(
                                                    onSuccess = { probe ->
                                                        if (isBn) {
                                                            "${probe.databaseId} এ ১টি রাইট ও ১টি রিড সফল হয়েছে"
                                                        } else {
                                                            "1 write & 1 read succeeded on ${probe.databaseId}"
                                                        }
                                                    },
                                                    onFailure = { it.message ?: if (isBn) "পরীক্ষা ব্যর্থ হয়েছে" else "Preflight test failed" }
                                                )
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    onExportFullLocalDatabaseToUri = onExportFullLocalDatabaseToUri?.let { exportFn ->
                                        { uri ->
                                            exportFn(uri) { res ->
                                                val msg = res.fold(
                                                    onSuccess = { summary ->
                                                        if (isBn) {
                                                            "সম্পূর্ণ লোকাল ডাটাবেজ সেভ হয়েছে: ${summary.tableCount}টি টেবিল, ${summary.totalRecords}টি রেকর্ড"
                                                        } else {
                                                            "Full local database saved: ${summary.totalRecords} records across ${summary.tableCount} tables"
                                                        }
                                                    },
                                                    onFailure = { it.message ?: if (isBn) "এক্সপোর্ট ব্যর্থ হয়েছে" else "Full local DB export failed" }
                                                )
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    onCheckTabletStatus = onCheckTabletMigrationStatus?.let { checkFn ->
                                        {
                                            checkFn { res ->
                                                val msg = res.fold(
                                                    onSuccess = { unlocked ->
                                                        if (unlocked) {
                                                            if (isBn) "ট্যাবলেট মাইগ্রেশন নিশ্চিত হয়েছে! ফোন আনলক হয়েছে।" else "Tablet migration confirmed! Phone unlocked safely."
                                                        } else {
                                                            if (isBn) "ট্যাবলেট ফ্ল্যাগ এখনো পাওয়া যায়নি। ট্যাবলেটে Sync Now চাপুন অথবা ফোন আনলক করুন।" else "Tablet completion flag not found yet. Tap Sync Now on tablet or Unlock Phone."
                                                        }
                                                    },
                                                    onFailure = { it.message ?: if (isBn) "স্ট্যাটাস যাচাই ব্যর্থ হয়েছে" else "Status check failed" }
                                                )
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    onUnlockPhoneAfterTabletMigration = onUnlockPhoneAfterTabletMigration?.let { unlockFn ->
                                        {
                                            unlockFn { res ->
                                                val msg = res.fold(
                                                    onSuccess = { it },
                                                    onFailure = { it.message ?: if (isBn) "ফোন আনলক ব্যর্থ হয়েছে" else "Unlock failed" }
                                                )
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    isExportingLocalDb = isExportingFullLocalDb,
                                    storeName = storeName
                                )
                            }

                            if (missingBillsReport.totalMissingCount > 0 ||
                                missingBillsReport.isCloudComparisonDone ||
                                !defaultDbMigrationProgress.isTabletDevice
                            ) {
                                Spacer(modifier = Modifier.height(10.dp))
                                MissingLocalBillsCard(
                                    report = missingBillsReport,
                                    isPhoneDownloadOnly = !defaultDbMigrationProgress.isTabletDevice &&
                                        defaultDbMigrationProgress.isMigrationPending,
                                    isChecking = isCheckingMissingBills,
                                    isUploading = isDirectionalSyncBusy,
                                    isBn = isBn,
                                    onCheckNow = onCheckMissingBills?.let { checkFn ->
                                        {
                                            checkFn { res ->
                                                val msg = res.fold(
                                                    onSuccess = { rep ->
                                                        if (rep.totalMissingCount == 0) {
                                                            if (isBn) "গতকাল ও আজকের সব বিল ক্লাউডের সাথে মিলেছে" else "All local bills match (default) cloud"
                                                        } else {
                                                            if (isBn) "${rep.totalMissingCount}টি বিল ক্লাউডে বাকি আছে" else "Found ${rep.totalMissingCount} local bill(s) missing from cloud"
                                                        }
                                                    },
                                                    onFailure = { it.message ?: if (isBn) "বিল যাচাই ব্যর্থ" else "Bill check failed" }
                                                )
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    onUploadVerified = onUploadMissingBills?.let { uploadFn ->
                                        { ids ->
                                            uploadFn(ids) { res ->
                                                val msg = res.fold(
                                                    onSuccess = { it },
                                                    onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                                                )
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Primary Sync Now Button
                            Button(
                                onClick = {
                                    if (quotaState.isQuotaPaused) {
                                        onRetryAfterQuotaError()
                                        onRecordActivity("Retried cloud sync after quota pause")
                                    } else {
                                        onSyncNow()
                                        onRecordActivity("Triggered manual cloud sync")
                                    }
                                },
                                enabled = syncStatus != SyncStatus.SYNCING && !isRefreshingFromCloud && !isDirectionalSyncBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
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
                                    text = if (isBn) "এখনই সিঙ্ক করুন" else "Sync Now",
                                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Direct Upload to Cloud & Pull from Cloud Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onForceUploadToCloud { res ->
                                            val msg = res.fold(
                                                onSuccess = { it },
                                                onFailure = { it.message ?: "Upload failed" }
                                            )
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    enabled = syncStatus != SyncStatus.SYNCING && !isRefreshingFromCloud && !isDirectionalSyncBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SettingsPalette.Navy.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_force_upload_button")
                                ) {
                                    if (isDirectionalSyncBusy) {
                                        CircularProgressIndicator(
                                            color = SettingsPalette.Navy,
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.CloudUpload,
                                            contentDescription = null,
                                            tint = SettingsPalette.Navy,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "ক্লাউডে আপলোড" else "Upload to Cloud",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.Navy,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        isRefreshingFromCloud = true
                                        onPullFromCloud { res ->
                                            isRefreshingFromCloud = false
                                            res.onSuccess { s ->
                                                val msg = if (isBn) {
                                                    "ক্লাউড থেকে লোড হয়েছে: ${s.products} পণ্য, ${s.batches} ব্যাচ, ${s.customers} গ্রাহক, ${s.suppliers} মহাজন, ${s.sales} বিল, ${s.ledgers} খাতা এন্ট্রি"
                                                } else {
                                                    "Pulled from cloud: ${s.products} products, ${s.batches} batches, ${s.customers} customers, ${s.suppliers} suppliers, ${s.sales} bills, ${s.ledgers} ledgers"
                                                }
                                                onRecordActivity(msg)
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: "Pull from cloud failed",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    },
                                    enabled = syncStatus != SyncStatus.SYNCING && !isRefreshingFromCloud && !isDirectionalSyncBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SettingsPalette.Blue.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SettingsPalette.BlueSoftBg),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("clear_phone_cache_pull_cloud_button")
                                ) {
                                    if (isRefreshingFromCloud) {
                                        CircularProgressIndicator(
                                            color = SettingsPalette.Blue,
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.CloudDownload,
                                            contentDescription = null,
                                            tint = SettingsPalette.Blue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "ক্লাউড থেকে আনুন" else "Pull from Cloud",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.Blue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    second = {
                        SettingsCardContainer(modifier = Modifier.testTag("cloud_account_card")) {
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

                            Spacer(modifier = Modifier.height(12.dp))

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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.CloudDone,
                                            contentDescription = null,
                                            tint = SettingsPalette.Green,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isBn) "গুগল সাইন-ইন সক্রিয়" else "Google Sign-In Active",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SettingsPalette.TextPrimary
                                        )
                                    }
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
                                                if (isBn) "ইমেইল + পাসওয়ার্ড: সক্রিয়" else "Email + Password: Active"
                                            } else {
                                                if (isBn) "ইমেইল + পাসওয়ার্ড: সেট নেই" else "Email + Password: Not Set"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPasswordLinked) SettingsPalette.Green else SettingsPalette.AmberText
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = { showChangePasswordDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = if (isTablet) 44.dp else 36.dp)
                                            .testTag("change_password_button")
                                    ) {
                                        Text(
                                            text = if (isPasswordLinked) {
                                                if (isBn) "পরিবর্তন" else "Change"
                                            } else {
                                                if (isBn) "সেট" else "Set"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showAdminPrivilegesDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("admin_privileges_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = SettingsPalette.TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "অ্যাডমিন ও পিন" else "Admin & PIN",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = { showAllUsersAuditDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SettingsPalette.Blue.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SettingsPalette.BlueSoftBg),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("all_app_users_audit_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Group,
                                        contentDescription = null,
                                        tint = SettingsPalette.Blue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "ইউজার অডিট" else "App Users",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.Blue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                )
            }

            // 2. One-Tap Cloud Snapshot Backup & One-Tap Local JSON Backup (0 Quota)
            item {
                AdaptiveTwoCardRow(
                    spacing = 14.dp,
                    first = {
                        SettingsCardContainer(modifier = Modifier.testTag("cloud_snapshot_backup_card")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SettingsLeadingBadge(
                                    icon = Icons.Default.CloudDone,
                                    bgColor = SettingsPalette.GreenSoftBg,
                                    iconTint = SettingsPalette.Green
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (isBn) "ওয়ান-ট্যাপ ক্লাউড স্ন্যাপশট ব্যাকআপ" else "One-Tap Cloud Snapshot Backup",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                    Text(
                                        text = if (isBn) "সব পণ্য, ব্যাচ, খাতা ও পুরনো বিলের পূর্ণাঙ্গ ক্লাউড ব্যাকআপ" else "Full store history compressed in kmvs-49221",
                                        fontSize = 12.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = if (isBn) {
                                    "এক ট্যাপে আপনার পুরো স্টোরের সব ডেটা (${products.size} পণ্য, ${customers.size} গ্রাহক, ${sales.size} বিল) ফায়ারবেস ক্লাউডে সংকুচিত স্ন্যাপশট হিসেবে সেভ বা রিস্টোর করুন।"
                                } else {
                                    "Save or restore your entire store history (${products.size} products, ${customers.size} customers, ${sales.size} bills) as a single compressed cloud snapshot using minimal quota."
                                },
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = SettingsPalette.TextSecondary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SettingsPalette.SubtleSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Schedule,
                                        contentDescription = null,
                                        tint = SettingsPalette.Green,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) {
                                            "সর্বশেষ ব্যাকআপ: ${StorePreferences.formatTimestamp(lastBackupTs)}"
                                        } else {
                                            "Last Backup: ${StorePreferences.formatTimestamp(lastBackupTs)}"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { saveDirectCloudSnapshot() },
                                    enabled = !isUploadingCloudSnapshot,
                                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("upload_cloud_snapshot_direct_button")
                                ) {
                                    if (isUploadingCloudSnapshot) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "ক্লাউড ব্যাকআপ" else "Save Snapshot",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = { openCloudSnapshotPicker() },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SettingsPalette.Navy.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("restore_cloud_snapshot_direct_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = null,
                                        tint = SettingsPalette.Navy,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "ক্লাউড রিস্টোর" else "Restore Snapshot",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.Navy,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    second = {
                        SettingsCardContainer(modifier = Modifier.testTag("google_drive_backup_card")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SettingsLeadingBadge(
                                    icon = Icons.Default.Folder,
                                    bgColor = SettingsPalette.AmberBg,
                                    iconTint = Color(0xFFD97706)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (isBn) "লোকাল JSON ব্যাকআপ (০ কোটা)" else "Local JSON Backup (0 Quota)",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                    Text(
                                        text = if (isBn) "ফোন ও ট্যাবলেটের মধ্যে ০ ফায়ারবেস কোটায় ডেটা স্থানান্তর" else "Instant full-store file transfer with 0 Firebase quota",
                                        fontSize = 12.sp,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = if (isBn) {
                                    "ফোন বা গুগল ড্রাইভে .json ফাইল হিসেবে সম্পূর্ণ স্টোর ব্যাকআপ সেভ করুন অথবা যেকোনো .json ব্যাকআপ ফাইল থেকে এক ট্যাপে রিস্টোর করুন।"
                                } else {
                                    "Export a complete .json backup file to device storage or Google Drive, or restore from any .json backup file with zero cloud reads or writes."
                                },
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = SettingsPalette.TextSecondary
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            if (onExportFullLocalDatabaseToUri != null) {
                                Button(
                                    onClick = {
                                        exportFullLocalDbLauncher.launch(
                                            com.example.util.FullLocalDatabaseExporter.suggestedFileName(storeName)
                                        )
                                    },
                                    enabled = !isExportingFullLocalDb,
                                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("export_full_local_db_settings_button")
                                ) {
                                    if (isExportingFullLocalDb) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    } else {
                                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = if (isExportingFullLocalDb) {
                                            if (isBn) "সম্পূর্ণ লোকাল ডাটাবেজ এক্সপোর্ট হচ্ছে..." else "Exporting Full Local Database..."
                                        } else {
                                            if (isBn) "সম্পূর্ণ লোকাল ডাটাবেজ এক্সপোর্ট করুন (৩০ টেবিল)" else "Export full local database (All 30 Tables)"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        exportJsonLauncher.launch("kmvs_backup_$dateFileStamp.json")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("export_json_backup_button")
                                ) {
                                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "JSON সেভ করুন" else "Export JSON",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        restoreJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color(0xFF9CA3AF)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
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
                                        text = if (isBn) "JSON রিস্টোর" else "Restore JSON",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        exportInventoryCsvLauncher.launch("inventory_$dateFileStamp.csv")
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stock CSV", fontSize = 11.sp)
                                }

                                OutlinedButton(
                                    onClick = {
                                        exportKhataCsvLauncher.launch("khata_dues_$dateFileStamp.csv")
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Khata CSV", fontSize = 11.sp)
                                }

                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val json = onBuildFullBackupJson()
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, "$storeName Backup ($dateFileStamp)")
                                                putExtra(Intent.EXTRA_TEXT, json)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Share Backup JSON"))
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isBn) "শেয়ার" else "Share", fontSize = 11.sp)
                                }
                            }

                            if (recoverableProductsCount > 0 || dismissedRecoveryCount > 0) {
                                Spacer(modifier = Modifier.height(8.dp))
                                val openDismissedOnly = recoverableProductsCount == 0 && dismissedRecoveryCount > 0
                                OutlinedButton(
                                    onClick = { onOpenRecoveryReview(openDismissedOnly) },
                                    enabled = !isRepairingProducts,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SettingsPalette.AmberBg),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("repair_restored_products_button")
                                ) {
                                    if (isRepairingProducts) {
                                        CircularProgressIndicator(
                                            color = SettingsPalette.AmberText,
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Sync,
                                            contentDescription = null,
                                            tint = SettingsPalette.AmberText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = when {
                                            openDismissedOnly && isBn ->
                                                "উপেক্ষিত পণ্য দেখুন ($dismissedRecoveryCount)"
                                            openDismissedOnly ->
                                                "Review Dismissed Products ($dismissedRecoveryCount)"
                                            isBn ->
                                                "পণ্য যাচাই ও মেরামত ($recoverableProductsCount)"
                                            else ->
                                                "Review & Fix Products ($recoverableProductsCount)"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.AmberText
                                    )
                                }
                            }
                        }
                    }
                )
            }

            // 3. Migration & Advanced Utilities Card (Compact single card for Transfer Wizard, Khata Backfill & Sign-In Diagnostics)
            item {
                val canTransferData = currentUser?.role == UserRole.ADMIN && isOwnerProfile
                SettingsCardContainer(modifier = Modifier.testTag("transfer_previous_data_card")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingsLeadingBadge(
                            icon = Icons.Default.SwapHoriz,
                            bgColor = SettingsPalette.BlueSoftBg,
                            iconTint = SettingsPalette.Blue
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "ডেটা মাইগ্রেশন ও অ্যাডভান্সড টুলস" else "Data Migration & Advanced Tools",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "পুরনো প্রজেক্ট ট্রান্সফার, পাবলিক খাতা ব্যাকফিল এবং সাইন-ইন যাচাই"
                                } else {
                                    "Transfer from previous project, backfill public Khata, or inspect Google Sign-In"
                                },
                                fontSize = 12.sp,
                                color = SettingsPalette.TextSecondary
                            )
                        }
                    }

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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showTransferWizardDialog = true },
                            enabled = canTransferData,
                            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("open_data_transfer_wizard_button")
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "ট্রান্সফার উইজার্ড" else "Transfer Wizard",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { showBackfillConfirmDialog = true },
                            enabled = !isBackfilling,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SettingsPalette.GoldButton.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("backfill_khata_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ReceiptLong,
                                contentDescription = null,
                                tint = SettingsPalette.GoldButton,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "খাতা ব্যাকফিল" else "Khata Backfill",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.GoldButton,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = { showDiagnosticsDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("view_sign_in_diagnostics_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ManageSearch,
                            contentDescription = null,
                            tint = SettingsPalette.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "সাইন-ইন সার্টিফিকেট (SHA-1) দেখুন" else "View Sign-In & SHA-1 Certificate Info",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                }
            }

            // 4. Danger Zone: Reset Store Data
            item {
                DangerZoneStoreResetCard(
                    isBn = isBn,
                    currentUser = currentUser,
                    isOwnerProfile = isOwnerProfile,
                    productsCount = products.size,
                    customersCount = customers.size,
                    suppliersCount = suppliers.size,
                    salesCount = sales.size,
                    expensesCount = expenses.size,
                    onlineOrdersCount = onlineOrdersCount,
                    isWipingStoreData = isWipingStoreData,
                    wipeProgressMessage = wipeProgressMessage,
                    onWipeAllStoreData = onWipeAllStoreData,
                    onWipeLocalDeviceOnly = onWipeLocalDeviceOnly,
                    onFailedPinAttempt = { msg -> onRecordActivity(msg) }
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
                        "এটি প্রতিটি গ্রাহকের public_ledger সাবকালেকশনে সমস্ত পূর্ববর্তী খাতা এন্ট্রি কপি করবে।"
                    } else {
                        "This copies historical customer ledger entries into each customer's public_ledger subcollection in safe batches."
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
                exportJsonLauncher.launch("kmvs_backup_$dateFileStamp.json")
            },
            onUploadCloudSnapshot = {
                saveDirectCloudSnapshot()
                showDriveBackupOptionsDialog = false
            },
            onShareSnapshot = {
                scope.launch {
                    val json = onBuildFullBackupJson()
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "$storeName Backup ($dateFileStamp)")
                        putExtra(Intent.EXTRA_TEXT, json)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Send Backup to Google Drive"))
                }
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
            title = { Text(if (isBn) "ব্যাকআপ রিস্টোর নিশ্চিত করুন" else "Confirm Full Store Restore") },
            text = {
                Text(
                    if (isBn) {
                        "${data.products.size}টি পণ্য, ${data.productBatches.size}টি স্টক ব্যাচ, ${data.customers.size}জন গ্রাহক, ${data.sales.size}টি বিল, ${data.purchases.size}টি পারচেজ এবং ${data.expenses.size}টি খরচ রিস্টোর করা হবে।"
                    } else {
                        "Restore ${data.products.size} products, ${data.productBatches.size} stock batches, ${data.customers.size} customers, ${data.sales.size} POS bills, ${data.purchases.size} purchases, and ${data.expenses.size} expenses into your store?"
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
                            if (isBn) "সম্পূর্ণ ব্যাকআপ সফলভাবে রিস্টোর হয়েছে!" else "Full store backup restored!",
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

    if (showTransferWizardDialog) {
        DataTransferWizardDialog(
            isBn = isBn,
            migrationState = migrationState,
            legacyConfig = legacyConfig,
            legacySignedInAccount = legacySignedInAccount,
            legacyServiceAccount = legacyServiceAccount,
            onUpdateLegacyConfig = onUpdateLegacyConfig,
            onLoadGoogleServicesJson = onLoadGoogleServicesJson,
            onLoadServiceAccountJson = onLoadServiceAccountJson,
            onClearServiceAccount = onClearServiceAccount,
            onSignInToLegacyFirebase = onSignInToLegacyFirebase,
            onFetchLegacyFirebasePreview = onFetchLegacyFirebasePreview,
            onLoadBackupJsonForTransfer = onLoadBackupJsonForTransfer,
            onExecuteTransfer = onExecuteTransfer,
            onFinishLocallyAndSyncLater = onFinishTransferLocally,
            onClearPreviewToIdle = onClearTransferPreview,
            onResetAndClose = {
                showTransferWizardDialog = false
                onResetTransferWizard()
            },
            onBuildSafetyBackupJson = onBuildFullBackupJson,
            onRecordActivity = onRecordActivity
        )
    }
}
