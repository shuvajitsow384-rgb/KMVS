package com.example.ui.components

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.ui.theme.appColors
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.util.CreditSmsManager
import com.example.util.SmsUiFeedback
import kotlinx.coroutines.delay

/**
 * Activity-level coordinator hosted at the root of MainAppScreen so that:
 * 1. SEND_SMS runtime permissions are requested via Activity Result API BEFORE sending.
 * 2. SMS sent / failed / permission denied / missing phone snackbars render ABOVE
 *    every screen and full-screen overlay (including ReceiptModal and Settings).
 * 3. Action buttons ("Open Settings", "Send via SMS app") are always immediately reachable.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmsRuntimeCoordinator(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pendingPermission by CreditSmsManager.pendingPermissionRequest.collectAsState()
    val feedback by CreditSmsManager.uiFeedback.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        CreditSmsManager.onPermissionResult(context, granted)
    }

    LaunchedEffect(pendingPermission?.requestId) {
        if (pendingPermission != null) {
            permissionLauncher.launch(Manifest.permission.SEND_SMS)
        }
    }

    // Auto-dismiss transient success / missing-phone snackbars; keep failure & denied visible longer
    LaunchedEffect(feedback?.id) {
        val current = feedback ?: return@LaunchedEffect
        val timeoutMs = when (current) {
            is SmsUiFeedback.Sent -> 4_000L
            is SmsUiFeedback.MissingPhone -> 5_000L
            is SmsUiFeedback.Failed, is SmsUiFeedback.PermissionDenied -> 12_000L
        }
        delay(timeoutMs)
        CreditSmsManager.dismissFeedback(current.id)
    }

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
            SmsFeedbackSnackbarCard(
                feedback = current,
                onDismiss = { CreditSmsManager.dismissFeedback(current.id) },
                onOpenSettings = {
                    CreditSmsManager.openAppSettings(context)
                    CreditSmsManager.dismissFeedback(current.id)
                },
                onOpenSmsFallback = { phone, message ->
                    val opened = CreditSmsManager.openSmsAppFallback(context, phone, message)
                    if (!opened) {
                        Toast.makeText(
                            context,
                            if (current.isBn()) "কোনো SMS অ্যাপ পাওয়া যায়নি" else "No SMS app found on this device",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    CreditSmsManager.dismissFeedback(current.id)
                }
            )
        }
    }
}

private fun SmsUiFeedback.isBn(): Boolean = when (this) {
    is SmsUiFeedback.Sent -> isBn
    is SmsUiFeedback.Failed -> isBn
    is SmsUiFeedback.PermissionDenied -> isBn
    is SmsUiFeedback.MissingPhone -> isBn
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsFeedbackSnackbarCard(
    feedback: SmsUiFeedback,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSmsFallback: (phone: String, message: String) -> Unit
) {
    val containerColor: Color
    val accentColor: Color
    val icon = when (feedback) {
        is SmsUiFeedback.Sent -> {
            containerColor = Color(0xFF0F291E)
            accentColor = Color(0xFF34D399)
            Icons.Filled.CheckCircle
        }
        is SmsUiFeedback.MissingPhone -> {
            containerColor = Color(0xFF2D210B)
            accentColor = Color(0xFFFBBF24)
            Icons.Filled.WarningAmber
        }
        is SmsUiFeedback.PermissionDenied -> {
            containerColor = Color(0xFF2D1618)
            accentColor = Color(0xFFF87171)
            Icons.Filled.ErrorOutline
        }
        is SmsUiFeedback.Failed -> {
            containerColor = Color(0xFF2D1618)
            accentColor = Color(0xFFF87171)
            Icons.Filled.ErrorOutline
        }
    }

    val titleText = when (feedback) {
        is SmsUiFeedback.Sent -> {
            if (feedback.isBn) "SMS পাঠানো হয়েছে" else "SMS sent"
        }
        is SmsUiFeedback.MissingPhone -> {
            if (feedback.isBn) "এই গ্রাহকের কোনো ফোন নম্বর নেই" else "No phone number for this customer"
        }
        is SmsUiFeedback.PermissionDenied -> {
            if (feedback.isBn) {
                "SMS অনুমতি বাতিল করা হয়েছে। সেটিংস থেকে অনুমতি দিন অথবা SMS অ্যাপ ব্যবহার করুন।"
            } else {
                "SMS permission denied. Allow SMS in App Settings or send via SMS app."
            }
        }
        is SmsUiFeedback.Failed -> {
            if (feedback.isBn) {
                "SMS ব্যর্থ: ${feedback.reason}"
            } else {
                "SMS failed: ${feedback.reason}"
            }
        }
    }

    val subtitleText = when (feedback) {
        is SmsUiFeedback.Sent -> feedback.phone
        else -> null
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.sp
                    )
                    if (!subtitleText.isNullOrBlank()) {
                        Text(
                            text = subtitleText,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp
                        )
                    }
                }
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

            if (feedback is SmsUiFeedback.PermissionDenied || feedback is SmsUiFeedback.Failed) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (feedback is SmsUiFeedback.PermissionDenied) {
                        OutlinedButton(
                            onClick = onOpenSettings,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sms_open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (feedback.isBn) "অ্যাপ সেটিংস খুলুন" else "Open Settings",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    val fallbackPhone = when (feedback) {
                        is SmsUiFeedback.PermissionDenied -> feedback.phone
                        is SmsUiFeedback.Failed -> feedback.phone
                        else -> ""
                    }
                    val fallbackMsg = when (feedback) {
                        is SmsUiFeedback.PermissionDenied -> feedback.message
                        is SmsUiFeedback.Failed -> feedback.message
                        else -> ""
                    }
                    val isBn = feedback.isBn()

                    Button(
                        onClick = { onOpenSmsFallback(fallbackPhone, fallbackMsg) },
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
                            imageVector = Icons.Filled.Sms,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "SMS অ্যাপ দিয়ে পাঠান" else "Send via SMS app",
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
 * Dialog opened from Settings -> "Send test SMS" so the shopkeeper can verify SMS delivery
 * on any phone number using the exact same CreditSmsManager pipeline.
 */
@Composable
fun SendTestSmsDialog(
    isBn: Boolean,
    storeName: String,
    smsLang: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var phoneInput by remember { mutableStateOf("") }
    val smsIsBn = smsLang.equals("BN", ignoreCase = true)
    val normalizedPhone = remember(phoneInput) {
        CreditSmsManager.normalizePhoneNumber(phoneInput)
    }
    val sampleMessage = remember(storeName, smsIsBn) {
        CreditSmsManager.buildTestSmsMessage(shopName = storeName, isBn = smsIsBn)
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "যেকোনো মোবাইল নম্বর লিখুন এবং সরাসরি SMS পাঠানো পরীক্ষা করুন।"
                    } else {
                        "Enter any mobile number to test direct SMS delivery and status tracking."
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
                                if (isBn) "১০ সংখ্যার নম্বরে স্বয়ংক্রিয়ভাবে +91 যোগ হবে"
                                else "10-digit numbers automatically get +91"
                            )
                            normalizedPhone != null -> Text(
                                text = if (isBn) "পাঠানো হবে: $normalizedPhone" else "Normalized: $normalizedPhone",
                                color = MaterialTheme.appColors.successGreen
                            )
                            else -> Text(
                                text = if (isBn) "সঠিক ১০ সংখ্যার মোবাইল নম্বর দিন" else "Enter a valid mobile number",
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
                            text = if (isBn) "মেসেজ প্রিভিউ:" else "Message Preview:",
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    CreditSmsManager.requestSendCustomSms(
                        context = context,
                        rawPhone = phoneInput,
                        message = sampleMessage,
                        isBn = isBn,
                        label = "SettingsTestSms"
                    )
                    onDismiss()
                },
                enabled = normalizedPhone != null,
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
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}
