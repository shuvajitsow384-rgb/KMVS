package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.auth.AuthUser
import com.example.data.model.PaymentClaim
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.BrandGreen
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import java.text.SimpleDateFormat
import java.util.*

enum class ClaimStatusFilter {
    ALL, PENDING, CONFIRMED, REJECTED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentClaimsDialog(
    claims: List<PaymentClaim>,
    currentUser: AuthUser?,
    onDismiss: () -> Unit,
    onApproveClaim: (PaymentClaim, String) -> Unit, // claim, confirmedBy
    onRejectClaim: (PaymentClaim, String, String) -> Unit // claim, reason, rejectedBy
) {
    val isBn = LanguageState.currentLanguage == AppLanguage.BN
    var selectedFilter by remember { mutableStateOf(ClaimStatusFilter.PENDING) }

    var selectedClaimForReject by remember { mutableStateOf<PaymentClaim?>(null) }
    var selectedClaimForApprove by remember { mutableStateOf<PaymentClaim?>(null) }
    var zoomedScreenshot by remember { mutableStateOf<PaymentClaim?>(null) }

    val filteredClaims = remember(claims, selectedFilter) {
        when (selectedFilter) {
            ClaimStatusFilter.ALL -> claims
            ClaimStatusFilter.PENDING -> claims.filter { it.status.uppercase() == "PENDING" }
            ClaimStatusFilter.CONFIRMED -> claims.filter { it.status.uppercase() == "CONFIRMED" }
            ClaimStatusFilter.REJECTED -> claims.filter { it.status.uppercase() == "REJECTED" }
        }
    }

    val pendingCount = remember(claims) {
        claims.count { it.status.uppercase() == "PENDING" }
    }

    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(wasFullScreenOnPhone = true)
                    .then(if (tabletWidth) Modifier.clip(RoundedCornerShape(24.dp)) else Modifier),
                shape = if (tabletWidth) RoundedCornerShape(24.dp) else androidx.compose.ui.graphics.RectangleShape,
                tonalElevation = if (tabletWidth) 8.dp else 0.dp
            ) {
                Scaffold(
                    topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (isBn) "অনলাইন পেমেন্ট দাবি (Payment Claims)" else "Online Payment Claims",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = if (isBn) "$pendingCount টি দাবি পর্যালোচনার অপেক্ষায়" else "$pendingCount pending approval",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = BrandGreen)
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // Filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFilter == ClaimStatusFilter.PENDING,
                        onClick = { selectedFilter = ClaimStatusFilter.PENDING },
                        label = { Text(if (isBn) "পেন্ডিং ($pendingCount)" else "Pending ($pendingCount)") },
                        modifier = Modifier.testTag("filter_claims_pending")
                    )
                    FilterChip(
                        selected = selectedFilter == ClaimStatusFilter.CONFIRMED,
                        onClick = { selectedFilter = ClaimStatusFilter.CONFIRMED },
                        label = { Text(if (isBn) "অনুমোদিত" else "Confirmed") }
                    )
                    FilterChip(
                        selected = selectedFilter == ClaimStatusFilter.REJECTED,
                        onClick = { selectedFilter = ClaimStatusFilter.REJECTED },
                        label = { Text(if (isBn) "প্রত্যাখ্যাত" else "Rejected") }
                    )
                    FilterChip(
                        selected = selectedFilter == ClaimStatusFilter.ALL,
                        onClick = { selectedFilter = ClaimStatusFilter.ALL },
                        label = { Text(if (isBn) "সব (${claims.size})" else "All (${claims.size})") }
                    )
                }

                if (filteredClaims.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Outlined.ReceiptLong,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (isBn) "কোনো পেমেন্ট দাবি পাওয়া যায়নি" else "No payment claims found",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isBn) "গ্রাহকরা ওয়েব লিঙ্ক থেকে পেমেন্ট স্লিপ পাঠালে এখানে দেখাবে।" else "Incoming customer UPI payment slips from web links will show here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredClaims, key = { it.id }) { claim ->
                            PaymentClaimCard(
                                claim = claim,
                                isBn = isBn,
                                dateFormat = dateFormat,
                                onZoomScreenshot = { zoomedScreenshot = claim },
                                onApprove = { selectedClaimForApprove = claim },
                                onReject = { selectedClaimForReject = claim }
                            )
                        }
                    }
                }
            }
        }
            }
        }
    }

    // Approve Confirmation Dialog
    if (selectedClaimForApprove != null) {
        val claim = selectedClaimForApprove!!
        AlertDialog(
            onDismissRequest = { selectedClaimForApprove = null },
            title = {
                Text(if (isBn) "পেমেন্ট অনুমোদন করবেন?" else "Approve Payment Claim?")
            },
            text = {
                Text(
                    if (isBn) {
                        "${claim.customerName}-এর ₹${claim.claimedAmount} টাকার পেমেন্ট নিশ্চিত করা হবে। এই পরিমাণ টাকা তার বাকি থেকে বাদ যাবে এবং খাতায় জমা ক্রেডিট এন্ট্রি তৈরি হবে।"
                    } else {
                        "Confirming payment of Rs. ${claim.claimedAmount} for ${claim.customerName}. This will reduce their outstanding Khata balance and create a CREDIT ledger entry."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val confirmer = currentUser?.displayName?.ifBlank { currentUser.email } ?: "Owner"
                        onApproveClaim(claim, confirmer)
                        selectedClaimForApprove = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandGreen,
                        contentColor = Color.White
                    )
                ) {
                    Text(if (isBn) "হ্যাঁ, অনুমোদন করুন" else "Confirm & Approve")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { selectedClaimForApprove = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Reject Dialog with Reason
    if (selectedClaimForReject != null) {
        val claim = selectedClaimForReject!!
        var rejectionReason by remember { mutableStateOf("") }
        var reasonError by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { selectedClaimForReject = null },
            title = {
                Text(if (isBn) "পেমেন্ট দাবি প্রত্যাখ্যান" else "Reject Payment Claim")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isBn) {
                            "${claim.customerName}-এর ₹${claim.claimedAmount} টাকার দাবি প্রত্যাখ্যানের কারণ লিখুন:"
                        } else {
                            "Enter the reason for rejecting ${claim.customerName}'s Rs. ${claim.claimedAmount} claim:"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )

                    OutlinedTextField(
                        value = rejectionReason,
                        onValueChange = {
                            rejectionReason = it
                            reasonError = false
                        },
                        label = { Text(if (isBn) "প্রত্যাখ্যানের কারণ *" else "Rejection Reason *") },
                        placeholder = { Text(if (isBn) "যেমন: অ্যাকাউন্টে টাকা ঢোকেনি / ভুল স্ক্রিনশট" else "e.g., UTR not received in bank / wrong screenshot") },
                        isError = reasonError,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("UTR Not Received", "Duplicate Claim", "Invalid Screenshot").forEach { preset ->
                            SuggestionChip(
                                onClick = { rejectionReason = preset },
                                label = { Text(preset, fontSize = 10.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (rejectionReason.isBlank()) {
                            reasonError = true
                            return@Button
                        }
                        val rejecter = currentUser?.displayName?.ifBlank { currentUser.email } ?: "Owner"
                        onRejectClaim(claim, rejectionReason, rejecter)
                        selectedClaimForReject = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White
                    )
                ) {
                    Text(if (isBn) "প্রত্যাখ্যান করুন" else "Reject Claim")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { selectedClaimForReject = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Full-screen Screenshot Zoom Dialog
    if (zoomedScreenshot != null) {
        val claim = zoomedScreenshot!!
        Dialog(onDismissRequest = { zoomedScreenshot = null }) {
            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "পেমেন্ট স্ক্রিনশট প্রমাণ" else "Payment Proof Screenshot",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        IconButton(onClick = { zoomedScreenshot = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (claim.screenshotData.isNotBlank()) {
                        val bitmap = remember(claim.screenshotData) {
                            try {
                                val cleanData = claim.screenshotData.substringAfter("base64,")
                                val decoded = Base64.decode(cleanData, Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(decoded, 0, decoded.size)
                            } catch (e: Exception) {
                                null
                            }
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Payment Screenshot",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 400.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Text(if (isBn) "স্ক্রিনশট লোড করা যায়নি" else "Unable to render screenshot image")
                        }
                    } else if (claim.screenshotUrl.isNotBlank()) {
                        AsyncImage(
                            model = claim.screenshotUrl,
                            contentDescription = "Payment Screenshot",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 400.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "${claim.customerName} • ₹${claim.claimedAmount}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
fun PaymentClaimCard(
    claim: PaymentClaim,
    isBn: Boolean,
    dateFormat: SimpleDateFormat,
    onZoomScreenshot: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    val status = claim.status.uppercase()
    val isPending = status == "PENDING"
    val isConfirmed = status == "CONFIRMED"

    val appColors = MaterialTheme.appColors
    val statusColor = when (status) {
        "CONFIRMED" -> appColors.successGreen
        "REJECTED" -> appColors.dangerAccent
        else -> appColors.warningAccent
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header Row: Customer & Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.AccountBalance,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = claim.customerName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = claim.customerPhone.ifBlank { "Online Khata User" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = statusColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = when (status) {
                            "CONFIRMED" -> if (isBn) "অনুমোদিত" else "CONFIRMED"
                            "REJECTED" -> if (isBn) "প্রত্যাখ্যাত" else "REJECTED"
                            else -> if (isBn) "পেন্ডিং" else "PENDING"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            // Claim Details
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isBn) "দাবিকৃত পেমেন্ট:" else "Claimed Amount:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "₹${claim.claimedAmount}",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = appColors.successGreen
                        )
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (isBn) "দাবির সময় বাকি ছিল:" else "Due Balance at Claim:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "₹${claim.dueBalanceAtClaim}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            if (claim.note.isNotBlank()) {
                Text(
                    text = "${if (isBn) "বিবরণ / UTR:" else "Note / UTR:"} ${claim.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Screenshot Thumbnail if present
            if (claim.screenshotData.isNotBlank() || claim.screenshotUrl.isNotBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onZoomScreenshot() },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "পেমেন্ট স্ক্রিনশট দেখুন (ক্লিক করুন)" else "View Payment Screenshot (Click to zoom)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Rejection reason or Confirmation info
            if (isConfirmed && claim.confirmedBy.isNotBlank()) {
                Text(
                    text = "${if (isBn) "অনুমোদন করেছেন:" else "Confirmed by:"} ${claim.confirmedBy}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = appColors.successGreen
                )
            } else if (status == "REJECTED" && claim.rejectionReason.isNotBlank()) {
                Text(
                    text = "${if (isBn) "প্রত্যাখ্যানের কারণ:" else "Rejection reason:"} ${claim.rejectionReason}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = appColors.dangerAccent
                )
            }

            Text(
                text = dateFormat.format(Date(claim.timestamp)),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )

            // Action Buttons for Pending Claims
            if (isPending) {
                val tabletWidth = isTabletWidth()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onReject,
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isBn) "প্রত্যাখ্যান" else "Reject", fontSize = adaptiveBodySize(14.sp))
                    }

                    Button(
                        onClick = onApprove,
                        modifier = Modifier
                            .weight(1f)
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandGreen,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isBn) "অনুমোদন করুন" else "Approve", fontSize = adaptiveBodySize(14.sp))
                    }
                }
            }
        }
    }
}
