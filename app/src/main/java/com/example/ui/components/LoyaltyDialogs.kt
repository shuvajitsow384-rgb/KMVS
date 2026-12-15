package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Loyalty
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Customer
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.RewardCoupon
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillDiscountCalculator
import com.example.util.CouponValidationResult
import com.example.util.LoyaltyConfig
import com.example.util.LoyaltyCouponCalculator
import com.example.util.LoyaltyRedemptionPreview
import com.example.util.LoyaltyTier
import com.example.util.PosKhataBreakdownCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun LoyaltyTierBadge(
    tier: LoyaltyTier,
    points: Double? = null,
    isBn: Boolean,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val (bgColor, fgColor) = when (tier) {
        LoyaltyTier.GOLD -> appColors.lightGoldTint to appColors.warningAccent
        LoyaltyTier.SILVER -> appColors.infoTint to appColors.infoAccent
        LoyaltyTier.BRONZE -> appColors.subtleSurface to appColors.textSecondary
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        border = BorderStroke(1.dp, fgColor.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Stars,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(11.dp)
            )
            val tierText = tier.label(isBn)
            val label = if (points != null) {
                "$tierText • ${LoyaltyCouponCalculator.formatPoints(points, isBn)} ${if (isBn) "পয়েন্ট" else "pts"}"
            } else {
                tierText
            }
            Text(
                text = label,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun CustomerLoyaltyDialog(
    customer: Customer,
    transactions: List<LoyaltyTransaction>,
    loyaltyConfig: LoyaltyConfig,
    isBn: Boolean,
    onAdjustPoints: (pointsDelta: Double, note: String, onDone: (Result<Customer>) -> Unit) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    val tier = LoyaltyCouponCalculator.resolveTier(customer)
    val pointValueRs = LoyaltyCouponCalculator.pointsToRupees(customer.loyaltyPoints, loyaltyConfig)
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    val customerHistory = remember(transactions, customer.id) {
        transactions
            .filter { !it.isDeleted && it.customerId == customer.id }
            .sortedByDescending { it.datetime }
    }

    var deltaText by remember { mutableStateOf("") }
    var adjustNote by remember { mutableStateOf("") }
    var isDeductMode by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = if (isTablet) 760.dp else 700.dp)
                    .padding(vertical = 10.dp)
                    .testTag("customer_loyalty_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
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
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.lightGoldTint,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Loyalty,
                                        contentDescription = null,
                                        tint = appColors.warningAccent
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = customer.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                LoyaltyTierBadge(tier = tier, points = null, isBn = isBn)
                            }
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    // Summary balance card + progress to next tier
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = if (isBn) "উপলব্ধ পয়েন্ট" else "Available Points",
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = "${LoyaltyCouponCalculator.formatPoints(customer.loyaltyPoints, isBn)} ${if (isBn) "পয়েন্ট" else "pts"}",
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (isBn) "রিডিম মূল্য" else "Redeem Value",
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = "≈ ₹${PosKhataBreakdownCalculator.formatAmount(pointValueRs)}",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.successGreen
                                    )
                                }
                            }

                            val nextTierTarget = when (tier) {
                                LoyaltyTier.BRONZE -> LoyaltyTier.SILVER.minLifetimePoints
                                LoyaltyTier.SILVER -> LoyaltyTier.GOLD.minLifetimePoints
                                LoyaltyTier.GOLD -> LoyaltyTier.GOLD.minLifetimePoints
                            }
                            val progress = if (tier == LoyaltyTier.GOLD) 1f else {
                                (customer.lifetimeLoyaltyPoints / nextTierTarget).toFloat().coerceIn(0f, 1f)
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Text(
                                text = when (tier) {
                                    LoyaltyTier.GOLD -> if (isBn) {
                                        "সর্বোচ্চ গোল্ড স্তর অর্জিত (${LoyaltyCouponCalculator.formatPoints(customer.lifetimeLoyaltyPoints, true)} মোট পয়েন্ট)"
                                    } else {
                                        "Top Gold Tier unlocked (${LoyaltyCouponCalculator.formatPoints(customer.lifetimeLoyaltyPoints, false)} lifetime pts)"
                                    }
                                    else -> {
                                        val nextLabel = if (tier == LoyaltyTier.BRONZE) {
                                            LoyaltyTier.SILVER.label(isBn)
                                        } else {
                                            LoyaltyTier.GOLD.label(isBn)
                                        }
                                        val rem = (nextTierTarget - customer.lifetimeLoyaltyPoints).coerceAtLeast(0.0)
                                        if (isBn) {
                                            "$nextLabel স্তরের জন্য আর ${LoyaltyCouponCalculator.formatPoints(rem, true)} পয়েন্ট বাকি"
                                        } else {
                                            "${LoyaltyCouponCalculator.formatPoints(rem, false)} more lifetime pts to $nextLabel"
                                        }
                                    }
                                },
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }

                    // Manual Bonus / Deduct Points Adjustment
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isBn) "বোনাস / পয়েন্ট সমন্বয়" else "Adjust Loyalty Points",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = appColors.textPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (!isDeductMode) appColors.lightGreenTint else appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, if (!isDeductMode) appColors.successGreen else appColors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { isDeductMode = false }
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                        Text(
                                            text = if (isBn) "+ বোনাস যোগ" else "+ Add Bonus",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (!isDeductMode) appColors.successGreen else appColors.textPrimary
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isDeductMode) appColors.lightRedTint else appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, if (isDeductMode) appColors.dangerAccent else appColors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { isDeductMode = true }
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                        Text(
                                            text = if (isBn) "- পয়েন্ট কমান" else "- Deduct Points",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDeductMode) appColors.dangerAccent else appColors.textPrimary
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = deltaText,
                                    onValueChange = { raw -> deltaText = raw.filter { it.isDigit() || it == '.' } },
                                    label = { Text(if (isBn) "পয়েন্ট" else "Points") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(0.42f)
                                )
                                OutlinedTextField(
                                    value = adjustNote,
                                    onValueChange = { adjustNote = it },
                                    label = { Text(if (isBn) "কারণ" else "Reason") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(0.58f)
                                )
                            }
                            Button(
                                onClick = {
                                    val amt = deltaText.toDoubleOrNull() ?: 0.0
                                    if (amt <= 0.0) {
                                        Toast.makeText(
                                            context,
                                            if (isBn) "সঠিক পয়েন্ট লিখুন" else "Enter valid points",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else if (!isSaving) {
                                        isSaving = true
                                        val signedDelta = if (isDeductMode) -amt else amt
                                        onAdjustPoints(signedDelta, adjustNote.trim()) { res ->
                                            isSaving = false
                                            res.onSuccess {
                                                deltaText = ""
                                                adjustNote = ""
                                                Toast.makeText(
                                                    context,
                                                    if (isBn) "পয়েন্ট আপডেট হয়েছে" else "Points updated",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: if (isBn) "ব্যর্থ হয়েছে" else "Failed",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    }
                                },
                                enabled = !isSaving,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("loyalty_adjust_save_btn")
                            ) {
                                Text(
                                    text = if (isBn) "পয়েন্ট সংরক্ষণ করুন" else "Apply Points Adjustment",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Transaction History
                    Text(
                        text = if (isBn) "পয়েন্ট ইতিহাস (${customerHistory.size})" else "Points History (${customerHistory.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = appColors.textPrimary
                    )

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 120.dp, max = 240.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 4.dp)
                    ) {
                        if (customerHistory.isEmpty()) {
                            item {
                                Text(
                                    text = if (isBn) "এখনো কোনো পয়েন্ট লেনদেন নেই" else "No loyalty transactions yet",
                                    fontSize = 12.5.sp,
                                    color = appColors.textSecondary,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                            }
                        } else {
                            items(customerHistory, key = { it.id }) { tx ->
                                val isPositive = tx.pointsDelta >= 0.0
                                val fg = if (isPositive) appColors.successGreen else appColors.dangerAccent
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.cardSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tx.note.ifBlank { tx.type },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.textPrimary
                                            )
                                            Text(
                                                text = dateFmt.format(Date(tx.datetime)),
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                        }
                                        Text(
                                            text = "${if (isPositive) "+" else "-"}${LoyaltyCouponCalculator.formatPoints(abs(tx.pointsDelta), isBn)} pts",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = fg
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onDismissRequest,
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun PosCouponAndLoyaltyDialog(
    eligibleBillAmount: Double,
    selectedCustomer: Customer?,
    coupons: List<RewardCoupon>,
    loyaltyConfig: LoyaltyConfig,
    appliedCouponCode: String,
    appliedCouponDiscount: Double,
    redeemedPoints: Double,
    loyaltyDiscountAmount: Double,
    isBn: Boolean,
    onApplyCoupon: (String, Double) -> CouponValidationResult,
    onClearCoupon: () -> Unit,
    onApplyLoyalty: (Double?, Double) -> LoyaltyRedemptionPreview,
    onClearLoyalty: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    var codeInput by remember(appliedCouponCode) { mutableStateOf(appliedCouponCode) }
    var couponError by remember { mutableStateOf<String?>(null) }

    val availableAfterCoupon = (eligibleBillAmount - appliedCouponDiscount).coerceAtLeast(0.0)
    val maxPreview = remember(selectedCustomer?.loyaltyPoints, availableAfterCoupon, loyaltyConfig) {
        LoyaltyCouponCalculator.calculateMaxRedeemablePoints(
            customerAvailablePoints = selectedCustomer?.loyaltyPoints ?: 0.0,
            payableAfterOtherDiscounts = availableAfterCoupon,
            config = loyaltyConfig,
            requestedPoints = null
        )
    }
    var pointsInput by remember(redeemedPoints) {
        mutableStateOf(
            if (redeemedPoints > 0.0) redeemedPoints.toLong().toString()
            else if (maxPreview.pointsToRedeem > 0.0) maxPreview.pointsToRedeem.toLong().toString()
            else ""
        )
    }

    val activeCoupons = remember(coupons) {
        coupons.filter { !it.isDeleted && it.isActive }.sortedByDescending { it.createdAt }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = if (isTablet) 740.dp else 680.dp)
                    .padding(vertical = 10.dp)
                    .testTag("pos_coupon_loyalty_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ConfirmationNumber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "কুপন ও লয়্যালটি পয়েন্ট" else "Coupons & Loyalty Points",
                                fontWeight = FontWeight.Bold,
                                fontSize = adaptiveBodySize(16.sp, 18.sp),
                                color = appColors.textPrimary
                            )
                        }
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    // Coupon Section
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isBn) "রিওয়ার্ড কুপন কোড" else "Promo / Reward Coupon",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = appColors.textPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = codeInput,
                                    onValueChange = {
                                        codeInput = it.uppercase(Locale.ROOT)
                                        couponError = null
                                    },
                                    label = { Text(if (isBn) "কুপন কোড" else "Coupon Code") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pos_coupon_code_input")
                                )
                                Button(
                                    onClick = {
                                        val res = onApplyCoupon(codeInput, eligibleBillAmount)
                                        if (!res.isValid) {
                                            couponError = if (isBn) res.errorBn else res.errorEn
                                        } else {
                                            couponError = null
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 50.dp)
                                        .testTag("pos_coupon_apply_btn")
                                ) {
                                    Text(if (isBn) "প্রয়োগ" else "Apply", fontWeight = FontWeight.Bold)
                                }
                            }

                            if (couponError != null) {
                                Text(
                                    text = couponError!!,
                                    fontSize = 12.sp,
                                    color = appColors.dangerAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            if (appliedCouponCode.isNotBlank() && appliedCouponDiscount > 0.005) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.lightGreenTint,
                                    border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = appColors.successGreen,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "$appliedCouponCode (-₹${PosKhataBreakdownCalculator.formatAmount(appliedCouponDiscount)})",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = appColors.successGreen
                                            )
                                        }
                                        TextButton(onClick = {
                                            onClearCoupon()
                                            codeInput = ""
                                        }) {
                                            Text(if (isBn) "সরান" else "Remove", color = appColors.dangerAccent)
                                        }
                                    }
                                }
                            }

                            if (activeCoupons.isNotEmpty()) {
                                Text(
                                    text = if (isBn) "সক্রিয় কুপন (ট্যাপ করে প্রয়োগ করুন):" else "Tap an active coupon:",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                                activeCoupons.take(6).forEach { coupon ->
                                    val desc = if (coupon.discountType.equals(LoyaltyCouponCalculator.COUPON_PERCENT, ignoreCase = true)) {
                                        "${BillDiscountCalculator.formatInputNumber(coupon.discountValue)}% ${if (isBn) "ছাড়" else "OFF"}"
                                    } else {
                                        "₹${PosKhataBreakdownCalculator.formatAmount(coupon.discountValue)} ${if (isBn) "ছাড়" else "OFF"}"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = appColors.elevatedSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                codeInput = coupon.code
                                                val res = onApplyCoupon(coupon.code, eligibleBillAmount)
                                                couponError = if (!res.isValid) {
                                                    if (isBn) res.errorBn else res.errorEn
                                                } else null
                                            }
                                            .testTag("pos_coupon_quick_${coupon.code}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = coupon.code,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                val title = if (isBn && coupon.titleBn.isNotBlank()) coupon.titleBn else coupon.titleEn
                                                if (title.isNotBlank()) {
                                                    Text(text = title, fontSize = 11.sp, color = appColors.textSecondary)
                                                }
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = desc,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = appColors.successGreen
                                                )
                                                if (coupon.minBillAmount > 0.0) {
                                                    Text(
                                                        text = "${if (isBn) "ন্যূনতম" else "Min"} ₹${PosKhataBreakdownCalculator.formatAmount(coupon.minBillAmount)}",
                                                        fontSize = 10.sp,
                                                        color = appColors.textMuted
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Loyalty Points Redemption Section
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CardGiftcard,
                                    contentDescription = null,
                                    tint = appColors.warningAccent
                                )
                                Text(
                                    text = if (isBn) "লয়্যালটি পয়েন্ট রিডিম" else "Redeem Loyalty Points",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = appColors.textPrimary
                                )
                            }

                            if (!loyaltyConfig.enabled) {
                                Text(
                                    text = if (isBn) "সেটিংস থেকে লয়্যালটি প্রোগ্রাম বন্ধ করা আছে।" else "Loyalty program is currently disabled in Settings.",
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )
                            } else if (selectedCustomer == null) {
                                Text(
                                    text = if (isBn) "পয়েন্ট ব্যবহার বা অর্জন করতে প্রথমে একজন গ্রাহক নির্বাচন করুন।" else "Select a customer on the bill to redeem or earn points.",
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = selectedCustomer.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = appColors.textPrimary
                                    )
                                    LoyaltyTierBadge(
                                        tier = LoyaltyCouponCalculator.resolveTier(selectedCustomer),
                                        points = selectedCustomer.loyaltyPoints,
                                        isBn = isBn
                                    )
                                }

                                Text(
                                    text = if (isBn) {
                                        "সর্বোচ্চ রিডিমযোগ্য: ${LoyaltyCouponCalculator.formatPoints(maxPreview.maxPointsAllowed, true)} পয়েন্ট (₹${PosKhataBreakdownCalculator.formatAmount(maxPreview.discountAmount)})"
                                    } else {
                                        "Max redeemable on this bill: ${LoyaltyCouponCalculator.formatPoints(maxPreview.maxPointsAllowed, false)} pts (₹${PosKhataBreakdownCalculator.formatAmount(maxPreview.discountAmount)})"
                                    },
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = pointsInput,
                                        onValueChange = { raw -> pointsInput = raw.filter { it.isDigit() } },
                                        label = { Text(if (isBn) "পয়েন্ট" else "Points") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("pos_loyalty_points_input")
                                    )
                                    Button(
                                        onClick = {
                                            val req = pointsInput.toDoubleOrNull()
                                            onApplyLoyalty(req, availableAfterCoupon)
                                        },
                                        enabled = maxPreview.maxPointsAllowed >= 1.0,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = appColors.primaryButtonBg
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 50.dp)
                                            .testTag("pos_loyalty_apply_btn")
                                    ) {
                                        Text(if (isBn) "ব্যবহার" else "Redeem", fontWeight = FontWeight.Bold)
                                    }
                                }

                                if (redeemedPoints > 0.005 && loyaltyDiscountAmount > 0.005) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = appColors.lightGreenTint,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${LoyaltyCouponCalculator.formatPoints(redeemedPoints, isBn)} ${if (isBn) "পয়েন্ট" else "pts"} → -₹${PosKhataBreakdownCalculator.formatAmount(loyaltyDiscountAmount)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = appColors.successGreen
                                            )
                                            TextButton(onClick = onClearLoyalty) {
                                                Text(if (isBn) "বাতিল" else "Clear", color = appColors.dangerAccent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Button(
                        onClick = onDismissRequest,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("pos_coupon_loyalty_done_btn")
                    ) {
                        Text(if (isBn) "সম্পন্ন" else "Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
