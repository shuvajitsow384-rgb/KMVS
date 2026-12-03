package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.adaptiveBodySize
import com.example.util.MergeEntityStats
import com.example.util.MergeSummaryReport

@Composable
internal fun TransferPinVerificationStep(
    isBn: Boolean,
    pinInput: String,
    lockoutRemainingSec: Long,
    pinError: String?,
    onPinChange: (String) -> Unit,
    onCancelPinStep: () -> Unit,
    onVerifyAndStart: () -> Unit
) {
    var showPin by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = if (isBn) {
                "স্টোর ডেটা মার্জ ও ক্লাউডে আপলোড করার আগে মালিকের পিন যাচাই করুন"
            } else {
                "Verify Owner PIN before merging and syncing data to Firebase Cloud"
            },
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = SettingsPalette.TextPrimary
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
                    onPinChange(raw)
                }
            },
            enabled = lockoutRemainingSec <= 0L,
            label = { Text(if (isBn) "মালিকের পিন (৪-৬ সংখ্যা)" else "Owner PIN (4–6 digits)") },
            leadingIcon = {
                Icon(Icons.Default.Lock, contentDescription = null, tint = SettingsPalette.TextSecondary)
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
                .testTag("transfer_pin_input")
        )

        if (!pinError.isNullOrBlank()) {
            Text(
                text = pinError,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = SettingsPalette.RedText
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onCancelPinStep,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "পিছনে যান" else "Back")
            }
            Button(
                onClick = onVerifyAndStart,
                enabled = pinInput.length >= 4 && lockoutRemainingSec <= 0L,
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Green),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("transfer_confirm_pin_button")
            ) {
                Text(if (isBn) "যাচাই ও শুরু করুন" else "Verify & Merge", color = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransferCompletedStep(
    isBn: Boolean,
    summary: MergeSummaryReport,
    onDone: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (summary.cloudSyncSucceeded) SettingsPalette.GreenSoftBg else SettingsPalette.AmberBg,
            border = BorderStroke(
                1.dp,
                if (summary.cloudSyncSucceeded) SettingsPalette.Green.copy(alpha = 0.4f) else SettingsPalette.AmberText.copy(alpha = 0.4f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (summary.cloudSyncSucceeded) Icons.Default.CloudDone else Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = if (summary.cloudSyncSucceeded) SettingsPalette.Green else SettingsPalette.AmberText,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (summary.cloudSyncSucceeded) {
                            if (isBn) "ফোন ও ফায়ারবেস ক্লাউডে সিঙ্ক সম্পন্ন!" else "Merged & Synced to Firebase Cloud!"
                        } else if (summary.cloudTimedOut) {
                            if (isBn) "ফোনে সেভ হয়েছে — ক্লাউড ব্যাচ টাইমআউট" else "Saved locally — cloud upload timed out"
                        } else if (summary.cloudDeferredByUser) {
                            if (isBn) "ফোনে সেভ হয়েছে — বাকিটা ব্যাকগ্রাউন্ডে সিঙ্ক হবে" else "Saved locally — finishing cloud sync in background"
                        } else {
                            if (isBn) "লোকাল ফোনে সেভ হয়েছে — ক্লাউড সিঙ্ক অপেক্ষমান" else "Saved locally — pending cloud sync"
                        },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (summary.cloudSyncSucceeded) SettingsPalette.Green else SettingsPalette.AmberText
                    )
                    Text(
                        text = when {
                            summary.cloudSyncSucceeded -> {
                                if (isBn) {
                                    "${summary.cloudDocsUploaded}টি ক্লাউড ডকুমেন্ট আপলোড হয়েছে"
                                } else {
                                    "${summary.cloudDocsUploaded} cloud records uploaded & synced"
                                }
                            }
                            summary.cloudDocsTotal > 0 -> {
                                val remaining = (summary.cloudDocsTotal - summary.cloudDocsUploaded).coerceAtLeast(0)
                                if (isBn) {
                                    "${summary.cloudDocsUploaded} / ${summary.cloudDocsTotal}টি সিঙ্ক হয়েছে • বাকি ${remaining}টি ব্যাকগ্রাউন্ডে সিঙ্ক হবে।"
                                } else {
                                    "${summary.cloudDocsUploaded} of ${summary.cloudDocsTotal} synced • $remaining queued for background sync."
                                }
                            }
                            else -> {
                                if (isBn) {
                                    "ইন্টারনেট সংযোগ পেলে ব্যাকগ্রাউন্ড সিঙ্ক বাকি রেকর্ড আপলোড করবে।"
                                } else {
                                    "Background sync will upload remaining records when online."
                                }
                            }
                        },
                        fontSize = 11.5.sp,
                        color = SettingsPalette.TextSecondary
                    )
                    val note = summary.cloudStatusNote?.trim().orEmpty()
                    if (!summary.cloudSyncSucceeded && note.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = note,
                            fontSize = 11.sp,
                            color = SettingsPalette.TextSecondary
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SettingsPalette.SubtleSurface,
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isBn) "ট্রান্সফার সারাংশ (+${summary.totalAdded} নতুন, ${summary.totalUpdated} আপডেট)" else "Transfer Breakdown (+${summary.totalAdded} added, ${summary.totalUpdated} updated)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                HorizontalDivider(color = SettingsPalette.Divider)
                SummaryBreakdownRow(if (isBn) "পণ্য (Products)" else "Products", summary.products)
                SummaryBreakdownRow(if (isBn) "ব্যাচ (Batches)" else "Batches", summary.batches)
                SummaryBreakdownRow(if (isBn) "গ্রাহক/খাতা" else "Khata Customers", summary.customers)
                SummaryBreakdownRow(if (isBn) "লেজার এন্ট্রি" else "Ledger Entries", summary.ledgerEntries)
                SummaryBreakdownRow(if (isBn) "সাপ্লায়ার" else "Suppliers", summary.suppliers)
                SummaryBreakdownRow(if (isBn) "পারচেজ" else "Purchases", summary.purchases)
                SummaryBreakdownRow(if (isBn) "খরচ (Expenses)" else "Expenses", summary.expenses)
                SummaryBreakdownRow(if (isBn) "স্টক-আউট" else "Stock-Out", summary.stockOutEntries)
                SummaryBreakdownRow(if (isBn) "বিক্রি বিল (Sales)" else "Sales Bills", summary.sales)
                SummaryBreakdownRow(if (isBn) "রিটার্ন (Returns)" else "Sale Returns", summary.saleReturns)
            }
        }

        if (summary.newCategoriesAdded.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isBn) "নতুন ক্যাটাগরি যোগ হয়েছে:" else "New Categories Added:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsPalette.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.newCategoriesAdded.forEach { cat ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = SettingsPalette.BlueSoftBg,
                            border = BorderStroke(1.dp, SettingsPalette.Blue.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = cat,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.Blue,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("transfer_done_button")
        ) {
            Text(
                text = if (isBn) "সম্পন্ন" else "Done",
                fontSize = adaptiveBodySize(13.5.sp, 14.5.sp),
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun SummaryBreakdownRow(label: String, stats: MergeEntityStats) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = SettingsPalette.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "+${stats.added} added • ${stats.updated} upd • ${stats.skipped} skip",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = SettingsPalette.TextSecondary
        )
    }
}
