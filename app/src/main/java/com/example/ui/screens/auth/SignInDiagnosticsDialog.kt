package com.example.ui.screens.auth

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.auth.DiagnosticReport
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.appColors
import com.example.ui.theme.TABLET_DIALOG_MAX_WIDTH
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.isTabletWidth
import com.example.util.AppSignatureHelper
import com.google.firebase.FirebaseApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SignInDiagnosticsDialog(
    diagnostic: DiagnosticReport?,
    isFirebaseInit: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageState.currentLanguage == AppLanguage.BN

    val (realProjectId, realAppId) = remember(isFirebaseInit) {
        try {
            if (isFirebaseInit && FirebaseApp.getApps(context).isNotEmpty()) {
                val opts = FirebaseApp.getInstance().options
                Pair(
                    opts.projectId?.ifBlank { "N/A" } ?: "N/A",
                    opts.applicationId.ifBlank { "N/A" }
                )
            } else {
                Pair("Not Initialized", "Not Initialized")
            }
        } catch (e: Exception) {
            Pair("Unavailable", "Unavailable")
        }
    }

    val (sha1, sha256) = remember {
        AppSignatureHelper.getAppSignatures(context)
    }

    val oauthClientId = remember {
        try {
            context.getString(com.example.R.string.default_web_client_id).ifBlank { "Not Configured" }
        } catch (_: Exception) {
            "Not Configured"
        }
    }

    val databaseId = remember {
        com.example.data.firestore.FirestoreProvider.resolveDatabaseId(context)
    }

    var appCheckDiag by remember { mutableStateOf<com.example.util.AppCheckDiagnosticsResult?>(null) }
    var tokenClaims by remember { mutableStateOf<com.example.data.auth.AuthManager.AuthTokenClaims?>(null) }

    LaunchedEffect(isFirebaseInit) {
        if (isFirebaseInit) {
            appCheckDiag = runCatching { com.example.util.probeAppCheckDiagnostics(context) }.getOrNull()
            tokenClaims = runCatching {
                com.example.data.auth.AuthManager.getInstance(context).inspectCurrentTokenClaims(forceRefresh = false)
            }.getOrNull()
        }
    }

    val timeStr = diagnostic?.timestamp?.let {
        SimpleDateFormat("HH:mm:ss dd-MMM-yyyy", Locale.getDefault()).format(Date(it))
    } ?: "N/A"

    val fullReportText = buildString {
        appendLine("=== KMVS AUTH & CLOUD DIAGNOSTICS ===")
        appendLine("Package: ${context.packageName}")
        appendLine("Firebase Project Target: $realProjectId")
        appendLine("Firestore Database ID: $databaseId")
        appendLine("Firebase App ID: $realAppId")
        appendLine("OAuth Web Client ID: $oauthClientId")
        appendLine("FirebaseApp Initialized: $isFirebaseInit")
        tokenClaims?.let { claims ->
            if (claims.email.isNotBlank() || claims.uid.isNotBlank()) {
                appendLine("Auth Email: ${claims.email}")
                appendLine("Auth UID: ${claims.uid}")
                appendLine("Email Verified Claim: ${claims.emailVerified}")
                appendLine("Sign-In Provider: ${claims.signInProvider}")
            }
        }
        appCheckDiag?.let { ac ->
            appendLine("Build Variant: ${ac.buildVariant}")
            appendLine("App Check Provider: ${ac.providerName}")
            appendLine("App Check Status: ${ac.statusSummary}")
            if (!ac.localDebugToken.isNullOrBlank()) {
                appendLine("Local App Check Debug Token: ${ac.localDebugToken}")
            }
        }
        appendLine("App Signing SHA-1: $sha1")
        appendLine("App Signing SHA-256: $sha256")
        appendLine("Timestamp: $timeStr")
        appendLine("Issue: ${diagnostic?.title ?: "No recent errors recorded"}")
        appendLine("Message: ${diagnostic?.message ?: "Everything running normally"}")
        if (!diagnostic?.details.isNullOrEmpty()) {
            appendLine("\n--- Stack Trace / Details ---")
            appendLine(diagnostic?.details)
        }
    }

    val tabletWidth = isTabletWidth()

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (tabletWidth) Modifier.widthIn(max = TABLET_DIALOG_MAX_WIDTH) else Modifier)
                .padding(4.dp)
                .clip(RoundedCornerShape(20.dp))
                .testTag("diagnostics_dialog"),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.BugReport,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isBn) "সাইন-ইন ডায়াগনস্টিক" else "Sign-in Diagnostics",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = if (tabletWidth) Modifier.size(TABLET_MIN_TOUCH_TARGET) else Modifier
                    ) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Environment metadata box
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        DiagRow(
                            label = if (isBn) "প্রজেক্ট আইডি" else "Firebase Project",
                            value = realProjectId
                        )
                        DiagRow(
                            label = if (isBn) "অ্যাপ আইডি" else "Firebase App ID",
                            value = realAppId
                        )
                        DiagRow(
                            label = if (isBn) "ডাটাবেজ আইডি" else "Firestore Database",
                            value = com.example.data.firestore.FirestoreProvider.formatDatabaseBadgeLabel(databaseId, isBn)
                        )
                        DiagRow(
                            label = if (isBn) "প্যাকেজ নেম" else "Package Name",
                            value = context.packageName
                        )
                        DiagRow(
                            label = if (isBn) "OAuth ক্লায়েন্ট আইডি" else "OAuth Client ID",
                            value = if (oauthClientId.length > 28) oauthClientId.take(18) + "..." + oauthClientId.takeLast(12) else oauthClientId
                        )
                        DiagRow(
                            label = if (isBn) "ফায়ারবেস স্ট্যাটাস" else "Firebase Status",
                            value = if (isFirebaseInit) "Active (Configured)" else "Missing google-services.json"
                        )
                        appCheckDiag?.let { ac ->
                            DiagRow(
                                label = "App Check (${ac.buildVariant})",
                                value = if (ac.isTokenValid) "OK" else ac.statusSummary.take(36)
                            )
                        }
                        DiagRow(
                            label = if (isBn) "সময়" else "Timestamp",
                            value = timeStr
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Signing certificate fingerprints box
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (isBn) "সার্টিফিকেট ফিঙ্গারপ্রিন্ট (PackageManager)" else "Signing Certificate (PackageManager)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        FingerprintRow(
                            label = "SHA-1",
                            value = sha1,
                            testTag = "copy_sha1_button",
                            onCopy = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("SHA-1 Fingerprint", sha1))
                                Toast.makeText(context, if (isBn) "SHA-1 কপি করা হয়েছে" else "SHA-1 copied", Toast.LENGTH_SHORT).show()
                            }
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        FingerprintRow(
                            label = "SHA-256",
                            value = sha256,
                            testTag = "copy_sha256_button",
                            onCopy = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("SHA-256 Fingerprint", sha256))
                                Toast.makeText(context, if (isBn) "SHA-256 কপি করা হয়েছে" else "SHA-256 copied", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Error title and message
                Text(
                    text = diagnostic?.title ?: if (isBn) "সিস্টেম রেডি" else "System Ready",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (diagnostic != null) MaterialTheme.colorScheme.error else MaterialTheme.appColors.successGreen
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = diagnostic?.message ?: if (isBn) "কোনো ত্রুটি পাওয়া যায়নি।" else "No errors encountered yet.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!diagnostic?.details.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isBn) "বিস্তারিত / স্ট্যাক ট্রেস:" else "Raw Exception / Stack Details:",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .padding(8.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = diagnostic.details,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Diagnostic guidance
                if (diagnostic?.message?.contains("16") == true || diagnostic?.message?.contains("reauth") == true) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) {
                                    "Google Play Services ত্রুটি [16]: এই বিল্ডের SHA-1/SHA-256 ফিঙ্গারপ্রিন্ট ফায়ারবেস কনসোলে যোগ করে আবার Google Sign-In চেষ্টা করুন।"
                                } else {
                                    "Google Sign-In [16]: Register this build's SHA-1 & SHA-256 fingerprint in Firebase Console, then retry Sign in with Google."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("KMVS Diagnostics", fullReportText)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, if (isBn) "কপি করা হয়েছে" else "Diagnostics copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                    ) {
                        Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "কপি" else "Copy", fontSize = adaptiveBodySize(12.sp))
                    }

                    Button(
                        onClick = {
                            onDismiss()
                            onRetry()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                    ) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "পুনরায় চেষ্টা" else "Retry", fontSize = adaptiveBodySize(12.sp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun FingerprintRow(
    label: String,
    value: String,
    testTag: String,
    onCopy: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(
                onClick = onCopy,
                modifier = Modifier
                    .size(28.dp)
                    .testTag(testTag)
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy $label",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = value,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}
