package com.example.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.data.sync.SyncLog
import com.example.data.sync.SyncStatus
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.appColors
import com.example.util.FirestoreReadTelemetry
import com.example.util.FirestoreSyncErrorHelper
import com.google.firebase.FirebaseApp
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
            isBn = isBn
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
    isBn: Boolean
) {
    val timeFormatted = lastSyncTime?.let {
        SimpleDateFormat("hh:mm:ss a, dd MMM", Locale.getDefault()).format(Date(it))
    } ?: if (isBn) "এখনও হয়নি" else "Not yet synced"
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        FirestoreReadTelemetry.init(context)
    }
    val telemetryState by FirestoreReadTelemetry.state.collectAsState()
    val activeProjectId = remember {
        com.example.data.firestore.FirestoreProvider.getConnectedProjectId()
    }
    val activeDatabaseLabel = remember(isBn) {
        val dbId = com.example.data.firestore.FirestoreProvider.resolveDatabaseId(context)
        com.example.data.firestore.FirestoreProvider.formatDatabaseBadgeLabel(dbId, isBn)
    }
    val friendlyError = remember(lastError) {
        lastError?.takeIf { it.isNotBlank() }?.let {
            FirestoreSyncErrorHelper.classifyMessage(it)
        }?.takeUnless { it.isCancellation }
    }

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

                    TextButton(onClick = onDismiss) {
                        Text(if (isBn) "বন্ধ" else "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val appColors = MaterialTheme.appColors
                // Status Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when (status) {
                        SyncStatus.LIVE_ACTIVE -> appColors.lightGreenTint
                        SyncStatus.SYNCING -> appColors.lightGoldTint
                        SyncStatus.ERROR -> appColors.lightRedTint
                        SyncStatus.OFFLINE -> appColors.elevatedSurface
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when (status) {
                                    SyncStatus.LIVE_ACTIVE -> Icons.Default.CloudDone
                                    SyncStatus.SYNCING -> Icons.Default.CloudSync
                                    SyncStatus.ERROR -> Icons.Default.ErrorOutline
                                    SyncStatus.OFFLINE -> Icons.Default.CloudOff
                                },
                                contentDescription = null,
                                tint = when (status) {
                                    SyncStatus.LIVE_ACTIVE -> appColors.successGreen
                                    SyncStatus.SYNCING -> appColors.warningAccent
                                    SyncStatus.ERROR -> appColors.dangerAccent
                                    SyncStatus.OFFLINE -> appColors.textMuted
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when (status) {
                                    SyncStatus.LIVE_ACTIVE -> if (isBn) "লাইভ ফায়ারবেস সিঙ্ক সক্রিয়" else "Live Firestore Sync Active"
                                    SyncStatus.SYNCING -> if (isBn) "সিঙ্ক চলছে..." else "Syncing In Progress..."
                                    SyncStatus.ERROR -> if (isBn) "সিঙ্ক ত্রুটি ঘটেছে" else "Firestore Sync Error"
                                    SyncStatus.OFFLINE -> if (isBn) "অফলাইন মোড" else "Offline Mode"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = when (status) {
                                    SyncStatus.LIVE_ACTIVE -> appColors.successGreen
                                    SyncStatus.SYNCING -> appColors.warningAccent
                                    SyncStatus.ERROR -> appColors.dangerAccent
                                    SyncStatus.OFFLINE -> appColors.textPrimary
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
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.elevatedSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_details_top_listeners_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (isBn) "লিসেনার প্রতি রিডস (এই সেশন ও আজ)" else "Reads per Listener (Session & Today)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = appColors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val sessionListeners = telemetryState.topListenersSession
                        val displayListeners = if (sessionListeners.isNotEmpty()) {
                            sessionListeners
                        } else {
                            telemetryState.topListenersToday
                        }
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

                // Error Card if any
                if (friendlyError != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "ত্রুটির বিবরণ:" else "Error Details:",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = friendlyError.message(isBn),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = onClearError,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(if (isBn) "ত্রুটি মুছুন" else "Clear Error", fontSize = 11.sp)
                            }
                        }
                    }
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
