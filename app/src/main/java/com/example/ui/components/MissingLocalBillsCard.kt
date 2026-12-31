package com.example.ui.components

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.widget.Toast
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.sync.MissingSalesReconciler
import com.example.ui.theme.appColors
import com.example.util.BengaliReceiptTranslator
import com.example.util.PnlCalculations
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MissingLocalBillsCard(
    report: MissingSalesReconciler.MissingBillsReport,
    isPhoneDownloadOnly: Boolean,
    isChecking: Boolean,
    isUploading: Boolean,
    isBn: Boolean,
    onCheckNow: (() -> Unit)?,
    onUploadVerified: ((List<String>) -> Unit)?,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var copiedError by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val appColors = MaterialTheme.appColors
    val timeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    val hasMissing = report.totalMissingCount > 0
    val accent = when {
        !hasMissing && report.isCloudComparisonDone -> appColors.successGreen
        isPhoneDownloadOnly -> appColors.accentGold
        else -> appColors.navyPrimary
    }
    val containerBg = when {
        !hasMissing && report.isCloudComparisonDone -> appColors.lightGreenTint
        hasMissing -> appColors.lightGoldTint
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerBg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("missing_local_bills_card")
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
                        imageVector = if (!hasMissing && report.isCloudComparisonDone) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.Schedule
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBn) {
                            "ফোনের বাকি / অমিল বিল যাচাই"
                        } else {
                            "Local vs Cloud Bills Check"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasMissing) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accent.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (isBn) "${report.totalMissingCount}টি বাকি" else "${report.totalMissingCount} waiting",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val yesterdayLine = if (report.isCloudComparisonDone) {
                if (isBn) {
                    "গতকাল: লোকাল ${report.localYesterdayCount} টি • ক্লাউড ${report.cloudYesterdayCount} টি"
                } else {
                    "Yesterday: Local ${report.localYesterdayCount} bills • Cloud ${report.cloudYesterdayCount} bills"
                }
            } else {
                if (isBn) {
                    "গতকাল লোকাল: ${report.localYesterdayCount} টি • আজ: ${report.localTodayCount} টি (ক্লাউড যাচাই বাকি)"
                } else {
                    "Local counts — Yesterday: ${report.localYesterdayCount} • Today: ${report.localTodayCount}"
                }
            }
            Text(
                text = yesterdayLine,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (hasMissing) {
                Spacer(modifier = Modifier.height(3.dp))
                val breakdownParts = buildList {
                    if (report.todayMissing.isNotEmpty()) {
                        add(if (isBn) "আজ: ${report.todayMissing.size}" else "Today: ${report.todayMissing.size}")
                    }
                    if (report.yesterdayMissing.isNotEmpty()) {
                        add(
                            if (isBn) {
                                "গতকাল: ${report.yesterdayMissing.size} (${PnlCalculations.formatInr(report.yesterdayMissingAmount)})"
                            } else {
                                "Yesterday: ${report.yesterdayMissing.size} (${PnlCalculations.formatInr(report.yesterdayMissingAmount)})"
                            }
                        )
                    }
                    if (report.olderMissing.isNotEmpty()) {
                        add(if (isBn) "পুরোনো: ${report.olderMissing.size}" else "Older: ${report.olderMissing.size}")
                    }
                }
                Text(
                    text = if (isBn) {
                        "মোট বাকি: ${PnlCalculations.formatInr(report.totalMissingAmount)} • ${breakdownParts.joinToString(" • ")}"
                    } else {
                        "Total waiting: ${PnlCalculations.formatInr(report.totalMissingAmount)} • ${breakdownParts.joinToString(" • ")}"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val statusTagText = when {
                report.isCloudComparisonDone -> if (isBn) "ক্লাউড সার্ভার যাচাইকৃত" else "Verified missing on cloud"
                !report.errorMessage.isNullOrBlank() -> if (isBn) "সার্ভারে পৌঁছানো যায়নি — লোকাল বাকি বিল দেখানো হচ্ছে" else "Server unreachable — showing local unsynced bills"
                else -> if (isBn) "লোকাল বাকি বিল তালিকা (ক্লাউড যাচাই বাকি)" else "Local unsynced summary (cloud check pending)"
            }
            Text(
                text = statusTagText,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (!report.errorMessage.isNullOrBlank()) MaterialTheme.colorScheme.error else accent
            )

            if (!report.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("missing_bills_error_banner")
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
                                text = if (isBn) "সার্ভার ত্রুটি (সম্পূর্ণ তথ্য)" else "Server Error Details",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(report.errorMessage))
                                    copiedError = true
                                    Toast.makeText(
                                        context,
                                        if (isBn) "ত্রুটি কপি হয়েছে" else "Error copied",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("copy_missing_bills_error_button")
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
                                text = report.errorMessage,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            if (isPhoneDownloadOnly) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isBn) {
                        "ট্যাবলেটের (default) মাইগ্রেশন শেষ না হওয়া পর্যন্ত ফোন ডাউনলোড-অনলি মোডে থাকবে। সব বিল এখানে নিরাপদে সংরক্ষিত আছে।"
                    } else {
                        "Download-only until the tablet finishes (default) migration. All bills billed here stay safely saved on this phone."
                    },
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (hasMissing) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { expanded = !expanded }
                        .padding(vertical = 4.dp)
                        .testTag("missing_bills_expand_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isBn) {
                            if (expanded) "বিল তালিকা লুকান" else "বাকি ${report.totalMissingCount}টি বিল দেখুন"
                        } else {
                            if (expanded) "Hide bill list" else "View ${report.totalMissingCount} waiting bill(s)"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse bill list" else "Expand bill list",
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
                        report.missingBills.take(40).forEachIndexed { idx, entry ->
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
                                        text = "${BengaliReceiptTranslator.formatBillNumber(entry.sale.id)} • ${entry.sale.paymentMode}" +
                                            if (entry.sale.customerName.isNotBlank()) " • ${entry.sale.customerName}" else "",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = timeFmt.format(Date(entry.sale.datetime)),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = PnlCalculations.formatInr(entry.sale.finalAmount),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (report.missingBills.size > 40) {
                            Text(
                                text = "+${report.missingBills.size - 40} more",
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
                if (onCheckNow != null) {
                    OutlinedButton(
                        onClick = onCheckNow,
                        enabled = !isChecking && !isUploading,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("check_missing_bills_button")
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
                            text = if (!report.errorMessage.isNullOrBlank()) {
                                if (isBn) "আবার যাচাই" else "Retry Check"
                            } else {
                                if (isBn) "যাচাই করুন" else "Check Bills"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (hasMissing && onUploadVerified != null) {
                    Button(
                        onClick = { onUploadVerified(report.missingBills.map { it.sale.id }) },
                        enabled = !isPhoneDownloadOnly && !isChecking && !isUploading,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.navyPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("upload_missing_bills_button")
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
                                if (isPhoneDownloadOnly) "অপেক্ষমান" else "আপলোড (${report.totalMissingCount})"
                            } else {
                                if (isPhoneDownloadOnly) "Locked" else "Upload (${report.totalMissingCount})"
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
