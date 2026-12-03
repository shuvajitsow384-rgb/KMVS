package com.example.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firestore.ServiceAccountSummary
import com.example.ui.theme.adaptiveBodySize
import com.example.util.AppSignatureHelper

@Composable
internal fun ServiceAccountKeyCard(
    isBn: Boolean,
    serviceAccount: ServiceAccountSummary?,
    enabled: Boolean,
    onPickServiceAccountJson: () -> Unit,
    onClearServiceAccount: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (serviceAccount != null) SettingsPalette.GreenSoftBg else SettingsPalette.BlueSoftBg.copy(alpha = 0.45f),
        border = BorderStroke(
            width = 1.dp,
            color = if (serviceAccount != null) SettingsPalette.Green.copy(alpha = 0.45f) else SettingsPalette.Blue.copy(alpha = 0.35f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.VpnKey,
                    contentDescription = null,
                    tint = if (serviceAccount != null) SettingsPalette.Green else SettingsPalette.Blue,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) {
                            "প্রস্তাবিত: Service Account কী (.json)"
                        } else {
                            "Recommended: Service Account Key (.json)"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "SHA-1 ছাড়াই সরাসরি ডেটা পড়বে • মেমোরিতে সুরক্ষিত থাকে"
                        } else {
                            "Works without SHA-1 or Google Sign-In • Kept in memory only"
                        },
                        fontSize = 11.sp,
                        color = SettingsPalette.TextSecondary
                    )
                }
            }

            Text(
                text = if (isBn) {
                    "Firebase Console → Project Settings → Service accounts → Generate new private key থেকে .json ফাইল ডাউনলোড করে এখানে দিন।"
                } else {
                    "In Firebase Console → Project Settings → Service accounts → Generate new private key, download the .json file and select it below."
                },
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = SettingsPalette.TextSecondary
            )

            if (serviceAccount != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SettingsPalette.CardSurface,
                    border = BorderStroke(1.dp, SettingsPalette.Green.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SettingsPalette.Green,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) {
                                    "সার্ভিস কী সক্রিয় (${serviceAccount.projectId})"
                                } else {
                                    "Service Key Ready (${serviceAccount.projectId})"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.Green
                            )
                            Text(
                                text = serviceAccount.clientEmail,
                                fontSize = 11.sp,
                                color = SettingsPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onClearServiceAccount,
                            enabled = enabled,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("clear_service_account_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "সার্ভিস কী সরান" else "Clear service key",
                                tint = SettingsPalette.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onPickServiceAccountJson,
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (serviceAccount != null) SettingsPalette.Green else SettingsPalette.Blue
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SettingsPalette.CardSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("pick_service_account_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = if (serviceAccount != null) SettingsPalette.Green else SettingsPalette.Blue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (serviceAccount != null) {
                        if (isBn) "অন্য Service Account .json বাছুন" else "Replace Service Account .json Key"
                    } else {
                        if (isBn) "Service Account .json কী নির্বাচন করুন" else "Select Service Account .json Key"
                    },
                    fontSize = adaptiveBodySize(12.5.sp, 14.sp),
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
            }
        }
    }
}

@Composable
internal fun AppSigningHelperCard(
    isBn: Boolean,
    autoExpanded: Boolean
) {
    val context = LocalContext.current
    val signingInfo = remember(context) { AppSignatureHelper.getAppSigningInfo(context) }
    var expanded by remember(autoExpanded) { mutableStateOf(autoExpanded) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SettingsPalette.CardSurface,
        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .testTag("toggle_sha1_helper_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = null,
                        tint = SettingsPalette.AmberText,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "ত্রুটি [28444] সমাধান: Package ও SHA-1 কপি করুন"
                        } else {
                            "Fix [28444]: Copy Package Name & SHA-1"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = SettingsPalette.TextSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isBn) {
                            "যদি Google সাইন-ইন ব্যবহার করতে চান, পুরোনো Firebase Console → Project Settings → Your apps-এ নিচের Package Name ও SHA-1 যোগ করুন:"
                        } else {
                            "If you prefer Google Sign-In instead of Service Account Key, add this app's Package Name and SHA-1 to your old Firebase Console → Project Settings → Your apps:"
                        },
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = SettingsPalette.TextSecondary
                    )

                    CopyableSigningRow(
                        label = if (isBn) "প্যাকেজ নেম (Package Name)" else "Package Name",
                        value = signingInfo.packageName,
                        tag = "transfer_copy_package_button",
                        onCopy = {
                            AppSignatureHelper.copyToClipboard(
                                context = context,
                                label = "Package Name",
                                value = signingInfo.packageName,
                                toastMessage = if (isBn) "Package Name কপি হয়েছে" else "Package Name copied"
                            )
                        }
                    )

                    CopyableSigningRow(
                        label = "SHA-1",
                        value = signingInfo.sha1,
                        tag = "transfer_copy_sha1_button",
                        onCopy = {
                            AppSignatureHelper.copyToClipboard(
                                context = context,
                                label = "SHA-1 Fingerprint",
                                value = signingInfo.sha1,
                                toastMessage = if (isBn) "SHA-1 কপি হয়েছে" else "SHA-1 copied"
                            )
                        }
                    )

                    CopyableSigningRow(
                        label = "SHA-256",
                        value = signingInfo.sha256,
                        tag = "transfer_copy_sha256_button",
                        onCopy = {
                            AppSignatureHelper.copyToClipboard(
                                context = context,
                                label = "SHA-256 Fingerprint",
                                value = signingInfo.sha256,
                                toastMessage = if (isBn) "SHA-256 কপি হয়েছে" else "SHA-256 copied"
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CopyableSigningRow(
    label: String,
    value: String,
    tag: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SettingsPalette.SubtleSurface,
        border = BorderStroke(1.dp, SettingsPalette.CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextSecondary
                )
                Text(
                    text = value,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = SettingsPalette.TextPrimary
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier
                    .size(48.dp)
                    .testTag(tag)
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy $label",
                    tint = SettingsPalette.NavyIcon,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
