package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.ExpiryUtils
import com.example.util.ProductRecoveryCandidate
import com.example.util.ProductRecoveryInspection
import com.example.util.RecoveryIssueType
import com.example.util.StockTransferEngine

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductRecoveryReviewDialog(
    inspection: ProductRecoveryInspection,
    isBn: Boolean,
    isBusy: Boolean,
    initialShowDismissed: Boolean = false,
    onApplyCandidateFix: (candidate: ProductRecoveryCandidate, restoreStockFromBatches: Boolean) -> Unit,
    onKeepZeroAndClearBatches: (candidate: ProductRecoveryCandidate) -> Unit,
    onEditProduct: ((Product) -> Unit)? = null,
    onDismissCandidate: (ProductRecoveryCandidate) -> Unit,
    onUndismissCandidate: (ProductRecoveryCandidate) -> Unit,
    onFixSafeAll: (List<ProductRecoveryCandidate>) -> Unit,
    onDismissAll: (List<ProductRecoveryCandidate>) -> Unit,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val tabletWidth = isTabletWidth()
    var showDismissed by remember(initialShowDismissed) { mutableStateOf(initialShowDismissed) }
    var hadAnyActionTaken by remember { mutableStateOf(false) }

    // If user acted on the last active item while viewing active items, close cleanly
    LaunchedEffect(inspection.activeCount, showDismissed, hadAnyActionTaken, isBusy) {
        if (hadAnyActionTaken && !isBusy && !showDismissed && inspection.activeCount == 0) {
            onDismissRequest()
        }
    }

    val displayedList = remember(inspection, showDismissed) {
        if (showDismissed) inspection.dismissedCandidates else inspection.activeCandidates
    }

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
                        else Modifier.fillMaxHeight(0.9f)
                    )
                    .clip(RoundedCornerShape(24.dp))
                    .testTag("recovery_review_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = appColors.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Surface(
                        color = appColors.cardSurface,
                        shadowElevation = 2.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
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
                                        shape = RoundedCornerShape(12.dp),
                                        color = appColors.lightGoldTint,
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Inventory2,
                                                contentDescription = null,
                                                tint = appColors.navyPrimary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = if (isBn) "পণ্য যাচাই ও মেরামত" else "Review & Fix Products",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val subText = if (isBn) {
                                            "${inspection.activeCount} টি যাচাইযোগ্য • ${inspection.dismissedCount} টি উপেক্ষিত"
                                        } else {
                                            "${inspection.activeCount} needing review • ${inspection.dismissedCount} dismissed"
                                        }
                                        Text(
                                            text = subText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = appColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = onDismissRequest,
                                    modifier = Modifier.testTag("recovery_close_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                        tint = appColors.textSecondary
                                    )
                                }
                            }

                            if (inspection.dismissedCount > 0 || showDismissed) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChip(
                                        selected = !showDismissed,
                                        onClick = { showDismissed = false },
                                        label = {
                                            Text(
                                                text = if (isBn) {
                                                    "সক্রিয় (${inspection.activeCount})"
                                                } else {
                                                    "Needs Review (${inspection.activeCount})"
                                                },
                                                fontSize = 12.sp
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("recovery_tab_active")
                                    )
                                    FilterChip(
                                        selected = showDismissed,
                                        onClick = { showDismissed = true },
                                        label = {
                                            Text(
                                                text = if (isBn) {
                                                    "উপেক্ষিত (${inspection.dismissedCount})"
                                                } else {
                                                    "Dismissed (${inspection.dismissedCount})"
                                                },
                                                fontSize = 12.sp
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("recovery_toggle_dismissed_button")
                                    )
                                }
                            }
                        }
                    }

                    // Body List
                    if (displayedList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = appColors.navyPrimary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = if (showDismissed) {
                                        if (isBn) "কোনো উপেক্ষিত পণ্য নেই" else "No dismissed items"
                                    } else {
                                        if (isBn) "সব পণ্য ঠিক আছে!" else "All products look clean!"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (showDismissed) {
                                        if (isBn) "উপেক্ষা করা পণ্য এখানে দেখা যাবে।" else "Items you choose to skip or dismiss appear here."
                                    } else {
                                        if (isBn) "এই মুহূর্তে কোনো নাম, স্টক বা দামের অসঙ্গতি নেই।" else "No blank names, missing prices, or stock-batch mismatches remain."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = displayedList,
                                key = { "${it.productId}_${it.isDismissed}" }
                            ) { candidate ->
                                RecoveryCandidateCard(
                                    candidate = candidate,
                                    isBn = isBn,
                                    isBusy = isBusy,
                                    onApplyFix = { restoreStock ->
                                        hadAnyActionTaken = true
                                        onApplyCandidateFix(candidate, restoreStock)
                                    },
                                    onKeepZeroAndClearBatches = {
                                        hadAnyActionTaken = true
                                        onKeepZeroAndClearBatches(candidate)
                                    },
                                    onEditProduct = onEditProduct?.let { editFn ->
                                        { editFn(candidate.originalProduct) }
                                    },
                                    onDismiss = {
                                        hadAnyActionTaken = true
                                        onDismissCandidate(candidate)
                                    },
                                    onUndismiss = {
                                        onUndismissCandidate(candidate)
                                    }
                                )
                            }
                        }
                    }

                    // Footer Actions
                    HorizontalDivider(color = appColors.cardBorder)
                    Surface(color = appColors.cardSurface) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!showDismissed && inspection.activeCount > 0) {
                                val nonStockCandidates = remember(inspection.activeCandidates) {
                                    inspection.activeCandidates.filter { it.hasSafeMetadataFix }
                                }
                                if (nonStockCandidates.isNotEmpty()) {
                                    Button(
                                        onClick = {
                                            hadAnyActionTaken = true
                                            onFixSafeAll(nonStockCandidates)
                                        },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = appColors.navyPrimary,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("recovery_fix_safe_all_button")
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Text(
                                                text = if (isBn) {
                                                    "নিরাপদ মেরামত (${nonStockCandidates.size})"
                                                } else {
                                                    "Fix Safe Details (${nonStockCandidates.size})"
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        hadAnyActionTaken = true
                                        onDismissAll(inspection.activeCandidates)
                                    },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("recovery_dismiss_all_button")
                                ) {
                                    Text(
                                        text = if (isBn) "সব উপেক্ষা করুন" else "Dismiss All",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }

                            TextButton(
                                onClick = onDismissRequest,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("recovery_done_button")
                            ) {
                                Text(
                                    text = if (isBn) "সম্পন্ন" else "Done",
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.navyPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecoveryCandidateCard(
    candidate: ProductRecoveryCandidate,
    isBn: Boolean,
    isBusy: Boolean,
    onApplyFix: (restoreStockFromBatches: Boolean) -> Unit,
    onKeepZeroAndClearBatches: () -> Unit,
    onEditProduct: (() -> Unit)?,
    onDismiss: () -> Unit,
    onUndismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val orig = candidate.originalProduct
    val proposed = candidate.proposedProduct
    val unitLabel = orig.unitType.ifBlank { "piece" }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recovery_candidate_card_${candidate.productId}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(
            1.dp,
            if (candidate.hasZeroStockWithBatch) appColors.warningAccent.copy(alpha = 0.55f)
            else appColors.cardBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Product identity + optional Edit button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = candidate.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaLine = buildList {
                        orig.category.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                        orig.barcode.trim().takeIf { it.isNotEmpty() }?.let { add("SKU: $it") }
                    }.joinToString(" • ")
                    if (metaLine.isNotEmpty()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (onEditProduct != null) {
                    IconButton(
                        onClick = onEditProduct,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("recovery_edit_${candidate.productId}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = if (isBn) "পণ্য সম্পাদনা করুন" else "Edit product",
                            tint = appColors.navyPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Issue Pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                candidate.issues.forEach { issue ->
                    val (label, bgColor, fgColor) = when (issue) {
                        RecoveryIssueType.ZERO_STOCK_WITH_BATCH -> Triple(
                            if (isBn) "স্টক ০ কিন্তু ব্যাচে ${ExpiryUtils.formatCompactQty(candidate.activeBatchTotalQty)} $unitLabel"
                            else "Stock 0 vs ${ExpiryUtils.formatCompactQty(candidate.activeBatchTotalQty)} $unitLabel in batches",
                            appColors.lightGoldTint,
                            appColors.warningAccent
                        )
                        RecoveryIssueType.MISSING_NAME -> Triple(
                            if (isBn) "নাম খালি" else "Blank Name",
                            appColors.lightRedTint,
                            appColors.dangerAccent
                        )
                        RecoveryIssueType.MISSING_COST -> Triple(
                            if (isBn) "ক্রয়মূল্য ₹০" else "Missing Cost",
                            appColors.lightGoldTint,
                            appColors.navyPrimary
                        )
                        RecoveryIssueType.MISSING_SELLING_PRICE -> Triple(
                            if (isBn) "বিক্রয়মূল্য ₹০" else "Missing Price",
                            appColors.lightGoldTint,
                            appColors.navyPrimary
                        )
                        RecoveryIssueType.CATALOG_METADATA -> Triple(
                            if (isBn) "ক্যাটালগ তথ্য" else "Catalog Details",
                            appColors.infoTint,
                            appColors.infoAccent
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = bgColor
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = fgColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Proposed Changes / Mismatch Detail Box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(appColors.background)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (candidate.hasZeroStockWithBatch) {
                    Text(
                        text = if (isBn) {
                            "বর্তমান স্টক: ০ $unitLabel • ${candidate.activeBatchCount}টি সক্রিয় ব্যাচে আছে ${ExpiryUtils.formatCompactQty(candidate.activeBatchTotalQty)} $unitLabel"
                        } else {
                            "Current Stock: 0 $unitLabel • ${candidate.activeBatchCount} active batch(es) hold ${ExpiryUtils.formatCompactQty(candidate.activeBatchTotalQty)} $unitLabel"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary
                    )
                    Text(
                        text = if (isBn) {
                            "পণ্যটি বিক্রি শেষ হয়ে থাকলে 'স্টক ০ রাখুন (ব্যাচ পরিষ্কার)' চাপুন, আর সত্যিই স্টক থাকলে 'স্টক ফেরত আনুন' চাপুন।"
                        } else {
                            "If this item is genuinely sold out, clear its old leftover batches so stock stays 0. Restore stock only if those batches are still on your shelf."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textSecondary
                    )
                }

                if (RecoveryIssueType.MISSING_NAME in candidate.issues) {
                    Text(
                        text = if (isBn) "নাম: (খালি) → ${proposed.nameEn}" else "Name: (Blank) → ${proposed.nameEn}",
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textPrimary
                    )
                }
                if (RecoveryIssueType.MISSING_COST in candidate.issues) {
                    Text(
                        text = if (isBn) {
                            "ক্রয়মূল্য: ₹0 → ₹${StockTransferEngine.formatUnitPrice(proposed.costPrice)}"
                        } else {
                            "Cost Price: ₹0 → ₹${StockTransferEngine.formatUnitPrice(proposed.costPrice)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textPrimary
                    )
                }
                if (RecoveryIssueType.MISSING_SELLING_PRICE in candidate.issues) {
                    Text(
                        text = if (isBn) {
                            "বিক্রয়মূল্য: ₹0 → ₹${StockTransferEngine.formatUnitPrice(proposed.sellingPrice)}"
                        } else {
                            "Selling Price: ₹0 → ₹${StockTransferEngine.formatUnitPrice(proposed.sellingPrice)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textPrimary
                    )
                }
            }

            // Action Buttons
            if (candidate.isDismissed) {
                OutlinedButton(
                    onClick = onUndismiss,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("recovery_undismiss_${candidate.productId}")
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "তালিকায় ফিরিয়ে আনুন" else "Restore to Review List",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else if (candidate.hasZeroStockWithBatch) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onKeepZeroAndClearBatches,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.navyPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("recovery_clear_batches_${candidate.productId}")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "স্টক ০ রাখুন (ব্যাচ পরিষ্কার)" else "Keep 0 Stock (Clear Batches)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = { onApplyFix(true) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("recovery_restore_stock_${candidate.productId}")
                    ) {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) {
                                "স্টক ফেরত আনুন (+${ExpiryUtils.formatCompactQty(candidate.activeBatchTotalQty)})"
                            } else {
                                "Restore Stock (+${ExpiryUtils.formatCompactQty(candidate.activeBatchTotalQty)})"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    TextButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("recovery_dismiss_${candidate.productId}")
                    ) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "উপেক্ষা করুন" else "Dismiss",
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onApplyFix(false) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = appColors.navyPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("recovery_apply_fix_${candidate.productId}")
                    ) {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "সংশোধন প্রয়োগ করুন" else "Apply Fix",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("recovery_dismiss_${candidate.productId}")
                    ) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "উপেক্ষা" else "Dismiss",
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}
