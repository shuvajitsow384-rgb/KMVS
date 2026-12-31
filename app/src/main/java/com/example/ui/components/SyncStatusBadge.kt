package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.firestore.FirestoreProvider
import com.example.data.repository.StoreRepository
import com.example.data.store.StoreInfoManager
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncLog
import com.example.data.sync.SyncStatus
import com.example.util.FullLocalDatabaseExporter
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.appColors
import com.example.util.FirestoreReadTelemetry
import com.example.util.FirestoreSyncErrorHelper
import com.example.util.RawSyncErrorDetails
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SyncStatusBadge(
    status: SyncStatus,
    pendingCount: Int,
    lastSyncTime: Long?,
    lastError: String?,
    logs: List<SyncLog>,
    onTriggerSync: () -> Unit,
    onClearError: () -> Unit,
    defaultDbMigrationProgress: StoreRepository.DefaultDbMigrationProgress? = null,
    onResumeDefaultDbMigration: (() -> Unit)? = null,
    onTestDefaultDbWriteRead: (() -> Unit)? = null,
    onExportFullLocalDatabaseToUri: ((Uri) -> Unit)? = null,
    isExportingLocalDb: Boolean = false,
    storeName: String = "",
    modifier: Modifier = Modifier
) {
    var showDetailsDialog by remember { mutableStateOf(false) }
    val isBn = LanguageState.currentLanguage == AppLanguage.BN

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val appColors = MaterialTheme.appColors

    // Pill container matching the screenshot style (pill with two dots / cloud)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = when (status) {
            SyncStatus.LIVE_ACTIVE -> appColors.lightGreenTint
            SyncStatus.SYNCING -> appColors.lightGoldTint
            SyncStatus.ERROR -> appColors.lightRedTint
            SyncStatus.OFFLINE -> appColors.elevatedSurface
        },
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            when (status) {
                SyncStatus.LIVE_ACTIVE -> appColors.successGreen.copy(alpha = 0.45f)
                SyncStatus.SYNCING -> appColors.warningAccent.copy(alpha = 0.5f)
                SyncStatus.ERROR -> appColors.dangerAccent.copy(alpha = 0.5f)
                SyncStatus.OFFLINE -> appColors.cardBorder
            }
        ),
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { showDetailsDialog = true }
            .testTag("sync_status_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status Dot
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .alpha(if (status == SyncStatus.SYNCING) pulseAlpha else 1f)
                    .background(
                        when (status) {
                            SyncStatus.LIVE_ACTIVE -> appColors.successGreen
                            SyncStatus.SYNCING -> appColors.warningAccent
                            SyncStatus.ERROR -> appColors.dangerAccent
                            SyncStatus.OFFLINE -> appColors.textMuted
                        }
                    )
            )

            Spacer(modifier = Modifier.width(6.dp))

            // Icon
            Icon(
                imageVector = when (status) {
                    SyncStatus.LIVE_ACTIVE -> Icons.Default.CloudDone
                    SyncStatus.SYNCING -> Icons.Default.CloudSync
                    SyncStatus.ERROR -> Icons.Default.ErrorOutline
                    SyncStatus.OFFLINE -> Icons.Default.CloudOff
                },
                contentDescription = "Sync status",
                tint = when (status) {
                    SyncStatus.LIVE_ACTIVE -> appColors.successGreen
                    SyncStatus.SYNCING -> appColors.warningAccent
                    SyncStatus.ERROR -> appColors.dangerAccent
                    SyncStatus.OFFLINE -> appColors.textMuted
                },
                modifier = Modifier.size(15.dp)
            )

            if (pendingCount > 0) {
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                    shape = CircleShape,
                    color = when (status) {
                        SyncStatus.ERROR -> Color(0xFFC62828)
                        else -> Color(0xFFE65100)
                    },
                    modifier = Modifier.size(16.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (pendingCount > 9) "9+" else pendingCount.toString(),
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showDetailsDialog) {
        SyncDetailsDialog(
            status = status,
            pendingCount = pendingCount,
            lastSyncTime = lastSyncTime,
            lastError = lastError,
            logs = logs,
            onDismiss = { showDetailsDialog = false },
            onTriggerSync = {
                onTriggerSync()
            },
            onClearError = onClearError,
            isBn = isBn,
            defaultDbMigrationProgress = defaultDbMigrationProgress,
            onResumeDefaultDbMigration = onResumeDefaultDbMigration,
            onTestDefaultDbWriteRead = onTestDefaultDbWriteRead,
            onExportFullLocalDatabaseToUri = onExportFullLocalDatabaseToUri,
            isExportingLocalDb = isExportingLocalDb,
            storeName = storeName
        )
    }
}

@Composable
fun SyncDetailsDialog(
    status: SyncStatus,
    pendingCount: Int,
    lastSyncTime: Long?,
    lastError: String?,
    logs: List<SyncLog>,
    onDismiss: () -> Unit,
    onTriggerSync: () -> Unit,
    onClearError: () -> Unit,
    isBn: Boolean,
    lastErrorDetails: RawSyncErrorDetails? = null,
    defaultDbMigrationProgress: StoreRepository.DefaultDbMigrationProgress? = null,
    onResumeDefaultDbMigration: (() -> Unit)? = null,
    onTestDefaultDbWriteRead: (() -> Unit)? = null,
    onExportFullLocalDatabaseToUri: ((Uri) -> Unit)? = null,
    isExportingLocalDb: Boolean = false,
    storeName: String = ""
) {
    val timeFormatted = lastSyncTime?.let {
        SimpleDateFormat("hh:mm:ss a, dd MMM", Locale.getDefault()).format(Date(it))
    } ?: if (isBn) "এখনও হয়নি" else "Not yet synced"
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        FirestoreReadTelemetry.init(context)
    }
    val telemetryState by FirestoreReadTelemetry.state.collectAsState()
    val observedErrorDetails by DataSyncManager.lastErrorDetails.collectAsState()
    val activeProjectId = remember {
        FirestoreProvider.getConnectedProjectId()
    }
    val activeDatabaseId = remember {
        FirestoreProvider.resolveDatabaseId(context)
    }
    val activeDatabaseLabel = remember(isBn, activeDatabaseId) {
        FirestoreProvider.formatDatabaseBadgeLabel(activeDatabaseId, isBn)
    }
    val resolvedErrorDetails = resolveRawSyncErrorDetails(
        lastError = lastError,
        explicitDetails = lastErrorDetails ?: observedErrorDetails
    )

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .testTag("sync_details_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Cloud,
                            contentDescription = null,
                            tint = MaterialTheme.appColors.successGreen,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "ক্লাউড সিঙ্ক স্থিতি" else "Cloud Sync Status",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বন্ধ" else "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val appColors = MaterialTheme.appColors
                val showMigrationCard = defaultDbMigrationProgress != null &&
                    (defaultDbMigrationProgress.isMigrationPending ||
                        defaultDbMigrationProgress.isUploading ||
                        defaultDbMigrationProgress.isPreflightRunning ||
                        defaultDbMigrationProgress.isBillingRequired ||
                        (defaultDbMigrationProgress.isTabletDevice &&
                            defaultDbMigrationProgress.totalRecords > 0 &&
                            defaultDbMigrationProgress.remainingRecords > 0))
                val isMigrationBillingBlocked = defaultDbMigrationProgress?.isBillingRequired == true
                val isMigrationUploading = defaultDbMigrationProgress?.isUploading == true ||
                    defaultDbMigrationProgress?.isPreflightRunning == true
                val isMigrationWaiting = showMigrationCard &&
                    !isMigrationBillingBlocked &&
                    !isMigrationUploading &&
                    (defaultDbMigrationProgress?.remainingRecords ?: 0) > 0
                val isTrulyLive = status == SyncStatus.LIVE_ACTIVE &&
                    !showMigrationCard &&
                    resolvedErrorDetails == null

                // Status Card (never shows green Live Active while migration/billing is incomplete)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when {
                        isMigrationBillingBlocked || status == SyncStatus.ERROR -> appColors.lightRedTint
                        isMigrationUploading || isMigrationWaiting || status == SyncStatus.SYNCING -> appColors.lightGoldTint
                        isTrulyLive -> appColors.lightGreenTint
                        else -> appColors.elevatedSurface
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when {
                                    isMigrationBillingBlocked || status == SyncStatus.ERROR -> Icons.Default.ErrorOutline
                                    isMigrationUploading || isMigrationWaiting -> Icons.Default.CloudUpload
                                    isTrulyLive -> Icons.Default.CloudDone
                                    status == SyncStatus.SYNCING -> Icons.Default.CloudSync
                                    else -> Icons.Default.CloudOff
                                },
                                contentDescription = null,
                                tint = when {
                                    isMigrationBillingBlocked || status == SyncStatus.ERROR -> appColors.dangerAccent
                                    isMigrationUploading -> appColors.navyPrimary
                                    isMigrationWaiting || status == SyncStatus.SYNCING -> appColors.warningAccent
                                    isTrulyLive -> appColors.successGreen
                                    else -> appColors.textMuted
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isMigrationBillingBlocked -> if (isBn) "বিলিং প্রয়োজন — আপলোড বন্ধ" else "Billing Required — Stopped"
                                    status == SyncStatus.ERROR -> if (isBn) "সিঙ্ক ত্রুটি ঘটেছে" else "Firestore Sync Error"
                                    isMigrationUploading -> if (isBn) {
                                        "(default) এ আপলোড হচ্ছে (${defaultDbMigrationProgress?.uploadedRecords ?: 0} / ${defaultDbMigrationProgress?.totalRecords ?: 0})"
                                    } else {
                                        "Uploading to (default) (${defaultDbMigrationProgress?.uploadedRecords ?: 0} / ${defaultDbMigrationProgress?.totalRecords ?: 0})"
                                    }
                                    isMigrationWaiting -> if (defaultDbMigrationProgress?.isTabletDevice == true) {
                                        if (isBn) {
                                            "(default) মাইগ্রেশন বাকি (${defaultDbMigrationProgress.uploadedRecords} / ${defaultDbMigrationProgress.totalRecords})"
                                        } else {
                                            "(default) Migration Pending (${defaultDbMigrationProgress.uploadedRecords} / ${defaultDbMigrationProgress.totalRecords})"
                                        }
                                    } else {
                                        if (isBn) "ট্যাবলেটের নিশ্চয়তার অপেক্ষায়" else "Waiting for Tablet Confirmation"
                                    }
                                    isTrulyLive -> if (isBn) "লাইভ ফায়ারবেস সিঙ্ক সক্রিয়" else "Live Firestore Sync Active"
                                    status == SyncStatus.SYNCING -> if (isBn) "সিঙ্ক চলছে..." else "Syncing In Progress..."
                                    else -> if (isBn) "অফলাইন মোড" else "Offline Mode"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = when {
                                    isMigrationBillingBlocked || status == SyncStatus.ERROR -> appColors.dangerAccent
                                    isMigrationUploading -> appColors.navyPrimary
                                    isMigrationWaiting || status == SyncStatus.SYNCING -> appColors.warningAccent
                                    isTrulyLive -> appColors.successGreen
                                    else -> appColors.textPrimary
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        DetailLine(
                            label = if (isBn) "অপেক্ষারত লোকাল পরিবর্তন" else "Pending Local Changes",
                            value = "$pendingCount ${if (isBn) "টি আইটেম" else "items"}"
                        )
                        DetailLine(
                            label = if (isBn) "সর্বশেষ সফল সিঙ্ক" else "Last Successful Sync",
                            value = timeFormatted
                        )
                        DetailLine(
                            label = if (isBn) "ফায়ারবেস প্রজেক্ট" else "Firebase Project",
                            value = "$activeProjectId • $activeDatabaseLabel"
                        )
                        DetailLine(
                            label = if (isBn) "সেশন রিডস" else "Reads (This Session)",
                            value = "${telemetryState.totalReadsSession} (L:${telemetryState.listenerReadsSession} G:${telemetryState.getDocumentReadsSession} Q:${telemetryState.queryGetReadsSession})"
                        )
                        DetailLine(
                            label = if (isBn) "আজকের রিডস" else "Reads Today",
                            value = "${telemetryState.totalReadsToday} (L:${telemetryState.listenerReadsToday} G:${telemetryState.getDocumentReadsToday} Q:${telemetryState.queryGetReadsToday})"
                        )
                        DetailLine(
                            label = "getDocument() Lookups",
                            value = "${telemetryState.getDocumentLookupsToday}"
                        )
                    }
                }

                if (telemetryState.isHighReadWarning) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            appColors.dangerAccent.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sync_high_read_warning_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = if (isBn) "অতিরিক্ত রিড সতর্কতা" else "High Firestore read warning",
                                tint = appColors.dangerAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) {
                                    "সতর্কতা: ৩০,০০০ রিড সীমা অতিক্রম করেছে (${telemetryState.totalReadsToday} আজ / ${telemetryState.totalReadsSession} সেশন)। লিসেনার রিস্টার্ট যাচাই করুন।"
                                } else {
                                    "High Read Warning: Exceeded 30,000 reads (${telemetryState.totalReadsSession} session • ${telemetryState.totalReadsToday} today). Check listener restarts below."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                var listenersExpanded by remember { mutableStateOf(false) }
                val sessionListeners = telemetryState.topListenersSession
                val displayListeners = if (sessionListeners.isNotEmpty()) {
                    sessionListeners
                } else {
                    telemetryState.topListenersToday
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.elevatedSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { listenersExpanded = !listenersExpanded }
                        .testTag("sync_details_listeners_accordion_toggle")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) {
                                "লিসেনার ও রিড ডায়াগনস্টিকস (${displayListeners.size} • ${telemetryState.totalReadsSession} রিডস)"
                            } else {
                                "Listener & Read Diagnostics (${displayListeners.size} active • ${telemetryState.totalReadsSession} reads)"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (listenersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (listenersExpanded) "Collapse listener diagnostics" else "Expand listener diagnostics",
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = listenersExpanded) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.elevatedSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .testTag("sync_details_top_listeners_card")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (isBn) "লিসেনার প্রতি রিডস (এই সেশন ও আজ)" else "Reads per Listener (Session & Today)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = appColors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (displayListeners.isEmpty()) {
                                Text(
                                    text = if (isBn) "কোনো লিসেনার রিড রেকর্ড হয়নি" else "No listener reads recorded yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = appColors.textSecondary
                                )
                            } else {
                                displayListeners.forEachIndexed { idx, stat ->
                                    DetailLine(
                                        label = "${idx + 1}. ${stat.listenerName}",
                                        value = "S:${stat.readsSession} (${stat.startsSession}x) • T:${stat.readsToday}"
                                    )
                                }
                            }
                            val latestRestart = telemetryState.latestRestart
                            if (latestRestart != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                DetailLine(
                                    label = if (isBn) "সর্বশেষ রিস্টার্ট" else "Last Restart",
                                    value = "${latestRestart.listenerName} (${latestRestart.reason.label})"
                                )
                            }
                        }
                    }
                }

                // (default) Database Migration Progress Card
                if (showMigrationCard && defaultDbMigrationProgress != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    DefaultDbMigrationProgressCard(
                        progress = defaultDbMigrationProgress,
                        isBn = isBn,
                        isBusy = defaultDbMigrationProgress.isUploading,
                        onStartOrResume = onResumeDefaultDbMigration,
                        onTestDefaultDbWriteRead = onTestDefaultDbWriteRead,
                        onExportFullLocalDatabaseToUri = onExportFullLocalDatabaseToUri,
                        isExportingLocalDb = isExportingLocalDb,
                        storeName = storeName
                    )
                }

                // Full Raw Firestore Error Card (never replaces PERMISSION_DENIED)
                if (resolvedErrorDetails != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    RawFirestoreErrorCard(
                        details = resolvedErrorDetails,
                        projectId = activeProjectId,
                        databaseId = activeDatabaseId,
                        isBn = isBn,
                        onClearError = onClearError
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Recent Sync Activity
                Text(
                    text = if (isBn) "সাম্প্রতিক কার্যকলাপ:" else "Recent Activity Log:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 140.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            text = if (isBn) "কোনো লগ নেই" else "No recent sync logs recorded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column {
                            logs.take(10).forEach { log ->
                                val logTime = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(log.timestamp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = logTime,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = log.message,
                                        fontSize = 11.sp,
                                        color = if (log.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Sync Now Action Button
                Button(
                    onClick = {
                        onTriggerSync()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dialog_sync_now_button")
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isBn) "এখনই সিঙ্ক করুন" else "Sync Now", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun resolveRawSyncErrorDetails(
    lastError: String?,
    explicitDetails: RawSyncErrorDetails?
): RawSyncErrorDetails? {
    val cleanError = lastError?.trim()?.takeIf {
        it.isNotEmpty() && !FirestoreSyncErrorHelper.isCancellationMessage(it)
    }
    if (explicitDetails != null && !FirestoreSyncErrorHelper.isCancellationMessage(explicitDetails.fullMessage)) {
        if (cleanError == null ||
            cleanError.contains(explicitDetails.fullMessage) ||
            explicitDetails.fullMessage.contains(cleanError) ||
            cleanError.startsWith(explicitDetails.errorCode)
        ) {
            return explicitDetails
        }
    }
    return cleanError?.let {
        FirestoreSyncErrorHelper.buildRawErrorDetails(
            error = null,
            fallbackMessage = it
        )
    }
}

@Composable
fun RawFirestoreErrorCard(
    details: RawSyncErrorDetails,
    projectId: String = "",
    databaseId: String = "",
    isBn: Boolean = false,
    onClearError: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var copiedJustNow by remember(details) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("raw_firestore_error_card")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = if (isBn) "ত্রুটি" else "Error",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "ফায়ারস্টোর ত্রুটি (সম্পূর্ণ তথ্য)" else "Raw Firestore Error",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }

                OutlinedButton(
                    onClick = {
                        val copyText = details.formatClipboardText(
                            projectId = projectId,
                            databaseId = databaseId
                        )
                        clipboardManager.setText(AnnotatedString(copyText))
                        copiedJustNow = true
                        Toast.makeText(
                            context,
                            if (isBn) "সম্পূর্ণ ত্রুটি কপি করা হয়েছে" else "Copied raw Firestore error",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("copy_sync_error_button")
                ) {
                    Icon(
                        imageVector = if (copiedJustNow) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = if (isBn) "ত্রুটি কপি করুন" else "Copy Firestore error",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (copiedJustNow) {
                            if (isBn) "কপি হয়েছে" else "Copied"
                        } else {
                            if (isBn) "কপি" else "Copy"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            RawErrorMetaLine(
                label = if (isBn) "এরর কোড:" else "Error Code:",
                value = details.errorCode.ifBlank { "UNKNOWN" },
                valueTag = "raw_error_code_text"
            )
            RawErrorMetaLine(
                label = if (isBn) "কালেকশন:" else "Collection:",
                value = details.collectionName.ifBlank { "unknown" },
                valueTag = "raw_error_collection_text"
            )
            RawErrorMetaLine(
                label = if (isBn) "সময়:" else "Time:",
                value = details.formattedTime(),
                valueTag = "raw_error_time_text"
            )
            if (details.operation.isNotBlank()) {
                RawErrorMetaLine(
                    label = if (isBn) "অপারেশন:" else "Operation:",
                    value = details.operation,
                    valueTag = "raw_error_operation_text"
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isBn) "সম্পূর্ণ বার্তা:" else "Complete Message:",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = details.fullMessage,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                            .testTag("raw_error_message_text")
                    )
                }
            }

            if (onClearError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onClearError,
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 48.dp)
                        .testTag("clear_sync_error_button")
                ) {
                    Text(if (isBn) "ত্রুটি মুছুন" else "Clear Error", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun RawErrorMetaLine(
    label: String,
    value: String,
    valueTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.82f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.testTag(valueTag)
        )
    }
}

@Composable
fun DefaultDbMigrationProgressCard(
    progress: StoreRepository.DefaultDbMigrationProgress,
    isBn: Boolean,
    isBusy: Boolean = false,
    onStartOrResume: (() -> Unit)? = null,
    onTestDefaultDbWriteRead: (() -> Unit)? = null,
    onExportFullLocalDatabaseToUri: ((Uri) -> Unit)? = null,
    onCheckTabletStatus: (() -> Unit)? = null,
    onUnlockPhoneAfterTabletMigration: (() -> Unit)? = null,
    isExportingLocalDb: Boolean = false,
    storeName: String = "",
    modifier: Modifier = Modifier
) {
    val shouldShow = progress.isMigrationPending ||
        progress.isUploading ||
        progress.isPreflightRunning ||
        progress.isBillingRequired ||
        (progress.isTabletDevice && progress.totalRecords > 0 && progress.remainingRecords > 0)
    if (!shouldShow) return

    val appColors = MaterialTheme.appColors
    val activeUploading = progress.isUploading || isBusy
    val activeTesting = progress.isPreflightRunning
    var showUnlockConfirmDialog by remember { mutableStateOf(false) }
    val resolvedStoreName = storeName.trim().ifBlank { StoreInfoManager.currentStoreName }
    val exportLocalDbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportFullLocalDatabaseToUri?.invoke(uri)
        }
    }

    val accentColor = when {
        progress.isBillingRequired -> appColors.dangerAccent
        progress.isPausedForQuota -> appColors.accentGold
        else -> appColors.navyPrimary
    }
    val containerColor = when {
        progress.isBillingRequired -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        progress.isPausedForQuota -> appColors.lightGoldTint
        else -> appColors.elevatedSurface
    }
    val pct = (progress.fraction * 100f).toInt().coerceIn(0, 100)

    if (showUnlockConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showUnlockConfirmDialog = false },
            title = {
                Text(
                    text = if (isBn) "এই ফোন আনলক করবেন?" else "Unlock This Phone?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "শুধুমাত্র স্টোরের ট্যাবলেটে সব রেকর্ডের (default) আপলোড শেষ হয়ে থাকলে নিশ্চিত করুন। PhoneOldRecordGuard চালু থাকবে, তাই এই ফোনের পুরোনো রেকর্ড আবার আপলোড হবে না।"
                    } else {
                        "Confirm only if your store tablet has finished uploading all records to (default). PhoneOldRecordGuard stays active so old pre-migration records on this phone will never re-upload."
                    },
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnlockConfirmDialog = false
                        onUnlockPhoneAfterTabletMigration?.invoke()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = appColors.navyPrimary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_unlock_phone_button")
                ) {
                    Text(if (isBn) "হ্যাঁ, ফোন আনলক করুন" else "Unlock Phone")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showUnlockConfirmDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("default_db_migration_progress_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (activeUploading || activeTesting || progress.isCheckingTabletFlag) {
                        CircularProgressIndicator(
                            color = accentColor,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (progress.isTabletDevice) Icons.Default.CloudUpload else Icons.Default.PhoneAndroid,
                            contentDescription = if (progress.isTabletDevice) {
                                if (isBn) "(default) ডাটাবেজ আপলোড" else "(default) database upload"
                            } else {
                                if (isBn) "ফোন ডিভাইস স্ট্যাটাস" else "Companion phone status"
                            },
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (progress.isTabletDevice) {
                            if (isBn) "(default) ডাটাবেজ মাইগ্রেশন" else "(default) Database Migration"
                        } else {
                            if (isBn) "কম্প্যানিয়ন ফোন সিঙ্ক লক" else "Companion Phone Sync Lock"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (progress.isTabletDevice) {
                    Text(
                        text = "$pct%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        modifier = Modifier.testTag("default_db_migration_percent_text")
                    )
                }
            }

            // Device role indicator badge (Tablet vs Phone)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (progress.isTabletDevice) {
                    appColors.lightGreenTint
                } else {
                    appColors.lightGoldTint
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("default_db_device_role_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (progress.isTabletDevice) Icons.Default.TabletAndroid else Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = if (progress.isTabletDevice) appColors.successGreen else appColors.accentGold,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (progress.isTabletDevice) {
                            if (isBn) "ট্যাবলেট (মাইগ্রেশন শুরু করার অনুমতিপ্রাপ্ত)" else "Tablet Device — Authorized to Start Migration"
                        } else {
                            if (isBn) "পুরোনো রেকর্ড গার্ড চালু আছে • নিরাপদ মোড" else "Old Record Guard Active • Safe Download-Only Mode"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (!progress.isTabletDevice) {
                Text(
                    text = if (isBn) {
                        "এই ফোন ট্যাবলেটের (default) মাইগ্রেশন নিশ্চয়তার অপেক্ষায় আছে। ট্যাবলেট সব ডেটা আপলোড শেষ করে থাকলে নিচে 'ট্যাবলেট স্ট্যাটাস যাচাই' চাপুন অথবা নিরাপদে ফোন আনলক করুন। পুরোনো রেকর্ড আবার আপলোড হবে না।"
                    } else {
                        "This phone is waiting for the store tablet's completion flag. If your tablet already finished uploading to (default), check status or unlock safely below. Old pre-migration records stay protected."
                    },
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!progress.tabletFlagStatusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tablet_flag_status_banner")
                    ) {
                        Text(
                            text = progress.tabletFlagStatusMessage,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                if (onCheckTabletStatus != null) {
                    OutlinedButton(
                        onClick = onCheckTabletStatus,
                        enabled = !progress.isCheckingTabletFlag && !activeUploading,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("check_tablet_migration_status_button")
                    ) {
                        if (progress.isCheckingTabletFlag) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "ট্যাবলেট স্ট্যাটাস যাচাই করুন" else "Check Tablet Status",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (onUnlockPhoneAfterTabletMigration != null) {
                    Button(
                        onClick = { showUnlockConfirmDialog = true },
                        enabled = !progress.isCheckingTabletFlag && !activeUploading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.navyPrimary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("unlock_phone_migration_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "ফোন আনলক করুন (ট্যাবলেট শেষ)" else "Unlock Phone (Tablet Done)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (onExportFullLocalDatabaseToUri != null) {
                    OutlinedButton(
                        onClick = {
                            exportLocalDbLauncher.launch(
                                FullLocalDatabaseExporter.suggestedFileName(resolvedStoreName)
                            )
                        },
                        enabled = !isExportingLocalDb && !activeUploading,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("export_full_local_db_migration_button")
                    ) {
                        if (isExportingLocalDb) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isExportingLocalDb) {
                                if (isBn) "এক্সপোর্ট হচ্ছে..." else "Exporting Local Database..."
                            } else {
                                if (isBn) "সম্পূর্ণ লোকাল ডাটাবেজ এক্সপোর্ট করুন" else "Export Full Local Database"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    color = accentColor,
                    trackColor = accentColor.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("default_db_migration_progress_bar")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) {
                            "আপলোড: ${progress.uploadedRecords} / ${progress.totalRecords}"
                        } else {
                            "Uploaded: ${progress.uploadedRecords} / ${progress.totalRecords}"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("default_db_migration_counts_text")
                    )
                    Text(
                        text = if (isBn) {
                            "বাকি: ${progress.remainingRecords}"
                        } else {
                            "Remaining: ${progress.remainingRecords}"
                        },
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 3-step visual workflow pills (tablet only)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("default_db_migration_step_pills"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MigrationWorkflowPill(
                        label = if (isBn) "১. এক্সপোর্ট" else "1. Export",
                        active = false,
                        completed = progress.isUserStarted || progress.preflightPassed,
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f)
                    )
                    MigrationWorkflowPill(
                        label = if (isBn) "২. ১W/১R টেস্ট" else "2. Test 1W/1R",
                        active = activeTesting,
                        completed = progress.preflightPassed,
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f)
                    )
                    MigrationWorkflowPill(
                        label = if (isBn) "৩. আপলোড" else "3. Upload",
                        active = activeUploading,
                        completed = progress.remainingRecords == 0 && progress.uploadedRecords > 0,
                        accentColor = accentColor,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!progress.isUserStarted) {
                    Text(
                        text = if (isBn) {
                            "স্বয়ংক্রিয় আপলোড বন্ধ আছে (০টি রেকর্ড মার্ক করা হয়েছে)। আগে সম্পূর্ণ লোকাল ডাটাবেজ এক্সপোর্ট করুন, ১টি রাইট ও রিড পরীক্ষা করুন, তারপর Start চাপুন।"
                        } else {
                            "Auto-upload is OFF (0 records marked yet). Export full local database first, run 1 write & 1 read test, then press Start."
                        },
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (progress.currentStageLabel.isNotBlank()) {
                    Text(
                        text = progress.currentStageLabel,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 1-write & 1-read preflight / billing gate status banner
                if (progress.isBillingRequired || progress.preflightTested || !progress.preflightMessage.isNullOrBlank()) {
                    val preflightBg = when {
                        progress.isBillingRequired || (progress.preflightTested && !progress.preflightPassed) ->
                            MaterialTheme.colorScheme.errorContainer
                        progress.preflightPassed -> appColors.lightGreenTint
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val preflightTextColor = when {
                        progress.isBillingRequired || (progress.preflightTested && !progress.preflightPassed) ->
                            MaterialTheme.colorScheme.onErrorContainer
                        progress.preflightPassed -> appColors.successGreen
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = preflightBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("default_db_preflight_status_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = when {
                                    progress.isBillingRequired -> if (isBn) {
                                        "বন্ধ করা হয়েছে — (default) বিলিং চাইছে"
                                    } else {
                                        "STOPPED — Billing Required on (default)"
                                    }
                                    progress.preflightPassed -> if (isBn) {
                                        "১টি রাইট ও ১টি রিড পরীক্ষা সফল"
                                    } else {
                                        "1 Write & 1 Read Test Passed"
                                    }
                                    else -> if (isBn) {
                                        "পরীক্ষা ব্যর্থ — মাইগ্রেশন বন্ধ আছে"
                                    } else {
                                        "Write/Read Test Failed — Stopped"
                                    }
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = preflightTextColor
                            )
                            if (!progress.preflightMessage.isNullOrBlank()) {
                                Text(
                                    text = progress.preflightMessage,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = preflightTextColor
                                )
                            }
                        }
                    }
                }

                if (progress.isPausedForQuota) {
                    Text(
                        text = if (isBn) {
                            "ক্লাউড সার্ভার কোটা/রেট সীমা পূর্ণ হওয়ায় নিরাপত্তার জন্য আপলোড থেমে আছে। আপনার লোকাল ডেটা সুরক্ষিত আছে — রিসেটের পর এখান থেকে আবার শুরু করুন।"
                        } else {
                            "Paused safely by cloud server quota or rate limit. All local records stay safe — resume after reset."
                        },
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = appColors.accentGold,
                        fontWeight = FontWeight.Medium
                    )
                } else if (!progress.lastError.isNullOrBlank() && progress.lastError != progress.preflightMessage) {
                    Text(
                        text = progress.lastError,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = appColors.dangerAccent
                    )
                }

                // Action 1: Export full local database outside app
                if (onExportFullLocalDatabaseToUri != null) {
                    OutlinedButton(
                        onClick = {
                            exportLocalDbLauncher.launch(
                                FullLocalDatabaseExporter.suggestedFileName(resolvedStoreName)
                            )
                        },
                        enabled = !isExportingLocalDb && !activeUploading,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("export_full_local_db_migration_button")
                    ) {
                        if (isExportingLocalDb) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isExportingLocalDb) {
                                if (isBn) "এক্সপোর্ট হচ্ছে..." else "Exporting Local Database..."
                            } else {
                                if (isBn) "সম্পূর্ণ লোকাল ডাটাবেজ এক্সপোর্ট করুন" else "Export Full Local Database"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Action 2: Tablet-only 1 write & 1 read test on (default)
                if (onTestDefaultDbWriteRead != null) {
                    OutlinedButton(
                        onClick = onTestDefaultDbWriteRead,
                        enabled = !activeUploading && !activeTesting,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("test_default_db_write_read_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Science,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (activeTesting) {
                                if (isBn) "(default) পরীক্ষা হচ্ছে..." else "Testing (default) Write & Read..."
                            } else {
                                if (isBn) "(default) এ ১টি রাইট ও রিড পরীক্ষা" else "Test (default) Write & Read"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Action 3: Tablet-only manual Start / Resume button
                if (onStartOrResume != null) {
                    Button(
                        onClick = onStartOrResume,
                        enabled = !activeUploading && !activeTesting && !progress.isPausedForQuota && !progress.isBillingRequired,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("resume_default_db_migration_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                progress.isBillingRequired -> if (isBn) "বিলিং সমস্যার কারণে বন্ধ" else "Stopped (Billing Required)"
                                activeUploading -> if (isBn) "আপলোড হচ্ছে..." else "Uploading..."
                                activeTesting -> if (isBn) "প্রি-ফ্লাইট পরীক্ষা চলছে..." else "Running Preflight Test..."
                                progress.isUserStarted && progress.uploadedRecords > 0 -> if (isBn) "আপলোড চালিয়ে যান" else "Resume Upload"
                                else -> if (isBn) "(default) এ আপলোড শুরু করুন" else "Start Upload to (default)"
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MigrationWorkflowPill(
    label: String,
    active: Boolean,
    completed: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val bgColor = when {
        completed -> appColors.lightGreenTint
        active -> accentColor.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        completed -> appColors.successGreen.copy(alpha = 0.45f)
        active -> accentColor.copy(alpha = 0.5f)
        else -> appColors.cardBorder
    }
    val textColor = when {
        completed -> appColors.successGreen
        active -> accentColor
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.appColors.textSecondary)
        Text(text = value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.appColors.textPrimary)
    }
}
