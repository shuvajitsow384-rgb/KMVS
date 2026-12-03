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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firestore.LegacyAuthAccount
import com.example.data.firestore.LegacyFirebaseConfig
import com.example.data.firestore.ServiceAccountSummary
import com.example.ui.theme.adaptiveBodySize
import com.example.util.TransferScopeSelection

@Composable
internal fun TransferSourceConnectStep(
    isBn: Boolean,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    legacyConfig: LegacyFirebaseConfig,
    signedInAccount: LegacyAuthAccount?,
    serviceAccount: ServiceAccountSummary?,
    fetchScope: TransferScopeSelection,
    onFetchScopeChange: (TransferScopeSelection) -> Unit,
    isReading: Boolean,
    readingStage: String,
    readingCount: Int,
    isSigningIn: Boolean,
    errorMessage: String?,
    showJsonFallbackHint: Boolean,
    isQuotaExhausted: Boolean,
    onConfigChange: (LegacyFirebaseConfig) -> Unit,
    onPickGoogleServicesJson: () -> Unit,
    onPickServiceAccountJson: () -> Unit,
    onClearServiceAccount: () -> Unit,
    onSignInOldProject: () -> Unit,
    onFetchFirebaseData: () -> Unit,
    onPickBackupJson: () -> Unit,
    onImportPastedText: (String) -> Unit
) {
    var showManualConfig by remember(legacyConfig.projectId, serviceAccount?.projectId) {
        mutableStateOf(!legacyConfig.isValidForConnect && serviceAccount == null)
    }
    val hasSigningMismatchError = !errorMessage.isNullOrBlank() && (
        errorMessage.contains("28444") ||
            errorMessage.contains("SHA-1", ignoreCase = true) ||
            errorMessage.contains("Developer console", ignoreCase = true)
        )
    val canFetchFirebase = (legacyConfig.isValidForConnect || serviceAccount != null) &&
        fetchScope.hasAnySelected &&
        !isReading &&
        !isSigningIn

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Segmented Source Tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SourceTabChip(
                selected = selectedTab == 0,
                label = if (isBn) "আগের ফায়ারবেস" else "Previous Firebase",
                icon = Icons.Default.CloudDownload,
                tag = "transfer_tab_firebase",
                enabled = !isReading && !isSigningIn,
                onClick = { onTabSelected(0) },
                modifier = Modifier.weight(1f)
            )
            SourceTabChip(
                selected = selectedTab == 1,
                label = if (isBn) "ব্যাকআপ / ফোন" else "Backup / Phone",
                icon = Icons.Default.Description,
                tag = "transfer_tab_json",
                enabled = !isReading && !isSigningIn,
                onClick = { onTabSelected(1) },
                modifier = Modifier.weight(1f)
            )
        }

        if (isQuotaExhausted && selectedTab == 0) {
            QuotaResetCountdownCard(
                isBn = isBn,
                projectId = serviceAccount?.projectId?.ifBlank { legacyConfig.projectId } ?: legacyConfig.projectId,
                canRetry = canFetchFirebase,
                onRetryFetch = onFetchFirebaseData,
                onSwitchToOfflineTab = { onTabSelected(1) }
            )
        } else if (!errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SettingsPalette.RedSoftBg,
                border = BorderStroke(1.dp, SettingsPalette.RedText.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = errorMessage,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SettingsPalette.RedText
                    )
                    if (showJsonFallbackHint && selectedTab == 0) {
                        OutlinedButton(
                            onClick = { onTabSelected(1) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, SettingsPalette.RedText.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("transfer_switch_to_json_button")
                        ) {
                            Text(
                                text = if (isBn) "ব্যাকআপ / ফোন ট্যাবে যান" else "Switch to Backup / Phone",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SettingsPalette.RedText
                            )
                        }
                    }
                }
            }
        }

        if (selectedTab == 0) {
            // Card 1: Optional google-services.json / Database ID config
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SettingsPalette.SubtleSurface,
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isBn) {
                            "১. আগের Amar Dukan অ্যাপের google-services.json বা প্রোজেক্ট তথ্য (ঐচ্ছিক যদি Service Account দেন)"
                        } else {
                            "1. Previous Amar Dukan google-services.json or Project Config"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )

                    OutlinedButton(
                        onClick = onPickGoogleServicesJson,
                        enabled = !isReading && !isSigningIn,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SettingsPalette.Navy.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("pick_google_services_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileOpen,
                            contentDescription = null,
                            tint = SettingsPalette.NavyIcon,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "google-services.json নির্বাচন করুন" else "Select google-services.json",
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.TextPrimary
                        )
                    }

                    if (legacyConfig.projectId.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SettingsPalette.GreenSoftBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isBn) {
                                    "সক্রিয় প্রোজেক্ট: ${legacyConfig.projectId} (DB: ${legacyConfig.databaseId.ifBlank { "(default)" }})"
                                } else {
                                    "Target Project: ${legacyConfig.projectId} (DB: ${legacyConfig.databaseId.ifBlank { "(default)" }})"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SettingsPalette.Green,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showManualConfig = !showManualConfig }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isBn) "ম্যানুয়াল প্রোজেক্ট কনফিগ" else "Manual Project Config",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.TextSecondary
                        )
                        Icon(
                            imageVector = if (showManualConfig) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showManualConfig) "Collapse config" else "Expand config",
                            tint = SettingsPalette.TextSecondary
                        )
                    }

                    AnimatedVisibility(visible = showManualConfig) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = legacyConfig.projectId,
                                onValueChange = { onConfigChange(legacyConfig.copy(projectId = it)) },
                                label = { Text("Firebase Project ID") },
                                placeholder = { Text("e.g. my-old-amar-dukan") },
                                singleLine = true,
                                enabled = !isReading,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = legacyConfig.apiKey,
                                onValueChange = { onConfigChange(legacyConfig.copy(apiKey = it)) },
                                label = { Text("Web API Key") },
                                placeholder = { Text("AIza...") },
                                singleLine = true,
                                enabled = !isReading,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = legacyConfig.applicationId,
                                onValueChange = { onConfigChange(legacyConfig.copy(applicationId = it)) },
                                label = { Text("Mobile SDK App ID") },
                                placeholder = { Text("1:123456:android:abc...") },
                                singleLine = true,
                                enabled = !isReading,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = legacyConfig.webClientId,
                                onValueChange = { onConfigChange(legacyConfig.copy(webClientId = it)) },
                                label = { Text("Web Client ID (OAuth Type 3)") },
                                placeholder = { Text("Paste Web Client ID from google-services.json") },
                                singleLine = true,
                                enabled = !isReading,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = legacyConfig.databaseId,
                                onValueChange = { onConfigChange(legacyConfig.copy(databaseId = it)) },
                                label = { Text("Firestore Database ID") },
                                placeholder = { Text("(default)") },
                                singleLine = true,
                                enabled = !isReading,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Card 2A: Recommended Service Account Key (bypasses [28444] & security rules)
            ServiceAccountKeyCard(
                isBn = isBn,
                serviceAccount = serviceAccount,
                enabled = !isReading && !isSigningIn,
                onPickServiceAccountJson = onPickServiceAccountJson,
                onClearServiceAccount = onClearServiceAccount
            )

            // Card 2B: Alternative Google Sign-In + 1-Tap SHA-1 / Package Name Helper
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SettingsPalette.SubtleSurface,
                border = BorderStroke(1.dp, SettingsPalette.CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isBn) {
                            "অথবা: Google সাইন-ইন (পুরোনো প্রোজেক্টে SHA-1 যোগ থাকলে)"
                        } else {
                            "Alternative: Google Sign-In (Old Project)"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SettingsPalette.TextPrimary
                    )

                    if (signedInAccount != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SettingsPalette.GreenSoftBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = null,
                                    tint = SettingsPalette.Green,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = signedInAccount.email.ifBlank { signedInAccount.displayName },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsPalette.Green
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onSignInOldProject,
                        enabled = legacyConfig.isValidForConnect && !isSigningIn && !isReading,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("legacy_sign_in_button")
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (signedInAccount != null) {
                                if (isBn) "অন্য Google অ্যাকাউন্ট ব্যবহার করুন" else "Switch Google Account (Old Project)"
                            } else {
                                if (isBn) "Google দিয়ে পুরোনো প্রোজেক্টে সাইন-ইন করুন" else "Sign in with Google (Old Project)"
                            },
                            fontSize = adaptiveBodySize(12.5.sp, 14.sp),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    AppSigningHelperCard(
                        isBn = isBn,
                        autoExpanded = hasSigningMismatchError
                    )
                }
            }

            PreFetchScopeCard(
                isBn = isBn,
                scopeSelection = fetchScope,
                enabled = !isReading && !isSigningIn,
                onScopeChange = onFetchScopeChange
            )

            if (isReading) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SettingsPalette.AmberBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = SettingsPalette.AmberText,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isBn) {
                                "ফায়ারবেস থেকে পড়া হচ্ছে: $readingStage ($readingCount টি রেকর্ড)..."
                            } else {
                                "Reading from Firebase: $readingStage ($readingCount records loaded)..."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SettingsPalette.AmberText
                        )
                    }
                }
            }

            Button(
                onClick = onFetchFirebaseData,
                enabled = canFetchFirebase,
                colors = ButtonDefaults.buttonColors(containerColor = SettingsPalette.Navy),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("legacy_fetch_data_button")
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "আগের স্টোরের ডেটা দেখুন" else "Fetch Store Data Preview",
                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            PhoneOfflineRecoveryTab(
                isBn = isBn,
                enabled = !isReading && !isSigningIn,
                onPickTransferFile = onPickBackupJson,
                onImportPastedText = onImportPastedText
            )
        }
    }
}

@Composable
private fun SourceTabChip(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) SettingsPalette.MaroonSoftBg else SettingsPalette.SubtleSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) SettingsPalette.Maroon else SettingsPalette.CardBorder
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) SettingsPalette.Maroon else SettingsPalette.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) SettingsPalette.Maroon else SettingsPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
