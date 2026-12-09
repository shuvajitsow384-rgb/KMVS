package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.ui.theme.appColors
import com.example.util.CustomerNotificationService
import com.example.util.NotificationChannel
import com.example.util.NotificationUiFeedback
import com.example.util.PendingNotificationPrompt
import kotlinx.coroutines.delay

/**
 * Activity-level notification coordinator hosted at the root of MainAppScreen so that:
 * 1. The one-tap "Send SMS to {name}?" prompt renders in a top-level Dialog above all
 *    screens, ReceiptModal overlays, and CustomerLedgerDialog windows.
 * 2. Every error/skip snackbar from CustomerNotificationService renders in a non-focusable
 *    bottom Popup so feedback is NEVER hidden behind a Dialog or lost silently.
 */
@Composable
fun SmsRuntimeCoordinator(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pendingPrompt by CustomerNotificationService.pendingPrompt.collectAsState()
    val feedback by CustomerNotificationService.uiFeedback.collectAsState()

    LaunchedEffect(feedback?.id) {
        val current = feedback ?: return@LaunchedEffect
        val timeoutMs = when (current) {
            is NotificationUiFeedback.Info -> 4_500L
            is NotificationUiFeedback.Error -> 9_000L
        }
        delay(timeoutMs)
        CustomerNotificationService.dismissFeedback(current.id)
    }

    pendingPrompt?.let { prompt ->
        OneTapSendNotificationDialog(
            prompt = prompt,
            onSendSms = {
                CustomerNotificationService.confirmPrompt(context, NotificationChannel.SMS)
            },
            onSendWhatsApp = {
                CustomerNotificationService.confirmPrompt(context, NotificationChannel.WHATSAPP)
            },
            onSkip = {
                CustomerNotificationService.skipPrompt()
            }
        )
    }

    if (feedback != null) {
        Popup(
            alignment = Alignment.BottomCenter,
            properties = PopupProperties(
                focusable = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedVisibility(
                    visible = feedback != null,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    val current = feedback ?: return@AnimatedVisibility
                    NotificationFeedbackSnackbarCard(
                        feedback = current,
                        onDismiss = { CustomerNotificationService.dismissFeedback(current.id) },
                        onAction = { phone, msg, channel ->
                            CustomerNotificationService.dismissFeedback(current.id)
                            val err = current as? NotificationUiFeedback.Error
                            if (err != null && err.useBackgroundSmsRetry && CustomerNotificationService.hasSendSmsPermission(context)) {
                                CustomerNotificationService.sendBackgroundSms(
                                    context = context,
                                    customerId = err.retryCustomerId.orEmpty(),
                                    customerName = err.retryCustomerName.orEmpty().ifBlank { "Customer" },
                                    normalizedPhone = phone,
                                    message = msg,
                                    entryId = err.retryEntryId,
                                    isBn = current.isBn,
                                    label = "SnackbarBackgroundRetry"
                                )
                            } else {
                                CustomerNotificationService.send(
                                    context = context,
                                    message = msg,
                                    rawPhone = phone,
                                    channel = channel,
                                    isBn = current.isBn,
                                    label = "SnackbarAction"
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OneTapSendNotificationDialog(
    prompt: PendingNotificationPrompt,
    onSendSms: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onSkip: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Dialog(
        onDismissRequest = onSkip,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 460.dp)
                .testTag("one_tap_sms_prompt_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.navyPrimary.copy(alpha = 0.12f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sms,
                            contentDescription = null,
                            tint = appColors.navyPrimary,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (prompt.isBn) {
                                "${prompt.customerName}-কে SMS পাঠাবেন?"
                            } else {
                                "Send SMS to ${prompt.customerName}?"
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = prompt.phone,
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onSkip,
                        modifier = Modifier.testTag("prompt_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = if (prompt.isBn) "বাদ দিন" else "Skip",
                            tint = appColors.textSecondary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.subtleSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    Text(
                        text = prompt.message,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = appColors.textPrimary,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onSendSms,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.navyPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("prompt_send_sms_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Sms,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (prompt.isBn) "SMS পাঠান" else "Send SMS",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = onSendWhatsApp,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF15803D),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("prompt_send_whatsapp_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Chat,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "WhatsApp",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                TextButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("prompt_skip_button")
                ) {
                    Text(
                        text = if (prompt.isBn) "এখন নয় (বাদ দিন)" else "Skip",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textSecondary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationFeedbackSnackbarCard(
    feedback: NotificationUiFeedback,
    onDismiss: () -> Unit,
    onAction: (phone: String, message: String, channel: NotificationChannel) -> Unit
) {
    val isError = feedback is NotificationUiFeedback.Error
    val containerColor = if (isError) Color(0xFF2D1618) else Color(0xFF1E293B)
    val accentColor = if (isError) Color(0xFFF87171) else Color(0xFF60A5FA)
    val icon = if (isError) Icons.Filled.ErrorOutline else Icons.Filled.Info

    val messageText = when (feedback) {
        is NotificationUiFeedback.Error -> feedback.reason
        is NotificationUiFeedback.Info -> feedback.message
    }

    val actionPhone = when (feedback) {
        is NotificationUiFeedback.Error -> feedback.fallbackPhone
        is NotificationUiFeedback.Info -> feedback.retryPhone
    }
    val actionMessage = when (feedback) {
        is NotificationUiFeedback.Error -> feedback.fallbackMessage
        is NotificationUiFeedback.Info -> feedback.retryMessage
    }
    val actionChannel = when (feedback) {
        is NotificationUiFeedback.Error -> feedback.fallbackChannel
        is NotificationUiFeedback.Info -> feedback.retryChannel
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .testTag("sms_feedback_snackbar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = messageText,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("sms_feedback_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!actionPhone.isNullOrBlank() && !actionMessage.isNullOrBlank() && actionChannel != null) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = { onAction(actionPhone, actionMessage, actionChannel) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = Color(0xFF111827)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sms_fallback_app_button")
                    ) {
                        Icon(
                            imageVector = if (actionChannel == NotificationChannel.WHATSAPP) Icons.Filled.Chat else Icons.Filled.Sms,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val isBgRetry = (feedback as? NotificationUiFeedback.Error)?.useBackgroundSmsRetry == true
                        val label = when {
                            isBgRetry -> if (feedback.isBn) "আবার পাঠান (Retry SMS)" else "Retry SMS"
                            actionChannel == NotificationChannel.SMS -> if (feedback.isBn) "SMS দিয়ে পাঠান" else "Send via SMS"
                            else -> if (feedback.isBn) "WhatsApp-এ পাঠান" else "Send via WhatsApp"
                        }
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dialog opened from Settings -> "Send test SMS" so the shopkeeper can verify SMS composition
 * and launching via the exact same CustomerNotificationService pipeline.
 */
@Composable
fun SendTestSmsDialog(
    isBn: Boolean,
    storeName: String,
    smsLang: String,
    upiVpa: String = "",
    creditDays: Int = com.example.util.KhataUtils.DEFAULT_GLOBAL_GRACE_DAYS,
    monthlyInterestRate: Double = com.example.util.KhataUtils.DEFAULT_GLOBAL_INTEREST_RATE,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var phoneInput by remember { mutableStateOf("") }
    val resolvedUpiVpa = remember(upiVpa, context) {
        upiVpa.trim().ifBlank {
            com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context).upiVpa
        }
    }
    val resolvedCreditDays = remember(creditDays, context) {
        if (creditDays > 0) creditDays else com.example.util.KhataUtils.getGlobalGraceDays(context)
    }
    val resolvedRate = remember(monthlyInterestRate, context) {
        if (monthlyInterestRate >= 0.0) monthlyInterestRate else com.example.util.KhataUtils.getGlobalInterestRate(context)
    }
    val normalizedPhone = remember(phoneInput) {
        CustomerNotificationService.normalizePhoneNumber(phoneInput)
    }
    val shortSmsEnabled = remember(context) {
        com.example.ui.screens.StorePreferences.isShortKhataSmsEnabled(context)
    }
    val sampleMessage = remember(storeName, resolvedUpiVpa, resolvedCreditDays, resolvedRate, shortSmsEnabled) {
        CustomerNotificationService.buildTestMessage(
            shopName = storeName,
            upiVpa = resolvedUpiVpa,
            creditDays = resolvedCreditDays,
            monthlyInterestRate = resolvedRate,
            shortSms = shortSmsEnabled
        )
    }
    val estimatedParts = remember(sampleMessage) {
        CustomerNotificationService.estimateSmsParts(sampleMessage)
    }
    val testResult by CustomerNotificationService.lastTestSmsResult.collectAsState()

    DisposableEffect(Unit) {
        CustomerNotificationService.clearTestSmsResult()
        onDispose {
            CustomerNotificationService.clearTestSmsResult()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Sms,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "টেস্ট SMS পাঠান" else "Send Test SMS",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isBn) {
                        "মোবাইল নম্বর লিখুন। সরাসরি ব্যাকগ্রাউন্ড SMS পাঠিয়ে exact result code এবং কোন SIM ব্যবহার হয়েছে তা দেখাবে।"
                    } else {
                        "Enter a mobile number to send a real test SMS and inspect the exact SmsManager result code and SIM used."
                    },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text(if (isBn) "মোবাইল নম্বর" else "Phone Number") },
                    placeholder = { Text("98765 43210") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    isError = phoneInput.isNotBlank() && normalizedPhone == null,
                    supportingText = {
                        when {
                            phoneInput.isBlank() -> Text(
                                if (isBn) "সবসময় +91 এবং শেষ ১০ সংখ্যা ব্যবহার হবে"
                                else "Always normalized to E.164 (+91 + last 10 digits)"
                            )
                            normalizedPhone != null -> Text(
                                text = if (isBn) "পাঠানো হবে: $normalizedPhone" else "E.164 recipient: $normalizedPhone",
                                color = MaterialTheme.appColors.successGreen
                            )
                            else -> Text(
                                text = if (isBn) "সঠিক ১০ সংখ্যার মোবাইল নম্বর দিন" else "Enter a valid 10-digit mobile number",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_sms_phone_input")
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = if (isBn) {
                                "মেসেজ প্রিভিউ (${sampleMessage.length} অক্ষর • ~$estimatedParts SMS part):"
                            } else {
                                "Message Preview (${sampleMessage.length} chars • ~$estimatedParts SMS part${if (estimatedParts == 1) "" else "s"}):"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sampleMessage,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 16.sp
                        )
                    }
                }

                testResult?.let { res ->
                    val statusBg = when {
                        res.isPending -> MaterialTheme.appColors.infoTint
                        res.succeeded == true -> MaterialTheme.appColors.successGreen.copy(alpha = 0.14f)
                        else -> MaterialTheme.appColors.lightRedTint
                    }
                    val statusBorder = when {
                        res.isPending -> MaterialTheme.appColors.infoAccent.copy(alpha = 0.45f)
                        res.succeeded == true -> MaterialTheme.appColors.successGreen.copy(alpha = 0.5f)
                        else -> MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f)
                    }
                    val statusFg = when {
                        res.isPending -> MaterialTheme.appColors.infoAccent
                        res.succeeded == true -> MaterialTheme.appColors.successGreen
                        else -> MaterialTheme.appColors.dangerAccent
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusBg,
                        border = BorderStroke(1.dp, statusBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_sms_result_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (res.isPending) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = statusFg
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (res.succeeded == true) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = statusFg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        res.isPending -> if (isBn) "SMS পাঠানো হচ্ছে..." else "Sending test SMS..."
                                        res.succeeded == true -> if (isBn) "SMS সফলভাবে পাঠানো হয়েছে" else "Test SMS sent"
                                        else -> if (isBn) "ব্যর্থ: ${res.readableReason}" else "Failed: ${res.readableReason}"
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = statusFg
                                )
                            }

                            if (!res.isPending && res.resultCode != null) {
                                Text(
                                    text = "Result code: ${res.resultCodeName} (${res.resultCode})",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            val subSuffix = if (res.subscriptionId > 0) " [subId=${res.subscriptionId}]" else ""
                            Text(
                                text = "SIM used: ${res.simLabel}$subSuffix",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "To: ${res.phone} (${res.partsCount} part${if (res.partsCount == 1) "" else "s"})",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val norm = normalizedPhone ?: return@Button
                    CustomerNotificationService.sendTestSms(
                        context = context,
                        rawPhone = norm,
                        message = sampleMessage,
                        isBn = isBn
                    )
                },
                enabled = normalizedPhone != null && testResult?.isPending != true,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_send_test_sms_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBn) "টেস্ট SMS পাঠান" else "Send Test SMS")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("close_test_sms_dialog_button")
            ) {
                Text(if (isBn) "বন্ধ করুন" else "Close")
            }
        }
    )
}
