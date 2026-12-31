package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.ui.components.AddEditProductFormContent
import com.example.ui.theme.TABLET_MAX_CONTROL_WIDTH
import com.example.ui.theme.appColors
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.QrCode2
import com.example.util.ExpiryUrgency
import com.example.util.ExpiryUtils
import com.example.util.PhotoCompressor
import com.example.util.ProductVariantParser
import java.util.UUID

@Composable
fun StockTabletDetailPane(
    selectedProduct: Product?,
    allProducts: List<Product>,
    productBatches: List<ProductBatch>,
    paneMode: String, // "DETAIL", "EDIT", "ADD"
    prefillBarcodeForAdd: String?,
    isBn: Boolean,
    onEnterEditMode: () -> Unit,
    onEnterAddMode: () -> Unit,
    onExitFormMode: () -> Unit,
    onSaveProduct: (Product) -> Unit,
    onSaveAndAddAnother: ((Product) -> Unit)? = null,
    onStockIn: (Product) -> Unit,
    onStockOut: (Product) -> Unit,
    onManageBatches: (Product) -> Unit,
    onViewHistory: (Product) -> Unit,
    onPrintLabel: (Product) -> Unit,
    onFixStock: (Product) -> Unit,
    onDelete: (Product) -> Unit,
    onManageVariants: ((Product) -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.appColors.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("stock_tablet_detail_pane")
    ) {
        when (paneMode) {
            "ADD" -> {
                val draftProduct = remember(prefillBarcodeForAdd) {
                    prefillBarcodeForAdd?.let {
                        Product(id = UUID.randomUUID().toString(), barcode = it)
                    }
                }
                key("add_${prefillBarcodeForAdd.orEmpty()}") {
                    AddEditProductFormContent(
                        initialProduct = draftProduct,
                        isEditMode = false,
                        existingProducts = allProducts,
                        isEmbeddedPane = true,
                        onSaveProduct = onSaveProduct,
                        onSaveAndAddAnother = onSaveAndAddAnother,
                        onCancelOrClose = onExitFormMode
                    )
                }
            }

            "EDIT" -> {
                if (selectedProduct != null) {
                    key("edit_${selectedProduct.id}") {
                        AddEditProductFormContent(
                            initialProduct = selectedProduct,
                            isEditMode = true,
                            existingProducts = allProducts,
                            isEmbeddedPane = true,
                            onSaveProduct = onSaveProduct,
                            onCancelOrClose = onExitFormMode
                        )
                    }
                } else {
                    EmptyStockDetailPrompt(isBn = isBn, onAddClick = onEnterAddMode)
                }
            }

            else -> {
                if (selectedProduct == null) {
                    EmptyStockDetailPrompt(isBn = isBn, onAddClick = onEnterAddMode)
                } else {
                    ProductDetailBody(
                        product = selectedProduct,
                        productBatches = productBatches,
                        isBn = isBn,
                        onEditClick = onEnterEditMode,
                        onStockIn = { onStockIn(selectedProduct) },
                        onStockOut = { onStockOut(selectedProduct) },
                        onManageBatches = { onManageBatches(selectedProduct) },
                        onViewHistory = { onViewHistory(selectedProduct) },
                        onPrintLabel = { onPrintLabel(selectedProduct) },
                        onFixStock = { onFixStock(selectedProduct) },
                        onDelete = { onDelete(selectedProduct) },
                        onManageVariants = onManageVariants?.let { cb -> { cb(selectedProduct) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyStockDetailPrompt(
    isBn: Boolean,
    onAddClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = TABLET_MAX_CONTROL_WIDTH)
        ) {
            val appColors = MaterialTheme.appColors
            Icon(
                imageVector = Icons.Default.Inventory2,
                contentDescription = null,
                tint = appColors.textMuted,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (isBn) "বাম তালিকা থেকে কোনো পণ্য নির্বাচন করুন" else "Select a product to inspect or edit",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isBn) "মূল্য, স্টক, ব্যাচ এবং দ্রুত সম্পাদনা এখানে দেখা যাবে" else "Pricing breakdown, batch expiry, stock adjustments, and edit form appear here.",
                fontSize = 14.sp,
                color = appColors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onAddClick,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(max = TABLET_MAX_CONTROL_WIDTH)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBn) "নতুন পণ্য যোগ করুন" else "Add New Product", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductDetailBody(
    product: Product,
    productBatches: List<ProductBatch>,
    isBn: Boolean,
    onEditClick: () -> Unit,
    onStockIn: () -> Unit,
    onStockOut: () -> Unit,
    onManageBatches: () -> Unit,
    onViewHistory: () -> Unit,
    onPrintLabel: () -> Unit,
    onFixStock: () -> Unit,
    onDelete: () -> Unit,
    onManageVariants: (() -> Unit)? = null
) {
    val isLowStock = com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(product)
    val isDismissedLowStock = com.example.util.LowStockAlertPolicy.isDismissedLowStockAlert(product)
    val productMargin = com.example.util.ProductMarginCalculator.calculateProductMargin(product)
    val profitAmount = productMargin?.profitPerBaseUnit ?: 0.0
    val marginPercent = productMargin?.marginPercent
    val expiryBadge = remember(product.expiryDate, productBatches) {
        ExpiryUtils.getProductExpiryBadge(product, productBatches, thresholdDays = 30)
    }
    val parsedVariants = remember(product.barcodeVariantsJson, product.sellingPrice, product.costPrice, product.mrp) {
        ProductVariantParser.parseBarcodeVariants(product)
    }
    val parsedBulkTiers = remember(product.bulkUnitType, product.bulkQuantity, product.bulkPrice, product.barcodeVariantsJson) {
        ProductVariantParser.parseBulkTiers(product)
    }
    val variantCount = parsedVariants.size

    val appColors = MaterialTheme.appColors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header with thumbnail, names, Edit CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = appColors.elevatedSurface,
                modifier = Modifier.size(80.dp)
            ) {
                if (product.imageUri.isNotBlank()) {
                    com.example.ui.components.SafeBase64OrAsyncImage(
                        imageData = product.imageUri,
                        contentDescription = product.nameEn,
                        contentScale = ContentScale.Crop,
                        maxDimensionPx = 256,
                        preferRgb565 = true,
                        modifier = Modifier.fillMaxSize(),
                        fallbackContent = {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted, modifier = Modifier.size(34.dp))
                            }
                        }
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = appColors.textMuted, modifier = Modifier.size(34.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = product.nameEn.ifBlank { product.nameBn },
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                if (product.nameBn.isNotBlank() && product.nameEn.isNotBlank()) {
                    Text(
                        text = product.nameBn,
                        fontSize = 15.sp,
                        color = appColors.textSecondary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${product.category} • Unit: ${product.unitType}",
                    fontSize = 14.sp,
                    color = appColors.textSecondary
                )
                if (product.barcode.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.elevatedSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = product.barcode,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onEditClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("stock_detail_edit_button")
            ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBn) "সম্পাদনা" else "Edit", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Stock status banner
        val stockCardBg = when {
            isLowStock -> appColors.lightRedTint
            isDismissedLowStock -> appColors.elevatedSurface
            else -> appColors.lightGreenTint
        }
        val stockCardBorder = when {
            isLowStock -> appColors.dangerAccent.copy(alpha = 0.5f)
            isDismissedLowStock -> appColors.cardBorder
            else -> appColors.successGreen.copy(alpha = 0.45f)
        }
        val stockTint = when {
            isLowStock -> appColors.dangerAccent
            isDismissedLowStock -> appColors.textSecondary
            else -> appColors.successGreen
        }
        val stockStatusIcon = when {
            isLowStock -> Icons.Default.Warning
            isDismissedLowStock -> Icons.Default.Inventory2
            else -> Icons.Default.CheckCircle
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = stockCardBg,
            border = BorderStroke(1.dp, stockCardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = stockStatusIcon,
                        contentDescription = null,
                        tint = stockTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val stockStr = if (product.currentStock % 1.0 == 0.0) product.currentStock.toInt().toString() else product.currentStock.toString()
                    val secondaryText = if (product.secondaryUnitRatio > 1.0 && product.secondaryUnitType.isNotBlank() && product.currentStock >= 0) {
                        val fullSec = (product.currentStock / product.secondaryUnitRatio).toInt()
                        val rem = (product.currentStock % product.secondaryUnitRatio).toInt()
                        " (≈ $fullSec ${product.secondaryUnitType} + $rem ${product.unitType})"
                    } else ""
                    Text(
                        text = "Stock: $stockStr ${product.unitType}$secondaryText",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = stockTint
                    )
                }

                if (expiryBadge != null) {
                    val (expBg, expColor, expLabel) = when (expiryBadge.urgency) {
                        ExpiryUrgency.EXPIRED -> Triple(appColors.lightRedTint, appColors.dangerAccent, "Expired: ${expiryBadge.formattedDate}")
                        ExpiryUrgency.EXPIRING_SOON -> Triple(appColors.lightGoldTint, appColors.warningAccent, "Exp ${expiryBadge.daysRemaining}d: ${expiryBadge.formattedDate}")
                        else -> Triple(appColors.cardSurface, appColors.successGreen, "Exp: ${expiryBadge.formattedDate}")
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = expBg) {
                        Text(
                            text = expLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = expColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Pricing Breakdown Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
            border = BorderStroke(1.dp, appColors.cardBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isBn) "মূল্য ও লাভের বিবরণ" else "Pricing & Packaging Summary",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                HorizontalDivider(color = appColors.divider)
                DetailMetricRow("Selling Price", "₹${"%.2f".format(product.sellingPrice)} / ${product.unitType}", appColors.accentGold)
                DetailMetricRow("Cost Price", "₹${"%.2f".format(product.costPrice)}", appColors.textPrimary)
                if (product.mrp > 0) {
                    DetailMetricRow("MRP", "₹${"%.2f".format(product.mrp)}", appColors.textPrimary)
                }
                val profitValueText = if (marginPercent != null) {
                    "₹${"%.2f".format(profitAmount)} (${"%.1f".format(marginPercent)}%)"
                } else {
                    if (isBn) "কেনা দাম নেই" else "No cost price"
                }
                val profitColor = when {
                    marginPercent == null -> appColors.textSecondary
                    marginPercent < 0.0 -> MaterialTheme.colorScheme.error
                    else -> appColors.successGreen
                }
                DetailMetricRow("Estimated Profit", profitValueText, profitColor)
                DetailMetricRow("Low Stock Threshold", "${product.lowStockThreshold} ${product.unitType}", appColors.textSecondary)
                if (product.wholesalePrice > 0) {
                    DetailMetricRow(
                        "Wholesale Price",
                        "₹${"%.2f".format(product.wholesalePrice)} / ${product.unitType}",
                        appColors.successGreen
                    )
                }
                if (product.piecesPerBox > 0 && product.boxPrice > 0) {
                    DetailMetricRow("Box Price", "₹${"%.2f".format(product.boxPrice)} (${product.piecesPerBox} pcs/box)", appColors.infoAccent)
                }
                if (parsedBulkTiers.isNotEmpty()) {
                    parsedBulkTiers.forEachIndexed { idx, tier ->
                        val label = if (idx == 0) "Bulk / Pack Tier" else "Pack Tier #${idx + 1}"
                        DetailMetricRow(
                            label,
                            ProductVariantParser.formatChipLabel(tier, product.unitType),
                            MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (variantCount > 0) {
                    DetailMetricRow("Barcode Variants", "$variantCount configured", appColors.textPrimary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        parsedVariants.forEach { v ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = ProductVariantParser.formatChipLabel(v, product.unitType),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                DetailMetricRow("Active Batches", "${productBatches.size} batch(es)", appColors.textPrimary)
                DetailMetricRow("Online Store", if (product.isOnlineVisible) "Visible (${product.onlineMinOrderQty.toInt()}–${product.onlineMaxOrderQty.toInt()})" else "Hidden", appColors.textSecondary)
            }
        }

        // Primary Stock-IN / Stock-OUT actions (<= 600dp, >= 48dp touch target)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = TABLET_MAX_CONTROL_WIDTH),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onStockIn,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = appColors.lightGreenTint, contentColor = appColors.successGreen),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Stock-IN", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onStockOut,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = appColors.lightRedTint, contentColor = appColors.dangerAccent),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                Icon(Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Stock-OUT", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Secondary Actions Grid (2 columns, >= 48dp touch target, >= 14sp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = TABLET_MAX_CONTROL_WIDTH),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onManageBatches,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("🔶 Batches", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onViewHistory,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("History", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPrintLabel,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Print Label", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onFixStock,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Fix Stock", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (onManageVariants != null) {
                OutlinedButton(
                    onClick = onManageVariants,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("stock_detail_manage_variants_button")
                ) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    val countTotal = parsedVariants.size + parsedBulkTiers.size
                    Text(
                        text = if (isBn) {
                            if (countTotal > 0) "ভেরিয়েন্ট ও প্যাক ($countTotal)" else "ভেরিয়েন্ট ও প্যাক যোগ করুন"
                        } else {
                            if (countTotal > 0) "Manage Variants & Packs ($countTotal)" else "Add Variants & Packs"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            OutlinedButton(
                onClick = onDelete,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBn) "পণ্য মুছে ফেলুন" else "Delete Product", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DetailMetricRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.appColors.textSecondary
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}
