package com.example.ui.screens.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.firestore.LegacyAuthAccount
import com.example.data.firestore.LegacyFirebaseConfig
import com.example.data.firestore.ServiceAccountSummary
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.viewmodel.StoreMigrationUiState
import com.example.util.MergeConflictPolicy
import com.example.util.PinLockoutPolicy
import com.example.util.PinVerificationResult
import com.example.util.QuotaResetCalculator
import com.example.util.TransferBatchPolicy
import com.example.util.TransferScopeSelection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DataTransferWizardDialog(
    isBn: Boolean,
    migrationState: StoreMigrationUiState,
    legacyConfig: LegacyFirebaseConfig,
    legacySignedInAccount: LegacyAuthAccount?,
    legacyServiceAccount: ServiceAccountSummary?,
    onUpdateLegacyConfig: (LegacyFirebaseConfig) -> Unit,
    onLoadGoogleServicesJson: (String, onResult: (Result<LegacyFirebaseConfig>) -> Unit) -> Unit,
    onLoadServiceAccountJson: (String, onResult: (Result<ServiceAccountSummary>) -> Unit) -> Unit,
    onClearServiceAccount: () -> Unit,
    onSignInToLegacyFirebase: (onResult: (Result<LegacyAuthAccount>) -> Unit) -> Unit,
    onFetchLegacyFirebasePreview: (TransferScopeSelection) -> Unit,
    onLoadBackupJsonForTransfer: (String) -> Unit,
    onExecuteTransfer: (TransferScopeSelection, MergeConflictPolicy) -> Unit,
    onFinishLocallyAndSyncLater: () -> Unit = {},
    onClearPreviewToIdle: () -> Unit,
    onResetAndClose: () -> Unit,
    onBuildSafetyBackupJson: suspend () -> String,
    onRecordActivity: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedSourceTab by remember { mutableIntStateOf(0) }
    var scopeSelection by remember { mutableStateOf(TransferScopeSelection()) }
    var mergePolicy by remember { mutableStateOf(MergeConflictPolicy.KEEP_EXISTING) }
    var safetyBackupSaved by remember { mutableStateOf(false) }
    var isSigningInLegacy by remember { mutableStateOf(false) }
    var localErrorBanner by remember { mutableStateOf<String?>(null) }

    var awaitingPinCheck by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var lockoutRemainingSec by remember {
        val (_, until) = StorePreferences.getPinLockoutStatus(context)
        mutableLongStateOf(PinLockoutPolicy.remainingLockoutSeconds(until))
    }

    LaunchedEffect(lockoutRemainingSec, awaitingPinCheck) {
        while (lockoutRemainingSec > 0L) {
            delay(1000L)
            val (_, until) = StorePreferences.getPinLockoutStatus(context)
            lockoutRemainingSec = PinLockoutPolicy.remainingLockoutSeconds(until)
        }
    }

    val isBusy = migrationState is StoreMigrationUiState.ConnectingAndReading ||
        migrationState is StoreMigrationUiState.MergingAndSyncing ||
        isSigningInLegacy

    val googleServicesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                onLoadGoogleServicesJson(raw) { res ->
                    res.onSuccess { cfg ->
                        localErrorBanner = null
                        Toast.makeText(
                            context,
                            if (isBn) "প্রোজেক্ট '${cfg.projectId}' লোড হয়েছে" else "Loaded project '${cfg.projectId}'",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        localErrorBanner = err.message ?: "Invalid google-services.json"
                    }
                }
            } catch (e: Exception) {
                localErrorBanner = "Failed to read file: ${e.message}"
            }
        }
    }

    val serviceAccountLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                onLoadServiceAccountJson(raw) { res ->
                    res.onSuccess { sa ->
                        localErrorBanner = null
                        Toast.makeText(
                            context,
                            if (isBn) "সার্ভিস অ্যাকাউন্ট লোড হয়েছে: ${sa.projectId}" else "Service key loaded for '${sa.projectId}'",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        localErrorBanner = err.message ?: "Invalid Service Account JSON key"
                    }
                }
            } catch (e: Exception) {
                localErrorBanner = "Failed to read service key file: ${e.message}"
            }
        }
    }

    val transferJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                localErrorBanner = null
                onLoadBackupJsonForTransfer(raw)
            } catch (e: Exception) {
                localErrorBanner = "Failed to read JSON backup: ${e.message}"
            }
        }
    }

    val safetyBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = onBuildSafetyBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    val now = System.currentTimeMillis()
                    StorePreferences.setLastBackupTimestamp(context, now)
                    safetyBackupSaved = true
                    onRecordActivity("Saved pre-transfer safety JSON backup")
                    Toast.makeText(
                        context,
                        if (isBn) "সেফটি ব্যাকআপ সংরক্ষিত হয়েছে!" else "Safety backup saved!",
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Safety backup failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val stepLabel = when {
        awaitingPinCheck -> if (isBn) "ধাপ ৩/৪ • মালিক পিন যাচাই" else "Step 3 of 4 • Owner PIN"
        migrationState is StoreMigrationUiState.PreviewReady -> if (isBn) "ধাপ ২/৪ • প্রিভিউ ও মার্জ নিয়ম" else "Step 2 of 4 • Preview & Mode"
        migrationState is StoreMigrationUiState.MergingAndSyncing -> if (isBn) "ধাপ ৩/৪ • মার্জ ও ক্লাউড সিঙ্ক" else "Step 3 of 4 • Merging & Syncing"
        migrationState is StoreMigrationUiState.Completed -> if (isBn) "ধাপ ৪/৪ • সম্পন্ন" else "Step 4 of 4 • Complete"
        else -> if (isBn) "ধাপ ১/৪ • পুরোনো স্টোর সংযোগ" else "Step 1 of 4 • Connect Old Store"
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onResetAndClose() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = !isBusy
        )
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SettingsPalette.CardSurface,
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f, wasFullScreenOnPhone = true)
                    .padding(horizontal = 6.dp, vertical = 12.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsLeadingBadge(
                            icon = Icons.Default.SwapHoriz,
                            bgColor = SettingsPalette.BlueSoftBg,
                            iconTint = SettingsPalette.Blue
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "পূর্বের অ্যাপ ডেটা ট্রান্সফার" else "Transfer Previous App Data",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.TextPrimary
                            )
                            Text(
                                text = stepLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.Blue
                            )
                        }
                        IconButton(
                            onClick = { if (!isBusy) onResetAndClose() },
                            enabled = !isBusy,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("transfer_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                tint = SettingsPalette.TextSecondary
                            )
                        }
                    }

                    HorizontalDivider(color = SettingsPalette.Divider)

                    // Scrollable Body
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        when {
                            awaitingPinCheck && migrationState is StoreMigrationUiState.PreviewReady -> {
                                TransferPinVerificationStep(
                                    isBn = isBn,
                                    pinInput = pinInput,
                                    lockoutRemainingSec = lockoutRemainingSec,
                                    pinError = pinError,
                                    onPinChange = {
                                        pinInput = it
                                        pinError = null
                                    },
                                    onCancelPinStep = {
                                        awaitingPinCheck = false
                                        pinInput = ""
                                        pinError = null
                                    },
                                    onVerifyAndStart = {
                                        val expectedPin = StorePreferences.getOwnerPin(context)
                                        val (attempts, until) = StorePreferences.getPinLockoutStatus(context)
                                        val (result, nextState) = PinLockoutPolicy.evaluateAttempt(
                                            enteredPin = pinInput,
                                            expectedPin = expectedPin,
                                            currentFailedAttempts = attempts,
                                            lockoutUntilMs = until
                                        )
                                        StorePreferences.savePinLockoutStatus(context, nextState.first, nextState.second)
                                        when (result) {
                                            is PinVerificationResult.Success -> {
                                                awaitingPinCheck = false
                                                pinInput = ""
                                                pinError = null
                                                onExecuteTransfer(scopeSelection, mergePolicy)
                                            }
                                            is PinVerificationResult.InvalidPin -> {
                                                pinInput = ""
                                                pinError = if (isBn) {
                                                    "ভুল মালিক পিন (${result.attemptsRemaining} বার চেষ্টা বাকি)"
                                                } else {
                                                    "Incorrect Owner PIN (${result.attemptsRemaining} attempt(s) left)"
                                                }
                                                onRecordActivity("Failed Owner PIN check for Store Data Transfer")
                                            }
                                            is PinVerificationResult.LockedOut -> {
                                                pinInput = ""
                                                lockoutRemainingSec = result.remainingSeconds
                                                pinError = null
                                                onRecordActivity("Owner PIN locked out during Store Data Transfer")
                                            }
                                        }
                                    }
                                )
                            }

                            migrationState is StoreMigrationUiState.MergingAndSyncing -> {
                                val stageText = when (migrationState.stageLabel) {
                                    "snapshot" -> if (isBn) "বর্তমান স্টোর ডেটা যাচাই করা হচ্ছে..." else "Inspecting current store records..."
                                    "merging_local" -> if (isBn) "ডেটা মার্জ করা হচ্ছে..." else "Merging incoming store records..."
                                    "photos", "images" -> if (isBn) "ছবি প্রস্তুত ও ফোনে সংরক্ষণ করা হচ্ছে..." else "Optimizing photos & saving locally..."
                                    "cloud_upload" -> if (isBn) "ফায়ারবেস ক্লাউড আপলোড প্রস্তুত হচ্ছে..." else "Preparing Firebase Cloud upload..."
                                    "cloud_products" -> if (isBn) "পণ্য ও ছবি ক্লাউডে আপলোড হচ্ছে..." else "Uploading products & photos to Firebase Cloud..."
                                    "cloud_records", "cloud_cloud_records" -> if (isBn) "বিল, খাতা ও স্টোর রেকর্ড আপলোড হচ্ছে..." else "Uploading bills, khata & store records..."
                                    "cloud_categories" -> if (isBn) "পণ্য ক্যাটাগরি সিঙ্ক হচ্ছে..." else "Syncing product categories..."
                                    "finalizing" -> if (isBn) "ট্রান্সফার সম্পন্ন করা হচ্ছে..." else "Finalizing transfer & resuming sync..."
                                    "restarting_sync" -> if (isBn) "রিয়েল-টাইম সিঙ্ক পুনরায় চালু হচ্ছে..." else "Restarting real-time sync listeners..."
                                    else -> if (isBn) "ডেটা মার্জ ও সিঙ্ক চলছে..." else "Merging & syncing store data..."
                                }
                                val progressFraction = TransferBatchPolicy.computeWizardProgressFraction(
                                    step = migrationState.step,
                                    totalSteps = migrationState.totalSteps,
                                    processedCount = migrationState.processedCount,
                                    totalCount = migrationState.totalCount
                                )
                                val detailText = when {
                                    migrationState.totalCount > 0 && migrationState.totalBatches > 0 -> {
                                        if (isBn) {
                                            "${migrationState.processedCount} / ${migrationState.totalCount} রেকর্ড • ব্যাচ ${migrationState.currentBatch}/${migrationState.totalBatches}"
                                        } else {
                                            "${migrationState.processedCount} / ${migrationState.totalCount} records • Batch ${migrationState.currentBatch} of ${migrationState.totalBatches}"
                                        }
                                    }
                                    migrationState.totalCount > 0 -> {
                                        if (isBn) {
                                            "${migrationState.processedCount} / ${migrationState.totalCount} রেকর্ড"
                                        } else {
                                            "${migrationState.processedCount} / ${migrationState.totalCount} records"
                                        }
                                    }
                                    else -> "${migrationState.step} / ${migrationState.totalSteps}"
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(
                                            color = SettingsPalette.Green,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.CloudSync,
                                            contentDescription = null,
                                            tint = SettingsPalette.Green,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Text(
                                        text = stageText,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary,
                                        textAlign = TextAlign.Center
                                    )
                                    LinearProgressIndicator(
                                        progress = { progressFraction },
                                        color = SettingsPalette.Green,
                                        trackColor = SettingsPalette.SubtleSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                    )
                                    Text(
                                        text = detailText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsPalette.TextSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.testTag("transfer_progress_detail")
                                    )
                                    if (migrationState.canFinishLocally) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = SettingsPalette.GreenSoftBg,
                                            border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.25f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = SettingsPalette.Green,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = if (isBn) {
                                                        "সব মার্জ করা ডেটা ইতিমধ্যেই এই ডিভাইসে নিরাপদে সেভ হয়েছে। নেট ধীর হলে পরে ব্যাকগ্রাউন্ডে সিঙ্ক করতে পারেন।"
                                                    } else {
                                                        "All merged records are already saved safely on this device. Slow batches time out automatically after 25s."
                                                    },
                                                    fontSize = 11.5.sp,
                                                    color = SettingsPalette.TextSecondary
                                                )
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = onFinishLocallyAndSyncLater,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, SettingsPalette.Blue.copy(alpha = 0.6f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = SettingsPalette.Blue
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("transfer_finish_locally_button")
                                        ) {
                                            Text(
                                                text = if (isBn) {
                                                    "ফোনে সম্পন্ন করুন (বাকিটা ব্যাকগ্রাউন্ডে সিঙ্ক হবে)"
                                                } else {
                                                    "Finish Locally & Sync Remaining in Background"
                                                },
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }

                            migrationState is StoreMigrationUiState.PreviewReady -> {
                                TransferPreviewAndModeStep(
                                    isBn = isBn,
                                    bundle = migrationState.bundle,
                                    scopeSelection = scopeSelection,
                                    policy = mergePolicy,
                                    safetyBackupSaved = safetyBackupSaved,
                                    onScopeChange = { scopeSelection = it },
                                    onPolicyChange = { mergePolicy = it },
                                    onSaveSafetyBackup = {
                                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                        safetyBackupLauncher.launch("amar_dukan_safety_backup_$stamp.json")
                                    },
                                    onBackToSource = {
                                        awaitingPinCheck = false
                                        onClearPreviewToIdle()
                                    },
                                    onProceedToMerge = {
                                        if (StorePreferences.isOwnerPinEnabled(context)) {
                                            awaitingPinCheck = true
                                            pinInput = ""
                                            pinError = null
                                        } else {
                                            onExecuteTransfer(scopeSelection, mergePolicy)
                                        }
                                    }
                                )
                            }

                            migrationState is StoreMigrationUiState.Completed -> {
                                TransferCompletedStep(
                                    isBn = isBn,
                                    summary = migrationState.summary,
                                    onDone = onResetAndClose
                                )
                            }

                            else -> {
                                val reading = migrationState as? StoreMigrationUiState.ConnectingAndReading
                                val errorState = migrationState as? StoreMigrationUiState.Error
                                val combinedError = localErrorBanner ?: errorState?.message
                                val isQuotaError = (errorState?.isQuotaExhausted == true) ||
                                    QuotaResetCalculator.isQuotaOrServerExhaustedError(combinedError)
                                TransferSourceConnectStep(
                                    isBn = isBn,
                                    selectedTab = selectedSourceTab,
                                    onTabSelected = {
                                        selectedSourceTab = it
                                        localErrorBanner = null
                                    },
                                    legacyConfig = legacyConfig,
                                    signedInAccount = legacySignedInAccount,
                                    serviceAccount = legacyServiceAccount,
                                    fetchScope = scopeSelection,
                                    onFetchScopeChange = { scopeSelection = it },
                                    isReading = reading != null,
                                    readingStage = reading?.stageLabel.orEmpty(),
                                    readingCount = reading?.fetchedCount ?: 0,
                                    isSigningIn = isSigningInLegacy,
                                    errorMessage = combinedError,
                                    showJsonFallbackHint = errorState?.showJsonFallbackHint == true,
                                    isQuotaExhausted = isQuotaError,
                                    onConfigChange = onUpdateLegacyConfig,
                                    onPickGoogleServicesJson = {
                                        googleServicesLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    },
                                    onPickServiceAccountJson = {
                                        serviceAccountLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    },
                                    onClearServiceAccount = {
                                        onClearServiceAccount()
                                        localErrorBanner = null
                                    },
                                    onSignInOldProject = {
                                        isSigningInLegacy = true
                                        localErrorBanner = null
                                        onSignInToLegacyFirebase { res ->
                                            isSigningInLegacy = false
                                            res.onFailure { err ->
                                                localErrorBanner = err.message ?: "Google Sign-In failed"
                                            }
                                        }
                                    },
                                    onFetchFirebaseData = {
                                        localErrorBanner = null
                                        onFetchLegacyFirebasePreview(scopeSelection)
                                    },
                                    onPickBackupJson = {
                                        transferJsonLauncher.launch(
                                            arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/plain", "*/*")
                                        )
                                    },
                                    onImportPastedText = { pasted ->
                                        localErrorBanner = null
                                        onLoadBackupJsonForTransfer(pasted)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
