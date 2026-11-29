package com.example.ui.screens.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthUser
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.theme.appColors
import com.example.ui.theme.TABLET_DIALOG_MAX_WIDTH
import com.example.ui.theme.adaptiveCenteredPage
import kotlinx.coroutines.launch

@Composable
fun UnrecognizedAccountScreen(
    user: AuthUser,
    onSignOut: () -> Unit,
    onViewDiagnostics: () -> Unit,
    onRefresh: (suspend () -> Unit)? = null,
    onRequestAccess: (suspend () -> Result<Unit>)? = null
) {
    val isBn = LanguageState.currentLanguage == AppLanguage.BN
    val scope = rememberCoroutineScope()
    var isChecking by remember { mutableStateOf(false) }
    var isRequesting by remember { mutableStateOf(false) }
    var requestSent by remember { mutableStateOf(false) }
    var requestError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .adaptiveCenteredPage(maxWidth = TABLET_DIALOG_MAX_WIDTH)
                .fillMaxWidth()
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // App Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.appColors.successGreen,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "KMVS - Smart Store POS & Khata",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Lock Icon Box
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Not authorized",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(42.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = if (isBn) "অনুমোদিত নয় (Not authorized)" else "Not authorized",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("not_authorized_title")
            )

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Text(
                    text = user.email.ifBlank { "No email associated" },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("not_authorized_email")
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Text(
                    text = if (isBn) {
                        "এই অ্যাকাউন্টটি KMVS স্টোর পিওএস ব্যবহারের জন্য অনুমোদিত নয়। নিচের বোতামে চাপ দিয়ে দোকানের মালিকের কাছে অ্যাক্সেসের অনুরোধ পাঠান, অথবা অন্য অ্যাকাউন্টে সাইন ইন করুন।"
                    } else {
                        "This account is not yet authorized to access KMVS. Send an access request to the store owner below, or sign out to switch accounts."
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }

            if (requestSent) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.appColors.successGreen.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isBn) {
                            "অ্যাক্সেস অনুরোধ পাঠানো হয়েছে! মালিক অনুমোদন করলে 'পুনরায় যাচাই করুন' চাপুন।"
                        } else {
                            "Access request sent! Once the store owner approves it in Requests, tap 'Check Authorization Again'."
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.appColors.successGreen,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (requestError != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = requestError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (onRequestAccess != null) {
                Button(
                    enabled = !isRequesting && !requestSent,
                    onClick = {
                        isRequesting = true
                        requestError = null
                        scope.launch {
                            val res = onRequestAccess()
                            isRequesting = false
                            if (res.isSuccess) {
                                requestSent = true
                            } else {
                                requestError = res.exceptionOrNull()?.message
                                    ?: if (isBn) "অনুরোধ পাঠানো যায়নি" else "Could not send request"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.successGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("request_store_access_button")
                ) {
                    if (isRequesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = when {
                            requestSent -> if (isBn) "অনুরোধ পাঠানো হয়েছে" else "Access Request Sent"
                            else -> if (isBn) "স্টোর অ্যাক্সেস অনুরোধ পাঠান" else "Request Store Access"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Button(
                onClick = onSignOut,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("unrecognized_sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "সাইন আউট করুন" else "Sign Out",
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (onRefresh != null) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    enabled = !isChecking,
                    onClick = {
                        isChecking = true
                        scope.launch {
                            try {
                                onRefresh()
                            } finally {
                                isChecking = false
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("not_authorized_recheck_button")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.appColors.successGreen
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isBn) "পুনরায় যাচাই করুন" else "Check Authorization Again")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onViewDiagnostics,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("not_authorized_diagnostics_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.BugReport,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isBn) "ডায়াগনস্টিক দেখুন" else "View Diagnostics")
            }
        }
    }
}

@Composable
fun PendingApprovalScreen(
    user: AuthUser,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
    onViewDiagnostics: () -> Unit,
    onRequestAccess: (suspend () -> Result<Unit>)? = null
) {
    UnrecognizedAccountScreen(
        user = user,
        onSignOut = onSignOut,
        onViewDiagnostics = onViewDiagnostics,
        onRefresh = { onRefresh() },
        onRequestAccess = onRequestAccess
    )
}
