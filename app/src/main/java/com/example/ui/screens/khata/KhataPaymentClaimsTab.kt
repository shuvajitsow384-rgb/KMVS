package com.example.ui.screens.khata

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthUser
import com.example.data.model.PaymentClaim
import com.example.ui.components.SafeBase64OrAsyncImage
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.util.KhataLinkHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KhataPaymentClaimsState(
    val dateFormat: SimpleDateFormat
) {
    var pendingClaims by mutableStateOf<List<PaymentClaim>>(emptyList())
    var historyClaims by mutableStateOf<List<PaymentClaim>>(emptyList())
    var totalPendingAmount by mutableStateOf(0.0)
    var historyExpanded by mutableStateOf(false)
    var selectedClaimForApprove by mutableStateOf<PaymentClaim?>(null)
    var selectedClaimForReject by mutableStateOf<PaymentClaim?>(null)
    var zoomedScreenshot by mutableStateOf<PaymentClaim?>(null)
}

@Composable
fun rememberKhataPaymentClaimsState(claims: List<PaymentClaim>): KhataPaymentClaimsState {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val pendingClaims = remember(claims) {
        claims.filter { KhataLinkHelper.isClaimPending(it.status) }
            .sortedByDescending { it.timestamp }
    }
    val historyClaims = remember(claims) {
        claims.filter { !KhataLinkHelper.isClaimPending(it.status) }
            .sortedByDescending { maxOf(it.confirmedAt, it.rejectedAt, it.timestamp) }
    }
    val totalPendingAmount = remember(pendingClaims) {
        pendingClaims.sumOf { it.claimedAmount }
    }
    val state = remember(dateFormat) { KhataPaymentClaimsState(dateFormat) }
    state.pendingClaims = pendingClaims
    state.historyClaims = historyClaims
    state.totalPendingAmount = totalPendingAmount
    return state
}

@Composable
fun KhataPaymentClaimsTab(
    claims: List<PaymentClaim>,
    currentUser: AuthUser?,
    isTablet: Boolean,
    onApproveClaim: (PaymentClaim, String) -> Unit,
    onRejectClaim: (PaymentClaim, String, String) -> Unit
) {
    val isBn = LanguageManager.isBengali
    val state = rememberKhataPaymentClaimsState(claims)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.appColors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("khata_payment_claims_list"),
            contentPadding = PaddingValues(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            khataPaymentClaimsItems(
                state = state,
                isBn = isBn,
                isTablet = isTablet
            )
        }
    }

    KhataPaymentClaimsDialogs(
        state = state,
        currentUser = currentUser,
        isBn = isBn,
        onApproveClaim = onApproveClaim,
        onRejectClaim = onRejectClaim
    )
}

fun LazyListScope.khataPaymentClaimsItems(
    state: KhataPaymentClaimsState,
    isBn: Boolean,
    isTablet: Boolean
) {
    val pendingClaims = state.pendingClaims
    val historyClaims = state.historyClaims
    val totalPendingAmount = state.totalPendingAmount
    val dateFormat = state.dateFormat
    val tabletContentModifier = if (isTablet) Modifier.widthIn(max = 900.dp).fillMaxWidth() else Modifier.fillMaxWidth()

    // 1. Self-Reported UPI Claims Header Card
    item(key = "claims_header_card") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(modifier = tabletContentModifier) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("self_reported_upi_claims_card"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.appColors.lightGoldTint,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.AccountBalance,
                                            contentDescription = null,
                                            tint = MaterialTheme.appColors.accentGold,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Self-Reported UPI Claims",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.textPrimary
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "গ্রাহকদের পাঠানো UPI পেমেন্ট স্লিপ যাচাই করে অনুমোদন করুন"
                                        } else {
                                            "Verify customer-submitted UPI slips before adjusting Khata due"
                                        },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.appColors.textSecondary
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (pendingClaims.isNotEmpty()) MaterialTheme.appColors.lightGoldTint else MaterialTheme.appColors.lightGreenTint
                            ) {
                                Text(
                                    text = "${pendingClaims.size} Pending",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pendingClaims.isNotEmpty()) MaterialTheme.appColors.warningAccent else MaterialTheme.appColors.successGreen,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.appColors.cardBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Pending Verification Total",
                                fontSize = 12.sp,
                                color = MaterialTheme.appColors.textSecondary
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", totalPendingAmount)}",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.navyPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    // 2. Pending List or Empty State
    if (pendingClaims.isEmpty()) {
        item(key = "claims_empty_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = tabletContentModifier) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("no_pending_payment_claims"),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.textMuted,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No Pending Payment Claims",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isBn) {
                                    "গ্রাহকরা খাতা লিংক থেকে পেমেন্ট স্লিপ পাঠালে এখানে দেখাবে।"
                                } else {
                                    "Incoming customer UPI payment proofs from their Khata link will appear here."
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.appColors.textSecondary
                            )
                        }
                    }
                }
            }
        }
    } else {
        items(pendingClaims, key = { "claim_${it.id}" }) { claim ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = tabletContentModifier) {
                    InlinePaymentClaimCard(
                        claim = claim,
                        isBn = isBn,
                        isTablet = isTablet,
                        dateFormat = dateFormat,
                        onZoomScreenshot = { state.zoomedScreenshot = claim },
                        onConfirm = { state.selectedClaimForApprove = claim },
                        onReject = { state.selectedClaimForReject = claim }
                    )
                }
            }
        }
    }

    // 3. Expandable Claims History & Audit (n)
    item(key = "claims_history_audit") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(modifier = tabletContentModifier) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("claims_history_audit_header"),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { state.historyExpanded = !state.historyExpanded }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.navyPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Claims History & Audit (${historyClaims.size})",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.textPrimary
                                )
                            }
                            Icon(
                                imageVector = if (state.historyExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (state.historyExpanded) "Collapse" else "Expand",
                                tint = MaterialTheme.appColors.textSecondary
                            )
                        }

                        AnimatedVisibility(visible = state.historyExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HorizontalDivider(color = MaterialTheme.appColors.cardBorder)
                                if (historyClaims.isEmpty()) {
                                    Text(
                                        text = if (isBn) "এখনো কোনো দাবি যাচাই করা হয়নি" else "No confirmed or rejected claims in audit history yet.",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.appColors.textSecondary,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                } else {
                                    historyClaims.forEach { claim ->
                                        InlinePaymentClaimCard(
                                            claim = claim,
                                            isBn = isBn,
                                            isTablet = isTablet,
                                            dateFormat = dateFormat,
                                            onZoomScreenshot = { state.zoomedScreenshot = claim },
                                            onConfirm = {},
                                            onReject = {}
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KhataPaymentClaimsDialogs(
    state: KhataPaymentClaimsState,
    currentUser: AuthUser?,
    isBn: Boolean,
    onApproveClaim: (PaymentClaim, String) -> Unit,
    onRejectClaim: (PaymentClaim, String, String) -> Unit
) {
    // Confirm Claim AlertDialog
    if (state.selectedClaimForApprove != null) {
        val claim = state.selectedClaimForApprove!!
        AlertDialog(
            onDismissRequest = { state.selectedClaimForApprove = null },
            title = {
                Text(if (isBn) "পেমেন্ট অনুমোদন করবেন?" else "Confirm Payment Claim?")
            },
            text = {
                Text(
                    if (isBn) {
                        "${claim.customerName}-এর ₹${String.format(Locale.US, "%.2f", claim.claimedAmount)} টাকার পেমেন্ট নিশ্চিত করা হবে।"
                    } else {
                        "Confirming payment of ₹${String.format(Locale.US, "%.2f", claim.claimedAmount)} for ${claim.customerName}. This will reduce their Khata due balance and record a payment entry."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val confirmer = currentUser?.displayName?.ifBlank { currentUser.email } ?: "Owner"
                        onApproveClaim(claim, confirmer)
                        state.selectedClaimForApprove = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D), contentColor = Color.White)
                ) {
                    Text(if (isBn) "হ্যাঁ, নিশ্চিত করুন" else "Confirm")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { state.selectedClaimForApprove = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Reject Claim AlertDialog (reason is optional)
    if (state.selectedClaimForReject != null) {
        val claim = state.selectedClaimForReject!!
        var rejectionReason by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { state.selectedClaimForReject = null },
            title = {
                Text(if (isBn) "পেমেন্ট দাবি প্রত্যাখ্যান" else "Reject Payment Claim")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isBn) {
                            "${claim.customerName}-এর ₹${String.format(Locale.US, "%.2f", claim.claimedAmount)} টাকার দাবি প্রত্যাখ্যান করতে চান? (কারণ ঐচ্ছিক)"
                        } else {
                            "Reject ${claim.customerName}'s ₹${String.format(Locale.US, "%.2f", claim.claimedAmount)} payment claim? You may add an optional reason:"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )

                    OutlinedTextField(
                        value = rejectionReason,
                        onValueChange = { rejectionReason = it },
                        label = { Text(if (isBn) "প্রত্যাখ্যানের কারণ (ঐচ্ছিক)" else "Rejection Reason (optional)") },
                        placeholder = { Text(if (isBn) "যেমন: টাকা ঢোকেনি / ভুল স্ক্রিনশট" else "e.g., UTR not received / wrong screenshot") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reject_claim_reason_input")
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
                        val rejecter = currentUser?.displayName?.ifBlank { currentUser.email } ?: "Owner"
                        onRejectClaim(claim, rejectionReason.trim(), rejecter)
                        state.selectedClaimForReject = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_reject_claim_button")
                ) {
                    Text(if (isBn) "প্রত্যাখ্যান করুন" else "Reject")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { state.selectedClaimForReject = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Full-Screen Pinch-Zoomable Screenshot Viewer
    if (state.zoomedScreenshot != null) {
        val claim = state.zoomedScreenshot!!
        var scale by remember(claim.id) { mutableFloatStateOf(1f) }
        var offset by remember(claim.id) { mutableStateOf(Offset.Zero) }

        Dialog(
            onDismissRequest = { state.zoomedScreenshot = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.95f))
                    .testTag("fullscreen_claim_screenshot_viewer")
            ) {
                // Interactive Zoomable Image Surface
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(claim.id) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(claim.id) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                offset = if (newScale > 1.02f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val zoomModifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 72.dp)
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )

                    val screenshotModel = claim.screenshotData.ifBlank { claim.screenshotUrl }
                    if (screenshotModel.isNotBlank()) {
                        SafeBase64OrAsyncImage(
                            imageData = screenshotModel,
                            contentDescription = "Payment Screenshot Full Screen",
                            contentScale = ContentScale.Fit,
                            maxDimensionPx = 1080,
                            preferRgb565 = false,
                            modifier = zoomModifier,
                            fallbackContent = {
                                Text(
                                    text = if (isBn) "স্ক্রিনশট লোড করা যায়নি" else "Unable to render screenshot image",
                                    color = Color.White
                                )
                            }
                        )
                    }
                }

                // Top Overlay Header with Close & Reset Zoom
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "পেমেন্ট স্ক্রিনশট" else "Payment Proof Screenshot",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = "${claim.customerName} • ₹${String.format(Locale.US, "%.2f", claim.claimedAmount)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                    if (scale > 1.05f) {
                        IconButton(
                            onClick = {
                                scale = 1f
                                offset = Offset.Zero
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomOutMap,
                                contentDescription = "Reset Zoom",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(
                        onClick = { state.zoomedScreenshot = null },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_fullscreen_screenshot_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White
                        )
                    }
                }

                // Bottom Overlay Hint / Note
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 20.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = buildString {
                            if (claim.note.isNotBlank()) {
                                append("${claim.note}  •  ")
                            }
                            append(if (isBn) "জুম করতে পিঞ্চ বা ডাবল-ট্যাপ করুন" else "Pinch or double-tap to zoom")
                        },
                        fontSize = 11.sp,
                        color = Color(0xFFE2E8F0),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InlinePaymentClaimCard(
    claim: PaymentClaim,
    isBn: Boolean,
    isTablet: Boolean,
    dateFormat: SimpleDateFormat,
    onZoomScreenshot: () -> Unit,
    onConfirm: () -> Unit,
    onReject: () -> Unit
) {
    val isPending = KhataLinkHelper.isClaimPending(claim.status)
    val isApproved = KhataLinkHelper.isClaimApproved(claim.status)
    val isRejected = KhataLinkHelper.isClaimRejected(claim.status)

    val statusColor = when {
        isApproved -> MaterialTheme.appColors.successGreen
        isRejected -> MaterialTheme.appColors.dangerAccent
        else -> MaterialTheme.appColors.warningAccent
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.appColors.bottomBarSelectedPill,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = claim.customerName.take(2).uppercase(Locale.US).ifBlank { "CU" },
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.appColors.navyPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = claim.customerName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.textPrimary
                        )
                        Text(
                            text = claim.customerPhone.ifBlank { "Online Khata User" },
                            fontSize = 11.sp,
                            color = MaterialTheme.appColors.textSecondary
                        )
                    }
                }

                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = when {
                            isApproved -> if (isBn) "অনুমোদিত" else "APPROVED"
                            isRejected -> if (isBn) "প্রত্যাখ্যাত" else "REJECTED"
                            else -> if (isBn) "পেন্ডিং" else "PENDING"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.appColors.cardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (isBn) "দাবিকৃত পেমেন্ট:" else "Claimed Amount:",
                        fontSize = 11.sp,
                        color = MaterialTheme.appColors.textSecondary
                    )
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", claim.claimedAmount)}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.successGreen
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (isBn) "দাবির সময় বাকি:" else "Due Balance at Claim:",
                        fontSize = 11.sp,
                        color = MaterialTheme.appColors.textSecondary
                    )
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", claim.dueBalanceAtClaim)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.appColors.textPrimary
                    )
                }
            }

            if (claim.note.isNotBlank()) {
                Text(
                    text = "${if (isBn) "বিবরণ / UTR:" else "Note / UTR:"} ${claim.note}",
                    fontSize = 12.sp,
                    color = MaterialTheme.appColors.textPrimary
                )
            }

            if (claim.screenshotData.isNotBlank() || claim.screenshotUrl.isNotBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onZoomScreenshot() },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.appColors.bottomBarSelectedPill
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = MaterialTheme.appColors.navyPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isBn) "পেমেন্ট স্ক্রিনশট দেখুন" else "View Payment Screenshot (Tap to zoom)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.appColors.navyPrimary
                        )
                    }
                }
            }

            if (isApproved) {
                val auditTime = if (claim.confirmedAt > 0L) dateFormat.format(Date(claim.confirmedAt)) else ""
                Text(
                    text = buildString {
                        append(if (isBn) "অনুমোদন করেছেন: " else "Approved by: ")
                        append(claim.confirmedBy.ifBlank { "Owner" })
                        if (auditTime.isNotBlank()) append(" • $auditTime")
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.appColors.successGreen,
                    fontWeight = FontWeight.Medium
                )
            } else if (isRejected) {
                val auditTime = if (claim.rejectedAt > 0L) dateFormat.format(Date(claim.rejectedAt)) else ""
                Text(
                    text = buildString {
                        append(if (isBn) "প্রত্যাখ্যান: " else "Rejected")
                        if (claim.rejectedBy.isNotBlank()) append(" by ${claim.rejectedBy}")
                        if (claim.rejectionReason.isNotBlank()) append(" • Reason: ${claim.rejectionReason}")
                        if (auditTime.isNotBlank()) append(" • $auditTime")
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.appColors.dangerAccent,
                    fontWeight = FontWeight.Medium
                )
            }

            Text(
                text = "Submitted: ${dateFormat.format(Date(claim.timestamp))}",
                fontSize = 10.sp,
                color = MaterialTheme.appColors.textSecondary
            )

            if (isPending) {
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
                            .testTag("reject_claim_${claim.id}")
                            .then(if (isTablet) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.appColors.dangerAccent),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.appColors.dangerAccent)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "প্রত্যাখ্যান" else "Reject",
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = onConfirm,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("confirm_claim_${claim.id}")
                            .then(if (isTablet) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D), contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "নিশ্চিত করুন" else "Confirm",
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
