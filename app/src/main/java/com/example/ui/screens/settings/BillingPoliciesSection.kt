package com.example.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveTwoCardRow
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.isTabletWidth
import com.example.util.KhataUtils

@Composable
fun ScannerCameraCard(
    isBn: Boolean,
    selectedLens: String,
    onLensSelected: (String) -> Unit
) {
    SettingsCardContainer(modifier = Modifier.testTag("barcode_scanner_camera_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Outlined.CameraAlt,
                bgColor = SettingsPalette.SubtleSurface,
                iconTint = SettingsPalette.NavyIcon
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "বারকোড স্ক্যানার ক্যামেরা" else "Barcode Scanner Camera",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) "স্ক্যান করার জন্য ডিফল্ট ক্যামেরা লেন্স সেট করুন" else "Set default camera lens for scanning",
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SettingsPalette.GreenSoftBg
            ) {
                Text(
                    text = if (selectedLens == "FRONT") "Front Lens" else "Back Lens",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.Green,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (isBn) {
                "POS বা স্টকে বারকোড স্ক্যানার চালু করলে কোন ক্যামেরা স্বয়ংক্রিয়ভাবে সক্রিয় হবে:"
            } else {
                "Select which camera automatically activates when launching barcode scanner in POS or Inventory:"
            },
            fontSize = 12.sp,
            color = SettingsPalette.TextSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CameraLensOptionTile(
                title = if (isBn) "ব্যাক ক্যামেরা" else "Back Camera",
                subtitle = if (isBn) "হাতে ধরে স্ক্যান করার জন্য সেরা" else "Recommended for standard handheld items",
                selected = selectedLens != "FRONT",
                showLensDot = true,
                onClick = { onLensSelected("BACK") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("camera_lens_back")
            )
            CameraLensOptionTile(
                title = if (isBn) "ফ্রন্ট ক্যামেরা" else "Front Camera",
                subtitle = if (isBn) "কাউন্টার স্ট্যান্ডে ব্যবহারের জন্য" else "Ideal for mounted counter stands",
                selected = selectedLens == "FRONT",
                showLensDot = false,
                onClick = { onLensSelected("FRONT") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("camera_lens_front")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = SettingsPalette.SubtleSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = SettingsPalette.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) {
                        "টিপ: স্ক্যানার ডায়ালগে ক্যামেরা সুইচ আইকনটি চেপে ধরে রেখে যেকোনো সময় ডিফল্ট ক্যামেরা পরিবর্তন করুন।"
                    } else {
                        "Tip: Long-press the camera switch icon in the scanner dialog to quickly change your default camera anytime."
                    },
                    fontSize = 11.sp,
                    color = SettingsPalette.TextSecondary,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun CameraLensOptionTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    showLensDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SettingsPalette.ElevatedSurface else SettingsPalette.CardSurface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) SettingsPalette.Navy else SettingsPalette.CardBorder),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = selected,
                    onClick = onClick,
                    colors = RadioButtonDefaults.colors(selectedColor = SettingsPalette.Navy),
                    modifier = Modifier.size(20.dp)
                )
                if (showLensDot) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(SettingsPalette.Navy, CircleShape)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SettingsPalette.TextPrimary)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, fontSize = 11.sp, color = SettingsPalette.TextSecondary, lineHeight = 14.sp)
        }
    }
}

@Composable
fun PdfAndUpiQrCard(
    isBn: Boolean,
    upiId: String,
    pdfFormat: String,
    dynamicUpiQrEnabled: Boolean,
    onToggleDynamicQr: (Boolean) -> Unit,
    onCustomizeClick: () -> Unit
) {
    SettingsCardContainer(modifier = Modifier.testTag("pdf_upi_qr_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Default.QrCode2,
                bgColor = SettingsPalette.MaroonSoftBg,
                iconTint = SettingsPalette.Maroon
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "PDF রসিদ ও UPI পেমেন্ট QR" else "PDF Receipts & UPI Payment QR",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (upiId.isNotBlank()) {
                        "Size: $pdfFormat • UPI: $upiId"
                    } else {
                        "Size: $pdfFormat • ${if (isBn) "UPI VPA সেট করা নেই" else "UPI VPA not set"}"
                    },
                    fontSize = 12.sp,
                    color = if (upiId.isNotBlank()) SettingsPalette.TextSecondary else SettingsPalette.AmberText
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            val isTablet = isTabletWidth()
            Button(
                onClick = onCustomizeClick,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(if (isTablet) 48.dp else 36.dp)
                    .testTag("customize_pdf_upi_button")
            ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isBn) "কাস্টমাইজ" else "Customize",
                    fontSize = adaptiveBodySize(11.sp, 14.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "বিলে ডাইনামিক UPI QR (UPI ও বাকি)" else "Dynamic UPI QR (UPI & Credit Bills)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.TextPrimary
                    )
                    val validUpi = com.example.util.UpiQrUrlBuilder.sanitizeValidUpiVpa(upiId)
                    if (validUpi.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SettingsPalette.Green,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "UPI ID: $validUpi",
                                fontSize = 11.sp,
                                color = SettingsPalette.Green
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag("upi_vpa_missing_warning")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = SettingsPalette.AmberText,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isBn) {
                                    "পেমেন্ট QR কোড প্রিন্ট করতে আপনার UPI ID সেট করুন"
                                } else {
                                    "Set your UPI ID to print payment QR codes"
                                },
                                fontSize = 11.sp,
                                color = SettingsPalette.AmberText,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
                Switch(
                    checked = dynamicUpiQrEnabled,
                    onCheckedChange = onToggleDynamicQr,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = SettingsPalette.Maroon,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFD1D5DB),
                        uncheckedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.testTag("dynamic_upi_qr_switch")
                )
            }
        }
    }
}

@Composable
fun BillAndSmsLanguageCard(
    isBn: Boolean,
    billLang: String,
    smsLang: String,
    onBillLangChange: (String) -> Unit,
    onSmsLangChange: (String) -> Unit
) {
    SettingsCardContainer(modifier = Modifier.testTag("bill_sms_language_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsLeadingBadge(
                icon = Icons.Default.Translate,
                bgColor = SettingsPalette.SubtleSurface,
                iconTint = SettingsPalette.NavyIcon
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = if (isBn) "বিল ও SMS ভাষা" else "Bill & SMS Language",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) "প্রিন্ট রসিদ, PDF ইনভয়েস ও কাস্টমার SMS-এর ভাষা" else "Default language for Printed Receipts, PDF Invoices & Customer SMS",
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = if (isBn) "রসিদ ও বিলের ভাষা:" else "Receipt & Bill Language:",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = SettingsPalette.TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegmentedChoiceButton(
                label = if (billLang == "BN") "✓ বাংলা (Bengali)" else "বাংলা (Bengali)",
                selected = billLang == "BN",
                onClick = { onBillLangChange("BN") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("bill_lang_bn")
            )
            SegmentedChoiceButton(
                label = if (billLang == "EN") "✓ English" else "English",
                selected = billLang == "EN",
                onClick = { onBillLangChange("EN") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("bill_lang_en")
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = if (isBn) "SMS ও নোটিফিকেশনের ভাষা:" else "SMS & Notifications Language:",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = SettingsPalette.TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegmentedChoiceButton(
                label = if (smsLang == "BN") "✓ বাংলা (Bengali)" else "বাংলা (Bengali)",
                selected = smsLang == "BN",
                onClick = { onSmsLangChange("BN") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("sms_lang_bn")
            )
            SegmentedChoiceButton(
                label = if (smsLang == "EN") "✓ English" else "English",
                selected = smsLang == "EN",
                onClick = { onSmsLangChange("EN") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("sms_lang_en")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KhataInterestPolicyCard(
    isBn: Boolean,
    interestRate: Double,
    graceDays: Int,
    calcMode: String,
    onToggleCalcMode: () -> Unit,
    onConfigureClick: () -> Unit,
    khataItemsBackfillProgress: com.example.util.KhataItemsBackfillProgress = com.example.util.KhataItemsBackfillProgress(),
    onRunKhataItemsBackfill: () -> Unit = {}
) {
    SettingsCardContainer(modifier = Modifier.testTag("khata_settings_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Default.Percent,
                bgColor = SettingsPalette.AmberBg,
                iconTint = SettingsPalette.AmberText
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isBn) "খাতা সুদ ও ক্রেডিট নীতি" else "Khata Interest & Credit Policy",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = SettingsPalette.AmberBg,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Text(
                            text = if (interestRate > 0.0) "ACTIVE" else "OFF",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.AmberText,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isBn) "মাসিক লেট ফি ও গ্রেস পিরিয়ড" else "Monthly late fee & grace period",
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            val isTablet = isTabletWidth()
            Button(
                onClick = onConfigureClick,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.GoldButton),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(if (isTablet) 48.dp else 36.dp)
                    .testTag("edit_interest_settings_button")
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isBn) "সেটিং" else "Configure",
                    fontSize = adaptiveBodySize(11.sp, 14.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(if (isBn) "মাসিক হার" else "Monthly Rate", fontSize = 11.sp, color = SettingsPalette.TextSecondary)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${"%.1f".format(interestRate)}% / mo",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.AmberText
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(if (isBn) "গ্রেস পিরিয়ড" else "Grace Period", fontSize = 11.sp, color = SettingsPalette.TextSecondary)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "$graceDays Days",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleCalcMode() }
                ) {
                    Text(if (isBn) "হিসাব মোড" else "Calc Mode", fontSize = 11.sp, color = SettingsPalette.TextSecondary)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = calcMode,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Resumable Web Khata Item Details Backfill (~200 writes/run)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("khata_items_backfill_section")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "ওয়েব খাতা পণ্যের বিবরণ সিঙ্ক" else "Web Khata Item Details Sync",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "পুরনো বাকি বিলে পণ্যের তালিকা যোগ করুন (প্রতিবারে ~২০০ রাইট)"
                            } else {
                                "Add item lists to past credit bills (~200 writes/run, resumable)"
                            },
                            fontSize = 11.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val doneLabel = when {
                        khataItemsBackfillProgress.isRunning -> if (isBn) "চলছে..." else "Syncing..."
                        khataItemsBackfillProgress.isComplete && khataItemsBackfillProgress.eligibleTotal > 0 ->
                            if (isBn) "সম্পন্ন" else "Done"
                        khataItemsBackfillProgress.eligibleTotal == 0 ->
                            if (isBn) "কোনো বিল নেই" else "0 bills"
                        else -> "${khataItemsBackfillProgress.completedCount}/${khataItemsBackfillProgress.eligibleTotal}"
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (khataItemsBackfillProgress.isComplete) {
                            SettingsPalette.GreenSoftBg
                        } else {
                            SettingsPalette.AmberBg
                        }
                    ) {
                        Text(
                            text = doneLabel,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (khataItemsBackfillProgress.isComplete) {
                                SettingsPalette.Green
                            } else {
                                SettingsPalette.AmberText
                            },
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                if (khataItemsBackfillProgress.eligibleTotal > 0) {
                    val fraction = (khataItemsBackfillProgress.completedCount.toFloat() /
                        khataItemsBackfillProgress.eligibleTotal.coerceAtLeast(1).toFloat())
                        .coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = SettingsPalette.Green,
                        trackColor = SettingsPalette.CardBorder
                    )
                }

                val statusText = when {
                    khataItemsBackfillProgress.lastError != null ->
                        if (isBn) "ত্রুটি: ${khataItemsBackfillProgress.lastError}"
                        else "Error: ${khataItemsBackfillProgress.lastError}"
                    khataItemsBackfillProgress.eligibleTotal == 0 ->
                        if (isBn) "আইটেমসহ কোনো পুরনো বাকি এন্ট্রি পাওয়া যায়নি।"
                        else "No past itemized credit entries need backfill."
                    khataItemsBackfillProgress.isComplete ->
                        if (isBn) "সব ${khataItemsBackfillProgress.eligibleTotal}টি বাকি বিলে পণ্যের বিবরণ সিঙ্ক হয়েছে।"
                        else "All ${khataItemsBackfillProgress.eligibleTotal} itemized credit bills are synced to Web Khata."
                    khataItemsBackfillProgress.lastBatchEntries > 0 ->
                        if (isBn) {
                            "শেষ ব্যাচ: ${khataItemsBackfillProgress.lastBatchEntries} বিল (${khataItemsBackfillProgress.lastBatchWrites} রাইট) • বাকি: ${khataItemsBackfillProgress.remainingCount}"
                        } else {
                            "Last batch: ${khataItemsBackfillProgress.lastBatchEntries} bills (${khataItemsBackfillProgress.lastBatchWrites} writes) • Remaining: ${khataItemsBackfillProgress.remainingCount}"
                        }
                    else ->
                        if (isBn) {
                            "${khataItemsBackfillProgress.remainingCount}টি বাকি বিল ব্যাকফিলের জন্য প্রস্তুত।"
                        } else {
                            "${khataItemsBackfillProgress.remainingCount} credit bills ready to sync."
                        }
                }
                Text(
                    text = statusText,
                    fontSize = 11.5.sp,
                    color = if (khataItemsBackfillProgress.lastError != null) {
                        SettingsPalette.RedText
                    } else {
                        SettingsPalette.TextSecondary
                    }
                )

                val actionText = when {
                    khataItemsBackfillProgress.isRunning -> if (isBn) "সিঙ্ক হচ্ছে..." else "Syncing batch..."
                    khataItemsBackfillProgress.isComplete -> if (isBn) "সব সিঙ্ক সম্পন্ন" else "All Caught Up"
                    khataItemsBackfillProgress.completedCount > 0 ->
                        if (isBn) "পরবর্তী ব্যাচ চালু করুন (~২০০ রাইট)" else "Resume Next Batch (~200 writes)"
                    else ->
                        if (isBn) "পণ্যের বিবরণ ব্যাকফিল করুন (~২০০ রাইট)" else "Backfill Item Details (~200 writes)"
                }

                OutlinedButton(
                    onClick = onRunKhataItemsBackfill,
                    enabled = !khataItemsBackfillProgress.isRunning && !khataItemsBackfillProgress.isComplete,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (khataItemsBackfillProgress.isComplete) SettingsPalette.CardBorder
                        else SettingsPalette.GoldButton.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("khata_items_backfill_button")
                ) {
                    if (khataItemsBackfillProgress.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = SettingsPalette.GoldButton
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.ReceiptLong,
                            contentDescription = null,
                            tint = if (khataItemsBackfillProgress.isComplete) SettingsPalette.TextSecondary else SettingsPalette.GoldButton,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = actionText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (khataItemsBackfillProgress.isComplete) SettingsPalette.TextSecondary else SettingsPalette.GoldButton
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoKhataSmsAndProtectionsSection(
    isBn: Boolean,
    storeName: String,
    smsLang: String,
    upiVpa: String = "",
    creditDays: Int = com.example.util.KhataUtils.DEFAULT_GLOBAL_GRACE_DAYS,
    monthlyInterestRate: Double = com.example.util.KhataUtils.DEFAULT_GLOBAL_INTEREST_RATE,
    autoSendSms: Boolean,
    shortSmsEnabled: Boolean = true,
    preferredSmsSubId: Int = -1,
    costProtectionEnabled: Boolean,
    maxDiscountWithoutApprovalPct: Int = 10,
    onToggleAutoSms: (Boolean) -> Unit,
    onToggleShortSms: (Boolean) -> Unit = {},
    onPreferredSmsSubIdChange: (Int) -> Unit = {},
    onToggleCostProtection: (Boolean) -> Unit,
    onMaxDiscountWithoutApprovalPctChange: (Int) -> Unit = {},
    onOpenOffersHub: () -> Unit
) {
    val context = LocalContext.current
    val isTablet = isTabletWidth()
    var showTestSmsDialog by remember { mutableStateOf(false) }
    var hasSmsPermission by remember {
        mutableStateOf(com.example.util.CustomerNotificationService.hasSendSmsPermission(context))
    }
    var availableSims by remember {
        mutableStateOf(com.example.util.CustomerNotificationService.getAvailableSimSlots(context))
    }
    var miuiTipDismissed by remember {
        mutableStateOf(StorePreferences.isMiuiSmsTipDismissed(context))
    }

    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        StorePreferences.setSmsPermissionPromptShown(context, true)
        hasSmsPermission = granted || com.example.util.CustomerNotificationService.hasSendSmsPermission(context)
        availableSims = com.example.util.CustomerNotificationService.getAvailableSimSlots(context)
    }

    fun openAppSystemSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    if (showTestSmsDialog) {
        com.example.ui.components.SendTestSmsDialog(
            isBn = isBn,
            storeName = storeName,
            smsLang = smsLang,
            upiVpa = upiVpa,
            creditDays = creditDays,
            monthlyInterestRate = monthlyInterestRate,
            onDismiss = { showTestSmsDialog = false }
        )
    }

    AdaptiveTwoCardRow(
        spacing = 14.dp,
        first = {
        // 6. Khata SMS (Auto-send SMS, Short SMS, Dual SIM, Permission & Xiaomi/MIUI Tips)
        SettingsCardContainer(modifier = Modifier.testTag("auto_send_khata_sms_card")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsLeadingBadge(
                    icon = Icons.Outlined.Sms,
                    bgColor = SettingsPalette.SubtleSurface,
                    iconTint = SettingsPalette.NavyIcon
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "খাতা SMS (Auto-send SMS)" else "Khata SMS • Auto-send SMS",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "বাকি যোগ বা পেমেন্ট সেভ করার সাথে সাথে ব্যাকগ্রাউন্ডে স্বয়ংক্রিয়ভাবে SMS পাঠান (কোনো পপআপ ছাড়াই)"
                        } else {
                            "Send Khata credit & payment SMS automatically in the background with SmsManager (no popup)"
                        },
                        fontSize = 12.sp,
                        color = SettingsPalette.TextSecondary
                    )
                }
                Switch(
                    checked = autoSendSms,
                    onCheckedChange = { enabled ->
                        onToggleAutoSms(enabled)
                        if (enabled && !hasSmsPermission) {
                            smsPermLauncher.launch(Manifest.permission.SEND_SMS)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = SettingsPalette.Navy,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = SettingsPalette.CardBorder,
                        uncheckedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.testTag("auto_khata_sms_switch")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = SettingsPalette.CardBorder)
            Spacer(modifier = Modifier.height(10.dp))

            // Short SMS Toggle (default ON)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "সংক্ষিপ্ত SMS (Short SMS)" else "Short SMS",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.TextPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "দোকানের নাম, বাকি যোগ / পেমেন্ট পেয়েছি, মোট বকেয়া ও খাতা লিঙ্ক (UPI ও সুদের লাইন বাদ দিয়ে ১–২ পার্টে SMS খরচ কমান)"
                        } else {
                            "Store name, Bengali amount, total due & Khata link only (no UPI or interest line — cuts SMS parts to 1–2)"
                        },
                        fontSize = 11.5.sp,
                        color = SettingsPalette.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = shortSmsEnabled,
                    onCheckedChange = onToggleShortSms,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = SettingsPalette.Navy,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = SettingsPalette.CardBorder,
                        uncheckedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.testTag("short_khata_sms_switch")
                )
            }

            // Missing SEND_SMS permission banner
            if (!hasSmsPermission) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFEF2F2),
                    border = BorderStroke(1.dp, Color(0xFFFCA5A5)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sms_permission_missing_banner")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFDC2626),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) {
                                    "SEND_SMS অনুমতি দেওয়া নেই — অনুমতি না দেওয়া পর্যন্ত পুরোনো পপআপ ব্যবহৃত হবে"
                                } else {
                                    "SEND_SMS permission is missing — falling back to confirmation dialog until granted"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF991B1B)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = { smsPermLauncher.launch(Manifest.permission.SEND_SMS) },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFDC2626),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("grant_send_sms_permission_button")
                            ) {
                                Text(
                                    text = if (isBn) "SMS অনুমতি দিন" else "Allow Send SMS",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = { openAppSystemSettings() },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color(0xFFDC2626)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF991B1B)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("open_app_sms_settings_button")
                            ) {
                                Text(
                                    text = if (isBn) "অ্যাপ সেটিংস খুলুন" else "Open App Settings",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Dual-SIM Selector (SubscriptionManager)
            Spacer(modifier = Modifier.height(10.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SimCard,
                        contentDescription = null,
                        tint = SettingsPalette.NavyIcon,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isBn) "SMS পাঠানোর SIM নির্বাচন (Dual SIM)" else "SIM for Khata SMS (Dual SIM)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val isDefaultSelected = preferredSmsSubId <= 0
                    FilterChip(
                        selected = isDefaultSelected,
                        onClick = { onPreferredSmsSubIdChange(-1) },
                        label = {
                            Text(
                                text = if (isBn) "ডিফল্ট SMS SIM" else "System Default SIM",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SettingsPalette.Navy,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("sim_selector_default")
                    )
                    availableSims.forEach { sim ->
                        val isSelected = preferredSmsSubId == sim.subscriptionId
                        FilterChip(
                            selected = isSelected,
                            onClick = { onPreferredSmsSubIdChange(sim.subscriptionId) },
                            label = {
                                Text(
                                    text = sim.displayName,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SettingsPalette.Navy,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("sim_selector_slot_${sim.slotIndex + 1}")
                        )
                    }
                }
            }

            // One-time Xiaomi / MIUI background SMS tip card
            if (!miuiTipDismissed) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFFFBEB),
                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("xiaomi_miui_sms_tip_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (isBn) {
                                "Xiaomi / MIUI ফোনে ব্যাকগ্রাউন্ড SMS টিপস:"
                            } else {
                                "Xiaomi / MIUI Background SMS Tip:"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF92400E)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isBn) {
                                "১. App permissions-এ 'Send SMS' এবং 'Service SMS' অনুমতি দিন।\n" +
                                    "২. Battery saver-এ 'No restrictions' সেট করুন।\n" +
                                    "৩. MIUI যদি 'may cost money' পপআপ দেখায়, তবে 'Always allow' বেছে নিন।"
                            } else {
                                "1. Allow 'Send SMS' in App permissions.\n" +
                                    "2. Set Battery saver to 'No restrictions'.\n" +
                                    "3. If MIUI shows a 'may cost money' prompt, choose 'Always allow'."
                            },
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = Color(0xFF78350F)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { openAppSystemSettings() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = if (isBn) "অ্যাপ সেটিংস" else "App Settings",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF92400E)
                                )
                            }
                            TextButton(
                                onClick = {
                                    miuiTipDismissed = true
                                    StorePreferences.setMiuiSmsTipDismissed(context, true)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("dismiss_miui_sms_tip_button")
                            ) {
                                Text(
                                    text = if (isBn) "বুঝেছি" else "Got it",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF92400E)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val previewMessage = remember(storeName, upiVpa, creditDays, monthlyInterestRate, shortSmsEnabled) {
                com.example.util.CustomerNotificationService.buildTestMessage(
                    shopName = storeName,
                    upiVpa = upiVpa,
                    creditDays = creditDays,
                    monthlyInterestRate = monthlyInterestRate,
                    timestampMillis = System.currentTimeMillis(),
                    shortSms = shortSmsEnabled
                )
            }
            val previewParts = remember(previewMessage) {
                com.example.util.CustomerNotificationService.estimateSmsParts(previewMessage)
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SettingsPalette.SubtleSurface,
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "● ${storeName.uppercase()}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.Navy
                        )
                        Text(
                            text = "${if (shortSmsEnabled) "Short SMS" else "Full SMS"} (${previewMessage.length} chars • $previewParts part${if (previewParts == 1) "" else "s"})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = previewMessage,
                        fontSize = 11.5.sp,
                        color = SettingsPalette.TextSecondary,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = { showTestSmsDialog = true },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SettingsPalette.Navy.copy(alpha = 0.35f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = SettingsPalette.Navy),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("send_test_sms_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Send,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "টেস্ট SMS পাঠান" else "Send test SMS",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        },
        second = {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 7. Cost Price Profit Protection Card
        SettingsCardContainer(modifier = Modifier.testTag("cost_price_profit_protection_card")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsLeadingBadge(
                    icon = Icons.Outlined.Shield,
                    bgColor = SettingsPalette.GreenSoftBg,
                    iconTint = SettingsPalette.Green
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "ক্রয়মূল্য লাভ সুরক্ষা" else "Cost Price Profit Protection",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                    Text(
                        text = if (isBn) "ক্রয়মূল্যের নিচে বিক্রি আটকে আপনার লাভ নিশ্চিত করে।" else "Guards against selling below purchase cost price, ensuring profit margins.",
                        fontSize = 12.sp,
                        color = SettingsPalette.TextSecondary
                    )
                }
                Switch(
                    checked = costProtectionEnabled,
                    onCheckedChange = onToggleCostProtection,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = SettingsPalette.Green,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFD1D5DB),
                        uncheckedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.testTag("cost_price_protection_switch")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = SettingsPalette.CardBorder)
            Spacer(modifier = Modifier.height(12.dp))

            // Max discount without Owner/Admin approval (default 10%)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("max_discount_without_approval_section"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "অনুমোদন ছাড়া সর্বোচ্চ ছাড়" else "Max discount without approval",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "এর বেশি ছাড় দিতে মালিক/অ্যাডমিনের অনুমোদন লাগবে"
                            } else {
                                "Discounts above this limit require Owner/Admin approval"
                            },
                            fontSize = 11.5.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SettingsPalette.AmberBg
                    ) {
                        Text(
                            text = "${maxDiscountWithoutApprovalPct.coerceIn(0, 100)}%",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = SettingsPalette.AmberText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 5, 10, 15, 20).forEach { pct ->
                        val selected = maxDiscountWithoutApprovalPct == pct
                        FilterChip(
                            selected = selected,
                            onClick = { onMaxDiscountWithoutApprovalPctChange(pct) },
                            label = {
                                Text(
                                    text = "$pct%",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SettingsPalette.Navy,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("max_discount_chip_$pct")
                        )
                    }
                }
            }
        }

        // 8. Unified Offers & Promotions Card
        SettingsCardContainer(modifier = Modifier.testTag("unified_offers_promotions_card")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsLeadingBadge(
                    icon = Icons.Outlined.LocalOffer,
                    bgColor = SettingsPalette.SubtleSurface,
                    iconTint = SettingsPalette.NavyIcon
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "ইউনিফাইড অফার ও প্রমোশন" else "Unified Offers & Promotions",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                    Text(
                        text = if (isBn) "কুপন কোড, বান্ডিল ডিল ও শতাংশ ছাড় পরিচালনা করুন" else "Manage coupon codes, bundle deals, and percentage discounts",
                        fontSize = 12.sp,
                        color = SettingsPalette.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onOpenOffersHub,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(if (isTablet) 48.dp else 34.dp)
                        .testTag("manage_offers_button")
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isBn) "পরিচালনা" else "Manage", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold)
                }
            }
        }
        }
        }
    )
}

@Composable
fun CustomizePdfUpiDialog(
    isBn: Boolean,
    initialUpiId: String,
    initialFormat: String,
    initialFooter: String,
    onSave: (upiId: String, format: String, footer: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var upi by remember { mutableStateOf(initialUpiId) }
    var format by remember { mutableStateOf(initialFormat) }
    var footer by remember { mutableStateOf(initialFooter) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isBn) "PDF রসিদ ও UPI QR কাস্টমাইজ" else "Customize PDF & UPI QR",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = upi,
                    onValueChange = { upi = it },
                    label = { Text(if (isBn) "স্টোর UPI আইডি (VPA)" else "Merchant UPI ID (VPA)") },
                    placeholder = { Text("e.g. yourshop@upi") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (isBn) "রসিদ / PDF পেপার সাইজ:" else "Default Receipt / PDF Format:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("THERMAL_58MM", "THERMAL_80MM", "A4_INVOICE").forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.replace("_", " "), fontSize = 10.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = footer,
                    onValueChange = { footer = it },
                    label = { Text(if (isBn) "রসিদ ফুটার বার্তা" else "Receipt Footer Message") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedUpi = upi.trim()
                    if (trimmedUpi.isNotBlank() && !com.example.util.UpiQrUrlBuilder.isValidUpiVpa(trimmedUpi)) {
                        Toast.makeText(
                            context,
                            if (isBn) "সঠিক UPI আইডি দিন (যেমন shop@upi)" else "Enter a valid UPI VPA (e.g. shop@upi)",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@Button
                    }
                    onSave(trimmedUpi, format, footer.trim())
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon)
            ) {
                Text(if (isBn) "সংরক্ষণ" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}
