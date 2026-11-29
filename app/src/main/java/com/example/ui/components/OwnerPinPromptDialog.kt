package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.SwitchAccount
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.StorePreferences
import com.example.util.PinLockoutPolicy
import com.example.util.PinVerificationResult
import kotlinx.coroutines.delay

@Composable
fun OwnerPinPromptDialog(
    isBn: Boolean,
    reasonTitle: String,
    ownerPin: String,
    onVerified: () -> Unit,
    onFailedAttempt: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var enteredPin by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var lockoutRemainingSec by remember {
        val (_, until) = StorePreferences.getPinLockoutStatus(context)
        mutableLongStateOf(PinLockoutPolicy.remainingLockoutSeconds(until))
    }

    LaunchedEffect(lockoutRemainingSec) {
        while (lockoutRemainingSec > 0L) {
            delay(1000L)
            val (_, until) = StorePreferences.getPinLockoutStatus(context)
            lockoutRemainingSec = PinLockoutPolicy.remainingLockoutSeconds(until)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = Color(0xFF0F172A),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "মালিক পিন প্রয়োজন" else "Owner PIN Required",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "'$reasonTitle' অস্থায়ীভাবে আনলক করতে মালিকের পিন দিন।"
                    } else {
                        "Enter the Store Owner PIN to temporarily unlock: $reasonTitle"
                    },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (lockoutRemainingSec > 0L) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFEE2E2),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isBn) {
                                "অনেকবার ভুল পিন দেওয়া হয়েছে। ${lockoutRemainingSec} সেকেন্ড পর আবার চেষ্টা করুন।"
                            } else {
                                "Too many failed attempts. Try again in ${lockoutRemainingSec}s."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFB91C1C),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = enteredPin,
                    onValueChange = {
                        if (it.length <= 6 && it.all(Char::isDigit)) {
                            enteredPin = it
                            errorMessage = null
                        }
                    },
                    enabled = lockoutRemainingSec <= 0L,
                    label = { Text(if (isBn) "মালিক পিন (৪-৬ সংখ্যা)" else "Owner PIN (4-6 digits)") },
                    visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPin = !showPin }) {
                            Icon(
                                imageVector = if (showPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPin) "Hide PIN" else "Show PIN"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("owner_pin_unlock_input")
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFDC2626)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = lockoutRemainingSec <= 0L && enteredPin.length >= 4,
                onClick = {
                    val (attempts, lockoutUntil) = StorePreferences.getPinLockoutStatus(context)
                    val (result, nextState) = PinLockoutPolicy.evaluateAttempt(
                        enteredPin = enteredPin,
                        expectedPin = ownerPin,
                        currentFailedAttempts = attempts,
                        lockoutUntilMs = lockoutUntil
                    )
                    StorePreferences.savePinLockoutStatus(context, nextState.first, nextState.second)
                    when (result) {
                        is PinVerificationResult.Success -> {
                            onVerified()
                        }
                        is PinVerificationResult.InvalidPin -> {
                            enteredPin = ""
                            errorMessage = if (isBn) {
                                "ভুল পিন! আর ${result.attemptsRemaining} বার চেষ্টা বাকি।"
                            } else {
                                "Incorrect PIN. ${result.attemptsRemaining} attempt(s) remaining."
                            }
                            onFailedAttempt("Failed Owner PIN unlock for $reasonTitle (${result.attemptsUsed}/${PinLockoutPolicy.MAX_FAILED_ATTEMPTS})")
                        }
                        is PinVerificationResult.LockedOut -> {
                            enteredPin = ""
                            lockoutRemainingSec = result.remainingSeconds
                            errorMessage = null
                            onFailedAttempt("Owner PIN locked out for ${result.remainingSeconds}s after repeated failures")
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F172A)),
                modifier = Modifier.testTag("owner_pin_unlock_confirm_button")
            ) {
                Text(if (isBn) "আনলক করুন" else "Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun ActiveStaffBanner(
    isBn: Boolean,
    staffName: String,
    staffRole: String,
    ownerTempUnlocked: Boolean,
    onLockTempAccess: () -> Unit,
    onSwitchProfileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (ownerTempUnlocked) Color(0xFFFEF3C7) else Color(0xFF0F172A),
        border = BorderStroke(
            width = 1.dp,
            color = if (ownerTempUnlocked) Color(0xFFF59E0B) else Color(0xFF1E293B)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_staff_session_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (ownerTempUnlocked) Icons.Default.LockOpen else Icons.Outlined.Badge,
                    contentDescription = null,
                    tint = if (ownerTempUnlocked) Color(0xFFB45309) else Color(0xFFFBBF24),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (ownerTempUnlocked) {
                            if (isBn) "$staffName • মালিক পিন আনলকড" else "$staffName • Owner PIN Unlocked"
                        } else {
                            if (isBn) "সক্রিয় কর্মী: $staffName ($staffRole)" else "Active Staff: $staffName ($staffRole)"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (ownerTempUnlocked) Color(0xFF92400E) else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (ownerTempUnlocked) {
                    OutlinedButton(
                        onClick = onLockTempAccess,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFFD97706)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .height(30.dp)
                            .testTag("lock_temp_owner_access_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFF92400E),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isBn) "লক" else "Lock",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF92400E)
                        )
                    }
                }

                Surface(
                    onClick = onSwitchProfileClick,
                    shape = RoundedCornerShape(8.dp),
                    color = if (ownerTempUnlocked) Color(0xFF0F172A) else Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.testTag("banner_switch_profile_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwitchAccount,
                            contentDescription = "Switch Profile",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "বদলান" else "Switch",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
