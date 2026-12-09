package com.example.ui.screens.settings

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.store.AppNotificationCategory
import com.example.data.store.NotificationPreferencesStore
import com.example.data.store.NotificationSettingsState
import com.example.notifications.AppNotificationHelper
import kotlinx.coroutines.launch

@Composable
fun NotificationPermissionRationaleDialog(
    isBn: Boolean,
    onAllowClick: () -> Unit,
    onDismissClick: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissClick,
        icon = {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = "Notifications",
                tint = SettingsPalette.Maroon,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = if (isBn) {
                    "গুরুত্বপূর্ণ অ্যালার্ট চালু করুন"
                } else {
                    "Enable Store Alerts"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Get alerts for new orders, payment claims and low stock",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = "নতুন অনলাইন অর্ডার, গ্রাহকের পেমেন্ট দাবি এবং কম স্টকের তাৎক্ষণিক সতর্কতা পেতে নোটিফিকেশন অনুমতি দিন।",
                    fontSize = 13.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAllowClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SettingsPalette.Navy,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("notification_rationale_allow_button")
            ) {
                Text(
                    text = if (isBn) "অনুমতি দিন (Allow)" else "Allow Notifications",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissClick,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("notification_rationale_dismiss_button")
            ) {
                Text(if (isBn) "এখন নয়" else "Not Now")
            }
        }
    )
}

@Composable
fun NotificationSettingsCard(
    isBn: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsStore = remember(context) { NotificationPreferencesStore.getInstance(context) }
    val settingsState by prefsStore.settingsFlow.collectAsState(initial = NotificationSettingsState())

    var hasSystemPermission by remember {
        mutableStateOf(AppNotificationHelper.hasNotificationPermission(context))
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasSystemPermission = AppNotificationHelper.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasSystemPermission = AppNotificationHelper.hasNotificationPermission(context)
        scope.launch {
            prefsStore.markPermissionPromptHandled(true)
        }
        if (granted) {
            AppNotificationHelper.createNotificationChannels(context)
            Toast.makeText(
                context,
                if (isBn) "নোটিফিকেশন চালু হয়েছে" else "Notifications enabled",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(
                context,
                if (isBn) "সিস্টেম সেটিংস থেকে নোটিফিকেশন চালু করুন" else "Enable notifications in system settings",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    SettingsCardContainer(modifier = Modifier.testTag("notification_settings_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Filled.NotificationsActive,
                bgColor = SettingsPalette.MaroonSoftBg,
                iconTint = SettingsPalette.Maroon
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "নোটিফিকেশন (Notifications)" else "Notifications / বিজ্ঞপ্তি",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) {
                        "অনলাইন অর্ডার, পেমেন্ট দাবি ও দৈনিক কম স্টক সতর্কতা"
                    } else {
                        "Online orders, Khata payment claims & daily low stock alerts"
                    },
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
        }

        if (!hasSystemPermission) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SettingsPalette.RedSoftBg,
                border = BorderStroke(1.dp, SettingsPalette.RedText.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("notification_permission_denied_banner")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsOff,
                            contentDescription = "Notifications disabled",
                            tint = SettingsPalette.RedText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) {
                                "ফোনের নোটিফিকেশন অনুমতি বন্ধ আছে। অর্ডার বা পেমেন্ট সতর্কতা পেতে চালু করুন।"
                            } else {
                                "Notifications are turned off in Android settings. Turn them on to receive live store alerts."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        AppNotificationHelper.buildAppNotificationSettingsIntent(context)
                                    )
                                }.onFailure {
                                    Toast.makeText(
                                        context,
                                        "Unable to open notification settings",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SettingsPalette.RedText,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("open_system_notification_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "সিস্টেম সেটিংস খুলুন" else "Open Notification Settings",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        if (settingsState.loaded && !settingsState.xiaomiTipDismissed) {
            Spacer(modifier = Modifier.height(12.dp))
            val isXiaomi = remember { AppNotificationHelper.isXiaomiOrMiuiDevice() }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SettingsPalette.AmberSoftBg,
                border = BorderStroke(1.dp, SettingsPalette.Gold.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("xiaomi_miui_notification_tip")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.BatteryAlert,
                            contentDescription = "Xiaomi MIUI Tip",
                            tint = SettingsPalette.AmberText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isXiaomi) {
                                if (isBn) "Xiaomi / MIUI ব্যাকগ্রাউন্ড টিপস (শনাক্তকৃত)" else "Xiaomi / MIUI Background Tip (Detected)"
                            } else {
                                if (isBn) "Xiaomi / MIUI ব্যাকগ্রাউন্ড টিপস" else "Xiaomi / MIUI Background Tip"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.AmberText
                        )
                    }
                    Text(
                        text = if (isBn) {
                            "অ্যাপ বন্ধ থাকলেও দ্রুত সতর্কতা পেতে App Info থেকে \"Autostart\" চালু করুন এবং Battery Saver-এ \"No restrictions\" সেট করুন।"
                        } else {
                            "On Xiaomi/MIUI phones, enable \"Autostart\" and set Battery Saver to \"No restrictions\" so orders & low stock alerts never pause."
                        },
                        fontSize = 12.sp,
                        color = SettingsPalette.TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        AppNotificationHelper.buildAppInfoSettingsIntent(context)
                                    )
                                }.onFailure {
                                    Toast.makeText(
                                        context,
                                        "Unable to open App Info",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("open_app_info_settings_button")
                        ) {
                            Text(
                                text = if (isBn) "অ্যাপ তথ্য (App Info)" else "Open App Info",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = {
                                scope.launch { prefsStore.dismissXiaomiTip() }
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("dismiss_xiaomi_tip_button")
                        ) {
                            Text(
                                text = if (isBn) "বুঝেছি" else "Got it",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                val categories = AppNotificationCategory.entries
                categories.forEachIndexed { index, category ->
                    NotificationCategoryRow(
                        icon = iconForCategory(category),
                        title = "${category.titleEn} / ${category.titleBn}",
                        subtitle = if (isBn) category.descriptionBn else category.descriptionEn,
                        checked = settingsState.isCategoryEnabled(category),
                        onCheckedChange = { enabled ->
                            scope.launch {
                                prefsStore.setCategoryEnabled(category, enabled)
                            }
                        },
                        testTag = "notif_toggle_${category.channelId}"
                    )
                    if (index < categories.lastIndex) {
                        HorizontalDivider(color = SettingsPalette.Divider)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = {
                if (!AppNotificationHelper.hasNotificationPermission(context)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        runCatching {
                            context.startActivity(
                                AppNotificationHelper.buildAppNotificationSettingsIntent(context)
                            )
                        }
                    }
                    return@Button
                }
                val sent = AppNotificationHelper.sendTestNotification(context, isBn)
                Toast.makeText(
                    context,
                    if (sent) {
                        if (isBn) "টেস্ট নোটিফিকেশন পাঠানো হয়েছে" else "Test notification sent"
                    } else {
                        if (isBn) "নোটিফিকেশন পাঠানো যায়নি" else "Could not post notification"
                    },
                    Toast.LENGTH_SHORT
                ).show()
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = SettingsPalette.Navy,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("send_test_notification_button")
        ) {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isBn) "টেস্ট নোটিফিকেশন পাঠান" else "Send Test Notification",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}

private fun iconForCategory(category: AppNotificationCategory): ImageVector = when (category) {
    AppNotificationCategory.ONLINE_ORDERS -> Icons.Outlined.ShoppingBag
    AppNotificationCategory.PAYMENT_CLAIMS -> Icons.Outlined.Payments
    AppNotificationCategory.LOW_STOCK -> Icons.Outlined.Inventory2
    AppNotificationCategory.KHATA_ALERTS -> Icons.Outlined.ReceiptLong
    AppNotificationCategory.SYNC_BACKUP -> Icons.Outlined.CloudSync
}

@Composable
private fun NotificationCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = SettingsPalette.NavyIcon,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SettingsPalette.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = SettingsPalette.TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SettingsPalette.Navy
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
