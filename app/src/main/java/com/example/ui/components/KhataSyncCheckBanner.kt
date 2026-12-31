package com.example.ui.components

import android.widget.Toast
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.sync.KhataSyncReconciler
import com.example.ui.theme.appColors
import com.example.util.PnlCalculations
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KhataSyncCheckBanner(
    report: KhataSyncReconciler.KhataSyncReport,
    isChecking: Boolean,
    isUploading: Boolean,
    isBn: Boolean,
    onCheckCloud: () -> Unit,
    onUploadEntries: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var copiedError by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val appColors = MaterialTheme.appColors
    val timeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    val hasWaiting = report.totalWaitingCount > 0
    val hasError = !report.errorMessage.isNullOrBlank()
    val accent = if (hasError && !hasWaiting) MaterialTheme.colorScheme.error else appColors.accentGold
    val containerBg = if (hasError && !hasWaiting) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
    } else {
        appColors.lightGoldTint
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerBg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("khata_sync_check_banner")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) {
                            "খাতা ও মহাজন সিঙ্ক যাচাই"
                        } else {
                            "Khata & Supplier Sync Check"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasWaiting) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accent.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (isBn) "${report.totalWaitingCount}টি বাকি" else "${report.totalWaitingCount} waiting",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (hasWaiting) {
                Spacer(modifier = Modifier.height(5.dp))
                val parts = buildList {
                    if (report.customerWaitingEntries.isNotEmpty()) {
                        add(
                            if (isBn) {
                                "গ্রাহক: ${report.customerWaitingEntries.size} (${PnlCalculations.formatInr(report.customerWaitingAmount)})"
                            } else {
                                "Customer: ${report.customerWaitingEntries.size} (${PnlCalculations.formatInr(report.customerWaitingAmount)})"
                            }
                        )
                    }
                    if (report.supplierWaitingEntries.isNotEmpty()) {
                        add(
                            if (isBn) {
                                "মহাজন: ${report.supplierWaitingEntries.size} (${PnlCalculations.formatInr(report.supplierWaitingAmount)})"
                            } else {
                                "Supplier: ${report.supplierWaitingEntries.size} (${PnlCalculations.formatInr(report.supplierWaitingAmount)})"
                            }
                        )
                    }
                }
                Text(
                    text = if (isBn) {
                        "এই ডিভাইসে অপেক্ষমান: ${parts.joinToString(" • ")}"
                    } else {
                        "Waiting to upload: ${parts.joinToString(" • ")}"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (report.isCloudCheckDone) {
                        if (isBn) "ক্লাউড সার্ভার যাচাইকৃত — নিরাপদে আপলোড করা যাবে" else "Verified missing on cloud — safe to upload with updated balances"
                    } else {
                        if (isBn) "নিরাপদ আপলোডের আগে ক্লাউড যাচাই করুন বা সরাসরি আপলোড দিন" else "Tap Check Cloud to verify, or Upload to sync safely with updated balances"
                    },
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (hasError) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "সিঙ্ক ত্রুটি (সম্পূর্ণ তথ্য)" else "Sync Error Details",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(report.errorMessage.orEmpty()))
                                    copiedError = true
                                    Toast.makeText(
                                        context,
                                        if (isBn) "ত্রুটি কপি হয়েছে" else "Error copied",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("copy_khata_sync_error_button")
                            ) {
                                Icon(
                                    imageVector = if (copiedError) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = if (isBn) "ত্রুটি কপি করুন" else "Copy error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (copiedError) {
                                        if (isBn) "কপি হয়েছে" else "Copied"
                                    } else {
                                        if (isBn) "কপি" else "Copy Error"
                                    },
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                        SelectionContainer {
                            Text(
                                text = report.errorMessage.orEmpty(),
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            if (hasWaiting) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { expanded = !expanded }
                        .padding(vertical = 4.dp)
                        .testTag("khata_sync_expand_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isBn) {
                            if (expanded) "তালিকা লুকান" else "বাকি ${report.totalWaitingCount}টি এন্ট্রি দেখুন"
                        } else {
                            if (expanded) "Hide entries" else "View ${report.totalWaitingCount} waiting entry(ies)"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse entries" else "Expand entries",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        report.waitingEntries.take(40).forEachIndexed { idx, item ->
                            if (idx > 0) {
                                HorizontalDivider(color = accent.copy(alpha = 0.16f))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${item.partyName} • ${KhataSyncReconciler.formatEntryTypeLabel(item.entry, isBn)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = timeFmt.format(Date(item.entry.datetime)) +
                                            if (item.entry.note.isNotBlank()) " • ${item.entry.note}" else "",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = PnlCalculations.formatInr(kotlin.math.abs(item.entry.amount)),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (report.waitingEntries.size > 40) {
                            Text(
                                text = "+${report.waitingEntries.size - 40} more",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCheckCloud,
                    enabled = !isChecking && !isUploading,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("check_khata_sync_button")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasError) {
                            if (isBn) "আবার যাচাই" else "Retry Check"
                        } else {
                            if (isBn) "ক্লাউড যাচাই" else "Check Cloud"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (hasWaiting) {
                    Button(
                        onClick = { onUploadEntries(report.waitingEntries.map { it.entry.id }) },
                        enabled = !isChecking && !isUploading,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.navyPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("upload_khata_entries_button")
                    ) {
                        if (isUploading) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.CloudUpload,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) {
                                "আপলোড (${report.totalWaitingCount})"
                            } else {
                                "Upload (${report.totalWaitingCount})"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
