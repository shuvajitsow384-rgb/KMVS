package com.example.ui.screens.settings

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiServiceConfig
import com.example.data.ai.DirectGeminiRestClient
import com.example.data.ai.GeminiKeyCloudClearResult
import com.example.data.ai.GeminiKeyCloudSyncManager
import com.example.data.ai.GeminiKeyCloudWriteResult
import com.example.data.ai.GeminiKeySource
import com.example.data.ai.GeminiKeyTestResult
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cross-device Gemini Free API Key configuration card in Settings → App & System.
 *
 * - Syncs in real time across authorized phone and tablet devices via `private_ai_config/gemini`.
 * - Admin / Owner devices can paste, reveal, save & sync, test, and clear the key across all devices.
 * - Non-admin Staff devices receive the synced key automatically in the background for AI Business
 *   Advisor, Ask AI, and Smart Voice Billing, while this card remains strictly masked & read-only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeminiAiSettingsCard(
    isBn: Boolean,
    isAdminOrOwner: Boolean,
    currentUserEmail: String = "",
    currentUserName: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val restClient = remember { DirectGeminiRestClient() }

    val keyState by AiServiceConfig.keyState.collectAsState()
    val savedKey = keyState.activeKey
    val hasSavedKey = keyState.hasActiveKey
    val isCloudSynced = hasSavedKey && keyState.source == GeminiKeySource.CLOUD_SYNCED

    var draftKey by remember { mutableStateOf(if (isAdminOrOwner) savedKey else "") }
    var showKeyPlain by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<GeminiKeyTestResult?>(null) }

    // Keep Admin's input field in sync when a key arrives or is cleared from another device.
    LaunchedEffect(savedKey, isAdminOrOwner) {
        if (isAdminOrOwner) {
            draftKey = savedKey
        } else {
            draftKey = ""
            showKeyPlain = false
        }
    }

    val cleanedDraft = if (isAdminOrOwner) AiServiceConfig.sanitizeUserApiKey(draftKey).orEmpty() else ""
    val hasUnsavedChanges = isAdminOrOwner && cleanedDraft != savedKey
    val needsCloudPush = isAdminOrOwner && hasSavedKey && !isCloudSynced && !hasUnsavedChanges
    val isBusy = isTesting || isSyncing
    val purpleAccent = Color(0xFF6D28D9)

    val formattedUpdatedTime = remember(keyState.updatedAtMs) {
        if (keyState.updatedAtMs > 0L) {
            runCatching {
                SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                    .format(Date(keyState.updatedAtMs))
            }.getOrDefault("")
        } else {
            ""
        }
    }

    SettingsCardContainer(modifier = modifier.testTag("settings_gemini_key_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsLeadingBadge(
                icon = Icons.Default.AutoAwesome,
                bgColor = purpleAccent.copy(alpha = 0.14f),
                iconTint = purpleAccent
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "Gemini AI (ফ্রি API কী)" else "Gemini AI (Free API Key)",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isBn) {
                        "AI অ্যাডভাইজার, Ask AI ও ভয়েস বিলিং-এর জন্য"
                    } else {
                        "Powers AI Business Advisor, Ask AI & Smart Voice Billing"
                    },
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Active Mode & Cloud Sync Status Pill
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = when {
                isCloudSynced -> SettingsPalette.GreenSoftBg
                hasSavedKey -> SettingsPalette.AmberSoftBg
                else -> SettingsPalette.ElevatedSurface
            },
            border = BorderStroke(
                1.dp,
                when {
                    isCloudSynced -> SettingsPalette.Green.copy(alpha = 0.45f)
                    hasSavedKey -> SettingsPalette.AmberText.copy(alpha = 0.45f)
                    else -> SettingsPalette.CardBorder
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_gemini_key_status_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when {
                        isCloudSynced -> Icons.Default.CloudDone
                        hasSavedKey -> Icons.Default.CloudUpload
                        else -> Icons.Default.AutoAwesome
                    },
                    contentDescription = null,
                    tint = when {
                        isCloudSynced -> SettingsPalette.Green
                        hasSavedKey -> SettingsPalette.AmberText
                        else -> purpleAccent
                    },
                    modifier = Modifier.size(17.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isCloudSynced -> {
                                if (isBn) {
                                    "সক্রিয়: সব ডিভাইসে সিঙ্ক হয়েছে (${keyState.maskedPreview})"
                                } else {
                                    "Active: Synced across devices (${keyState.maskedPreview})"
                                }
                            }
                            hasSavedKey -> {
                                if (isBn) {
                                    "এই ডিভাইসে সক্রিয় (${keyState.maskedPreview}) • ক্লাউড সিঙ্ক বাকি"
                                } else {
                                    "Active on this device (${keyState.maskedPreview}) • Pending cloud sync"
                                }
                            }
                            else -> {
                                if (isBn) {
                                    "ডিফল্ট: Firebase AI Logic (কোনো ব্যক্তিগত কী সিঙ্ক করা নেই)"
                                } else {
                                    "Default: Firebase AI Logic (no personal key synced)"
                                }
                            }
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isCloudSynced -> SettingsPalette.Green
                            hasSavedKey -> SettingsPalette.AmberText
                            else -> SettingsPalette.TextPrimary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = buildList {
                        add("Model: ${AiServiceConfig.PRIMARY_FAST_MODEL}")
                        if (isCloudSynced && keyState.updatedByName.isNotBlank()) {
                            add(if (isBn) "দ্বারা: ${keyState.updatedByName}" else "By ${keyState.updatedByName}")
                        }
                        if (isCloudSynced && formattedUpdatedTime.isNotBlank()) {
                            add(formattedUpdatedTime)
                        }
                    }
                    Text(
                        text = metaParts.joinToString(" • "),
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = SettingsPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isAdminOrOwner) {
            Text(
                text = if (isBn) {
                    "Google AI Studio-র ফ্রি API কী একবার সেভ করলে আপনার ফোন ও ট্যাবলেট সব অনুমোদিত ডিভাইসে স্বয়ংক্রিয়ভাবে সিঙ্ক হয়ে যাবে। মুছে ফেললে সব ডিভাইসে Firebase AI ব্যবহার হবে।"
                } else {
                    "Save your Free-tier Google AI Studio API key once and it syncs automatically to your phone and counter tablet. Clear it to switch all devices back to Firebase AI Logic."
                },
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = SettingsPalette.TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = draftKey,
                onValueChange = {
                    draftKey = it
                    testResult = null
                },
                enabled = !isSyncing,
                label = {
                    Text(
                        text = "Gemini API Key (AIza... / AQ...)",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                placeholder = {
                    Text(
                        text = "AIzaSy... / AQ.Ab8...",
                        fontSize = 12.5.sp,
                        color = SettingsPalette.TextSecondary
                    )
                },
                singleLine = true,
                visualTransformation = if (showKeyPlain) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false
                ),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                val pasted = AiServiceConfig.sanitizeUserApiKey(clipText).orEmpty()
                                if (pasted.isNotEmpty()) {
                                    draftKey = pasted
                                    testResult = null
                                    Toast.makeText(
                                        context,
                                        if (isBn) "ক্লিপবোর্ড থেকে পেস্ট হয়েছে" else "Pasted from clipboard",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "ক্লিপবোর্ডে কোনো টেক্সট নেই" else "Clipboard is empty",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = !isSyncing,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("settings_gemini_key_paste_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = if (isBn) "কী পেস্ট করুন" else "Paste API key",
                                tint = purpleAccent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { showKeyPlain = !showKeyPlain },
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("settings_gemini_key_visibility_button")
                        ) {
                            Icon(
                                imageVector = if (showKeyPlain) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showKeyPlain) {
                                    if (isBn) "কী লুকান" else "Hide API key"
                                } else {
                                    if (isBn) "কী দেখুন" else "Show API key"
                                },
                                tint = SettingsPalette.TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_gemini_key_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Responsive Admin action buttons (wraps cleanly at 360dp + large font scales)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val toSave = AiServiceConfig.validateUserApiKeyForCloudSync(draftKey)
                        if (toSave == null) {
                            Toast.makeText(
                                context,
                                if (isBn) {
                                    "সঠিক Gemini API কী পেস্ট করুন (১২-২৫৬ অক্ষর)"
                                } else {
                                    "Please paste a valid Gemini API key (12–256 chars)"
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                            return@Button
                        }
                        isSyncing = true
                        testResult = null
                        scope.launch {
                            val result = GeminiKeyCloudSyncManager.saveAndSyncGeminiKey(
                                context = context,
                                rawKey = toSave,
                                updatedByEmail = currentUserEmail,
                                updatedByName = currentUserName
                            )
                            isSyncing = false
                            when (result) {
                                is GeminiKeyCloudWriteResult.Synced -> {
                                    draftKey = result.apiKey
                                    Toast.makeText(
                                        context,
                                        if (isBn) {
                                            "কী সেভ ও সব ডিভাইসে সিঙ্ক হয়েছে"
                                        } else {
                                            "Gemini API key saved & synced to all devices"
                                        },
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                is GeminiKeyCloudWriteResult.SavedLocallyPendingCloud -> {
                                    draftKey = result.apiKey
                                    Toast.makeText(
                                        context,
                                        if (isBn) {
                                            "এই ডিভাইসে সেভ হয়েছে; ইন্টারনেট পেলে সিঙ্ক হবে"
                                        } else {
                                            "Saved on this device; cloud sync pending"
                                        },
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                is GeminiKeyCloudWriteResult.InvalidKey -> {
                                    Toast.makeText(context, result.reason, Toast.LENGTH_SHORT).show()
                                }
                                is GeminiKeyCloudWriteResult.PermissionDenied -> {
                                    Toast.makeText(context, result.reason, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    enabled = cleanedDraft.isNotBlank() && (hasUnsavedChanges || needsCloudPush || !hasSavedKey) && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = purpleAccent,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_gemini_key_save_button")
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "সিঙ্ক হচ্ছে..." else "Syncing...",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = when {
                                needsCloudPush && isBn -> "ক্লাউডে সিঙ্ক করুন"
                                needsCloudPush -> "Sync to Cloud"
                                isBn -> "সেভ ও সিঙ্ক করুন"
                                else -> "Save & Sync"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val candidate = cleanedDraft.ifBlank { savedKey }
                        if (candidate.isBlank()) {
                            Toast.makeText(
                                context,
                                if (isBn) "আগে একটি কী পেস্ট করুন" else "Paste an API key first",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@OutlinedButton
                        }
                        isTesting = true
                        testResult = null
                        scope.launch {
                            val result = restClient.testApiKey(
                                rawKey = candidate,
                                modelName = AiServiceConfig.PRIMARY_FAST_MODEL
                            )
                            testResult = result
                            isTesting = false
                        }
                    },
                    enabled = (cleanedDraft.isNotBlank() || hasSavedKey) && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_gemini_key_test_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = purpleAccent
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "পরীক্ষা হচ্ছে..." else "Testing...",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = if (isBn) "কী পরীক্ষা করুন" else "Test Key",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                if (hasSavedKey) {
                    TextButton(
                        onClick = {
                            isSyncing = true
                            testResult = null
                            scope.launch {
                                val clearResult = GeminiKeyCloudSyncManager.clearSyncedGeminiKey(context)
                                isSyncing = false
                                when (clearResult) {
                                    GeminiKeyCloudClearResult.ClearedEverywhere -> {
                                        draftKey = ""
                                        Toast.makeText(
                                            context,
                                            if (isBn) {
                                                "সব ডিভাইস থেকে API কী মুছে ফেলা হয়েছে"
                                            } else {
                                                "API key cleared across all devices"
                                            },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    is GeminiKeyCloudClearResult.ClearedLocallyPendingCloud -> {
                                        draftKey = ""
                                        Toast.makeText(
                                            context,
                                            if (isBn) {
                                                "এই ডিভাইস থেকে মুছে ফেলা হয়েছে; ক্লাউড সিঙ্ক বাকি"
                                            } else {
                                                clearResult.reason
                                            },
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                    is GeminiKeyCloudClearResult.PermissionDenied -> {
                                        Toast.makeText(context, clearResult.reason, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        },
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("settings_gemini_key_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = SettingsPalette.RedText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "সব ডিভাইস থেকে মুছুন" else "Clear All",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.RedText,
                            maxLines = 1
                        )
                    }
                }
            }
        } else {
            // Staff Read-Only Mode: never exposes raw API key or edit/clear controls.
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SettingsPalette.ElevatedSurface,
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_gemini_key_staff_readonly_notice")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = SettingsPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (hasSavedKey) {
                            if (isBn) {
                                "স্টোর মালিক/অ্যাডমিন দ্বারা পরিচালিত। সিঙ্ক করা ফ্রি API কী-টি AI অ্যাডভাইজার, Ask AI ও ভয়েস বিলিং-এ স্বয়ংক্রিয়ভাবে কাজ করছে।"
                            } else {
                                "Managed by Store Owner/Admin. This synced key is active automatically for AI Business Advisor, Ask AI, and Smart Voice Billing."
                            }
                        } else {
                            if (isBn) {
                                "এখনো কোনো ফ্রি Gemini API কী সিঙ্ক করা হয়নি। স্টোর মালিক বা অ্যাডমিনকে তাঁদের সেটিংস থেকে কী সেভ করতে বলুন।"
                            } else {
                                "No synced Free Gemini key yet. Ask your Store Owner or Admin to save one from their device Settings."
                            }
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = SettingsPalette.TextSecondary
                    )
                }
            }

            if (hasSavedKey) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        isTesting = true
                        testResult = null
                        scope.launch {
                            val result = restClient.testApiKey(
                                rawKey = savedKey,
                                modelName = AiServiceConfig.PRIMARY_FAST_MODEL
                            )
                            testResult = result
                            isTesting = false
                        }
                    },
                    enabled = !isTesting,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_gemini_key_test_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = purpleAccent
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "পরীক্ষা হচ্ছে..." else "Testing...",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = if (isBn) "সংযোগ পরীক্ষা করুন" else "Test Connection",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Non-sensitive cloud sync notice (if offline or waiting to sync)
        val syncError = keyState.lastSyncError
        AnimatedVisibility(visible = !syncError.isNullOrBlank()) {
            if (!syncError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SettingsPalette.AmberSoftBg,
                    border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_gemini_key_sync_warning")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = SettingsPalette.AmberText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = AiServiceConfig.redactForLog(syncError),
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                }
            }
        }

        // Live Test Result Banner
        AnimatedVisibility(visible = testResult != null) {
            val res = testResult
            if (res != null) {
                Spacer(modifier = Modifier.height(10.dp))
                when (res) {
                    is GeminiKeyTestResult.Success -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SettingsPalette.GreenSoftBg,
                            border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_gemini_key_test_success")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = SettingsPalette.Green,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = if (isBn) {
                                        "সংযুক্ত হয়েছে! (${res.modelName} • ${res.latencyMs}ms)"
                                    } else {
                                        "Connected! Free key works (${res.modelName} • ${res.latencyMs}ms)"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.Green
                                )
                            }
                        }
                    }

                    is GeminiKeyTestResult.Failure -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SettingsPalette.AmberSoftBg,
                            border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_gemini_key_test_failure")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = SettingsPalette.AmberText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = res.summary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.TextPrimary
                                    )
                                }
                                if (res.technicalDetails.isNotBlank()) {
                                    Text(
                                        text = AiServiceConfig.redactForLog(res.technicalDetails),
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = SettingsPalette.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = SettingsPalette.TextSecondary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (isAdminOrOwner) {
                    if (isBn) {
                        "সব অনুমোদিত ডিভাইসে গোপনভাবে সিঙ্ক করা • শুধুমাত্র মালিক/অ্যাডমিন পরিবর্তন করতে পারবেন"
                    } else {
                        "Synced privately across authorized devices • Admin/Owner edit only"
                    }
                } else {
                    if (isBn) {
                        "স্টাফদের জন্য শুধুমাত্র দেখার অনুমতি • মালিক বা অ্যাডমিন পরিবর্তন করতে পারবেন"
                    } else {
                        "Read-only for staff • Only Store Owner or Admin can edit or clear"
                    }
                },
                fontSize = 11.sp,
                color = SettingsPalette.TextSecondary
            )
        }
    }
}
