package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.ExpiryAlertItem
import com.example.util.ExpiryUrgency
import com.example.util.ExpiryUtils
import com.example.util.PhotoCompressor

@Composable
fun ExpiryAlertDialog(
    products: List<Product>,
    batches: List<ProductBatch>,
    isExpiryFilterActive: Boolean,
    onToggleStockListFilter: (Boolean) -> Unit,
    onWriteOffExpired: (product: Product, recommendedQty: Double) -> Unit,
    onManageBatches: (product: Product) -> Unit,
    onEditProduct: (product: Product) -> Unit,
    onDismissRequest: () -> Unit
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var horizonDays by remember { mutableIntStateOf(30) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Alerts, 1 = Expired, 2 = Soon, 3 = All Dated
    var searchQuery by remember { mutableStateOf("") }

    val allExpiryItems = remember(products, batches, horizonDays) {
        ExpiryUtils.collectExpiryAlerts(products, batches, thresholdDays = horizonDays)
    }

    val expiredItems = remember(allExpiryItems) {
        allExpiryItems.filter { it.urgency == ExpiryUrgency.EXPIRED }
    }
    val soonItems = remember(allExpiryItems) {
        allExpiryItems.filter { it.urgency == ExpiryUrgency.EXPIRING_SOON }
    }
    val alertItems = remember(allExpiryItems) {
        allExpiryItems.filter { it.urgency == ExpiryUrgency.EXPIRED || it.urgency == ExpiryUrgency.EXPIRING_SOON }
    }

    val expiredRiskValue = remember(expiredItems) { expiredItems.sumOf { it.costValue } }
    val soonRiskValue = remember(soonItems) { soonItems.sumOf { it.costValue } }

    val displayedItems = remember(allExpiryItems, expiredItems, soonItems, alertItems, selectedTab, searchQuery) {
        val base = when (selectedTab) {
            1 -> expiredItems
            2 -> soonItems
            3 -> allExpiryItems
            else -> alertItems
        }
        if (searchQuery.isBlank()) {
            base
        } else {
            base.filter { item ->
                item.product.nameEn.contains(searchQuery, ignoreCase = true) ||
                    item.product.nameBn.contains(searchQuery, ignoreCase = true) ||
                    item.product.category.contains(searchQuery, ignoreCase = true) ||
                    item.product.barcode.contains(searchQuery, ignoreCase = true) ||
                    (item.batch?.batchNumber?.contains(searchQuery, ignoreCase = true) == true)
            }
        }
    }

    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(
                        if (tabletWidth) Modifier.heightIn(max = 740.dp)
                        else Modifier.fillMaxHeight(0.92f)
                    )
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background
            ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = MaterialTheme.appColors.cardSurface,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (expiredItems.isNotEmpty()) appColors.lightRedTint else appColors.lightGoldTint,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (expiredItems.isNotEmpty()) Icons.Default.EventBusy else Icons.Default.HourglassTop,
                                        contentDescription = null,
                                        tint = if (expiredItems.isNotEmpty()) appColors.dangerAccent else appColors.warningAccent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (isBn) "মেয়াদ সতর্কতা ব্যবস্থাপনা" else "Expiry Alert Management",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "${expiredItems.size} মেয়াদোত্তীর্ণ • ${soonItems.size} শীঘ্রই (${horizonDays}দিন) • ${allExpiryItems.size} ট্র্যাক করা"
                                    } else {
                                        "${expiredItems.size} expired • ${soonItems.size} soon (≤${horizonDays}d) • ${allExpiryItems.size} tracked"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (expiredItems.isNotEmpty()) appColors.dangerAccent else appColors.warningAccent,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_expiry_dialog_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    // Risk Summary Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (expiredItems.isNotEmpty()) appColors.lightRedTint else appColors.lightGoldTint
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (expiredItems.isNotEmpty()) appColors.returnBorder else appColors.warningAccent.copy(alpha = 0.45f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = if (isBn) "মেয়াদোত্তীর্ণ ক্ষতি ঝুঁকি" else "Expired Cost Value",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                        Text(
                                            text = "₹${"%.2f".format(expiredRiskValue)}",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (expiredRiskValue > 0) appColors.dangerAccent else appColors.textPrimary
                                        )
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (isBn) "শীঘ্রই মেয়াদ শেষ (≤${horizonDays}দিন)" else "Expiring Soon (≤${horizonDays}d)",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                        Text(
                                            text = "₹${"%.2f".format(soonRiskValue)}",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (soonRiskValue > 0) appColors.warningAccent else appColors.textPrimary
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = appColors.divider)
                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Horizon selector chips
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(7, 30, 90).forEach { days ->
                                            val selected = horizonDays == days
                                            FilterChip(
                                                selected = selected,
                                                onClick = { horizonDays = days },
                                                label = {
                                                    Text(
                                                        text = if (isBn) "${days}দিন" else "${days}d",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                },
                                                 colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = appColors.primaryButtonBg,
                                                    selectedLabelColor = Color.White
                                                ),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.heightIn(min = 32.dp)
                                            )
                                        }
                                    }

                                    // Apply or Clear filter on Stock List
                                    OutlinedButton(
                                        onClick = {
                                            onToggleStockListFilter(!isExpiryFilterActive)
                                            onDismissRequest()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (isExpiryFilterActive) appColors.primaryButtonBg else appColors.cardSurface,
                                            contentColor = if (isExpiryFilterActive) Color.White else appColors.navyPrimary
                                        ),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isExpiryFilterActive) appColors.primaryButtonBg else appColors.cardBorder
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .then(if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier)
                                            .testTag("apply_expiry_list_filter_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isExpiryFilterActive) Icons.Default.FilterAltOff else Icons.Default.FilterAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isExpiryFilterActive) {
                                                if (isBn) "ফিল্টার সরান" else "Clear Filter"
                                            } else {
                                                if (isBn) "তালিকায় দেখুন" else "Filter List"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Search Bar
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = if (isBn) "পণ্য বা ব্যাচ নম্বর খুঁজুন..." else "Search item, batch no, barcode...",
                                    fontSize = 13.sp
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = appColors.textMuted) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = appColors.textMuted)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.elevatedSurface,
                                unfocusedContainerColor = appColors.elevatedSurface,
                                focusedBorderColor = appColors.primaryButtonBg,
                                unfocusedBorderColor = appColors.cardBorder
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    // Category Filter Tabs
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    label = {
                                        Text(
                                            text = if (isBn) "সতর্কতা (${alertItems.size})" else "Alerts (${alertItems.size})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.lightGoldTint,
                                        selectedLabelColor = appColors.warningAccent
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    label = {
                                        Text(
                                            text = if (isBn) "মেয়াদোত্তীর্ণ (${expiredItems.size})" else "Expired (${expiredItems.size})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.lightRedTint,
                                        selectedLabelColor = appColors.dangerAccent
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    label = {
                                        Text(
                                            text = if (isBn) "শীঘ্রই (${soonItems.size})" else "Soon (${soonItems.size})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.lightGoldTint,
                                        selectedLabelColor = appColors.warningAccent
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    label = {
                                        Text(
                                            text = if (isBn) "সকল তারিখ (${allExpiryItems.size})" else "All Dated (${allExpiryItems.size})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.primaryButtonBg,
                                        selectedLabelColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                        }
                    }

                    if (displayedItems.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = appColors.lightGreenTint,
                                        modifier = Modifier.size(56.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Verified,
                                                contentDescription = null,
                                                tint = appColors.successGreen,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = if (selectedTab == 3) {
                                            if (isBn) "কোনো পণ্যে মেয়াদের তারিখ সেট করা নেই" else "No expiry dates tracked yet"
                                        } else {
                                            if (isBn) "আগামী ${horizonDays} দিনের মধ্যে কোনো মেয়াদ ঝুঁকি নেই" else "No expiry risks within $horizonDays days"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = appColors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isBn) {
                                            "পণ্য এডিট, স্টক-ইন বা ব্যাচ ম্যানেজমেন্ট থেকে মেয়াদ উত্তীর্ণের তারিখ যোগ করতে পারেন।"
                                        } else {
                                            "Add expiry dates via Edit Product, Stock-IN, or Batches to track shelf life automatically."
                                        },
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        items(displayedItems, key = { it.id }) { alert ->
                            ExpiryAlertItemCard(
                                item = alert,
                                isBn = isBn,
                                onWriteOff = {
                                    onWriteOffExpired(alert.product, alert.quantity)
                                },
                                onManageOrEdit = {
                                    if (alert.batch != null) {
                                        onManageBatches(alert.product)
                                    } else {
                                        onEditProduct(alert.product)
                                    }
                                }
                            )
                        }
                    }
                }

                // Footer
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 4.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary)
                        ) {
                            Text(
                                text = if (isBn) "বন্ধ করুন" else "Close",
                                fontSize = adaptiveBodySize(14.sp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun ExpiryAlertItemCard(
    item: ExpiryAlertItem,
    isBn: Boolean,
    onWriteOff: () -> Unit,
    onManageOrEdit: () -> Unit
) {
    val tabletWidth = isTabletWidth()
    val appColors = MaterialTheme.appColors
    val (badgeBg, badgeTextColor, borderColor, statusLabel) = when (item.urgency) {
        ExpiryUrgency.EXPIRED -> {
            val daysAgo = -(item.daysRemaining ?: 0)
            val txt = if (isBn) "মেয়াদোত্তীর্ণ (${daysAgo} দিন আগে)" else "EXPIRED ${daysAgo}d ago"
            QuadrupleColors(Color(0xFFDC2626), Color.White, appColors.returnBorder, txt)
        }
        ExpiryUrgency.EXPIRING_SOON -> {
            val days = item.daysRemaining ?: 0
            val txt = when {
                days == 0 -> if (isBn) "আজই মেয়াদ শেষ" else "EXPIRES TODAY"
                else -> if (isBn) "${days} দিনে শেষ" else "IN ${days}d"
            }
            val bg = if (days <= 7) Color(0xFFEA580C) else Color(0xFFD97706)
            QuadrupleColors(bg, Color.White, appColors.warningAccent.copy(alpha = 0.5f), txt)
        }
        ExpiryUrgency.SAFE -> {
            val days = item.daysRemaining ?: 0
            val txt = if (isBn) "নিরাপদ (${days} দিন)" else "SAFE • ${days}d left"
            QuadrupleColors(appColors.lightGreenTint, appColors.successGreen, appColors.cardBorder, txt)
        }
        ExpiryUrgency.INVALID_OR_NONE -> {
            val txt = if (isBn) "তারিখ যাচাই করুন" else "Check Format"
            QuadrupleColors(appColors.bottomBarSelectedPill, appColors.textSecondary, appColors.cardBorder, txt)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.elevatedSurface,
                    modifier = Modifier.size(50.dp)
                ) {
                    if (item.product.imageUri.isNotBlank()) {
                        val bitmap = remember(item.product.imageUri) {
                            if (item.product.imageUri.startsWith("data:image")) {
                                PhotoCompressor.base64ToBitmap(item.product.imageUri)
                            } else null
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = item.product.nameEn,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AsyncImage(
                                model = item.product.imageUri,
                                contentDescription = item.product.nameEn,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted)
                        }
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (item.product.nameBn.isNotBlank()) {
                            "${item.product.nameEn} (${item.product.nameBn})"
                        } else item.product.nameEn,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = appColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${item.product.category} • Exp: ${item.formattedDate}",
                        fontSize = 11.sp,
                        color = appColors.textSecondary
                    )
                    if (item.batch != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = appColors.infoTint
                        ) {
                            Text(
                                text = "Batch: ${item.batch.batchNumber.ifBlank { "DEFAULT" }}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.infoAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = statusLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeTextColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Metrics Strip
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = appColors.elevatedSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) {
                            "মজুদ: ${ExpiryUtils.formatCompactQty(item.quantity)} ${item.product.unitType}"
                        } else {
                            "Stock: ${ExpiryUtils.formatCompactQty(item.quantity)} ${item.product.unitType}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "ক্রয় মূল্য: ₹${"%.2f".format(item.costValue)}"
                        } else {
                            "Cost Value: ₹${"%.2f".format(item.costValue)}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (item.urgency == ExpiryUrgency.EXPIRED) appColors.dangerAccent else appColors.successGreen
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (item.quantity > 0.0 && (item.urgency == ExpiryUrgency.EXPIRED || item.urgency == ExpiryUrgency.EXPIRING_SOON)) {
                    Button(
                        onClick = onWriteOff,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (appColors.isDark) Color(0xFF881B38) else appColors.accentMaroon,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = if (tabletWidth) 48.dp else 42.dp)
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "স্টক-আউট (ক্ষতি)" else "Write Off (Stock-OUT)",
                            fontSize = if (tabletWidth) 13.sp else 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                OutlinedButton(
                    onClick = onManageOrEdit,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (tabletWidth) 48.dp else 42.dp)
                ) {
                    Icon(
                        imageVector = if (item.batch != null) Icons.Default.Layers else Icons.Default.EditCalendar,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (item.batch != null) {
                            if (isBn) "ব্যাচ পরিচালনা" else "Manage Batch"
                        } else {
                            if (isBn) "তারিখ এডিট" else "Edit Expiry"
                        },
                        fontSize = if (tabletWidth) 13.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private data class QuadrupleColors(
    val badgeBg: Color,
    val badgeText: Color,
    val borderColor: Color,
    val label: String
)
