package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthUser
import com.example.data.firestore.FirestoreProvider
import com.example.data.repository.StoreRepository
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncStatus
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.CloudDiagnosticGuidanceKind
import com.example.util.CloudDiagnosticsEvaluator
import com.example.util.CloudDiagnosticsUiState
import com.example.util.FirestoreReadTelemetry
import com.example.util.FirestoreSyncErrorHelper
import com.example.util.QuotaCircuitBreaker
import com.example.util.QuotaResetCalculator
import com.example.util.RawSyncErrorDetails
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OfflineLocalModeDialog(
    syncStatus: SyncStatus,
    currentUser: AuthUser?,
    lastSyncTimestamp: Long,
    onSyncNow: () -> Unit,
    onDismissRequest: () -> Unit,
    lastError: String? = null,
    lastErrorDetails: RawSyncErrorDetails? = null,
    diagnosticsState: CloudDiagnosticsUiState = CloudDiagnosticsUiState.Idle,
    onVerifyCloud: (() -> Unit)? = null,
    onResumeFromQuotaPause: (() -> Unit)? = null,
    onOpenJsonTransfer: (() -> Unit)? = null,
    onForceUploadToCloud: (() -> Unit)? = null,
    onPullFromCloud: (() -> Unit)? = null,
    isDirectionalSyncBusy: Boolean = false,
    defaultDbMigrationProgress: StoreRepository.DefaultDbMigrationProgress? = null,
    onResumeDefaultDbMigration: (() -> Unit)? = null,
    onTestDefaultDbWriteRead: (() -> Unit)? = null,
    onExportFullLocalDatabaseToUri: ((android.net.Uri) -> Unit)? = null,
    onCheckTabletStatus: (() -> Unit)? = null,
    onUnlockPhoneAfterTabletMigration: (() -> Unit)? = null,
    isExportingLocalDb: Boolean = false,
    storeName: String = ""
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    val observedError by DataSyncManager.lastError.collectAsState()
    val observedErrorDetails by DataSyncManager.lastErrorDetails.collectAsState()
    val quotaState by QuotaCircuitBreaker.state.collectAsState()
    val telemetryState by FirestoreReadTelemetry.state.collectAsState()
    val rawError = lastError ?: observedError
    val resolvedRawErrorDetails = resolveRawSyncErrorDetails(
        lastError = rawError,
        explicitDetails = lastErrorDetails ?: observedErrorDetails
    )
    val classifiedError = rawError?.takeIf { it.isNotBlank() }?.let {
        FirestoreSyncErrorHelper.classifyMessage(it)
    }?.takeUnless { it.isCancellation }
    val formattedError = classifiedError?.message(isBn)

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
        (defaultDbMigrationProgress?.isMigrationPending == true ||
            (defaultDbMigrationProgress?.remainingRecords ?: 0) > 0)

    val isQuotaPaused = quotaState.isQuotaPaused ||
        (diagnosticsState is CloudDiagnosticsUiState.Loaded && diagnosticsState.diagnostics.isQuotaPaused)
    val isError = isMigrationBillingBlocked ||
        isQuotaPaused ||
        syncStatus == SyncStatus.ERROR ||
        resolvedRawErrorDetails != null ||
        !formattedError.isNullOrBlank()
    val isOnline = syncStatus == SyncStatus.LIVE_ACTIVE &&
        !isQuotaPaused &&
        !showMigrationCard &&
        !isError
    val dateFormat = remember { SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()) }
    val lastSyncFormatted = if (lastSyncTimestamp > 0) dateFormat.format(Date(lastSyncTimestamp)) else if (isBn) "কখনো নয়" else "Never"

    val context = LocalContext.current
    val activeProjectId = remember(diagnosticsState) {
        when (diagnosticsState) {
            is CloudDiagnosticsUiState.Loaded -> diagnosticsState.diagnostics.projectId
            is CloudDiagnosticsUiState.Error -> diagnosticsState.projectId
            else -> FirestoreProvider.getConnectedProjectId()
        }
    }
    val activeDatabaseId = remember(diagnosticsState) {
        when (diagnosticsState) {
            is CloudDiagnosticsUiState.Loaded -> diagnosticsState.diagnostics.databaseId
            else -> FirestoreProvider.resolveDatabaseId(context)
        }
    }
    val activeDatabaseLabel = remember(isBn, activeDatabaseId) {
        FirestoreProvider.formatDatabaseBadgeLabel(activeDatabaseId, isBn)
    }

    LaunchedEffect(Unit) {
        QuotaCircuitBreaker.init(context)
        FirestoreReadTelemetry.init(context)
    }

    val tabletWidth = isTabletWidth()
    var diagnosticsExpanded by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = if (tabletWidth) {
                    Modifier
                        .fillMaxWidth(0.95f)
                        .widthIn(max = 920.dp)
                        .heightIn(max = 760.dp)
                        .padding(vertical = 16.dp)
                } else {
                    Modifier
                        .adaptiveDialogSurface(compactFillFraction = 0.94f)
                        .padding(vertical = 16.dp)
                },
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val heroTint = when {
                        isMigrationBillingBlocked -> appColors.dangerAccent
                        isQuotaPaused -> appColors.accentGold
                        isError -> appColors.dangerAccent
                        isMigrationUploading -> appColors.navyPrimary
                        isMigrationWaiting -> appColors.accentGold
                        isOnline -> appColors.successGreen
                        else -> appColors.accentGold
                    }
                    val heroBgTint = when {
                        isMigrationBillingBlocked -> appColors.dangerAccent.copy(alpha = 0.14f)
                        isQuotaPaused -> appColors.lightGoldTint
                        isError -> appColors.dangerAccent.copy(alpha = 0.14f)
                        isMigrationUploading -> appColors.navyPrimary.copy(alpha = 0.12f)
                        isMigrationWaiting -> appColors.lightGoldTint
                        isOnline -> appColors.lightGreenTint
                        else -> appColors.lightGoldTint
                    }
                    val heroIcon = when {
                        isMigrationBillingBlocked -> Icons.Default.ErrorOutline
                        isOnline -> Icons.Default.CloudDone
                        isMigrationUploading || isMigrationWaiting -> Icons.Default.CloudUpload
                        else -> Icons.Default.CloudOff
                    }
                    val heroTitle = when {
                        isMigrationBillingBlocked -> if (isBn) "বিলিং প্রয়োজন — আপলোড বন্ধ" else "Billing Required — Stopped"
                        isQuotaPaused -> if (isBn) "সার্ভার কোটা বিরতি — অফলাইন বিলিং সক্রিয়" else "Server Quota Pause — Offline Billing Active"
                        isError -> if (isBn) "ফায়ারস্টোর সিঙ্ক ত্রুটি" else "Firestore Sync Error"
                        isMigrationUploading -> if (isBn) {
                            "(default) এ আপলোড হচ্ছে (${defaultDbMigrationProgress?.uploadedRecords ?: 0} / ${defaultDbMigrationProgress?.totalRecords ?: 0})"
                        } else {
                            "Uploading to (default) (${defaultDbMigrationProgress?.uploadedRecords ?: 0} / ${defaultDbMigrationProgress?.totalRecords ?: 0})"
                        }
                        isMigrationWaiting -> if (defaultDbMigrationProgress?.isTabletDevice == true) {
                            if (isBn) {
                                "(default) মাইগ্রেশন বাকি (${defaultDbMigrationProgress.uploadedRecords} / ${defaultDbMigrationProgress.totalRecords})"
                            } else {
                                "(default) Migration Pending (${defaultDbMigrationProgress.uploadedRecords} / ${defaultDbMigrationProgress.totalRecords} — Action Required)"
                            }
                        } else {
                            if (isBn) "ট্যাবলেটের নিশ্চয়তার অপেক্ষায়" else "Waiting for Tablet Confirmation"
                        }
                        syncStatus == SyncStatus.SYNCING -> if (isBn) "ক্লাউড সিঙ্ক হচ্ছে..." else "Syncing with Cloud..."
                        isOnline -> if (isBn) "লাইভ ক্লাউড সিঙ্ক সক্রিয়" else "Live Cloud Sync Active"
                        else -> if (isBn) "অফলাইন / লোকাল মোড" else "Offline / Local Mode"
                    }
                    val heroSubtitle = when {
                        isMigrationBillingBlocked -> defaultDbMigrationProgress?.preflightMessage
                            ?: if (isBn) "(default) ডাটাবেজে বিলিং চালু করতে বলা হচ্ছে। সব লোকাল ডেটা সুরক্ষিত আছে।" else "Cloud (default) requested billing. Upload stopped safely; all local data is intact."
                        isQuotaPaused && !formattedError.isNullOrBlank() -> formattedError
                        isError -> if (isBn) {
                            "ফায়ারস্টোর সিঙ্ক ত্রুটি হয়েছে। নিচে সম্পূর্ণ তথ্য ও কপি বাটন দেখুন।"
                        } else {
                            "Firestore sync error occurred. Full raw details and Copy button are shown below."
                        }
                        isMigrationUploading -> defaultDbMigrationProgress?.currentStageLabel?.takeIf { it.isNotBlank() }
                            ?: if (isBn) "Spark সীমার মধ্যে নিরাপদ ব্যাচে আপলোড চলছে..." else "Uploading safely in paced Spark batches..."
                        isMigrationWaiting -> if (defaultDbMigrationProgress?.isTabletDevice == true) {
                            if (isBn) {
                                "লোকাল ডাটাবেজে সব রেকর্ড নিরাপদ আছে। প্রথমে এক্সপোর্ট ও ১-রাইট/১-রিড পরীক্ষা করে Start চাপুন।"
                            } else {
                                "All local records are safe. Export backup, run 1-write/1-read test, then press Start to upload."
                            }
                        } else {
                            if (isBn) {
                                "ট্যাবলেট ইতিমধ্যে (default) আপলোড শেষ করলে নিচে 'ট্যাবলেট স্ট্যাটাস যাচাই' চাপুন অথবা নিরাপদে ফোন আনলক করুন।"
                            } else {
                                "If your tablet already finished uploading to (default), check status or unlock below. Old data on this phone stays protected."
                            }
                        }
                        isOnline -> if (isBn) {
                            "পণ্য, স্টক, গ্রাহক ও সাম্প্রতিক বিল স্বয়ংক্রিয়ভাবে ক্লাউডে সিঙ্ক হচ্ছে।"
                        } else {
                            "Products, stock batches, customers, and recent POS bills sync automatically."
                        }
                        else -> if (isBn) {
                            "ফোনের লোকাল ডাটাবেজ থেকে কাজ চলছে। ইন্টারনেট পেলে স্বয়ংক্রিয়ভাবে সিঙ্ক হবে।"
                        } else {
                            "Working from local phone storage. Changes sync automatically when connected."
                        }
                    }

                    // Unified Non-Contradictory Status Hero
                    if (tabletWidth) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = heroBgTint,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = heroIcon,
                                        contentDescription = if (isOnline) "Cloud connected" else "Cloud sync status",
                                        tint = heroTint,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = heroTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = heroTint
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = heroSubtitle,
                                    fontSize = adaptiveBodySize(12.5.sp),
                                    color = if (isError && !isQuotaPaused) appColors.dangerAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = heroBgTint,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = heroIcon,
                                    contentDescription = if (isOnline) "Cloud connected" else "Cloud sync status",
                                    tint = heroTint,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = heroTitle,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center,
                            color = heroTint
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = heroSubtitle,
                            fontSize = adaptiveBodySize(12.5.sp),
                            textAlign = TextAlign.Center,
                            color = if (isError && !isQuotaPaused) appColors.dangerAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    val migrationAndControlsBlock: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!isQuotaPaused && resolvedRawErrorDetails != null) {
                                RawFirestoreErrorCard(
                                    details = resolvedRawErrorDetails,
                                    projectId = activeProjectId,
                                    databaseId = activeDatabaseId,
                                    isBn = isBn,
                                    onClearError = { DataSyncManager.clearError() }
                                )
                            }

                            if (showMigrationCard && defaultDbMigrationProgress != null) {
                                DefaultDbMigrationProgressCard(
                                    progress = defaultDbMigrationProgress,
                                    isBn = isBn,
                                    isBusy = isDirectionalSyncBusy,
                                    onStartOrResume = onResumeDefaultDbMigration,
                                    onTestDefaultDbWriteRead = onTestDefaultDbWriteRead,
                                    onExportFullLocalDatabaseToUri = onExportFullLocalDatabaseToUri,
                                    onCheckTabletStatus = onCheckTabletStatus,
                                    onUnlockPhoneAfterTabletMigration = onUnlockPhoneAfterTabletMigration,
                                    isExportingLocalDb = isExportingLocalDb,
                                    storeName = storeName
                                )
                            }

                            // Hide duplicate "Upload to Cloud" button when migration card owns Start/Upload
                            val showForceUpload = onForceUploadToCloud != null && !showMigrationCard
                            if (showForceUpload || onPullFromCloud != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (showForceUpload && onForceUploadToCloud != null) {
                                        Button(
                                            onClick = { onForceUploadToCloud() },
                                            enabled = !isDirectionalSyncBusy && syncStatus != SyncStatus.SYNCING,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = appColors.navyPrimary,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("cloud_force_upload_button")
                                        ) {
                                            if (isDirectionalSyncBusy) {
                                                CircularProgressIndicator(
                                                    color = Color.White,
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.CloudUpload,
                                                    contentDescription = "Upload to Cloud",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isBn) "ক্লাউডে আপলোড" else "Upload to Cloud",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (onPullFromCloud != null) {
                                        OutlinedButton(
                                            onClick = { onPullFromCloud() },
                                            enabled = !isDirectionalSyncBusy && syncStatus != SyncStatus.SYNCING,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, appColors.navyPrimary.copy(alpha = 0.55f)),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("cloud_pull_from_cloud_button")
                                        ) {
                                            if (isDirectionalSyncBusy) {
                                                CircularProgressIndicator(
                                                    color = appColors.navyPrimary,
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.CloudDownload,
                                                    contentDescription = "Pull from Cloud",
                                                    tint = appColors.navyPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isBn) "ক্লাউড থেকে আনুন" else "Pull from Cloud",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.navyPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            if (isQuotaPaused) {
                                val countdown = remember(quotaState.pausedUntilMillis) {
                                    QuotaResetCalculator.computeNextReset()
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = appColors.lightGoldTint,
                                    border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("quota_paused_json_guide_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) {
                                                "রিসেট হতে বাকি ${countdown.formattedHms} (${countdown.localResetTimeFormatted})"
                                            } else {
                                                "Server quota resets in ${countdown.formattedHms} (${countdown.localResetTimeFormatted})"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.accentGold
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "০ কোটায় সব পণ্য ও পুরনো বিল অন্য ডিভাইসে নিতে নিচের Backup JSON (.json) বাটন ব্যবহার করুন।"
                                            } else {
                                                "To move all products and historical bills between devices right now with 0 quota, use Local JSON Backup (.json)."
                                            },
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (onOpenJsonTransfer != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    onDismissRequest()
                                                    onOpenJsonTransfer()
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("quota_open_json_transfer_button")
                                            ) {
                                                Text(
                                                    text = if (isBn) "লোকাল JSON ব্যাকআপ খুলুন (০ কোটা)" else "Open Local JSON Backup (0 Quota)",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (!quotaState.lastChunkSummary.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = appColors.lightGoldTint,
                                    border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("quota_chunk_summary_banner")
                                ) {
                                    Text(
                                        text = quotaState.lastChunkSummary.orEmpty(),
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    val telemetryAndComparisonBlock: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) "ফায়ারবেস প্রজেক্ট:" else "Firebase Project:",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "$activeProjectId • $activeDatabaseLabel",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("cloud_project_id_value")
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) "অ্যাকাউন্ট:" else "Signed-In Account:",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = currentUser?.email ?: (if (isBn) "লগইন নেই" else "Not signed in"),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) "সর্বশেষ সিঙ্ক:" else "Last Synced:",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = lastSyncFormatted,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) "আজকের সিঙ্ক রাইটস:" else "Today's Sync Writes:",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${quotaState.dailyBackgroundWritesUsed} • ${if (isBn) "ব্যাচ পেসড" else "Batch paced"}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.navyPrimary,
                                            modifier = Modifier.testTag("quota_daily_budget_text")
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) "সেশন রিডস:" else "Session Reads:",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${telemetryState.totalReadsSession} (L:${telemetryState.listenerReadsSession} • G:${telemetryState.getDocumentReadsSession} • Q:${telemetryState.queryGetReadsSession})",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("dialog_reads_session_text")
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) "আজকের রিডস:" else "Firestore Reads Today:",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${telemetryState.totalReadsToday} (L:${telemetryState.listenerReadsToday} • G:${telemetryState.getDocumentReadsToday} • Q:${telemetryState.queryGetReadsToday})",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("dialog_reads_today_text")
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "getDocument() Lookups:",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${telemetryState.getDocumentLookupsToday}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("dialog_get_doc_lookups_text")
                                        )
                                    }
                                }
                            }

                            if (telemetryState.isHighReadWarning) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = appColors.lightRedTint,
                                    border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dialog_high_read_warning_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = if (isBn) "অতিরিক্ত রিড সতর্কতা" else "High read warning",
                                            tint = appColors.dangerAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isBn) {
                                                "সতর্কতা: ৩০,০০০ রিড অতিক্রম করেছে (${telemetryState.totalReadsSession} সেশন • ${telemetryState.totalReadsToday} আজ)।"
                                            } else {
                                                "High Read Warning: Exceeded 30,000 reads (${telemetryState.totalReadsSession} session • ${telemetryState.totalReadsToday} today). Check listener restarts."
                                            },
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.dangerAccent,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }

                            if (onVerifyCloud != null || diagnosticsState !is CloudDiagnosticsUiState.Idle) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (isBn) "ক্লাউড বনাম এই ডিভাইস" else "Cloud vs. This Device",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (onVerifyCloud != null) {
                                                TextButton(
                                                    onClick = onVerifyCloud,
                                                    enabled = diagnosticsState !is CloudDiagnosticsUiState.Checking,
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("verify_cloud_counts_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Refresh,
                                                        contentDescription = "Check Cloud counts",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = if (isBn) "সংখ্যা যাচাই" else "Check Counts",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }

                                        when (diagnosticsState) {
                                            is CloudDiagnosticsUiState.Idle -> {
                                                Text(
                                                    text = if (isBn) {
                                                        "ক্লাউড ও ফোনের রেকর্ডের সংখ্যা তুলনা করতে 'সংখ্যা যাচাই' ট্যাপ করুন।"
                                                    } else {
                                                        "Tap 'Check Counts' to compare live cloud and phone item counts."
                                                    },
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            is CloudDiagnosticsUiState.Checking -> {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Text(
                                                        text = if (isBn) "ক্লাউড সংখ্যা যাচাই হচ্ছে..." else "Checking cloud counts...",
                                                        fontSize = 12.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            is CloudDiagnosticsUiState.Error -> {
                                                val diagDetails = FirestoreSyncErrorHelper.buildRawErrorDetails(
                                                    error = null,
                                                    fallbackMessage = diagnosticsState.message,
                                                    operation = "cloud_diagnostics"
                                                )
                                                RawFirestoreErrorCard(
                                                    details = diagDetails,
                                                    projectId = diagnosticsState.projectId,
                                                    databaseId = activeDatabaseId,
                                                    isBn = isBn
                                                )
                                            }

                                            is CloudDiagnosticsUiState.Loaded -> {
                                                val diag = diagnosticsState.diagnostics
                                                val guidance = CloudDiagnosticsEvaluator.evaluate(diag)
                                                val guidanceColor = when (guidance.kind) {
                                                    CloudDiagnosticGuidanceKind.CLOUD_AND_LOCAL_IN_SYNC -> appColors.successGreen
                                                    CloudDiagnosticGuidanceKind.CLOUD_HAS_ITEMS_READY_TO_PULL -> appColors.navyPrimary
                                                    CloudDiagnosticGuidanceKind.CLOUD_EMPTY_NEEDS_RESTORE,
                                                    CloudDiagnosticGuidanceKind.LOCAL_AWAITING_UPLOAD,
                                                    CloudDiagnosticGuidanceKind.BOTH_SIDES_DIFFER,
                                                    CloudDiagnosticGuidanceKind.CLOUD_QUOTA_PAUSED -> appColors.accentGold
                                                    CloudDiagnosticGuidanceKind.CLOUD_UNREACHABLE -> appColors.dangerAccent
                                                }

                                                if (diag.isCloudReachable) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        CountComparisonChip(
                                                            label = if (isBn) "পণ্য" else "Products",
                                                            cloudCount = diag.cloudProducts,
                                                            localCount = diag.localProducts,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        CountComparisonChip(
                                                            label = if (isBn) "ব্যাচ" else "Batches",
                                                            cloudCount = diag.cloudBatches,
                                                            localCount = diag.localBatches,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        CountComparisonChip(
                                                            label = if (isBn) "গ্রাহক" else "Customers",
                                                            cloudCount = diag.cloudCustomers,
                                                            localCount = diag.localCustomers,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        CountComparisonChip(
                                                            label = if (isBn) "POS বিল" else "POS Bills",
                                                            cloudCount = diag.cloudSales,
                                                            localCount = diag.localSales,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                } else {
                                                    Text(
                                                        text = if (isBn) {
                                                            "এই ফোনে আছে: ${diag.localProducts} পণ্য • ${diag.localBatches} ব্যাচ • ${diag.localCustomers} গ্রাহক • ${diag.localSales} POS বিল"
                                                        } else {
                                                            "On this device: ${diag.localProducts} Products • ${diag.localBatches} Batches • ${diag.localCustomers} Customers • ${diag.localSales} POS Bills"
                                                        },
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }

                                                if (!diag.isCloudReachable && !isQuotaPaused) {
                                                    val rawDiagErr = diag.rawServerError?.takeIf { it.isNotBlank() }
                                                        ?: diag.errorMessage.orEmpty()
                                                    val opCol = diag.failingOperation
                                                        ?.substringBefore('.')
                                                        ?.substringBefore('(')
                                                        ?.trim()
                                                        .orEmpty()
                                                    val diagRawDetails = FirestoreSyncErrorHelper.buildRawErrorDetails(
                                                        error = null,
                                                        fallbackMessage = rawDiagErr,
                                                        collectionName = opCol,
                                                        operation = diag.failingOperation.orEmpty(),
                                                        timestampMs = diag.checkedAtMs
                                                    )
                                                    RawFirestoreErrorCard(
                                                        details = diagRawDetails,
                                                        projectId = diag.projectId,
                                                        databaseId = diag.databaseId,
                                                        isBn = isBn
                                                    )
                                                } else if (!(isQuotaPaused && guidance.kind == CloudDiagnosticGuidanceKind.CLOUD_QUOTA_PAUSED)) {
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = guidanceColor.copy(alpha = 0.10f),
                                                        border = BorderStroke(1.dp, guidanceColor.copy(alpha = 0.30f)),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("cloud_diagnostics_guidance")
                                                    ) {
                                                        Text(
                                                            text = guidance.message(isBn),
                                                            fontSize = 11.5.sp,
                                                            lineHeight = 16.sp,
                                                            color = guidanceColor,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.padding(10.dp)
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

                    if (tabletWidth) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                migrationAndControlsBlock()
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                telemetryAndComparisonBlock()
                            }
                        }
                    } else {
                        migrationAndControlsBlock()
                        Spacer(modifier = Modifier.height(12.dp))
                        telemetryAndComparisonBlock()
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Collapsed-by-default Listener & Read Diagnostics Accordion
                    val sessionListeners = telemetryState.topListenersSession
                    val displayListeners = if (sessionListeners.isNotEmpty()) {
                        sessionListeners
                    } else {
                        telemetryState.topListenersToday
                    }
                    val restartTimeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .heightIn(min = 48.dp)
                            .clickable(role = Role.Button) { diagnosticsExpanded = !diagnosticsExpanded }
                            .testTag("dialog_diagnostics_accordion_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) {
                                    "লিসেনার ও রিড ডায়াগনস্টিকস (${displayListeners.size} লিসেনার • ${telemetryState.totalReadsSession} রিডস)"
                                } else {
                                    "Listener & Read Diagnostics (${displayListeners.size} active • ${telemetryState.totalReadsSession} reads)"
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = if (diagnosticsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (diagnosticsExpanded) "Collapse listener diagnostics" else "Expand listener diagnostics",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = diagnosticsExpanded) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .testTag("dialog_top_listeners_card"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isBn) "লিসেনার প্রতি রিডস (সেশন ও আজ)" else "Reads per Listener (Session & Today)",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (displayListeners.isEmpty()) {
                                    Text(
                                        text = if (isBn) "কোনো লিসেনার রিড রেকর্ড হয়নি।" else "No listener reads recorded yet.",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    displayListeners.forEachIndexed { idx, stat ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${idx + 1}. ${stat.listenerName}",
                                                fontSize = 11.5.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "S:${stat.readsSession} (${stat.startsSession}x) • T:${stat.readsToday}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.navyPrimary
                                            )
                                        }
                                    }
                                }

                                val recentRestarts = telemetryState.recentRestarts.take(4)
                                if (recentRestarts.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (isBn) "সাম্প্রতিক লিসেনার রিস্টার্ট:" else "Recent Listener (Re)Starts:",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    recentRestarts.forEach { evt ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${evt.listenerName} • ${restartTimeFmt.format(Date(evt.timestampMillis))}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = evt.reason.label,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.infoAccent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bottom Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismissRequest,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("offline_dialog_close_button")
                        ) {
                            Text(if (isBn) "বন্ধ করুন" else "Close", fontSize = adaptiveBodySize(14.sp))
                        }

                        Button(
                            onClick = {
                                if (isQuotaPaused) {
                                    QuotaCircuitBreaker.clearQuotaPause(context)
                                    if (onResumeFromQuotaPause != null) {
                                        onResumeFromQuotaPause()
                                    } else {
                                        onSyncNow()
                                    }
                                } else {
                                    onSyncNow()
                                }
                                onDismissRequest()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = appColors.primaryButtonBg,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("offline_dialog_sync_now_button")
                        ) {
                            Icon(imageVector = Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isQuotaPaused) {
                                    if (isBn) "পুনরায় সিঙ্ক" else "Resume Sync"
                                } else {
                                    if (isBn) "এখনই সিঙ্ক করুন" else "Sync Now"
                                },
                                fontSize = adaptiveBodySize(14.sp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountComparisonChip(
    label: String,
    cloudCount: Int,
    localCount: Int,
    modifier: Modifier = Modifier
) {
    val isMismatch = cloudCount != localCount
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isMismatch) appColors.lightGoldTint.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isMismatch) appColors.accentGold.copy(alpha = 0.55f) else appColors.cardBorder
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Cloud: $cloudCount • Phone: $localCount",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (isMismatch) appColors.accentGold else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
