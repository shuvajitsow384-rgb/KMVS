package com.example.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.adaptiveBodySize
import com.example.util.QuotaResetCalculator
import com.example.util.TransferScopeSelection
import kotlinx.coroutines.delay

@Composable
internal fun QuotaResetCountdownCard(
    isBn: Boolean,
    projectId: String,
    canRetry: Boolean,
    onRetryFetch: () -> Unit,
    onSwitchToOfflineTab: () -> Unit
) {
    var countdown by remember { mutableStateOf(QuotaResetCalculator.computeNextReset()) }

    LaunchedEffect(Unit) {
        while (true) {
            countdown = QuotaResetCalculator.computeNextReset()
            delay(1000L)
        }
    }

    val targetLabel = projectId.ifBlank { "previous Firebase project" }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SettingsPalette.AmberBg,
        border = BorderStroke(1.2.dp, SettingsPalette.AmberText.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quota_reset_countdown_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.HourglassTop,
                    contentDescription = null,
                    tint = SettingsPalette.AmberText,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) {
                            "ফায়ারবেস দৈনিক কোটা শেষ ($targetLabel)"
                        } else {
                            "Firebase Daily Quota Limit Reached ($targetLabel)"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.AmberText
                    )
                    Text(
                        text = if (isBn) {
                            "ফায়ারবেস ক্লাউড কোটা / রেট সীমা পূর্ণ হওয়ায় নিরাপত্তার জন্য সিঙ্ক সাময়িক বিরতিতে আছে।"
                        } else {
                            "Cloud Firestore quota or rate limit was reached; sync paused safely until reset."
                        },
                        fontSize = 11.5.sp,
                        color = SettingsPalette.TextPrimary
                    )
                }
            }

            // Live Countdown Timer Box
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SettingsPalette.CardSurface,
                border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isBn) "দৈনিক কোটা রিসেট হতে বাকি" else "NEXT DAILY QUOTA RESET IN",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextSecondary
                    )
                    Text(
                        text = countdown.formattedHms,
                        fontSize = 24.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = SettingsPalette.AmberText,
                        modifier = Modifier.testTag("quota_countdown_timer_text")
                    )
                    Text(
                        text = if (isBn) {
                            "রিসেট সময়: ${countdown.localResetTimeFormatted} (00:00 US Pacific)"
                        } else {
                            "Resets at ${countdown.localResetTimeFormatted} (00:00 US Pacific)"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.TextSecondary
                    )
                }
            }

            // Safety Warning: Force-stop old app before reset
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SettingsPalette.RedSoftBg,
                border = BorderStroke(1.dp, SettingsPalette.RedText.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = SettingsPalette.RedText,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "সতর্কতা: কোটা রিসেট হওয়ার আগে সব ফোনে পুরোনো Amar Dukan অ্যাপ Force Stop / বন্ধ রাখুন—না হলে পুরোনো অ্যাপ আবার নতুন কোটা শেষ করে ফেলবে।"
                        } else {
                            "Important: Force-stop the old Amar Dukan app on every phone BEFORE reset time so its background sync does not immediately drain the fresh daily quota."
                        },
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = SettingsPalette.RedText
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRetryFetch,
                    enabled = canRetry,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SettingsPalette.AmberText.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("transfer_quota_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = SettingsPalette.AmberText,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "আবার চেষ্টা" else "Retry Now",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.AmberText
                    )
                }

                Button(
                    onClick = onSwitchToOfflineTab,
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("transfer_quota_offline_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "অফলাইন ফোন রিকভারি" else "Phone Import",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
internal fun PreFetchScopeCard(
    isBn: Boolean,
    scopeSelection: TransferScopeSelection,
    enabled: Boolean,
    onScopeChange: (TransferScopeSelection) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    val selectedCount = listOf(
        scopeSelection.includeInventory,
        scopeSelection.includeCustomersKhata,
        scopeSelection.includeSuppliersPurchasesExpenses,
        scopeSelection.includeSalesHistoryLedger
    ).count { it }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SettingsPalette.SubtleSurface,
        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = enabled) { expanded = !expanded }
                    .testTag("toggle_prefetch_scope_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        tint = SettingsPalette.NavyIcon,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = if (isBn) {
                                "কোন ডেটা পড়বেন বাছুন ($selectedCount/৪ নির্বাচিত)"
                            } else {
                                "Select Data to Fetch ($selectedCount/4 selected)"
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                        Text(
                            text = if (isBn) {
                                "কোটা বাঁচাতে শুধু দরকারি ক্যাটাগরি নির্বাচন করুন"
                            } else {
                                "Uncheck history to minimize Firebase daily reads"
                            },
                            fontSize = 11.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = SettingsPalette.TextSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(bottom = 6.dp)) {
                    PreFetchScopeRow(
                        label = if (isBn) "পণ্য, স্টক, দাম ও বারকোড" else "Products, Stock, Prices & Barcodes",
                        checked = scopeSelection.includeInventory,
                        enabled = enabled,
                        tag = "prefetch_scope_inventory",
                        onToggle = { onScopeChange(scopeSelection.copy(includeInventory = it)) }
                    )
                    PreFetchScopeRow(
                        label = if (isBn) "গ্রাহক ও খাতা বকেয়া" else "Customers & Khata Due Balances",
                        checked = scopeSelection.includeCustomersKhata,
                        enabled = enabled,
                        tag = "prefetch_scope_customers",
                        onToggle = { onScopeChange(scopeSelection.copy(includeCustomersKhata = it)) }
                    )
                    PreFetchScopeRow(
                        label = if (isBn) "সাপ্লায়ার, পারচেজ ও খরচ" else "Suppliers, Purchases & Expenses",
                        checked = scopeSelection.includeSuppliersPurchasesExpenses,
                        enabled = enabled,
                        tag = "prefetch_scope_suppliers",
                        onToggle = { onScopeChange(scopeSelection.copy(includeSuppliersPurchasesExpenses = it)) }
                    )
                    PreFetchScopeRow(
                        label = if (isBn) "পুরোনো বিল ও লেজার হিস্ট্রি" else "Past Sales Bills & Ledger History",
                        checked = scopeSelection.includeSalesHistoryLedger,
                        enabled = enabled,
                        tag = "prefetch_scope_sales",
                        onToggle = { onScopeChange(scopeSelection.copy(includeSalesHistoryLedger = it)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PreFetchScopeRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled) { onToggle(!checked) }
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onToggle,
            colors = CheckboxDefaults.colors(checkedColor = SettingsPalette.Navy)
        )
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = SettingsPalette.TextPrimary
        )
    }
}

@Composable
internal fun PhoneOfflineRecoveryTab(
    isBn: Boolean,
    enabled: Boolean,
    onPickTransferFile: () -> Unit,
    onImportPastedText: (String) -> Unit
) {
    var showPasteSection by remember { mutableStateOf(false) }
    var pastedText by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Offline extraction instructions for open old app on phone
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.BlueSoftBg.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, SettingsPalette.Blue.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = SettingsPalette.Blue,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "ফোনে খোলা পুরোনো Amar Dukan থেকে অফলাইন এক্সট্র্যাক্ট"
                        } else {
                            "Extract From Open Old Amar Dukan App (Zero Quota)"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                }
                Text(
                    text = if (isBn) {
                        "১. প্রথমে ফোনের Wi-Fi ও মোবাইল ডেটা বন্ধ করুন যাতে পুরোনো অ্যাপ ফায়ারবেস কোটা ত্রুটিতে আটকে না যায়।\n" +
                            "২. পুরোনো Amar Dukan অ্যাপে Settings → Backup / Export (অথবা CSV/JSON সেভ) করে ফোনে ফাইল সংরক্ষণ করুন।\n" +
                            "৩. নিচের বাটনে সেই .json বা .csv ফাইল বাছুন (অথবা কপি করা টেক্সট পেস্ট করুন), তারপর ইন্টারনেট চালু করে ক্লাউডে সিঙ্ক করুন।"
                    } else {
                        "1. Turn Wi-Fi & Mobile Data OFF temporarily so the open old Amar Dukan app reads its local cache without stalling on Firebase quota errors.\n" +
                            "2. Inside the old app, export/save a Backup JSON or CSV file to your phone (or copy exported text).\n" +
                            "3. Import the saved .json / .csv file or paste the text below, then turn internet back ON to merge & sync to your new Firebase Cloud."
                    },
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
        }

        // File Picker Card (.json, .csv, .tsv, .txt)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isBn) "ব্যাকআপ JSON বা CSV ফাইল ইম্পোর্ট" else "Import Backup JSON or CSV File",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) {
                        "সম্পূর্ণ Amar Dukan .json ব্যাকআপ অথবা পণ্য / খাতা গ্রাহক / সাপ্লায়ারের .csv ফাইল সমর্থন করে।"
                    } else {
                        "Supports full Amar Dukan .json backups (v1/v2) as well as .csv/.tsv exports of Products, Khata Customers, or Suppliers."
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = SettingsPalette.TextSecondary
                )

                Button(
                    onClick = onPickTransferFile,
                    enabled = enabled,
                    colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Maroon),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pick_transfer_json_button")
                ) {
                    Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) ".json বা .csv ফাইল নির্বাচন করুন" else "Select .json or .csv File",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Collapsible Paste JSON / CSV Text Card
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = enabled) { showPasteSection = !showPasteSection }
                        .testTag("toggle_paste_transfer_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = null,
                            tint = SettingsPalette.NavyIcon,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isBn) "কপি করা JSON বা CSV টেক্সট পেস্ট করুন" else "Paste JSON or CSV Text",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SettingsPalette.TextPrimary
                        )
                    }
                    Icon(
                        imageVector = if (showPasteSection) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (showPasteSection) "Collapse" else "Expand",
                        tint = SettingsPalette.TextSecondary
                    )
                }

                AnimatedVisibility(visible = showPasteSection) {
                    Column(
                        modifier = Modifier.padding(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = pastedText,
                            onValueChange = { pastedText = it },
                            enabled = enabled,
                            label = { Text(if (isBn) "JSON বা CSV ডেটা" else "JSON or CSV data") },
                            placeholder = {
                                Text("name,sellingPrice,currentStock,barcode\nTata Salt,28,40,890123")
                            },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("paste_transfer_text_input")
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Button(
                            onClick = { onImportPastedText(pastedText) },
                            enabled = enabled && pastedText.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("preview_pasted_transfer_button")
                        ) {
                            Text(
                                text = if (isBn) "পেস্ট করা ডেটা প্রিভিউ করুন" else "Preview Pasted Data",
                                fontSize = adaptiveBodySize(13.sp, 14.sp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
