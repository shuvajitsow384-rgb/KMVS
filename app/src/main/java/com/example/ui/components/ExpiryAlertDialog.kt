package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

@Composable
fun ExpiryAlertDialog(
    products: List<Product>,
    batches: List<ProductBatch>,
    storeName: String = "Kali Mata Variety Store",
    isExpiryFilterActive: Boolean,
    onToggleStockListFilter: (Boolean) -> Unit,
    onWriteOffExpired: (product: Product, batch: ProductBatch?, recommendedQty: Double) -> Unit,
    onManageBatches: (product: Product) -> Unit,
    onEditProduct: (product: Product) -> Unit,
    onQuickUpdateExpiry: (productId: String, batchId: String?, newExpiryDate: String) -> Unit,
    onClearSoldOutExpiry: (productId: String) -> Unit,
    onClearAllSoldOutExpiries: () -> Unit,
    onReconcileStuckBatches: () -> Unit,
    onApplyClearancePrice: (productId: String, batchId: String?, newSellingPrice: Double) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var horizonDays by remember { mutableIntStateOf(30) }
    // 0 = Alerts (in-stock), 1 = Expired, 2 = Soon, 3 = Sold-Out (0 stock), 4 = All In-Stock
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var quickDateTarget by remember { mutableStateOf<ExpiryAlertItem?>(null) }
    var clearanceTarget by remember { mutableStateOf<ExpiryAlertItem?>(null) }

    val summary = remember(products, batches, horizonDays) {
        ExpiryUtils.buildExpirySummary(products, batches, thresholdDays = horizonDays)
    }

    val displayedItems = remember(summary, selectedTab, searchQuery) {
        val base = when (selectedTab) {
            1 -> summary.expiredItems
            2 -> summary.soonItems
            3 -> summary.soldOutItems
            4 -> summary.activeItems
            else -> summary.activeAlertItems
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
                        if (tabletWidth) Modifier.heightIn(max = 760.dp)
                        else Modifier.fillMaxHeight(0.93f)
                    )
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = appColors.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Surface(
                        color = appColors.cardSurface,
                        shadowElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (summary.expiredItems.isNotEmpty()) appColors.lightRedTint else appColors.lightGoldTint,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (summary.expiredItems.isNotEmpty()) Icons.Default.EventBusy else Icons.Default.HourglassTop,
                                            contentDescription = null,
                                            tint = if (summary.expiredItems.isNotEmpty()) appColors.dangerAccent else appColors.warningAccent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (isBn) "মেয়াদ সতর্কতা ব্যবস্থাপনা" else "Expiry Alert Management",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val soldOutSuffix = if (summary.soldOutItems.isNotEmpty()) {
                                        if (isBn) " • ${summary.soldOutItems.size} স্টক শূন্য" else " • ${summary.soldOutItems.size} sold-out"
                                    } else ""
                                    Text(
                                        text = if (isBn) {
                                            "${summary.expiredItems.size} মেয়াদোত্তীর্ণ • ${summary.soonItems.size} শীঘ্রই (≤${horizonDays}দিন)$soldOutSuffix"
                                        } else {
                                            "${summary.expiredItems.size} expired • ${summary.soonItems.size} soon (≤${horizonDays}d)$soldOutSuffix"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (summary.expiredItems.isNotEmpty()) appColors.dangerAccent else appColors.warningAccent,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val reportText = ExpiryUtils.buildExpiryReportText(
                                            storeName = storeName,
                                            summary = summary,
                                            horizonDays = horizonDays,
                                            isBn = isBn
                                        )
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, reportText)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(
                                                sendIntent,
                                                if (isBn) "মেয়াদ রিপোর্ট শেয়ার করুন" else "Share Expiry Report"
                                            )
                                        )
                                    },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("share_expiry_report_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = if (isBn) "রিপোর্ট শেয়ার করুন" else "Share expiry report",
                                        tint = appColors.navyPrimary
                                    )
                                }

                                IconButton(
                                    onClick = onDismissRequest,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("close_expiry_dialog_button")
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                                }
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
                        // Auto-Fix Banner for Legacy Stuck Batches (Batch qty > Current Stock)
                        item {
                            AnimatedVisibility(visible = summary.driftedProductsCount > 0) {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("stuck_batches_banner"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.lightGoldTint),
                                    border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.65f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SyncProblem,
                                                contentDescription = null,
                                                tint = appColors.warningAccent,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = if (isBn) {
                                                        "${summary.driftedProductsCount}টি পণ্যের পুরনো ব্যাচ স্টকের সাথে মিলছে না"
                                                    } else {
                                                        "${summary.driftedProductsCount} item(s) have stuck old batches"
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = appColors.textPrimary
                                                )
                                                Text(
                                                    text = if (isBn) {
                                                        "বিক্রি হওয়া ব্যাচ অটো-মিলিয়ে সঠিক মেয়াদ দেখুন।"
                                                    } else {
                                                        "Sync batch quantities to match actual stock (FEFO)."
                                                    },
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(
                                            onClick = onReconcileStuckBatches,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = appColors.warningAccent,
                                                contentColor = Color.White
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .testTag("reconcile_stuck_batches_button")
                                        ) {
                                            Text(
                                                text = if (isBn) "ঠিক করুন" else "Fix Now",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // In-Stock Risk Summary Card
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (summary.expiredItems.isNotEmpty()) appColors.lightRedTint else appColors.lightGoldTint
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (summary.expiredItems.isNotEmpty()) appColors.returnBorder else appColors.warningAccent.copy(alpha = 0.45f)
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
                                                text = if (isBn) "মেয়াদোত্তীর্ণ ক্ষতি ঝুঁকি (মজুদ)" else "Expired Cost Risk (In Stock)",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                            Text(
                                                text = "₹${"%.2f".format(summary.expiredRiskValue)}",
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (summary.expiredRiskValue > 0) appColors.dangerAccent else appColors.textPrimary
                                            )
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = if (isBn) "শীঘ্রই শেষ (≤${horizonDays}দিন)" else "Expiring Soon (≤${horizonDays}d)",
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                            Text(
                                                text = "₹${"%.2f".format(summary.soonRiskValue)}",
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (summary.soonRiskValue > 0) appColors.warningAccent else appColors.textPrimary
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
                                                    modifier = Modifier.heightIn(min = 34.dp)
                                                )
                                            }
                                        }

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
                                                .heightIn(min = 38.dp)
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
                                        text = if (isBn) "পণ্য, ব্যাচ বা বারকোড খুঁজুন..." else "Search item, batch no, barcode...",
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

                        // 5 Filter Tabs: Alerts, Expired, Soon, Sold-Out (0), All In-Stock
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedTab == 0,
                                        onClick = { selectedTab = 0 },
                                        label = {
                                            Text(
                                                text = if (isBn) "সতর্কতা (${summary.activeAlertItems.size})" else "Alerts (${summary.activeAlertItems.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.lightGoldTint,
                                            selectedLabelColor = appColors.warningAccent
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("expiry_tab_alerts")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = selectedTab == 1,
                                        onClick = { selectedTab = 1 },
                                        label = {
                                            Text(
                                                text = if (isBn) "মেয়াদোত্তীর্ণ (${summary.expiredItems.size})" else "Expired (${summary.expiredItems.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.lightRedTint,
                                            selectedLabelColor = appColors.dangerAccent
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("expiry_tab_expired")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = selectedTab == 2,
                                        onClick = { selectedTab = 2 },
                                        label = {
                                            Text(
                                                text = if (isBn) "শীঘ্রই (${summary.soonItems.size})" else "Soon (${summary.soonItems.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.lightGoldTint,
                                            selectedLabelColor = appColors.warningAccent
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("expiry_tab_soon")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = selectedTab == 3,
                                        onClick = { selectedTab = 3 },
                                        label = {
                                            Text(
                                                text = if (isBn) "স্টক শূন্য (${summary.soldOutItems.size})" else "Sold-Out (${summary.soldOutItems.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.infoTint,
                                            selectedLabelColor = appColors.infoAccent
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("expiry_tab_sold_out")
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = selectedTab == 4,
                                        onClick = { selectedTab = 4 },
                                        label = {
                                            Text(
                                                text = if (isBn) "সব মজুদ (${summary.activeItems.size})" else "All In-Stock (${summary.activeItems.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.primaryButtonBg,
                                            selectedLabelColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("expiry_tab_all")
                                    )
                                }
                            }
                        }

                        // Sold-Out Bulk Cleanup Bar
                        if (selectedTab == 3 && summary.soldOutItems.isNotEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = appColors.infoTint,
                                    border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) {
                                                "স্টক শূন্য পণ্যের পুরনো মেয়াদ সতর্কতায় দেখানো হয় না।"
                                            } else {
                                                "0-stock items are hidden from active alerts. Clear old dates in 1 tap."
                                            },
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        FilledTonalButton(
                                            onClick = onClearAllSoldOutExpiries,
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .testTag("clear_all_sold_out_expiry_button")
                                        ) {
                                            Text(
                                                text = if (isBn) "সব মুছুন (${summary.soldOutItems.size})" else "Clear All (${summary.soldOutItems.size})",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (displayedItems.isEmpty()) {
                            item {
                                ExpiryEmptyStateCard(
                                    selectedTab = selectedTab,
                                    horizonDays = horizonDays,
                                    isBn = isBn
                                )
                            }
                        } else {
                            items(displayedItems, key = { it.id }) { alert ->
                                ExpiryAlertItemCard(
                                    item = alert,
                                    isBn = isBn,
                                    onWriteOff = {
                                        val safeQty = if (alert.actualProductStock > 0.0) {
                                            minOf(alert.quantity, alert.actualProductStock)
                                        } else {
                                            alert.quantity
                                        }
                                        onWriteOffExpired(alert.product, alert.batch, safeQty)
                                    },
                                    onQuickDate = { quickDateTarget = alert },
                                    onClearSoldOutDate = { onClearSoldOutExpiry(alert.product.id) },
                                    onClearanceOffer = { clearanceTarget = alert },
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

    // Inline Quick Date Modal (keeps user inside Expiry Alert Management)
    quickDateTarget?.let { target ->
        ExpiryQuickDateDialog(
            product = target.product,
            batch = target.batch,
            currentExpiryDate = target.rawExpiryDate,
            isBn = isBn,
            onSaveExpiry = { newDate ->
                onQuickUpdateExpiry(target.product.id, target.batch?.id, newDate)
                quickDateTarget = null
            },
            onClearExpiry = {
                onQuickUpdateExpiry(target.product.id, target.batch?.id, "")
                quickDateTarget = null
            },
            onDismissRequest = { quickDateTarget = null }
        )
    }

    // Inline Quick Clearance Discount Modal
    clearanceTarget?.let { target ->
        ExpiryClearanceDiscountDialog(
            product = target.product,
            batch = target.batch,
            daysRemaining = target.daysRemaining ?: 0,
            quantity = target.quantity,
            isBn = isBn,
            onApplyPrice = { newPrice ->
                onApplyClearancePrice(target.product.id, target.batch?.id, newPrice)
                clearanceTarget = null
            },
            onDismissRequest = { clearanceTarget = null }
        )
    }
}

@Composable
private fun ExpiryEmptyStateCard(
    selectedTab: Int,
    horizonDays: Int,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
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
                text = when (selectedTab) {
                    3 -> if (isBn) "কোনো স্টক শূন্য পণ্যে পুরনো তারিখ নেই" else "No sold-out items with old expiry dates"
                    4 -> if (isBn) "কোনো মজুদ পণ্যে মেয়াদের তারিখ সেট করা নেই" else "No in-stock expiry dates tracked yet"
                    else -> if (isBn) "আগামী ${horizonDays} দিনের মধ্যে কোনো মজুদ মেয়াদ ঝুঁকি নেই" else "No in-stock expiry risks within $horizonDays days"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = appColors.textPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isBn) {
                    "বিক্রি বা স্টক-আউট হলে ব্যাচ স্বয়ংক্রিয়ভাবে (FEFO) আপডেট হয়।"
                } else {
                    "Batches auto-deduct on POS sales & Stock-OUT using FEFO."
                },
                fontSize = 12.sp,
                color = appColors.textSecondary
            )
        }
    }
}

@Composable
private fun ExpiryAlertItemCard(
    item: ExpiryAlertItem,
    isBn: Boolean,
    onWriteOff: () -> Unit,
    onQuickDate: () -> Unit,
    onClearSoldOutDate: () -> Unit,
    onClearanceOffer: () -> Unit,
    onManageOrEdit: () -> Unit
) {
    val tabletWidth = isTabletWidth()
    val appColors = MaterialTheme.appColors
    val (badgeBg, badgeTextColor, borderColor, statusLabel) = when {
        item.isSoldOut -> {
            val txt = if (isBn) "স্টক শূন্য (0)" else "SOLD OUT"
            QuadrupleColors(appColors.infoTint, appColors.infoAccent, appColors.cardBorder, txt)
        }
        item.urgency == ExpiryUrgency.EXPIRED -> {
            val daysAgo = -(item.daysRemaining ?: 0)
            val txt = if (isBn) "মেয়াদোত্তীর্ণ (${daysAgo} দিন আগে)" else "EXPIRED ${daysAgo}d ago"
            QuadrupleColors(Color(0xFFDC2626), Color.White, appColors.returnBorder, txt)
        }
        item.urgency == ExpiryUrgency.EXPIRING_SOON -> {
            val days = item.daysRemaining ?: 0
            val txt = when {
                days == 0 -> if (isBn) "আজই মেয়াদ শেষ" else "EXPIRES TODAY"
                else -> if (isBn) "${days} দিনে শেষ" else "IN ${days}d"
            }
            val bg = if (days <= 7) Color(0xFFEA580C) else Color(0xFFD97706)
            QuadrupleColors(bg, Color.White, appColors.warningAccent.copy(alpha = 0.5f), txt)
        }
        item.urgency == ExpiryUrgency.SAFE -> {
            val days = item.daysRemaining ?: 0
            val txt = if (isBn) "নিরাপদ (${days} দিন)" else "SAFE • ${days}d left"
            QuadrupleColors(appColors.lightGreenTint, appColors.successGreen, appColors.cardBorder, txt)
        }
        else -> {
            val txt = if (isBn) "তারিখ যাচাই করুন" else "Check Format"
            QuadrupleColors(appColors.bottomBarSelectedPill, appColors.textSecondary, appColors.cardBorder, txt)
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("expiry_alert_card_${item.id}"),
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
                    SafeBase64OrAsyncImage(
                        imageData = item.product.imageUri,
                        contentDescription = item.product.nameEn,
                        contentScale = ContentScale.Crop,
                        maxDimensionPx = 192,
                        preferRgb565 = true,
                        modifier = Modifier.fillMaxSize(),
                        fallbackContent = {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted)
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (item.product.nameBn.isNotBlank() && item.product.nameBn != item.product.nameEn) {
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
                    if (item.hasStockDrift) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = appColors.lightGoldTint
                        ) {
                            Text(
                                text = if (isBn) {
                                    "ব্যাচ অমিল • আসল স্টক: ${ExpiryUtils.formatCompactQty(item.actualProductStock)}"
                                } else {
                                    "Out of sync • Actual stock: ${ExpiryUtils.formatCompactQty(item.actualProductStock)}"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.warningAccent,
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
                        color = when {
                            item.isSoldOut -> appColors.textSecondary
                            item.urgency == ExpiryUrgency.EXPIRED -> appColors.dangerAccent
                            else -> appColors.successGreen
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Context-Aware Action Buttons
            if (item.isSoldOut) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onClearSoldOutDate,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = if (tabletWidth) 48.dp else 44.dp)
                            .testTag("clear_sold_out_date_${item.product.id}")
                    ) {
                        Icon(Icons.Default.EventBusy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "পুরনো তারিখ মুছুন" else "Clear Date",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onQuickDate,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = if (tabletWidth) 48.dp else 44.dp)
                    ) {
                        Icon(Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "নতুন তারিখ দিন" else "Set New Date",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                val canWriteOff = item.actualProductStock > 0.0005 &&
                    (item.urgency == ExpiryUrgency.EXPIRED || item.urgency == ExpiryUrgency.EXPIRING_SOON)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (canWriteOff) {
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
                                .heightIn(min = if (tabletWidth) 48.dp else 44.dp)
                                .testTag("expiry_write_off_${item.id}")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "স্টক-আউট (ক্ষতি)" else "Write Off",
                                fontSize = if (tabletWidth) 13.sp else 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onQuickDate,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.navyPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = if (tabletWidth) 48.dp else 44.dp)
                            .testTag("expiry_quick_date_${item.id}")
                    ) {
                        Icon(Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "দ্রুত তারিখ" else "Quick Date",
                            fontSize = if (tabletWidth) 13.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                // Secondary Row: Clearance Discount (for Expiring Soon) + Manage Batch / Edit Product
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (item.urgency == ExpiryUrgency.EXPIRING_SOON && item.actualProductStock > 0.0005) {
                        FilledTonalButton(
                            onClick = onClearanceOffer,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = appColors.lightGoldTint,
                                contentColor = appColors.warningAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .testTag("expiry_clearance_offer_${item.id}")
                        ) {
                            Icon(Icons.Default.LocalOffer, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isBn) "অফার ডিসকাউন্ট" else "Clearance Offer",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    TextButton(
                        onClick = onManageOrEdit,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                    ) {
                        Icon(
                            imageVector = if (item.batch != null) Icons.Default.Layers else Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (item.batch != null) {
                                if (isBn) "ব্যাচ তালিকা" else "Manage Batches"
                            } else {
                                if (isBn) "পণ্য এডিট" else "Edit Product"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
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
