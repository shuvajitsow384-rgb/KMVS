package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ScannerSettingsCard(
    isBn: Boolean,
    beepEnabled: Boolean,
    vibrateEnabled: Boolean,
    continuousModeEnabled: Boolean,
    defaultTorchEnabled: Boolean,
    externalScannerEnabled: Boolean,
    onBeepChange: (Boolean) -> Unit,
    onVibrateChange: (Boolean) -> Unit,
    onContinuousModeChange: (Boolean) -> Unit,
    onDefaultTorchChange: (Boolean) -> Unit,
    onExternalScannerChange: (Boolean) -> Unit,
    onOpenTestScan: () -> Unit
) {
    SettingsCardContainer(modifier = Modifier.testTag("scanner_settings_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Default.QrCodeScanner,
                bgColor = SettingsPalette.SubtleSurface,
                iconTint = SettingsPalette.NavyIcon
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "স্ক্যানার সেটিংস" else "Scanner Settings",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) {
                        "ক্যামেরা ও এক্সটার্নাল USB/Bluetooth বারকোড স্ক্যানার"
                    } else {
                        "Camera & External USB/Bluetooth barcode scanner"
                    },
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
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
                ScannerToggleRow(
                    icon = Icons.Outlined.VolumeUp,
                    title = if (isBn) "স্ক্যান বিপ সাউন্ড" else "Beep on Scan",
                    subtitle = if (isBn) "সফল স্ক্যানে শব্দ বাজান" else "Play confirmation beep tone",
                    checked = beepEnabled,
                    onCheckedChange = onBeepChange,
                    testTag = "scanner_beep_switch"
                )
                HorizontalDivider(color = SettingsPalette.Divider)

                ScannerToggleRow(
                    icon = Icons.Outlined.Vibration,
                    title = if (isBn) "ভাইব্রেশন" else "Vibrate on Scan",
                    subtitle = if (isBn) "স্ক্যানে সংক্ষিপ্ত ভাইব্রেশন" else "Short haptic buzz on barcode capture",
                    checked = vibrateEnabled,
                    onCheckedChange = onVibrateChange,
                    testTag = "scanner_vibrate_switch"
                )
                HorizontalDivider(color = SettingsPalette.Divider)

                ScannerToggleRow(
                    icon = Icons.Outlined.Loop,
                    title = if (isBn) "ধারাবাহিক POS স্ক্যান" else "Continuous Scan Mode",
                    subtitle = if (isBn) "স্ক্যানের পর ক্যামেরা খোলা রাখুন" else "Keep camera open after each item scan",
                    checked = continuousModeEnabled,
                    onCheckedChange = onContinuousModeChange,
                    testTag = "scanner_continuous_mode_switch"
                )
                HorizontalDivider(color = SettingsPalette.Divider)

                ScannerToggleRow(
                    icon = Icons.Outlined.FlashOn,
                    title = if (isBn) "ডিফল্ট ফ্ল্যাশলাইট" else "Default Torch",
                    subtitle = if (isBn) "স্ক্যানার খোলার সাথে সাথে টর্চ চালু করুন" else "Turn flashlight on automatically when opening scanner",
                    checked = defaultTorchEnabled,
                    onCheckedChange = onDefaultTorchChange,
                    testTag = "scanner_default_torch_switch"
                )
                HorizontalDivider(color = SettingsPalette.Divider)

                ScannerToggleRow(
                    icon = Icons.Outlined.Keyboard,
                    title = if (isBn) "এক্সটার্নাল USB/BT স্ক্যানার" else "External USB/BT Scanner",
                    subtitle = if (isBn) "POS-এ দ্রুত কীবোর্ড-টাইপ স্ক্যানার ধরুন" else "Capture fast HID scanner input anywhere on POS",
                    checked = externalScannerEnabled,
                    onCheckedChange = onExternalScannerChange,
                    testTag = "scanner_external_hid_switch"
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onOpenTestScan,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("scanner_open_test_screen_button")
        ) {
            Icon(
                imageVector = Icons.Default.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isBn) {
                    "স্ক্যানার টেস্ট (রেজোলিউশন, FPS ও ফরম্যাট)"
                } else {
                    "Scanner Test (Resolution, FPS & Format)"
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun ScannerToggleRow(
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
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = SettingsPalette.NavyIcon,
            modifier = Modifier.size(18.dp)
        )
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
                color = SettingsPalette.TextSecondary,
                lineHeight = 14.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SettingsPalette.Navy,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = SettingsPalette.CardBorder,
                uncheckedBorderColor = Color.Transparent
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
