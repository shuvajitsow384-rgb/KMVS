package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.PosCartLogic
import com.example.util.ProductVariantParser
import com.example.util.SaleCostCalculator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosVariantBottomSheet(
    product: Product,
    variants: List<BarcodeVariant>,
    isBn: Boolean,
    onDismissRequest: () -> Unit,
    onSelectVariant: (unitType: String, unitPrice: Double, costPrice: Double, mrp: Double, variantBarcode: String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bulkTiers = remember(product.bulkUnitType, product.bulkQuantity, product.bulkPrice, product.barcodeVariantsJson) {
        ProductVariantParser.parseBulkTiers(product)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = appColors.cardSurface,
        modifier = Modifier.testTag("pos_variant_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val displayName = if (isBn && product.nameBn.isNotBlank()) product.nameBn else product.nameEn
                    Text(
                        text = displayName.ifBlank { product.nameBn },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val stockColor = when {
                        product.lowStockDismissed && product.currentStock <= product.lowStockThreshold -> appColors.textSecondary
                        product.currentStock <= 0.0 -> appColors.dangerAccent
                        product.currentStock <= product.lowStockThreshold -> appColors.warningAccent
                        else -> appColors.successGreen
                    }
                    Text(
                        text = if (isBn) {
                            "ভেরিয়েন্ট নির্বাচন করুন • মজুদ: ${PosCartLogic.formatCleanNumber(product.currentStock)} ${product.unitType}"
                        } else {
                            "Choose Variant • Stock: ${PosCartLogic.formatCleanNumber(product.currentStock)} ${product.unitType}"
                        },
                        fontSize = adaptiveBodySize(12.5.sp, 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = stockColor
                    )
                }

                IconButton(
                    onClick = onDismissRequest,
                    modifier = Modifier.testTag("pos_variant_sheet_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                        tint = appColors.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (product.sellingPrice > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectVariant(
                                    product.unitType.ifBlank { "piece" },
                                    product.sellingPrice,
                                    product.costPrice,
                                    product.mrp,
                                    ""
                                )
                            }
                            .testTag("variant_option_standard")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "সাধারণ (${product.unitType})" else "Standard (${product.unitType})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = adaptiveBodySize(14.sp),
                                    color = appColors.textPrimary
                                )
                                if (product.barcode.isNotBlank()) {
                                    Text(
                                        text = product.barcode,
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "₹${"%.2f".format(product.sellingPrice)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (product.mrp > product.sellingPrice) {
                                    Text(
                                        text = "MRP ₹${"%.2f".format(product.mrp)}",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary,
                                        textDecoration = TextDecoration.LineThrough
                                    )
                                }
                            }
                        }
                    }
                }

                if (bulkTiers.isNotEmpty()) {
                    Text(
                        text = if (isBn) "প্যাক ও বাল্ক টায়ার" else "Bulk & Pack Tiers",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.tierAccent,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    bulkTiers.forEachIndexed { idx, tier ->
                        val tierUnitKey = PosCartLogic.resolveSelectableUnitForBulkTier(product, tier)
                        val tierTitle = tier.name.ifBlank {
                            ProductVariantParser.formatBulkTierUnitKey(tier, product.unitType)
                        }
                        val deductText = ProductVariantParser.formatStockMultiplierLabel(
                            packQty = tier.effectivePackQty(),
                            baseUnit = product.unitType,
                            isBn = isBn
                        )
                        val resolvedTierCost = if (tier.costPrice > 0.0) {
                            tier.costPrice
                        } else {
                            SaleCostCalculator.resolveUnitCost(product, tierUnitKey, tier.barcode)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = appColors.bottomBarSelectedPill.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, appColors.tierAccent.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectVariant(
                                        tierUnitKey,
                                        tier.unitPrice,
                                        resolvedTierCost,
                                        tier.mrp,
                                        tier.barcode
                                    )
                                }
                                .testTag("bulk_tier_option_$idx")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tierTitle,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = adaptiveBodySize(14.sp),
                                        color = appColors.textPrimary
                                    )
                                    Text(
                                        text = deductText,
                                        fontSize = 11.5.sp,
                                        color = appColors.tierAccent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (tier.barcode.isNotBlank()) {
                                        Text(
                                            text = tier.barcode,
                                            fontSize = 11.5.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "₹${"%.2f".format(tier.unitPrice)}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = appColors.tierAccent
                                    )
                                    if (tier.mrp > tier.unitPrice && tier.unitPrice > 0.0) {
                                        Text(
                                            text = "MRP ₹${"%.2f".format(tier.mrp)}",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary,
                                            textDecoration = TextDecoration.LineThrough
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (variants.isNotEmpty()) {
                    Text(
                        text = if (isBn) "বারকোড ভেরিয়েন্ট" else "Barcode Variants",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                variants.forEachIndexed { index, variant ->
                    val variantLabel = variant.name.ifBlank {
                        variant.unitLabel.ifBlank {
                            if (isBn) "ভেরিয়েন্ট ${index + 1}" else "Variant ${index + 1}"
                        }
                    }
                    val deductText = ProductVariantParser.formatStockMultiplierLabel(
                        packQty = if (variant.packQty > 0.0) variant.packQty else 1.0,
                        baseUnit = product.unitType,
                        isBn = isBn
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectVariant(
                                    variantLabel,
                                    variant.unitPrice,
                                    variant.costPrice,
                                    variant.mrp,
                                    variant.barcode
                                )
                            }
                            .testTag("variant_option_$index")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = variantLabel,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = adaptiveBodySize(14.sp),
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = deductText,
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (variant.barcode.isNotBlank()) {
                                    Text(
                                        text = variant.barcode,
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "₹${"%.2f".format(variant.unitPrice)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (variant.mrp > variant.unitPrice && variant.unitPrice > 0.0) {
                                    Text(
                                        text = "MRP ₹${"%.2f".format(variant.mrp)}",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary,
                                        textDecoration = TextDecoration.LineThrough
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

@Composable
fun PosViewStockDialog(
    product: Product,
    batches: List<ProductBatch>,
    isBn: Boolean,
    onEditProduct: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isOutOfStock = product.currentStock <= 0.0
    val isLowStock = !isOutOfStock && com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(product)
    val isDismissedLowStock = com.example.util.LowStockAlertPolicy.isDismissedLowStockAlert(product)
    val stockColor = when {
        isDismissedLowStock -> appColors.textSecondary
        isOutOfStock -> appColors.dangerAccent
        isLowStock -> appColors.warningAccent
        else -> appColors.successGreen
    }
    val stockBg = when {
        isDismissedLowStock -> appColors.elevatedSurface
        isOutOfStock -> appColors.lightRedTint
        isLowStock -> appColors.lightGoldTint
        else -> appColors.lightGreenTint
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .padding(16.dp)
                    .testTag("pos_view_stock_dialog"),
                shape = RoundedCornerShape(20.dp),
                color = appColors.cardSurface,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(appColors.elevatedSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (product.imageUri.isNotBlank()) {
                                SafeBase64OrAsyncImage(
                                    imageData = product.imageUri,
                                    contentDescription = product.nameEn,
                                    contentScale = ContentScale.Crop,
                                    maxDimensionPx = 160,
                                    preferRgb565 = true,
                                    modifier = Modifier.fillMaxSize(),
                                    fallbackContent = {
                                        Icon(
                                            imageVector = Icons.Default.Inventory2,
                                            contentDescription = null,
                                            tint = appColors.textMuted,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Inventory2,
                                    contentDescription = null,
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = product.nameBn.ifBlank { product.nameEn },
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = appColors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (product.nameEn.isNotBlank() && product.nameBn.isNotBlank()) {
                                Text(
                                    text = product.nameEn,
                                    fontSize = 12.5.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (product.category.isNotBlank()) {
                                Text(
                                    text = product.category,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        IconButton(onClick = onDismissRequest) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                tint = appColors.textSecondary
                            )
                        }
                    }

                    // Current stock highlight card
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = stockBg,
                        border = BorderStroke(1.dp, stockColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .background(stockColor, CircleShape)
                                )
                                Column {
                                    Text(
                                        text = if (isBn) "বর্তমান মজুদ" else "Current Stock",
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = "${PosCartLogic.formatCleanNumber(product.currentStock)} ${product.unitType}",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = stockColor
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (isBn) "কম স্টক সীমা" else "Low Limit",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                                Text(
                                    text = "${PosCartLogic.formatCleanNumber(product.lowStockThreshold)} ${product.unitType}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                            }
                        }
                    }

                    // Pricing & Pack summary
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StockInfoRow(
                                label = if (isBn) "বিক্রয় মূল্য" else "Retail Price",
                                value = "₹${PosCartLogic.formatCleanNumber(product.sellingPrice)} / ${product.unitType}"
                            )
                            if (product.wholesalePrice > 0.0) {
                                StockInfoRow(
                                    label = if (isBn) "পাইকারি মূল্য" else "Wholesale Price",
                                    value = "₹${PosCartLogic.formatCleanNumber(product.wholesalePrice)}"
                                )
                            }
                            if (product.mrp > 0.0) {
                                StockInfoRow(
                                    label = "MRP",
                                    value = "₹${PosCartLogic.formatCleanNumber(product.mrp)}"
                                )
                            }
                            if (product.costPrice > 0.0) {
                                StockInfoRow(
                                    label = if (isBn) "ক্রয় মূল্য" else "Cost Price",
                                    value = "₹${PosCartLogic.formatCleanNumber(product.costPrice)}"
                                )
                            }
                            if (product.secondaryUnitType.isNotBlank() && product.secondaryUnitRatio > 1.0) {
                                val secPrice = if (product.boxPrice > 0.0) product.boxPrice else product.sellingPrice * product.secondaryUnitRatio
                                StockInfoRow(
                                    label = product.secondaryUnitType,
                                    value = "₹${PosCartLogic.formatCleanNumber(secPrice)} (${PosCartLogic.formatCleanNumber(product.secondaryUnitRatio)} ${product.unitType})"
                                )
                            }
                            if (product.barcode.isNotBlank()) {
                                StockInfoRow(
                                    label = if (isBn) "বারকোড" else "Barcode",
                                    value = product.barcode
                                )
                            }
                        }
                    }

                    val activeBatches = remember(batches) { batches.filter { it.quantity > 0.0005 } }
                    if (activeBatches.isNotEmpty()) {
                        HorizontalDivider(color = appColors.divider)
                        Text(
                            text = if (isBn) "ব্যাচ ও মেয়াদ (${activeBatches.size})" else "Stock Batches (${activeBatches.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.textPrimary
                        )
                        activeBatches.take(4).forEach { batch ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = batch.expiryDate.ifBlank { if (isBn) "মেয়াদ নেই" else "No expiry" },
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )
                                Text(
                                    text = "${PosCartLogic.formatCleanNumber(batch.quantity)} ${product.unitType}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onDismissRequest()
                                onEditProduct()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("pos_view_stock_edit_button")
                        ) {
                            Icon(imageVector = Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "সম্পাদনা" else "Edit Item", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onDismissRequest,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "ঠিক আছে" else "Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StockInfoRow(label: String, value: String) {
    val appColors = MaterialTheme.appColors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = appColors.textSecondary
        )
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = appColors.textPrimary
        )
    }
}
