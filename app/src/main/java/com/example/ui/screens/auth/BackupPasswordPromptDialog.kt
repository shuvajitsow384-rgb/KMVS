package com.example.ui.screens.auth

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthManager
import com.example.data.auth.AuthUser
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.appColors
import kotlinx.coroutines.launch

/**
 * Skippable prompt shown after Google Sign-In when no Email/Password provider is linked yet.
 * Links EmailAuthProvider via linkWithCredential so Google and Email/Password share one UID.
 */
@Composable
fun BackupPasswordPromptDialog(
    user: AuthUser,
    authManager: AuthManager,
    onCompleted: () -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBn = LanguageState.currentLanguage == AppLanguage.BN

    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {
            if (!isSaving) onSkip()
        },
        icon = {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.appColors.successGreen,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = if (isBn) "ব্যাকআপ পাসওয়ার্ড সেট করুন" else "Set a backup password",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "একটি ব্যাকআপ পাসওয়ার্ড যোগ করলে আপনার একই অ্যাকাউন্টে (${user.email}) গুগল এবং ইমেইল/পাসওয়ার্ড — উভয়ভাবেই লগইন করতে পারবেন।"
                    } else {
                        "Link a backup password to ${user.email} so you can also sign in with Email & Password using the same account."
                    },
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        errorMessage = null
                    },
                    label = {
                        Text(if (isBn) "নতুন পাসওয়ার্ড (কমপক্ষে ৬ অক্ষর)" else "Password (min 6 characters)")
                    },
                    singleLine = true,
                    visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPasswords = !showPasswords }) {
                            Icon(
                                imageVector = if (showPasswords) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPasswords) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_password_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        errorMessage = null
                    },
                    label = {
                        Text(if (isBn) "পাসওয়ার্ড নিশ্চিত করুন" else "Confirm password")
                    },
                    singleLine = true,
                    visualTransformation = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_password_confirm_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                modifier = Modifier.testTag("backup_password_save_button"),
                onClick = {
                    when {
                        newPassword.length < 6 -> {
                            errorMessage = if (isBn) {
                                "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।"
                            } else {
                                "Password must be at least 6 characters."
                            }
                            return@Button
                        }
                        newPassword != confirmPassword -> {
                            errorMessage = if (isBn) {
                                "দুটি পাসওয়ার্ড মেলেনি।"
                            } else {
                                "Passwords do not match."
                            }
                            return@Button
                        }
                    }
                    isSaving = true
                    errorMessage = null
                    scope.launch {
                        val result = authManager.setOrUpdatePassword(newPassword = newPassword)
                        isSaving = false
                        if (result.isSuccess) {
                            Toast.makeText(
                                context,
                                if (isBn) "ব্যাকআপ পাসওয়ার্ড সংরক্ষিত হয়েছে" else "Backup password saved",
                                Toast.LENGTH_SHORT
                            ).show()
                            onCompleted()
                        } else {
                            errorMessage = result.exceptionOrNull()?.message
                                ?: if (isBn) "পাসওয়ার্ড সেট করা যায়নি" else "Failed to set backup password"
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(if (isBn) "পাসওয়ার্ড সেট করুন" else "Set Password")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSaving,
                onClick = onSkip,
                modifier = Modifier.testTag("backup_password_skip_button")
            ) {
                Text(if (isBn) "পরে করব (Skip)" else "Skip for now")
            }
        }
    )
}
