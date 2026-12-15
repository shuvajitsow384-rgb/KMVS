package com.example.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.data.ai.AiServiceConfig
import com.example.data.ai.VoiceAiBoostUiState
import com.example.data.ai.VoiceAliasStore
import com.example.data.ai.VoiceOrderAiResolution
import com.example.data.model.Product
import com.example.ui.model.CartItem
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PosCartLogic
import com.example.util.StagedVoiceLine
import com.example.util.VoiceAudioFeedbackHelper
import com.example.util.VoiceBillCommand
import com.example.util.VoiceBillCommandParser
import com.example.util.VoiceCartUndoBatch
import com.example.util.VoiceLocaleOption
import com.example.util.VoiceMatchConfidence
import com.example.util.VoiceProductMatch
import com.example.util.VoiceQueryParser
import com.example.util.readLocalAppCheckDebugToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun VoiceSearchSheet(
    products: List<Product>,
    isGlobalWholesaleMode: Boolean = false,
    localeOption: VoiceLocaleOption,
    autoAddSingleMatch: Boolean,
    continuousMode: Boolean = false,
    soundFeedbackEnabled: Boolean = true,
    spokenConfirmEnabled: Boolean = true,
    aiBoostEnabled: Boolean = true,
    aiBoostState: VoiceAiBoostUiState = VoiceAiBoostUiState.Idle,
    cartItems: List<CartItem> = emptyList(),
    selectedCustomerName: String = "",
    selectedPaymentMode: String = "CASH",
    discountLabel: String = "",
    payableTotal: Double = 0.0,
    canGiveDiscount: Boolean = true,
    isBn: Boolean,
    onLocaleChange: (VoiceLocaleOption) -> Unit,
    onToggleAutoAdd: (Boolean) -> Unit,
    onToggleContinuousMode: (Boolean) -> Unit = {},
    onToggleSoundFeedback: (Boolean) -> Unit = {},
    onToggleSpokenConfirm: (Boolean) -> Unit = {},
    onToggleAiBoost: (Boolean) -> Unit = {},
    onTriggerAiBoost: (String, List<String>, (List<StagedVoiceLine>) -> Unit) -> Unit = { _, _, _ -> },
    onTriggerAiBoostWithCommands: ((String, List<String>, (VoiceOrderAiResolution) -> Unit) -> Unit)? = null,
    onResetAiBoost: () -> Unit = {},
    onCommitLinesToCart: (List<StagedVoiceLine>) -> VoiceCartUndoBatch?,
    onUndoCartBatch: (VoiceCartUndoBatch) -> Unit = {},
    onExecuteBillCommand: (VoiceBillCommand) -> VoiceCommandExecutionResult = {
        VoiceCommandExecutionResult(false, "")
    },
    onConfirmClearBill: () -> Unit = {},
    onAdjustCartItemQty: (CartItem, Int) -> Unit = { _, _ -> },
    onRemoveCartItem: (CartItem) -> Unit = {},
    onOpenViewBill: () -> Unit = {},
    onApplyAsSearchFilter: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    val coroutineScope = rememberCoroutineScope()

    val aiKeyState by AiServiceConfig.keyState.collectAsState()
    val learnedAliasesMap by VoiceAliasStore.aliases.collectAsState()

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedExplicitly by remember { mutableStateOf(false) }

    val speechAvailable = remember(context) {
        SpeechRecognizer.isRecognitionAvailable(context)
    }

    var isListening by remember { mutableStateOf(false) }
    var rmsLevel by remember { mutableFloatStateOf(0f) }
    var transcript by remember { mutableStateOf("") }
    var partialTranscript by remember { mutableStateOf("") }
    var lastHypotheses by remember { mutableStateOf<List<String>>(emptyList()) }
    var stagedLines by remember { mutableStateOf<List<StagedVoiceLine>>(emptyList()) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var lastUndoBatch by remember { mutableStateOf<VoiceCartUndoBatch?>(null) }
    var commandFeedback by remember { mutableStateOf<VoiceFeedbackBannerState?>(null) }
    var pendingClearBillConfirm by remember { mutableStateOf(false) }
    var showQuickDiscountBar by remember { mutableStateOf(false) }
    var showLearnedAliasesDialog by remember { mutableStateOf(false) }
    var consecutiveSilenceCount by remember { mutableIntStateOf(0) }
    var autoAiTriggeredForTranscript by remember { mutableStateOf("") }
    val isDialogActive = remember { mutableStateOf(true) }

    val aiErrorState = aiBoostState as? VoiceAiBoostUiState.Error
    var remainingAiCooldownSec by remember(aiErrorState?.cooldownUntilMillis) {
        mutableIntStateOf(
            maxOf(
                aiErrorState?.remainingCooldownSeconds() ?: 0,
                AiServiceConfig.sharedCooldownGuard.remainingCooldownSeconds()
            )
        )
    }
    LaunchedEffect(aiErrorState?.cooldownUntilMillis, aiBoostState) {
        while (true) {
            val rem = maxOf(
                (aiBoostState as? VoiceAiBoostUiState.Error)?.remainingCooldownSeconds() ?: 0,
                AiServiceConfig.sharedCooldownGuard.remainingCooldownSeconds()
            )
            remainingAiCooldownSec = rem
            if (rem <= 0) break
            delay(1_000L)
        }
    }

    val activeText = transcript.ifBlank { partialTranscript }

    val currentProducts by rememberUpdatedState(products)
    val currentAliases by rememberUpdatedState(learnedAliasesMap)
    val currentWholesale by rememberUpdatedState(isGlobalWholesaleMode)
    val currentLocale by rememberUpdatedState(localeOption)
    val currentAutoAdd by rememberUpdatedState(autoAddSingleMatch)
    val currentContinuousMode by rememberUpdatedState(continuousMode)
    val currentSoundEnabled by rememberUpdatedState(soundFeedbackEnabled)
    val currentSpokenConfirm by rememberUpdatedState(spokenConfirmEnabled)
    val currentAiBoostEnabled by rememberUpdatedState(aiBoostEnabled)
    val currentOnCommit by rememberUpdatedState(onCommitLinesToCart)
    val currentOnUndo by rememberUpdatedState(onUndoCartBatch)
    val currentOnTriggerAi by rememberUpdatedState(onTriggerAiBoost)
    val currentOnTriggerAiWithCommands by rememberUpdatedState(onTriggerAiBoostWithCommands)
    val currentOnResetAi by rememberUpdatedState(onResetAiBoost)
    val currentOnExecuteBillCommand by rememberUpdatedState(onExecuteBillCommand)
    val currentOnOpenViewBill by rememberUpdatedState(onOpenViewBill)

    val audioFeedback = remember(context) { VoiceAudioFeedbackHelper(context) }
    val speechRecognizer = remember(context) {
        if (speechAvailable) runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull() else null
    }

    fun startListening(selectedLocale: VoiceLocaleOption) {
        if (!isDialogActive.value) return
        if (speechRecognizer == null) {
            statusError = if (isBn) {
                "এই ডিভাইসে ভয়েস রিকগনিশন উপলব্ধ নয়। নিচে টাইপ করে খুঁজুন।"
            } else {
                "Speech recognition is unavailable on this device. Type below instead."
            }
            return
        }
        audioFeedback.stopSpeaking()
        statusError = null
        partialTranscript = ""
        rmsLevel = 0f
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLocale.androidLocaleTag)
            if (selectedLocale == VoiceLocaleOption.AUTO) {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
                    if (isBn) "bn-IN" else "en-IN"
                )
            }
        }
        runCatching {
            speechRecognizer.startListening(intent)
            isListening = true
        }.onFailure { err ->
            isListening = false
            statusError = err.message ?: if (isBn) "মাইক্রোফোন শুরু করা যায়নি" else "Could not start microphone"
        }
    }

    fun commitLinesWithFeedback(linesToCommit: List<StagedVoiceLine>, clearAllStaged: Boolean) {
        val batch = currentOnCommit(linesToCommit) ?: return
        lastUndoBatch = batch
        statusError = null

        val remainingLines = if (clearAllStaged) {
            emptyList()
        } else {
            val committedIds = linesToCommit.map { it.clauseId }.toSet()
            stagedLines.filterNot { it.clauseId in committedIds }
        }
        stagedLines = remainingLines
        if (remainingLines.isEmpty()) {
            transcript = ""
            partialTranscript = ""
            lastHypotheses = emptyList()
            autoAiTriggeredForTranscript = ""
            currentOnResetAi()
        }

        if (currentSoundEnabled) {
            audioFeedback.playSuccessTone(isBatch = batch.addedCount > 1)
        }

        // Pause mic before TTS readback so continuous mode never listens to itself
        runCatching { speechRecognizer?.cancel() }
        isListening = false
        rmsLevel = 0f

        val spokenText = if (isBn) batch.summaryBn else batch.summaryEn
        audioFeedback.speakConfirmation(
            text = spokenText,
            isBn = isBn,
            enabled = currentSpokenConfirm
        ) {
            if (isDialogActive.value &&
                currentContinuousMode &&
                hasAudioPermission &&
                speechAvailable &&
                remainingLines.isEmpty()
            ) {
                startListening(currentLocale)
            }
        }
    }

    fun executeBillCommands(commands: List<VoiceBillCommand>, clearTranscriptOnPureCommand: Boolean) {
        if (commands.isEmpty()) return
        var lastMessage = ""
        var anyError = false
        var shouldOpenCheckout = false

        for (cmd in commands) {
            when (cmd) {
                VoiceBillCommand.RequestClearBill -> {
                    pendingClearBillConfirm = true
                    if (currentSoundEnabled) audioFeedback.playErrorTone()
                }
                VoiceBillCommand.OpenCheckout -> {
                    shouldOpenCheckout = true
                }
                else -> {
                    val result = currentOnExecuteBillCommand(cmd)
                    if (result.requiresClearConfirm) {
                        pendingClearBillConfirm = true
                    } else if (result.message.isNotBlank()) {
                        lastMessage = result.message
                        if (!result.success) anyError = true
                    }
                }
            }
        }

        if (lastMessage.isNotBlank()) {
            commandFeedback = VoiceFeedbackBannerState(message = lastMessage, isError = anyError)
            if (currentSoundEnabled) {
                if (anyError) audioFeedback.playErrorTone() else audioFeedback.playSuccessTone(isBatch = false)
            }
        }

        if (clearTranscriptOnPureCommand && stagedLines.isEmpty()) {
            transcript = ""
            partialTranscript = ""
            lastHypotheses = emptyList()
            autoAiTriggeredForTranscript = ""
            currentOnResetAi()
        }

        if (shouldOpenCheckout) {
            isDialogActive.value = false
            audioFeedback.stopSpeaking()
            runCatching { speechRecognizer?.cancel() }
            currentOnResetAi()
            currentOnOpenViewBill()
        }
    }

    fun triggerAiBoostForCurrent(spoken: String, hypotheses: List<String>, allowAutoCommit: Boolean) {
        if (spoken.isBlank()) return
        val upgradedTrigger = currentOnTriggerAiWithCommands
        if (upgradedTrigger != null) {
            upgradedTrigger(spoken, hypotheses) { resolution ->
                if (!isDialogActive.value) return@upgradedTrigger
                if (resolution.commands.isNotEmpty()) {
                    executeBillCommands(
                        commands = resolution.commands,
                        clearTranscriptOnPureCommand = resolution.items.isEmpty()
                    )
                }
                val aiLines = resolution.items
                if (aiLines.any { it.selectedMatch != null }) {
                    stagedLines = aiLines
                    val canAutoCommitAi = allowAutoCommit &&
                        currentAutoAdd &&
                        aiLines.isNotEmpty() &&
                        aiLines.all { it.selectedMatch != null && it.confidence == VoiceMatchConfidence.HIGH }
                    if (canAutoCommitAi) {
                        commitLinesWithFeedback(aiLines, clearAllStaged = true)
                    }
                }
            }
        } else {
            currentOnTriggerAi(spoken, hypotheses) { aiLines ->
                if (!isDialogActive.value) return@currentOnTriggerAi
                if (aiLines.any { it.selectedMatch != null }) {
                    stagedLines = aiLines
                    val canAutoCommitAi = allowAutoCommit &&
                        currentAutoAdd &&
                        aiLines.isNotEmpty() &&
                        aiLines.all { it.selectedMatch != null && it.confidence == VoiceMatchConfidence.HIGH }
                    if (canAutoCommitAi) {
                        commitLinesWithFeedback(aiLines, clearAllStaged = true)
                    }
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        permissionDeniedExplicitly = !granted
        if (granted) {
            startListening(localeOption)
        }
    }

    DisposableEffect(speechRecognizer) {
        if (speechRecognizer != null) {
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    statusError = null
                }

                override fun onBeginningOfSpeech() {
                    isListening = true
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Android typically emits -2..10 dB; normalize cleanly to 0f..1f
                    rmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                    rmsLevel = 0f
                }

                override fun onError(error: Int) {
                    isListening = false
                    rmsLevel = 0f
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            if (currentContinuousMode && consecutiveSilenceCount < 1 && isDialogActive.value) {
                                consecutiveSilenceCount++
                                statusError = if (isBn) {
                                    "কোনো কথা শোনা যায়নি — আবার শুনছি..."
                                } else {
                                    "Didn't catch that — listening again..."
                                }
                                startListening(currentLocale)
                            } else {
                                consecutiveSilenceCount = 0
                                if (currentSoundEnabled) audioFeedback.playErrorTone()
                                statusError = if (currentContinuousMode) {
                                    if (isBn) {
                                        "একটানা শোনা বিরতিতে আছে — আবার বলতে মাইকে ট্যাপ করুন"
                                    } else {
                                        "Hands-free paused after silence — tap mic to resume"
                                    }
                                } else {
                                    if (isBn) {
                                        "কোনো কথা শোনা যায়নি, আবার চেষ্টা করুন"
                                    } else {
                                        "Didn't catch that — tap mic to try again"
                                    }
                                }
                            }
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            hasAudioPermission = false
                            permissionDeniedExplicitly = true
                            statusError = if (isBn) "মাইক্রোফোন অনুমতি প্রয়োজন" else "Microphone permission required"
                        }
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                            if (currentSoundEnabled) audioFeedback.playErrorTone()
                            statusError = if (isBn) {
                                "নেটওয়ার্ক সমস্যা — অফলাইন টাইপ করে খুঁজুন বা আবার বলুন"
                            } else {
                                "Speech network unavailable — try again or type below"
                            }
                        }
                        else -> {
                            statusError = if (isBn) {
                                "ভয়েস সার্চ কাজ করেনি — আবার বলুন বা নিচে টাইপ করুন"
                            } else {
                                "Voice search unavailable — tap mic or type below"
                            }
                        }
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        partialTranscript = partial
                        if (transcript.isBlank()) {
                            val split = VoiceBillCommandParser.extractCommandsAndItems(partial)
                            stagedLines = if (split.remainingItemSpeech.isNotBlank()) {
                                VoiceQueryParser.buildStagedLines(
                                    rawSpeech = split.remainingItemSpeech,
                                    products = currentProducts,
                                    isGlobalWholesaleMode = currentWholesale,
                                    learnedAliases = currentAliases
                                )
                            } else {
                                emptyList()
                            }
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    rmsLevel = 0f
                    consecutiveSilenceCount = 0
                    val candidates = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        .orEmpty()
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                    if (candidates.isEmpty()) return

                    // Check primary hypothesis for spoken bill commands first (supports mixed item + command!)
                    val primarySplit = VoiceBillCommandParser.extractCommandsAndItems(candidates.first())
                    val itemCandidates = if (primarySplit.commands.isNotEmpty()) {
                        listOfNotNull(primarySplit.remainingItemSpeech.takeIf { it.isNotBlank() })
                    } else {
                        candidates
                    }

                    val (bestItemText, offlineLines) = if (itemCandidates.isNotEmpty()) {
                        VoiceQueryParser.resolveBestHypotheses(
                            candidates = itemCandidates,
                            products = currentProducts,
                            isGlobalWholesaleMode = currentWholesale,
                            learnedAliases = currentAliases
                        )
                    } else {
                        "" to emptyList()
                    }

                    transcript = if (primarySplit.commands.isNotEmpty()) candidates.first() else bestItemText
                    partialTranscript = ""
                    lastHypotheses = candidates
                    stagedLines = offlineLines
                    statusError = null
                    currentOnResetAi()

                    if (primarySplit.commands.isNotEmpty()) {
                        executeBillCommands(
                            commands = primarySplit.commands,
                            clearTranscriptOnPureCommand = offlineLines.isEmpty()
                        )
                    }

                    if (offlineLines.isEmpty() && primarySplit.commands.isNotEmpty()) {
                        return
                    }

                    val allHighConfidence = offlineLines.isNotEmpty() && offlineLines.all { line ->
                        line.selectedMatch != null &&
                            line.confidence == VoiceMatchConfidence.HIGH &&
                            (offlineLines.size > 1 ||
                                line.selectedMatch.score >= 860 ||
                                line.alternateMatches.isEmpty())
                    }

                    val localFoundAnyMatch = offlineLines.any { it.selectedMatch != null }

                    if (currentAutoAdd && allHighConfidence) {
                        commitLinesWithFeedback(offlineLines, clearAllStaged = true)
                    } else if (
                        currentAiBoostEnabled &&
                        transcript.isNotBlank() &&
                        !localFoundAnyMatch &&
                        !AiServiceConfig.sharedCooldownGuard.isCoolingDown() &&
                        autoAiTriggeredForTranscript != transcript
                    ) {
                        autoAiTriggeredForTranscript = transcript
                        triggerAiBoostForCurrent(transcript, candidates, allowAutoCommit = true)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        onDispose {
            isDialogActive.value = false
            audioFeedback.release()
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (speechAvailable) {
            if (hasAudioPermission) {
                startListening(localeOption)
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    fun closeSheet() {
        isDialogActive.value = false
        audioFeedback.stopSpeaking()
        runCatching { speechRecognizer?.cancel() }
        onResetAiBoost()
        onDismissRequest()
    }

    val pulseTransition = rememberInfiniteTransition(label = "voice_mic_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voice_mic_scale"
    )

    val matchedLines = remember(stagedLines) { stagedLines.filter { it.selectedMatch != null } }
    val stagedTotalAmount = remember(matchedLines) { matchedLines.sumOf { it.estimatedTotal } }

    if (showLearnedAliasesDialog) {
        VoiceLearnedAliasesDialog(
            aliases = learnedAliasesMap.values.sortedByDescending { it.updatedAtMs },
            isBn = isBn,
            onDeleteAlias = { aliasId ->
                coroutineScope.launch {
                    VoiceAliasStore.deleteAlias(context, aliasId)
                }
            },
            onDismiss = { showLearnedAliasesDialog = false }
        )
    }

    Dialog(
        onDismissRequest = { closeSheet() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .heightIn(max = if (isTablet) 820.dp else 760.dp)
                    .padding(vertical = 8.dp)
                    .testTag("voice_search_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Header with AI Engine status badge + Learned Words chip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.GraphicEq,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isBn) "স্মার্ট ভয়েস বিলিং" else "Smart Voice Billing",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.5.sp,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (aiKeyState.hasActiveKey) appColors.lightGreenTint else appColors.elevatedSurface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (aiKeyState.hasActiveKey) appColors.successGreen.copy(alpha = 0.45f)
                                            else appColors.cardBorder
                                        )
                                    ) {
                                        Text(
                                            text = if (aiKeyState.hasActiveKey) {
                                                if (isBn) "ফ্রি Gemini AI" else "Free Gemini AI"
                                            } else {
                                                if (isBn) "Firebase AI" else "Firebase AI"
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (aiKeyState.hasActiveKey) appColors.successGreen else appColors.textSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = appColors.elevatedSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { showLearnedAliasesDialog = true }
                                            .testTag("voice_learned_words_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Psychology,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = if (isBn) {
                                                    "শেখা (${learnedAliasesMap.size})"
                                                } else {
                                                    "Learned (${learnedAliasesMap.size})"
                                                },
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = { closeSheet() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("voice_search_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close"
                            )
                        }
                    }

                    // Locale switcher pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VoiceLocaleOption.entries.forEach { option ->
                            val selected = localeOption == option
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onLocaleChange(option)
                                        if (hasAudioPermission && speechAvailable) {
                                            consecutiveSilenceCount = 0
                                            runCatching { speechRecognizer?.cancel() }
                                            startListening(option)
                                        }
                                    }
                                    .testTag("voice_locale_${option.key}")
                            ) {
                                Text(
                                    text = if (isBn) option.labelBn else option.labelEn,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Quick toggles strip (FlowRow — zero right-edge clipping on phones)
                    VoiceQuickToggleStrip(
                        continuousMode = continuousMode,
                        autoAddSingleMatch = autoAddSingleMatch,
                        soundFeedbackEnabled = soundFeedbackEnabled,
                        spokenConfirmEnabled = spokenConfirmEnabled,
                        aiBoostEnabled = aiBoostEnabled,
                        isBn = isBn,
                        onToggleContinuousMode = onToggleContinuousMode,
                        onToggleAutoAdd = onToggleAutoAdd,
                        onToggleSoundFeedback = onToggleSoundFeedback,
                        onToggleSpokenConfirm = onToggleSpokenConfirm,
                        onToggleAiBoost = onToggleAiBoost
                    )

                    // Quick-tap bill command strip (also available by voice!)
                    VoiceQuickCommandStrip(
                        hasCartItems = cartItems.isNotEmpty(),
                        selectedPaymentMode = selectedPaymentMode,
                        discountLabel = discountLabel,
                        canGiveDiscount = canGiveDiscount,
                        showDiscountBar = showQuickDiscountBar,
                        isBn = isBn,
                        onRemoveLast = {
                            executeBillCommands(
                                commands = listOf(VoiceBillCommand.RemoveCartItem(removeLast = true)),
                                clearTranscriptOnPureCommand = false
                            )
                        },
                        onToggleDiscountBar = { showQuickDiscountBar = !showQuickDiscountBar },
                        onCyclePaymentMode = {
                            val nextMode = when (selectedPaymentMode.uppercase(Locale.ROOT)) {
                                "CASH" -> "UPI"
                                "UPI" -> "CREDIT"
                                else -> "CASH"
                            }
                            executeBillCommands(
                                commands = listOf(VoiceBillCommand.SetPaymentMode(nextMode)),
                                clearTranscriptOnPureCommand = false
                            )
                        },
                        onHoldBill = {
                            executeBillCommands(
                                commands = listOf(VoiceBillCommand.HoldBill),
                                clearTranscriptOnPureCommand = false
                            )
                        },
                        onRequestClearBill = {
                            pendingClearBillConfirm = true
                        }
                    )

                    VoiceQuickDiscountBar(
                        visible = showQuickDiscountBar && canGiveDiscount,
                        isBn = isBn,
                        onApplyDiscount = { value, isPct ->
                            executeBillCommands(
                                commands = listOf(VoiceBillCommand.ApplyDiscount(value, isPct)),
                                clearTranscriptOnPureCommand = false
                            )
                        },
                        onClose = { showQuickDiscountBar = false }
                    )

                    // Command execution feedback, newly learned alias Undo, & 2-step Clear Bill safety confirmation
                    VoiceCommandFeedbackBanner(
                        feedback = commandFeedback,
                        pendingClearBillConfirm = pendingClearBillConfirm,
                        isBn = isBn,
                        onUndoLearnedAlias = { aliasId ->
                            coroutineScope.launch {
                                VoiceAliasStore.deleteAlias(context, aliasId)
                                commandFeedback = VoiceFeedbackBannerState(
                                    message = if (isBn) "শেখা শব্দটি মুছে ফেলা হয়েছে" else "Removed learned word"
                                )
                            }
                        },
                        onDismissFeedback = { commandFeedback = null },
                        onConfirmClearBill = {
                            pendingClearBillConfirm = false
                            onConfirmClearBill()
                            commandFeedback = VoiceFeedbackBannerState(
                                message = if (isBn) "বিল খালি করা হয়েছে" else "Bill cleared"
                            )
                            if (currentSoundEnabled) audioFeedback.playUndoTone()
                        },
                        onCancelClearBill = { pendingClearBillConfirm = false }
                    )

                    // Undo confirmation strip for last committed single or multi-item batch
                    VoiceUndoBanner(
                        batch = lastUndoBatch,
                        isBn = isBn,
                        onUndo = {
                            lastUndoBatch?.let { batch ->
                                currentOnUndo(batch)
                                lastUndoBatch = null
                                if (currentSoundEnabled) audioFeedback.playUndoTone()
                            }
                        },
                        onDismiss = { lastUndoBatch = null }
                    )

                    // Permission prompt OR live Mic Capture card with RMS waveform
                    if (!hasAudioPermission) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.MicOff,
                                        contentDescription = null,
                                        tint = appColors.dangerAccent
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) {
                                            "ভয়েস সার্চের জন্য মাইক্রোফোন অনুমতি প্রয়োজন"
                                        } else {
                                            "Microphone permission is required for voice billing"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = appColors.dangerAccent
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("voice_grant_mic_btn")
                                    ) {
                                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isBn) "অনুমতি দিন" else "Allow Mic")
                                    }
                                    if (permissionDeniedExplicitly) {
                                        OutlinedButton(
                                            onClick = {
                                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                    data = Uri.fromParts("package", context.packageName, null)
                                                }
                                                runCatching { context.startActivity(intent) }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isBn) "সেটিংস খুলুন" else "Open Settings")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isListening) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else appColors.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isListening) MaterialTheme.colorScheme.primary else appColors.cardBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isListening) appColors.dangerAccent else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .scale(if (isListening) pulseScale else 1f)
                                        .clip(CircleShape)
                                        .clickable {
                                            consecutiveSilenceCount = 0
                                            if (isListening) {
                                                runCatching { speechRecognizer?.stopListening() }
                                                isListening = false
                                                rmsLevel = 0f
                                            } else {
                                                startListening(localeOption)
                                            }
                                        }
                                        .testTag("voice_mic_toggle_btn")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                                            contentDescription = if (isListening) {
                                                if (isBn) "শোনা থামান" else "Stop listening"
                                            } else {
                                                if (isBn) "আবার বলুন" else "Tap to speak"
                                            },
                                            tint = if (isListening) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                isListening -> if (isBn) "শুনছি... কথা বলুন" else "Listening... Speak now"
                                                continuousMode && activeText.isBlank() -> if (isBn) "হ্যান্ডস-ফ্রি চালু — বলুন" else "Hands-Free ready"
                                                activeText.isNotBlank() -> if (isBn) "শনাক্তকৃত অর্ডার" else "Heard Order"
                                                else -> if (isBn) "মাইকে ট্যাপ করে অর্ডার বলুন" else "Tap mic & speak 1 or more items"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = if (isListening) MaterialTheme.colorScheme.primary else appColors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        VoiceRmsWaveformBars(rmsLevel = rmsLevel, isListening = isListening)
                                    }
                                    if (statusError != null) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = statusError!!,
                                            fontSize = 11.5.sp,
                                            color = appColors.dangerAccent
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Editable query box + manual Smart AI Boost action
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = activeText,
                            onValueChange = { updated ->
                                partialTranscript = ""
                                transcript = updated
                                lastHypotheses = if (updated.isBlank()) emptyList() else listOf(updated)
                                autoAiTriggeredForTranscript = ""
                                onResetAiBoost()
                                stagedLines = if (updated.isBlank()) {
                                    emptyList()
                                } else {
                                    VoiceQueryParser.buildStagedLines(
                                        rawSpeech = updated,
                                        products = products,
                                        isGlobalWholesaleMode = isGlobalWholesaleMode,
                                        learnedAliases = learnedAliasesMap
                                    )
                                }
                            },
                            label = {
                                Text(if (isBn) "ভয়েস বা টাইপ করে লিখুন" else "Spoken order (editable)")
                            },
                            placeholder = {
                                Text(if (isBn) "২ কেজি আলু, ৫০ টাকার চিনি" else "2 kg potato, 50 takar sugar")
                            },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (activeText.isNotBlank()) {
                                    IconButton(onClick = {
                                        transcript = ""
                                        partialTranscript = ""
                                        lastHypotheses = emptyList()
                                        stagedLines = emptyList()
                                        autoAiTriggeredForTranscript = ""
                                        onResetAiBoost()
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = if (isBn) "মুছুন" else "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.elevatedSurface,
                                unfocusedContainerColor = appColors.elevatedSurface
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voice_transcript_input")
                        )

                        if (activeText.isNotBlank()) {
                            val canTapAiBoost = aiBoostState !is VoiceAiBoostUiState.Loading && remainingAiCooldownSec <= 0
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (canTapAiBoost) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    appColors.elevatedSurface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (canTapAiBoost) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    } else {
                                        appColors.cardBorder
                                    }
                                ),
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = canTapAiBoost) {
                                        val hyps = lastHypotheses.ifEmpty { listOf(activeText) }
                                        triggerAiBoostForCurrent(activeText, hyps, allowAutoCommit = false)
                                    }
                                    .testTag("voice_ai_boost_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when {
                                        aiBoostState is VoiceAiBoostUiState.Loading -> {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(20.dp),
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                        remainingAiCooldownSec > 0 -> {
                                            Text(
                                                text = "${remainingAiCooldownSec}s",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textSecondary
                                            )
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = if (isBn) "AI বুস্ট" else "AI Boost",
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Inline AI Boost status feedback (Loading / Error) without clearing offline results
                    when (aiBoostState) {
                        is VoiceAiBoostUiState.Loading -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.infoTint,
                                border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(14.dp),
                                        color = appColors.infoAccent
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "AI দিয়ে অর্ডার মিলানো হচ্ছে..."
                                        } else {
                                            "AI Boost is matching your order..."
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.infoAccent
                                    )
                                }
                            }
                        }
                        is VoiceAiBoostUiState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightGoldTint,
                                border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("voice_ai_boost_error_banner")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = AiServiceConfig.voiceUnavailableMessage(isBn),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = appColors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (remainingAiCooldownSec > 0) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "${remainingAiCooldownSec}s",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.warningAccent
                                            )
                                        }
                                    }
                                    if (BuildConfig.DEBUG && aiBoostState.isAppCheckError) {
                                        val localDebugToken = remember { readLocalAppCheckDebugToken(context) }
                                        if (!localDebugToken.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", localDebugToken))
                                                    Toast.makeText(
                                                        context,
                                                        if (isBn) "App Check ডিবাগ টোকেন কপি করা হয়েছে" else "App Check debug token copied",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 36.dp)
                                                    .testTag("voice_ai_copy_debug_token_btn")
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (isBn) "ডিবাগ টোকেন কপি করুন" else "Copy Debug Token",
                                                    fontSize = 11.5.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> Unit
                    }

                    // Staged multi-item / single-item order cards OR interactive tappable examples
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 120.dp, max = 270.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        if (activeText.isBlank() && stagedLines.isEmpty()) {
                            item {
                                VoiceInteractiveExamplesCard(
                                    isBn = isBn,
                                    onTapExampleOrder = { sample ->
                                        partialTranscript = ""
                                        transcript = sample
                                        lastHypotheses = listOf(sample)
                                        autoAiTriggeredForTranscript = ""
                                        onResetAiBoost()
                                        stagedLines = VoiceQueryParser.buildStagedLines(
                                            rawSpeech = sample,
                                            products = products,
                                            isGlobalWholesaleMode = isGlobalWholesaleMode,
                                            learnedAliases = learnedAliasesMap
                                        )
                                    },
                                    onTapExampleCommand = { cmd ->
                                        executeBillCommands(listOf(cmd), clearTranscriptOnPureCommand = false)
                                    }
                                )
                            }
                        } else {
                            items(stagedLines, key = { it.clauseId }) { line ->
                                StagedVoiceLineCard(
                                    line = line,
                                    isGlobalWholesaleMode = isGlobalWholesaleMode,
                                    isBn = isBn,
                                    canTriggerAi = activeText.isNotBlank() &&
                                        aiBoostState !is VoiceAiBoostUiState.Loading &&
                                        remainingAiCooldownSec <= 0,
                                    onAdjustQty = { deltaSign ->
                                        stagedLines = stagedLines.map { existing ->
                                            if (existing.clauseId != line.clauseId || existing.selectedMatch == null) {
                                                existing
                                            } else {
                                                adjustStagedLineQty(existing, deltaSign, isGlobalWholesaleMode)
                                            }
                                        }
                                    },
                                    onSelectAlternate = { altMatch ->
                                        stagedLines = stagedLines.map { existing ->
                                            if (existing.clauseId != line.clauseId) {
                                                existing
                                            } else {
                                                swapStagedLineAlternate(existing, altMatch, isGlobalWholesaleMode)
                                            }
                                        }
                                        val spokenPhrase = line.parsedClause.productQuery.ifBlank { line.rawClause }.trim()
                                        if (spokenPhrase.length >= VoiceAliasStore.MIN_PHRASE_LENGTH) {
                                            coroutineScope.launch {
                                                val saved = VoiceAliasStore.learnAlias(
                                                    context = context,
                                                    spokenPhrase = spokenPhrase,
                                                    product = altMatch.product
                                                )
                                                if (saved != null) {
                                                    val prodLabel = if (isBn && altMatch.product.nameBn.isNotBlank()) {
                                                        altMatch.product.nameBn
                                                    } else {
                                                        altMatch.product.nameEn.ifBlank { altMatch.product.nameBn }
                                                    }
                                                    commandFeedback = VoiceFeedbackBannerState(
                                                        message = if (isBn) {
                                                            "মনে রাখা হয়েছে: \"${saved.displayPhrase}\" → $prodLabel"
                                                        } else {
                                                            "Learned for next time: \"${saved.displayPhrase}\" → $prodLabel"
                                                        },
                                                        learnedAliasIdToUndo = saved.id
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onAddLine = {
                                        commitLinesWithFeedback(listOf(line), clearAllStaged = false)
                                    },
                                    onRemoveLine = {
                                        stagedLines = stagedLines.filterNot { it.clauseId == line.clauseId }
                                    },
                                    onFilterClause = { queryText ->
                                        onApplyAsSearchFilter(queryText)
                                        closeSheet()
                                    },
                                    onRequestAiBoost = {
                                        val hyps = lastHypotheses.ifEmpty { listOf(activeText) }
                                        triggerAiBoostForCurrent(activeText, hyps, allowAutoCommit = false)
                                    }
                                )
                            }
                        }
                    }

                    // Bottom CTA bar: Add All (N)
                    if (matchedLines.isNotEmpty()) {
                        Button(
                            onClick = { commitLinesWithFeedback(matchedLines, clearAllStaged = true) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("voice_add_all_btn")
                        ) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (matchedLines.size == 1) {
                                    if (isBn) {
                                        "কার্টে যোগ করুন • ₹${PosCartLogic.formatCleanNumber(stagedTotalAmount)}"
                                    } else {
                                        "Add to Cart • ₹${PosCartLogic.formatCleanNumber(stagedTotalAmount)}"
                                    }
                                } else {
                                    if (isBn) {
                                        "সব যোগ করুন (${matchedLines.size}) • ₹${PosCartLogic.formatCleanNumber(stagedTotalAmount)}"
                                    } else {
                                        "Add All (${matchedLines.size}) • ₹${PosCartLogic.formatCleanNumber(stagedTotalAmount)}"
                                    }
                                },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Live expandable bill summary inside the dialog
                    VoiceLiveBillBar(
                        cartItems = cartItems,
                        selectedCustomerName = selectedCustomerName,
                        selectedPaymentMode = selectedPaymentMode,
                        discountLabel = discountLabel,
                        payableTotal = payableTotal,
                        isBn = isBn,
                        onAdjustCartItemQty = onAdjustCartItemQty,
                        onRemoveCartItem = onRemoveCartItem,
                        onOpenViewBill = {
                            isDialogActive.value = false
                            audioFeedback.stopSpeaking()
                            runCatching { speechRecognizer?.cancel() }
                            onResetAiBoost()
                            onOpenViewBill()
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val firstQuery = stagedLines.firstOrNull()?.parsedClause?.productQuery
                            ?.ifBlank { activeText }
                            .orEmpty()
                        if (firstQuery.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    onApplyAsSearchFilter(firstQuery)
                                    closeSheet()
                                },
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .testTag("voice_apply_filter_btn")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isBn) "POS-এ খুঁজুন" else "Filter in POS",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        OutlinedButton(
                            onClick = { closeSheet() },
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("voice_done_btn")
                        ) {
                            Text(if (isBn) "সম্পন্ন" else "Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun adjustStagedLineQty(
    line: StagedVoiceLine,
    deltaSign: Int,
    isGlobalWholesaleMode: Boolean
): StagedVoiceLine {
    val match = line.selectedMatch ?: return line
    val unitLower = line.unitType.trim().lowercase(Locale.ROOT)
    val step = when (unitLower) {
        "kg", "l", "ltr", "liter", "litre" -> 0.5
        "gm", "g", "gram", "ml" -> 100.0
        else -> 1.0
    }
    val minQty = when (unitLower) {
        "kg", "l", "ltr", "liter", "litre" -> 0.25
        "gm", "g", "gram", "ml" -> 50.0
        else -> 1.0
    }
    val nextQty = (line.quantity + (deltaSign * step)).coerceAtLeast(minQty)
    val unitPrice = PosCartLogic.resolveEffectiveUnitPrice(
        product = match.product,
        unitType = line.unitType,
        isWholesale = isGlobalWholesaleMode
    )
    return line.copy(
        quantity = nextQty,
        targetRupeeAmount = null,
        exactSubtotalOverride = null,
        estimatedTotal = unitPrice * nextQty
    )
}

private fun swapStagedLineAlternate(
    line: StagedVoiceLine,
    chosenAlternate: VoiceProductMatch,
    isGlobalWholesaleMode: Boolean
): StagedVoiceLine {
    val pricing = VoiceQueryParser.resolvePricingForProduct(
        clause = line.parsedClause,
        product = chosenAlternate.product,
        isGlobalWholesaleMode = isGlobalWholesaleMode
    )
    val updatedSelected = chosenAlternate.copy(
        suggestedQty = pricing.quantity,
        suggestedUnit = pricing.unitType,
        targetRupeeAmount = pricing.targetRupeeAmount,
        exactSubtotalOverride = pricing.exactSubtotalOverride,
        estimatedTotal = pricing.estimatedTotal
    )
    val nextAlternates = buildList {
        line.selectedMatch?.let { add(it) }
        addAll(line.alternateMatches.filterNot { it.product.id == chosenAlternate.product.id })
    }.take(3)

    return line.copy(
        selectedMatch = updatedSelected,
        alternateMatches = nextAlternates,
        quantity = pricing.quantity,
        unitType = pricing.unitType,
        targetRupeeAmount = pricing.targetRupeeAmount,
        exactSubtotalOverride = pricing.exactSubtotalOverride,
        estimatedTotal = pricing.estimatedTotal,
        confidence = VoiceMatchConfidence.HIGH
    )
}
