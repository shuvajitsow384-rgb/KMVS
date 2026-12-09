package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.repository.StoreRepository
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.adaptiveBodySize
import com.example.util.PinLockoutPolicy
import com.example.util.PinVerificationResult
import com.example.util.StoreWipePolicy
import kotlinx.coroutines.delay

@Composable
internal fun DangerZoneStoreResetCard(
    isBn: Boolean,
    currentUser: AuthUser?,
    isOwnerProfile: Boolean,
    productsCount: Int,
    customersCount: Int,
    suppliersCount: Int,
    salesCount: Int,
    expensesCount: Int,
    onlineOrdersCount: Int,
    isWipingStoreData: Boolean,
    wipeProgressMessage: String,
    onWipeAllStoreData: (onResult: (Result<StoreRepository.WipeStoreDataResult>) -> Unit) -> Unit,
    onWipeLocalDeviceOnly: (onResult: (Result<StoreRepository.WipeStoreDataResult>) -> Unit) -> Unit = {},
    onFailedPinAttempt: (String) -> Unit
) {
    val context = LocalContext.current
    val isAdminAccount = currentUser?.role == UserRole.ADMIN
    val canInitiateWipe = isAdminAccount && isOwnerProfile

    var showConfirmDialog by remember { mutableStateOf(false) }
    var lastWipeSuccessSummary by remember { mutableStateOf<String?>(null) }

    SettingsCardContainer(modifier = Modifier.testTag("danger_zone_wipe_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsLeadingBadge(
                icon = Icons.Default.WarningAmber,
                bgColor = SettingsPalette.RedSoftBg,
                iconTint = SettingsPalette.RedText
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "সতর্কতা: সম্পূর্ণ স্টোর ডেটা মুছুন" else "Danger Zone: Delete All Store Data",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.RedText
                )
                Text(
                    text = if (isBn) {
                        "ফোন, ফায়ারবেস ক্লাউড এবং অনলাইন স্টোর সম্পূর্ণ ০-তে রিসেট করুন"
                    } else {
                        "Fresh start across Phone, Firebase Cloud & Online Store"
                    },
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SettingsPalette.RedSoftBg,
            border = BorderStroke(1.dp, SettingsPalette.RedText.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isBn) {
                        "মুছে ফেলা হবে: সব পণ্য, ব্যাচ, অনলাইন ক্যাটালগ, অফার, POS বিল, রিটার্ন, স্টক-আউট, পারচেজ, সাপ্লায়ার, খাতা/গ্রাহক ও লেজার, খরচ এবং অনলাইন অর্ডার। রিসেটের পর দোকান ০ আইটেমে খালি থাকবে (কোনো নমুনা পণ্য আসবে না)।"
                    } else {
                        "Will permanently delete: all products, batches, online web catalog (${com.example.util.KhataLinkHelper.WEB_BASE_URL}), offers, POS bills, returns, stock-out logs, purchases, suppliers, khata customers & ledgers, expenses, and online orders. Your store will stay empty at 0 items."
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = SettingsPalette.TextPrimary
                )
                HorizontalDivider(color = SettingsPalette.RedText.copy(alpha = 0.2f))
                Text(
                    text = if (isBn) {
                        "সুরক্ষিত থাকবে: দোকানের তথ্য, লগইন অ্যাকাউন্ট, মালিক পিন, কর্মী ও বেতন, প্রিন্টার সেটিংস এবং সংরক্ষিত ক্লাউড ব্যাকআপ।"
                    } else {
                        "Preserved safely: Store Info, Login Account, Owner PIN, Staff & Payroll, Printer/Hardware settings, and saved Cloud Backups."
                    },
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = SettingsPalette.TextSecondary
                )
            }
        }

        if (lastWipeSuccessSummary != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SettingsPalette.GreenSoftBg,
                border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = lastWipeSuccessSummary!!,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsPalette.Green,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (!canInitiateWipe) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (isBn) {
                    "সমস্ত স্টোর ডেটা মুছতে মালিক (ADMIN) অ্যাকাউন্ট এবং মালিক প্রোফাইল সক্রিয় থাকতে হবে।"
                } else {
                    "Switch to the Store Owner (ADMIN) profile to unlock full store data reset."
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = SettingsPalette.AmberText
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = { showConfirmDialog = true },
            enabled = canInitiateWipe && !isWipingStoreData,
            colors = ButtonDefaults.buttonColors(
                containerColor = SettingsPalette.RedText,
                contentColor = Color.White,
                disabledContainerColor = SettingsPalette.RedText.copy(alpha = 0.35f),
                disabledContentColor = Color.White.copy(alpha = 0.7f)
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("delete_all_store_data_button")
        ) {
            if (isWipingStoreData) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = wipeProgressMessage.ifBlank {
                        if (isBn) "মুছে ফেলা হচ্ছে..." else "Deleting store data..."
                    },
                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                    fontWeight = FontWeight.Bold
                )
            } else {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "সমস্ত স্টোর ডেটা মুছে ফেলুন" else "Delete All Store Data",
                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showConfirmDialog) {
        WipeStoreDataConfirmDialog(
            isBn = isBn,
            isAdminAccount = isAdminAccount,
            isOwnerProfile = isOwnerProfile,
            productsCount = productsCount,
            customersCount = customersCount,
            suppliersCount = suppliersCount,
            salesCount = salesCount,
            expensesCount = expensesCount,
            onlineOrdersCount = onlineOrdersCount,
            isWipingStoreData = isWipingStoreData,
            wipeProgressMessage = wipeProgressMessage,
            onDismiss = {
                if (!isWipingStoreData) showConfirmDialog = false
            },
            onFailedPinAttempt = onFailedPinAttempt,
            onExecuteWipe = { onDone ->
                onWipeAllStoreData { res ->
                    onDone(res)
                    if (res.isSuccess) {
                        val summary = res.getOrThrow()
                        showConfirmDialog = false
                        val msg = if (isBn) {
                            "সমস্ত স্টোর ডেটা মুছে ফেলা হয়েছে (${summary.cloudDeletedDocs}টি ক্লাউড রেকর্ড পরিষ্কার)। স্টোর এখন ০ আইটেমে আছে।"
                        } else {
                            "All store data wiped (${summary.cloudDeletedDocs} cloud records removed). Store is now at 0 items."
                        }
                        lastWipeSuccessSummary = msg
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            },
            onExecuteLocalWipeOnly = { onDone ->
                onWipeLocalDeviceOnly { res ->
                    onDone(res)
                    if (res.isSuccess) {
                        showConfirmDialog = false
                        val msg = if (isBn) {
                            "শুধু এই ফোনের সমস্ত স্টোর ডেটা মুছে ফেলা হয়েছে (০ আইটেম)। ক্লাউড ডেটা অপরিবর্তিত রয়েছে।"
                        } else {
                            "Cleared local data on this phone (0 items). Cloud records were left untouched."
                        }
                        lastWipeSuccessSummary = msg
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun WipeStoreDataConfirmDialog(
    isBn: Boolean,
    isAdminAccount: Boolean,
    isOwnerProfile: Boolean,
    productsCount: Int,
    customersCount: Int,
    suppliersCount: Int,
    salesCount: Int,
    expensesCount: Int,
    onlineOrdersCount: Int,
    isWipingStoreData: Boolean,
    wipeProgressMessage: String,
    onDismiss: () -> Unit,
    onFailedPinAttempt: (String) -> Unit,
    onExecuteWipe: (onDone: (Result<StoreRepository.WipeStoreDataResult>) -> Unit) -> Unit,
    onExecuteLocalWipeOnly: (onDone: (Result<StoreRepository.WipeStoreDataResult>) -> Unit) -> Unit
) {
    val context = LocalContext.current
    var pinInput by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var confirmPhraseInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var cloudWipeFailedPinVerified by remember { mutableStateOf(false) }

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

    val isActionUnlocked = StoreWipePolicy.canUnlockWipeAction(
        isAdminAccount = isAdminAccount,
        isOwnerProfileActive = isOwnerProfile,
        pinInput = pinInput,
        confirmationPhraseInput = confirmPhraseInput,
        lockoutRemainingSec = lockoutRemainingSec,
        isCurrentlyWiping = isWipingStoreData
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = !isWipingStoreData,
            dismissOnClickOutside = !isWipingStoreData
        ),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = SettingsPalette.RedText
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "সব স্টোর ডেটা স্থায়ীভাবে মুছবেন?" else "Permanently Delete All Data?",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.RedText
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SettingsPalette.SubtleSurface,
                    border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isBn) "মুছে ফেলার জন্য বর্তমান রেকর্ড:" else "Records to be cleared:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "• পণ্য: $productsCount টি • গ্রাহক/খাতা: $customersCount জন\n• বিল/বিক্রি: $salesCount টি • সাপ্লায়ার: $suppliersCount জন\n• খরচ: $expensesCount টি • অনলাইন অর্ডার: $onlineOrdersCount টি"
                            } else {
                                "• Products: $productsCount • Khata Customers: $customersCount\n• POS Bills: $salesCount • Suppliers: $suppliersCount\n• Expenses: $expensesCount • Online Orders: $onlineOrdersCount"
                            },
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }

                Text(
                    text = if (isBn) {
                        "পরামর্শ: ভবিষ্যতে প্রয়োজন হতে পারে এমন ডেটা থাকলে মুছে ফেলার আগে উপরে 'ব্যাকআপ নিন' বোতামে ক্লিক করুন।"
                    } else {
                        "Tip: Use 'Backup Now' above first if you want a restore copy before resetting."
                    },
                    fontSize = 11.5.sp,
                    color = SettingsPalette.TextSecondary
                )

                if (lockoutRemainingSec > 0L) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SettingsPalette.RedSoftBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isBn) {
                                "ভুল পিনের কারণে লকআউট সক্রিয় (${lockoutRemainingSec} সেকেন্ড বাকি)"
                            } else {
                                "PIN lockout active. Try again in ${lockoutRemainingSec}s."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.RedText,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { raw ->
                        if (raw.length <= 6 && raw.all(Char::isDigit)) {
                            pinInput = raw
                            errorMessage = null
                        }
                    },
                    enabled = lockoutRemainingSec <= 0L && !isWipingStoreData,
                    label = {
                        Text(if (isBn) "মালিকের পিন লিখুন (৪-৬ সংখ্যা)" else "Owner PIN (4–6 digits)")
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = SettingsPalette.TextSecondary
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPin = !showPin }) {
                            Icon(
                                imageVector = if (showPin) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPin) "Hide PIN" else "Show PIN"
                            )
                        }
                    },
                    visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wipe_owner_pin_input")
                )

                OutlinedTextField(
                    value = confirmPhraseInput,
                    onValueChange = {
                        confirmPhraseInput = it
                        errorMessage = null
                    },
                    enabled = !isWipingStoreData,
                    label = {
                        Text(
                            if (isBn) {
                                "নিশ্চিত করতে ${StoreWipePolicy.CONFIRM_PHRASE} লিখুন"
                            } else {
                                "Type ${StoreWipePolicy.CONFIRM_PHRASE} to confirm"
                            }
                        )
                    },
                    placeholder = { Text(StoreWipePolicy.CONFIRM_PHRASE) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wipe_confirm_phrase_input")
                )

                if (isWipingStoreData) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SettingsPalette.AmberBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = SettingsPalette.AmberText,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = wipeProgressMessage.ifBlank {
                                    if (isBn) "ডেটা মুছে ফেলা হচ্ছে, অনুগ্রহ করে অপেক্ষা করুন..." else "Deleting store data, please wait..."
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.AmberText
                            )
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SettingsPalette.RedSoftBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMessage!!,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.RedText
                            )
                            if (cloudWipeFailedPinVerified && !isWipingStoreData) {
                                androidx.compose.material3.OutlinedButton(
                                    onClick = {
                                        errorMessage = null
                                        onExecuteLocalWipeOnly { localRes ->
                                            if (localRes.isFailure) {
                                                errorMessage = localRes.exceptionOrNull()?.message
                                                    ?: "Local wipe failed"
                                            }
                                        }
                                    },
                                    border = BorderStroke(1.dp, SettingsPalette.RedText),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("wipe_local_device_only_button")
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "শুধু এই ফোনের ডেটা মুছুন (লোকাল রিসেট)"
                                        } else {
                                            "Clear Phone Data Only (Local Reset)"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SettingsPalette.RedText
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isActionUnlocked,
                onClick = {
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
                            errorMessage = null
                            cloudWipeFailedPinVerified = false
                            onExecuteWipe { wipeResult ->
                                if (wipeResult.isFailure) {
                                    cloudWipeFailedPinVerified = true
                                    val rawErr = wipeResult.exceptionOrNull()
                                    val friendly = com.example.util.FirestoreSyncErrorHelper.classify(rawErr)
                                    errorMessage = friendly.message(isBn)
                                }
                            }
                        }
                        is PinVerificationResult.InvalidPin -> {
                            pinInput = ""
                            errorMessage = if (isBn) {
                                "ভুল মালিক পিন (${result.attemptsRemaining} বার চেষ্টা বাকি)"
                            } else {
                                "Incorrect Owner PIN (${result.attemptsRemaining} attempt(s) left)"
                            }
                            onFailedPinAttempt("Failed Owner PIN check for Store Data Wipe")
                        }
                        is PinVerificationResult.LockedOut -> {
                            pinInput = ""
                            lockoutRemainingSec = result.remainingSeconds
                            errorMessage = null
                            onFailedPinAttempt("Owner PIN locked out (${result.remainingSeconds}s) during Store Data Wipe")
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SettingsPalette.RedText,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("wipe_confirm_execute_button")
            ) {
                Text(
                    text = if (isWipingStoreData) {
                        if (isBn) "মুছে ফেলা হচ্ছে..." else "Wiping..."
                    } else {
                        if (isBn) "স্থায়ীভাবে মুছুন" else "Delete Everything"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isWipingStoreData,
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("wipe_confirm_cancel_button")
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}
