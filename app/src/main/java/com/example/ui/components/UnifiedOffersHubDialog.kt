package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import com.example.data.model.RewardCoupon
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillDiscountCalculator
import com.example.util.LoyaltyCouponCalculator
import com.example.util.PosKhataBreakdownCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class OfferModel(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: String, // "PERCENT", "FLAT", "BOGO", "FREE_GIFT"
    val discountValue: Double,
    val minSpend: Double = 0.0,
    val badgeText: String = "",
    val description: String = "",
    val isActive: Boolean = true
)

@Composable
fun UnifiedOffersHubDialog(
    rewardCoupons: List<RewardCoupon> = emptyList(),
    onSaveCoupon: (RewardCoupon) -> Unit = {},
    onDeleteCoupon: (String) -> Unit = {},
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali
    var selectedMainTab by remember { mutableIntStateOf(0) } // 0 = Offers & Rules, 1 = Discounted Products, 2 = Coupons
    var selectedStatusFilter by remember { mutableIntStateOf(0) } // 0 = All, 1 = Active, 2 = Upcoming, 3 = Expired
    var showCreateOfferModal by remember { mutableStateOf(false) }
    var showCreateCouponModal by remember { mutableStateOf(false) }
    var couponToDelete by remember { mutableStateOf<RewardCoupon?>(null) }

    val offersList = remember {
        mutableStateListOf<OfferModel>()
    }
    val activeCouponsCount = remember(rewardCoupons) {
        val now = System.currentTimeMillis()
        rewardCoupons.count { !it.isDeleted && it.isActive && (it.expiryTimestamp <= 0L || it.expiryTimestamp >= now) }
    }
    val visibleCoupons = remember(rewardCoupons, selectedStatusFilter) {
        val now = System.currentTimeMillis()
        val nonDeleted = rewardCoupons.filter { !it.isDeleted }.sortedByDescending { it.updatedAt }
        when (selectedStatusFilter) {
            1 -> nonDeleted.filter { it.isActive && (it.expiryTimestamp <= 0L || it.expiryTimestamp >= now) }
            2 -> nonDeleted.filter { !it.isActive && (it.expiryTimestamp <= 0L || it.expiryTimestamp >= now) }
            3 -> nonDeleted.filter { it.expiryTimestamp in 1L until now }
            else -> nonDeleted
        }
    }

    if (showCreateOfferModal) {
        CreateOfferModal(
            onDismissRequest = { showCreateOfferModal = false },
            onSaveOffer = { newOffer ->
                offersList.add(newOffer)
                showCreateOfferModal = false
            }
        )
    }

    if (showCreateCouponModal) {
        CreateCouponModal(
            isBn = isBn,
            onDismissRequest = { showCreateCouponModal = false },
            onSaveCoupon = { coupon ->
                onSaveCoupon(coupon)
                showCreateCouponModal = false
            }
        )
    }

    couponToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { couponToDelete = null },
            title = { Text(if (isBn) "কুপন মুছে ফেলুন?" else "Delete Coupon?") },
            text = {
                Text(
                    if (isBn) "আপনি কি '${target.code}' কুপনটি মুছে ফেলতে চান?"
                    else "Delete reward coupon '${target.code}' permanently?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCoupon(target.id)
                        couponToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isBn) "মুছে ফেলুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { couponToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .heightIn(max = if (tabletWidth) 740.dp else 700.dp)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
            Column(modifier = Modifier.fillMaxWidth()) {

                // Top Header (matching Screenshot 22-03-57)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismissRequest) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.LocalOffer,
                            contentDescription = null,
                            tint = appColors.navyPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (isBn) "অফার ও ডিসকাউন্ট হাব" else "Unified Offers Hub",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) "স্বয়ংক্রিয় ডিসকাউন্ট ও প্রমোশনাল মূল্য" else "Automatic Product Discounts & Promotional Pricing",
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (selectedMainTab == 2) {
                                showCreateCouponModal = true
                            } else {
                                showCreateOfferModal = true
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                            .testTag(if (selectedMainTab == 2) "new_coupon_button" else "new_offer_button")
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (selectedMainTab == 2) {
                                if (isBn) "+ নতুন কুপন" else "+ New Coupon"
                            } else {
                                if (isBn) "+ নতুন অফার" else "+ New Offer"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = adaptiveBodySize(12.sp)
                        )
                    }
                }

                // Sub-tabs: Offers & Rules (X) vs Discounted Products (X) vs Coupons (X)
                TabRow(
                    selectedTabIndex = selectedMainTab,
                    containerColor = Color.Transparent,
                    contentColor = appColors.navyPrimary,
                    indicator = { tabPositions ->
                        if (selectedMainTab < tabPositions.size) {
                            TabRowDefaults.Indicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedMainTab]),
                                color = appColors.navyPrimary,
                                height = 3.dp
                            )
                        }
                    }
                ) {
                    Tab(
                        selected = selectedMainTab == 0,
                        onClick = { selectedMainTab = 0 },
                        text = {
                            Text(
                                text = "${if (isBn) "অফার" else "Offers"} (${offersList.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    )
                    Tab(
                        selected = selectedMainTab == 1,
                        onClick = { selectedMainTab = 1 },
                        text = {
                            Text(
                                text = "${if (isBn) "ডিসকাউন্ট" else "Discounted"} (0)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    )
                    Tab(
                        selected = selectedMainTab == 2,
                        onClick = { selectedMainTab = 2 },
                        modifier = Modifier.testTag("offers_hub_coupons_tab"),
                        text = {
                            Text(
                                text = "${if (isBn) "কুপন" else "Coupons"} (${rewardCoupons.count { !it.isDeleted }})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Status Filter Chips
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val now = System.currentTimeMillis()
                    val statusChips = if (selectedMainTab == 2) {
                        val allCoupons = rewardCoupons.filter { !it.isDeleted }
                        val pausedCount = allCoupons.count { !it.isActive && (it.expiryTimestamp <= 0L || it.expiryTimestamp >= now) }
                        val expiredCount = allCoupons.count { it.expiryTimestamp in 1L until now }
                        listOf(
                            "${if (isBn) "সব" else "All"} (${allCoupons.size})" to 0,
                            "● ${if (isBn) "সক্রিয়" else "Active"} ($activeCouponsCount)" to 1,
                            "⏸ ${if (isBn) "বিরতি" else "Paused"} ($pausedCount)" to 2,
                            "✕ ${if (isBn) "মেয়াদোত্তীর্ণ" else "Expired"} ($expiredCount)" to 3
                        )
                    } else {
                        listOf(
                            "${if (isBn) "সব" else "All"} (${offersList.size})" to 0,
                            "● ${if (isBn) "সক্রিয়" else "Active"} (${offersList.count { it.isActive }})" to 1,
                            "⏱ ${if (isBn) "আসন্ন" else "Upcoming"} (0)" to 2,
                            "✕ ${if (isBn) "মেয়াদোত্তীর্ণ" else "Expired"} (0)" to 3
                        )
                    }
                    items(statusChips) { (label, index) ->
                        val isSelected = selectedStatusFilter == index
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) appColors.primaryButtonBg else appColors.cardBorder
                            ),
                            modifier = Modifier.clickable { selectedStatusFilter = index }
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Tab Content
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedMainTab == 2) {
                        if (visibleCoupons.isEmpty()) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.lightGoldTint),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.ConfirmationNumber,
                                                contentDescription = null,
                                                tint = appColors.warningAccent,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (isBn) "কোনো রিওয়ার্ড কুপন নেই" else "No Reward Coupons Yet",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = appColors.textPrimary
                                            )
                                        }
                                        Text(
                                            text = if (isBn) {
                                                "POS চেকআউটে গ্রাহকদের ছাড় দিতে প্রোমো কুপন তৈরি করুন (যেমন DIWALI10 বা SAVE50)।"
                                            } else {
                                                "Create promo codes (like DIWALI10 or SAVE50) for instant checkout discounts on POS bills."
                                            },
                                            fontSize = 12.sp,
                                            color = appColors.textSecondary
                                        )
                                        Button(
                                            onClick = { showCreateCouponModal = true },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("empty_create_coupon_btn")
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isBn) "প্রথম কুপন তৈরি করুন" else "Create First Coupon", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        } else {
                            items(visibleCoupons, key = { it.id }) { coupon ->
                                val now = System.currentTimeMillis()
                                val isExpired = coupon.expiryTimestamp in 1L until now
                                val discountText = if (coupon.discountType.equals(LoyaltyCouponCalculator.COUPON_PERCENT, ignoreCase = true)) {
                                    "${BillDiscountCalculator.formatInputNumber(coupon.discountValue)}% ${if (isBn) "ছাড়" else "OFF"}" +
                                        if (coupon.maxDiscountAmount > 0.0) " (max ₹${PosKhataBreakdownCalculator.formatAmount(coupon.maxDiscountAmount)})" else ""
                                } else {
                                    "₹${PosKhataBreakdownCalculator.formatAmount(coupon.discountValue)} ${if (isBn) "ছাড়" else "OFF"}"
                                }
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("coupon_card_${coupon.code}")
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
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = appColors.bottomBarSelectedPill
                                                    ) {
                                                        Text(
                                                            text = coupon.code,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            fontSize = 13.sp,
                                                            color = appColors.navyPrimary,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = discountText,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = appColors.successGreen
                                                    )
                                                }
                                                val title = if (isBn && coupon.titleBn.isNotBlank()) coupon.titleBn else coupon.titleEn
                                                if (title.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    Text(text = title, fontSize = 12.sp, color = appColors.textSecondary)
                                                }
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Switch(
                                                    checked = coupon.isActive,
                                                    onCheckedChange = { checked ->
                                                        onSaveCoupon(
                                                            coupon.copy(
                                                                isActive = checked,
                                                                updatedAt = System.currentTimeMillis(),
                                                                needsSync = true
                                                            )
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("coupon_toggle_${coupon.code}")
                                                )
                                                IconButton(
                                                    onClick = { couponToDelete = coupon },
                                                    modifier = Modifier.testTag("coupon_delete_${coupon.code}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = if (isBn) "কুপন মুছুন" else "Delete coupon",
                                                        tint = appColors.dangerAccent
                                                    )
                                                }
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (coupon.minBillAmount > 0.0) {
                                                Text(
                                                    text = "${if (isBn) "ন্যূনতম বিল" else "Min"} ₹${PosKhataBreakdownCalculator.formatAmount(coupon.minBillAmount)}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                            val usesLabel = if (coupon.maxTotalUses > 0) {
                                                "${if (isBn) "ব্যবহার" else "Uses"}: ${coupon.usedCount}/${coupon.maxTotalUses}"
                                            } else {
                                                "${if (isBn) "ব্যবহার" else "Uses"}: ${coupon.usedCount}"
                                            }
                                            Text(text = usesLabel, fontSize = 11.sp, color = appColors.textSecondary)
                                            if (coupon.expiryTimestamp > 0L) {
                                                val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(coupon.expiryTimestamp))
                                                Text(
                                                    text = if (isExpired) {
                                                        if (isBn) "মেয়াদ শেষ ($dateStr)" else "Expired ($dateStr)"
                                                    } else {
                                                        if (isBn) "মেয়াদ: $dateStr" else "Valid till $dateStr"
                                                    },
                                                    fontSize = 11.sp,
                                                    color = if (isExpired) appColors.dangerAccent else appColors.textSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (offersList.isEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.lightGreenTint),
                                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = appColors.bottomBarSelectedPill,
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.LocalOffer,
                                                contentDescription = null,
                                                tint = appColors.navyPrimary,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = if (isBn) "এখনও কোনো অফার কনফিগার করা হয়নি" else "No Offers Configured Yet",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = if (isBn) "১ ক্লিকে তৈরি করতে নিচের রেডিমেড টেমপ্লেট ব্যবহার করুন:"
                                            else "Tap any ready-to-use promotion template below to start in 1 click, or create a custom offer:",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Text(
                                text = if (isBn) "দ্রুত-শুরু প্রমোশন টেমপ্লেট:" else "Quick-Start Promotion Templates:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                            )
                        }

                        // Template 1: 10% Storewide
                        item {
                            PromotionTemplateCard(
                                icon = Icons.Default.Percent,
                                title = "10% Storewide Weekend Sale",
                                badgeText = "10% OFF Storewide",
                                desc = "10% automatic discount on all store items",
                                onApply = {
                                    offersList.add(
                                        OfferModel(
                                            name = "10% Storewide Weekend Sale",
                                            type = "PERCENT",
                                            discountValue = 10.0,
                                            badgeText = "10% OFF"
                                        )
                                    )
                                }
                            )
                        }

                        // Template 2: Flat 20 Off
                        item {
                            PromotionTemplateCard(
                                icon = Icons.Default.LocalOffer,
                                title = "Flat ₹20 Off Super Saver",
                                badgeText = "Flat ₹20 OFF",
                                desc = "Flat ₹20 direct discount per item",
                                onApply = {
                                    offersList.add(
                                        OfferModel(
                                            name = "Flat ₹20 Off Super Saver",
                                            type = "FLAT",
                                            discountValue = 20.0,
                                            badgeText = "₹20 OFF"
                                        )
                                    )
                                }
                            )
                        }

                        // Template 3: BOGO
                        item {
                            PromotionTemplateCard(
                                icon = Icons.Default.CardGiftcard,
                                title = "Buy 1 Get 1 Free (BOGO)",
                                badgeText = "Buy 1 Get 1 FREE",
                                desc = "Reward 1 free item when customer buys 1",
                                isOrange = true,
                                onApply = {
                                    offersList.add(
                                        OfferModel(
                                            name = "Buy 1 Get 1 Free (BOGO)",
                                            type = "BOGO",
                                            discountValue = 100.0,
                                            badgeText = "BOGO"
                                        )
                                    )
                                }
                            )
                        }

                        // Template 4: Free Gift on 500+
                        item {
                            PromotionTemplateCard(
                                icon = Icons.Default.CardGiftcard,
                                title = "Free Gift on ₹500+ Purchases",
                                badgeText = "Gift on ₹500+",
                                desc = "Reward free gift product when bill is ₹500+",
                                onApply = {
                                    offersList.add(
                                        OfferModel(
                                            name = "Free Gift on ₹500+ Purchases",
                                            type = "FREE_GIFT",
                                            discountValue = 0.0,
                                            minSpend = 500.0,
                                            badgeText = "Free Gift"
                                        )
                                    )
                                }
                            )
                        }
                    } else {
                        items(offersList, key = { it.id }) { offer ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = offer.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = appColors.textPrimary
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = appColors.bottomBarSelectedPill
                                        ) {
                                            Text(
                                                text = offer.badgeText.ifBlank { "${offer.type} ${offer.discountValue}" },
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = appColors.navyPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (offer.isActive) appColors.lightGreenTint else appColors.lightRedTint
                                    ) {
                                        Text(
                                            text = if (offer.isActive) "Active" else "Disabled",
                                            color = if (offer.isActive) appColors.successGreen else appColors.dangerAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
        }
    }
}

@Composable
private fun PromotionTemplateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    badgeText: String,
    desc: String,
    isOrange: Boolean = false,
    onApply: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isOrange) appColors.warningAccent.copy(alpha = 0.5f) else appColors.cardBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isOrange) appColors.lightGoldTint else appColors.bottomBarSelectedPill,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isOrange) appColors.warningAccent else appColors.navyPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = appColors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(text = desc, fontSize = 11.sp, color = appColors.textSecondary)
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isOrange) appColors.lightGoldTint else appColors.bottomBarSelectedPill,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isOrange) appColors.warningAccent else appColors.navyPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                val tabletWidth = isTabletWidth()
                Button(
                    onClick = onApply,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isOrange) Color(0xFFB45309) else appColors.primaryButtonBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 34.dp)
                ) {
                    Text("Apply", fontSize = adaptiveBodySize(11.sp), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun CreateOfferModal(
    onDismissRequest: () -> Unit,
    onSaveOffer: (OfferModel) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali
    var offerName by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("PERCENT") } // PERCENT, FLAT, BOGO, FREE_GIFT
    var discountValueText by remember { mutableStateOf("10") }
    var selectedPresetChip by remember { mutableStateOf("10%") }
    var selectedSchedule by remember { mutableStateOf("Anytime") }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .heightIn(max = if (tabletWidth) 740.dp else 680.dp)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                // Header (matching Screenshot 22-04-04)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "নতুন অফার তৈরি করুন" else "Create New Offer",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    IconButton(onClick = onDismissRequest) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Offer Name Input
                OutlinedTextField(
                    value = offerName,
                    onValueChange = { offerName = it },
                    placeholder = { Text(if (isBn) "অফারের নাম (উদাঃ সপ্তাহান্তে চিনি ₹১০ ছাড়)" else "Offer Name (e.g. Weekend Sugar ₹10 Off)") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = if (isBn) "অফারের ধরন নির্বাচন করুন:" else "Select Offer Type:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Offer Type Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val types = listOf(
                        Triple("PERCENT", "% Percent", Icons.Default.Percent),
                        Triple("FLAT", "₹ Flat", Icons.Default.LocalOffer),
                        Triple("BOGO", "BOGO", Icons.Default.CardGiftcard),
                        Triple("FREE_GIFT", "Free Gift", Icons.Default.CardGiftcard)
                    )
                    types.forEach { (typeKey, label, _) ->
                        val isSelected = selectedType == typeKey
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) appColors.primaryButtonBg else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedType = typeKey }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else appColors.textPrimary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Discount Value & Presets
                OutlinedTextField(
                    value = discountValueText,
                    onValueChange = { discountValueText = it },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Percent, contentDescription = null, tint = appColors.navyPrimary)
                    },
                    label = {
                        Text(
                            if (selectedType == "PERCENT") "Discount Percentage (e.g. 10 = 10%)"
                            else "Discount Amount (₹)"
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Preset Chips (5%, 10%, 15%, 20%, 25%, 50%)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("5%", "10%", "15%", "20%", "25%", "50%").forEach { chip ->
                        val isSelected = selectedPresetChip == chip
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) appColors.primaryButtonBg else appColors.cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    selectedPresetChip = chip
                                    discountValueText = chip.replace("%", "")
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 6.dp)
                            ) {
                                Text(
                                    text = chip,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else appColors.textPrimary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Offer Logic explanation card
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.infoTint),
                    border = androidx.compose.foundation.BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(imageVector = Icons.Default.Info, contentDescription = null, tint = appColors.infoAccent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Offer Logic & How It Works in Billing:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = appColors.infoAccent
                            )
                            Text(
                                text = "• Rule: Direct $discountValueText% discount off the unit selling price.\n• Example: A ₹100 product with $discountValueText% off will cost ₹${"%.1f".format(100.0 * (1.0 - (discountValueText.toDoubleOrNull() ?: 10.0) / 100.0))} per piece.",
                                fontSize = 11.sp,
                                color = appColors.textSecondary,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismissRequest,
                        modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel", color = appColors.textSecondary, fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(14.sp))
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            val valD = discountValueText.toDoubleOrNull() ?: 10.0
                            val newOffer = OfferModel(
                                name = offerName.ifBlank { "Discount Offer" },
                                type = selectedType,
                                discountValue = valD,
                                badgeText = "$discountValueText% OFF"
                            )
                            onSaveOffer(newOffer)
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier
                    ) {
                        Icon(imageVector = Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isBn) "অফার সংরক্ষণ করুন" else "Save Offer", fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(14.sp))
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun CreateCouponModal(
    isBn: Boolean,
    onDismissRequest: () -> Unit,
    onSaveCoupon: (RewardCoupon) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val tabletWidth = isTabletWidth()
    var code by remember { mutableStateOf("") }
    var titleEn by remember { mutableStateOf("") }
    var titleBn by remember { mutableStateOf("") }
    var discountType by remember { mutableStateOf(LoyaltyCouponCalculator.COUPON_FLAT) }
    var discountValueText by remember { mutableStateOf("50") }
    var minBillText by remember { mutableStateOf("200") }
    var maxDiscountText by remember { mutableStateOf("") }
    var maxUsesText by remember { mutableStateOf("") }
    var validityDays by remember { mutableIntStateOf(30) } // 0 = no expiry, 7, 30, 90
    var errorText by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = if (tabletWidth) 760.dp else 700.dp)
                    .padding(vertical = 12.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "নতুন রিওয়ার্ড কুপন তৈরি করুন" else "Create Reward Coupon",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        IconButton(onClick = onDismissRequest) {
                            Icon(Icons.Default.Close, contentDescription = if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }

                    OutlinedTextField(
                        value = code,
                        onValueChange = { raw ->
                            code = raw.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(20)
                            errorText = null
                        },
                        label = { Text(if (isBn) "কুপন কোড * (যেমন SAVE50)" else "Coupon Code * (e.g. SAVE50)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_coupon_code_input")
                    )

                    OutlinedTextField(
                        value = titleEn,
                        onValueChange = { titleEn = it },
                        label = { Text(if (isBn) "কুপনের শিরোনাম (ইংরেজি)" else "Title (English)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = titleBn,
                        onValueChange = { titleBn = it },
                        label = { Text(if (isBn) "কুপনের শিরোনাম (বাংলা)" else "Title (Bengali)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            LoyaltyCouponCalculator.COUPON_FLAT to (if (isBn) "₹ ফ্ল্যাট ছাড়" else "₹ Flat Off"),
                            LoyaltyCouponCalculator.COUPON_PERCENT to (if (isBn) "% শতাংশ ছাড়" else "% Percent Off")
                        ).forEach { (typeKey, label) ->
                            val selected = discountType == typeKey
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) appColors.primaryButtonBg else appColors.elevatedSurface,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (selected) appColors.primaryButtonBg else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { discountType = typeKey }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                    Text(
                                        text = label,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = if (selected) Color.White else appColors.textPrimary
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = discountValueText,
                            onValueChange = { discountValueText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = {
                                Text(
                                    if (discountType == LoyaltyCouponCalculator.COUPON_PERCENT) {
                                        if (isBn) "ছাড় %" else "Discount %"
                                    } else {
                                        if (isBn) "ছাড় ₹" else "Discount ₹"
                                    }
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("create_coupon_value_input")
                        )
                        OutlinedTextField(
                            value = minBillText,
                            onValueChange = { minBillText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text(if (isBn) "ন্যূনতম বিল ₹" else "Min Bill ₹") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (discountType == LoyaltyCouponCalculator.COUPON_PERCENT) {
                            OutlinedTextField(
                                value = maxDiscountText,
                                onValueChange = { maxDiscountText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text(if (isBn) "সর্বোচ্চ ছাড় ₹" else "Max Cap ₹") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = maxUsesText,
                            onValueChange = { maxUsesText = it.filter { ch -> ch.isDigit() } },
                            label = { Text(if (isBn) "মোট ব্যবহার সীমা (ঐচ্ছিক)" else "Max Uses (Optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = if (isBn) "মেয়াদ:" else "Validity:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            0 to (if (isBn) "সীমাহীন" else "No Expiry"),
                            7 to (if (isBn) "৭ দিন" else "7 Days"),
                            30 to (if (isBn) "৩০ দিন" else "30 Days"),
                            90 to (if (isBn) "৯০ দিন" else "90 Days")
                        ).forEach { (days, label) ->
                            val selected = validityDays == days
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) appColors.primaryButtonBg else appColors.elevatedSurface,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (selected) appColors.primaryButtonBg else appColors.cardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { validityDays = days }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) Color.White else appColors.textPrimary
                                    )
                                }
                            }
                        }
                    }

                    if (errorText != null) {
                        Text(text = errorText!!, color = appColors.dangerAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismissRequest) {
                            Text(if (isBn) "বাতিল" else "Cancel", color = appColors.textSecondary, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val cleanCode = code.trim().uppercase(Locale.ROOT)
                                val valAmt = discountValueText.toDoubleOrNull() ?: 0.0
                                if (cleanCode.length < 3) {
                                    errorText = if (isBn) "কমপক্ষে ৩ অক্ষরের কুপন কোড লিখুন" else "Enter at least a 3-character coupon code"
                                    return@Button
                                }
                                if (valAmt <= 0.0) {
                                    errorText = if (isBn) "সঠিক ছাড়ের পরিমাণ লিখুন" else "Enter a positive discount value"
                                    return@Button
                                }
                                val now = System.currentTimeMillis()
                                val expiryTs = if (validityDays > 0) now + validityDays.toLong() * 24L * 60L * 60L * 1000L else 0L
                                val coupon = RewardCoupon(
                                    id = UUID.randomUUID().toString(),
                                    code = cleanCode,
                                    titleEn = titleEn.trim(),
                                    titleBn = titleBn.trim(),
                                    discountType = discountType,
                                    discountValue = valAmt,
                                    minBillAmount = (minBillText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
                                    maxDiscountAmount = if (discountType == LoyaltyCouponCalculator.COUPON_PERCENT) {
                                        (maxDiscountText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                                    } else 0.0,
                                    maxTotalUses = (maxUsesText.toIntOrNull() ?: 0).coerceAtLeast(0),
                                    usedCount = 0,
                                    expiryTimestamp = expiryTs,
                                    isActive = true,
                                    createdAt = now,
                                    updatedAt = now,
                                    isDeleted = false,
                                    deletedAt = 0L,
                                    needsSync = true
                                )
                                onSaveCoupon(coupon)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_coupon_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "কুপন সংরক্ষণ" else "Save Coupon", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
