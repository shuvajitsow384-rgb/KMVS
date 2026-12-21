package com.example.ui.components

import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BulkTierInputSnapshot
import com.example.util.ProductFormValidator
import com.example.util.ProductVariantParser
import com.example.util.ProductVariantRecord
import com.example.util.VariantInputSnapshot
import com.example.util.VariantPackSizeHelper
import java.util.Locale
import kotlin.math.abs

/**
 * Focused quick modal opened directly from Stock cards to add/edit/scan/delete
 * Barcode Variants (with unit & stock deduction multiplier) AND Bulk / Pack Tiers
 * (with fractional qty, MRP, and barcode) without scrolling through the full Edit Product form.
 */
@Composable
fun QuickManageVariantsDialog(
    product: Product,
    existingProducts: List<Product>,
    initialTab: Int = 0, // 0 = Barcode Variants, 1 = Bulk & Pack Tiers
    onSaveProduct: (Product) -> Unit,
    onDismissRequest: () -> Unit
) {
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()
    val appColors = MaterialTheme.appColors
    val cleanBaseUnit = product.unitType.trim().ifBlank { "piece" }
    val primaryNorm = cleanBaseUnit.lowercase(Locale.ROOT)
    val productDisplayName = product.nameBn.ifBlank { product.nameEn }

    var activeTab by remember(product.id, initialTab) { mutableIntStateOf(initialTab) }

    val variantPresets = remember(cleanBaseUnit) {
        VariantPackSizeHelper.variantPresetsForBaseUnit(cleanBaseUnit)
    }
    val bulkPresets = remember(cleanBaseUnit) {
        VariantPackSizeHelper.bulkPresetsForBaseUnit(cleanBaseUnit)
    }

    val existingSecondary = remember(product.id, product.barcodeVariantsJson) {
        ProductVariantParser.parseSecondaryPackagingRecord(product)
    }
    val existingSecondaryBarcode = existingSecondary?.barcode.orEmpty()

    // Initial variants (non-bulk, non-secondary)
    val variants = remember(product.id, product.barcodeVariantsJson) {
        mutableStateListOf<EditableBarcodeVariant>().apply {
            ProductVariantParser.parseRawJson(product.barcodeVariantsJson)
                .filter { !it.isBulkTier && !it.isSecondaryTier }
                .forEach { rec ->
                    add(
                        EditableBarcodeVariant.fromRecord(
                            rec = rec,
                            baseUnit = cleanBaseUnit,
                            baseSell = product.sellingPrice,
                            baseCost = product.costPrice,
                            baseMrp = product.mrp
                        )
                    )
                }
        }
    }

    // Initial bulk tiers
    val initialParsedBulk = remember(product.id, product.bulkUnitType, product.bulkQuantity, product.bulkPrice, product.barcodeVariantsJson) {
        ProductVariantParser.parseBulkTiers(product)
    }
    val initialPrimaryBulk = remember(initialParsedBulk) { initialParsedBulk.firstOrNull { it.isPrimaryBulk } }

    var bulkUnitType by remember(product.id) { mutableStateOf(product.bulkUnitType) }
    var bulkQuantity by remember(product.id) { mutableStateOf(ProductFormValidator.formatCleanNumber(product.bulkQuantity)) }
    var bulkPrice by remember(product.id) { mutableStateOf(ProductFormValidator.formatCleanNumber(product.bulkPrice)) }
    var bulkMrp by remember(product.id) { mutableStateOf(ProductFormValidator.formatCleanNumber(initialPrimaryBulk?.mrp ?: 0.0)) }
    var bulkBarcode by remember(product.id) { mutableStateOf(initialPrimaryBulk?.barcode.orEmpty()) }
    var isPrimaryBulkPriceAuto by remember(product.id) {
        mutableStateOf(
            product.bulkPrice <= 0.0 ||
                (product.bulkQuantity > 0.0 && VariantPackSizeHelper.matchesScaledPrice(product.bulkPrice, product.sellingPrice, product.bulkQuantity))
        )
    }
    var isPrimaryBulkMrpAuto by remember(product.id) {
        val m = initialPrimaryBulk?.mrp ?: 0.0
        mutableStateOf(
            m <= 0.0 ||
                (product.bulkQuantity > 0.0 && VariantPackSizeHelper.matchesScaledPrice(m, product.mrp, product.bulkQuantity))
        )
    }

    val extraBulkTiers = remember(product.id, initialParsedBulk) {
        mutableStateListOf<EditableBulkTier>().apply {
            initialParsedBulk.filter { !it.isPrimaryBulk }.forEach { tier ->
                val tQty = tier.effectivePackQty()
                add(
                    EditableBulkTier(
                        unitType = tier.unitLabel.ifBlank { tier.name },
                        quantityText = ProductFormValidator.formatCleanNumber(tQty),
                        priceText = ProductFormValidator.formatCleanNumber(tier.unitPrice),
                        mrpText = ProductFormValidator.formatCleanNumber(tier.mrp),
                        barcode = tier.barcode,
                        isPriceAutoScaled = tier.unitPrice <= 0.0 ||
                            VariantPackSizeHelper.matchesScaledPrice(tier.unitPrice, product.sellingPrice, tQty),
                        isMrpAutoScaled = tier.mrp <= 0.0 ||
                            VariantPackSizeHelper.matchesScaledPrice(tier.mrp, product.mrp, tQty)
                    )
                )
            }
        }
    }

    var scanForVariantIdx by remember { mutableStateOf<Int?>(null) }
    var scanForPrimaryBulk by remember { mutableStateOf(false) }
    var scanForExtraBulkIdx by remember { mutableStateOf<Int?>(null) }
    var errorBanner by remember { mutableStateOf<String?>(null) }

    val variantSnapshots = variants.map {
        VariantInputSnapshot(
            name = it.name,
            barcode = it.barcode,
            sellingPriceText = it.sellingPriceText,
            costPriceText = it.costPriceText,
            mrpText = it.mrpText,
            packQtyText = it.packQtyText,
            unitLabel = it.unitLabel
        )
    }
    val extraBulkSnapshots = extraBulkTiers.map {
        BulkTierInputSnapshot(
            unitType = it.unitType,
            quantityText = it.quantityText,
            priceText = it.priceText,
            mrpText = it.mrpText,
            barcode = it.barcode
        )
    }

    val conflicts = remember(
        product.barcode, existingSecondaryBarcode, variantSnapshots, bulkBarcode, extraBulkSnapshots, existingProducts, product.id, isBn
    ) {
        ProductFormValidator.findBarcodeConflicts(
            mainBarcode = product.barcode,
            variantBarcodes = variantSnapshots.map { it.barcode },
            existingProducts = existingProducts,
            editingProductId = product.id,
            isBengali = isBn,
            primaryBulkBarcode = bulkBarcode,
            extraBulkBarcodes = extraBulkSnapshots.map { it.barcode },
            secondaryBarcode = existingSecondaryBarcode
        )
    }

    val fieldErrors = remember(
        product, bulkUnitType, bulkQuantity, bulkPrice, bulkMrp, bulkBarcode, extraBulkSnapshots,
        variantSnapshots, conflicts, isBn
    ) {
        ProductFormValidator.validateMoreDetailsFields(
            unitType = product.unitType,
            sellingPrice = product.sellingPrice,
            currentStock = product.currentStock,
            secondaryUnitType = product.secondaryUnitType,
            secondaryUnitRatioText = ProductFormValidator.formatCleanNumber(product.secondaryUnitRatio),
            secondaryPackPriceText = "",
            wholesaleMinQtyText = "",
            wholesalePriceText = "",
            piecesPerBoxText = if (product.piecesPerBox > 0) product.piecesPerBox.toString() else "",
            boxPriceText = ProductFormValidator.formatCleanNumber(product.boxPrice),
            boxMrpText = ProductFormValidator.formatCleanNumber(product.boxMrp),
            bulkUnitType = bulkUnitType,
            bulkQuantityText = bulkQuantity,
            bulkPriceText = bulkPrice,
            isOnlineVisible = false,
            onlineMinOrderQtyText = "",
            onlineMaxOrderQtyText = "",
            variants = variantSnapshots,
            variantBarcodeConflicts = conflicts.variantConflictMessages,
            isBengali = isBn,
            bulkMrpText = bulkMrp,
            bulkBarcodeText = bulkBarcode,
            bulkBarcodeConflict = conflicts.primaryBulkConflictMessage,
            extraBulkTiers = extraBulkSnapshots,
            extraBulkBarcodeConflicts = conflicts.extraBulkConflictMessages
        )
    }

    fun saveAndClose() {
        if (fieldErrors.hasVariantsError) {
            activeTab = 0
            errorBanner = fieldErrors.firstErrorMessage
            return
        }
        if (fieldErrors.hasBulkError) {
            activeTab = 1
            errorBanner = fieldErrors.firstErrorMessage
            return
        }

        val variantRecords = variants.map { v ->
            ProductVariantRecord(
                barcode = v.barcode.trim(),
                name = v.name.trim(),
                unitPrice = v.sellingPriceText.trim().toDoubleOrNull() ?: 0.0,
                costPrice = v.costPriceText.trim().toDoubleOrNull() ?: 0.0,
                mrp = v.mrpText.trim().toDoubleOrNull() ?: 0.0,
                packQty = v.packQtyText.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0,
                unitLabel = v.unitLabel.trim(),
                tierType = ProductVariantParser.TIER_TYPE_VARIANT,
                isPrimaryBulk = false
            )
        }
        val bulkRecords = buildList {
            val hasPrimary = bulkUnitType.isNotBlank() ||
                (bulkQuantity.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                (bulkPrice.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                (bulkMrp.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                bulkBarcode.isNotBlank()
            if (hasPrimary) {
                add(
                    ProductVariantRecord(
                        barcode = bulkBarcode.trim(),
                        name = bulkUnitType.trim(),
                        unitPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0,
                        costPrice = 0.0,
                        mrp = bulkMrp.trim().toDoubleOrNull() ?: 0.0,
                        packQty = bulkQuantity.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0,
                        unitLabel = bulkUnitType.trim(),
                        tierType = ProductVariantParser.TIER_TYPE_BULK,
                        isPrimaryBulk = true
                    )
                )
            }
            extraBulkTiers.forEach { tier ->
                val used = tier.unitType.isNotBlank() ||
                    (tier.quantityText.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                    (tier.priceText.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                    (tier.mrpText.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                    tier.barcode.isNotBlank()
                if (used) {
                    add(
                        ProductVariantRecord(
                            barcode = tier.barcode.trim(),
                            name = tier.unitType.trim(),
                            unitPrice = tier.priceText.trim().toDoubleOrNull() ?: 0.0,
                            costPrice = 0.0,
                            mrp = tier.mrpText.trim().toDoubleOrNull() ?: 0.0,
                            packQty = tier.quantityText.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0,
                            unitLabel = tier.unitType.trim(),
                            tierType = ProductVariantParser.TIER_TYPE_BULK,
                            isPrimaryBulk = false
                        )
                    )
                }
            }
        }
        val serializedJson = ProductVariantParser.serializeToJson(
            variants = variantRecords,
            bulkTiers = bulkRecords,
            baseUnit = cleanBaseUnit,
            productCostPrice = product.costPrice,
            secondaryTier = existingSecondary
        )
        val updated = product.copy(
            bulkUnitType = bulkUnitType.trim(),
            bulkQuantity = bulkQuantity.trim().toDoubleOrNull() ?: 0.0,
            bulkPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0,
            barcodeVariantsJson = serializedJson,
            needsSync = true
        )
        onSaveProduct(updated)
    }

    if (scanForVariantIdx != null) {
        val idx = scanForVariantIdx!!
        BarcodeScannerDialog(
            onDismissRequest = { scanForVariantIdx = null },
            onBarcodeScanned = { code ->
                if (idx in variants.indices) {
                    variants[idx] = variants[idx].copy(barcode = code)
                }
                scanForVariantIdx = null
            }
        )
    }
    if (scanForPrimaryBulk) {
        BarcodeScannerDialog(
            onDismissRequest = { scanForPrimaryBulk = false },
            onBarcodeScanned = { code ->
                bulkBarcode = code
                scanForPrimaryBulk = false
            }
        )
    }
    if (scanForExtraBulkIdx != null) {
        val idx = scanForExtraBulkIdx!!
        BarcodeScannerDialog(
            onDismissRequest = { scanForExtraBulkIdx = null },
            onBarcodeScanned = { code ->
                if (idx in extraBulkTiers.indices) {
                    extraBulkTiers[idx] = extraBulkTiers[idx].copy(barcode = code)
                }
                scanForExtraBulkIdx = null
            }
        )
    }

    val safeInsets = WindowInsets.safeDrawing
        .union(WindowInsets.statusBars)
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.mandatorySystemGestures)

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true
        )
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            if (dialogWindow != null) {
                dialogWindow.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                dialogWindow.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            onDispose {}
        }
        BackHandler(enabled = true) { onDismissRequest() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.50f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                )
                .windowInsetsPadding(safeInsets)
                .imePadding()
                .padding(horizontal = if (isTablet) 24.dp else 10.dp, vertical = if (isTablet) 16.dp else 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .fillMaxHeight(if (isTablet) 0.90f else 0.92f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("quick_manage_variants_dialog"),
                shape = RoundedCornerShape(22.dp),
                color = appColors.background,
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Surface(color = appColors.cardSurface, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.QrCode2,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isBn) "ভেরিয়েন্ট ও প্যাক পরিচালনা" else "Variants & Pack Sizes",
                                        fontSize = 16.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$productDisplayName • ₹${ProductFormValidator.formatCleanNumber(product.sellingPrice)}/$cleanBaseUnit",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = onDismissRequest,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("close_quick_variants_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close")
                            }
                        }
                    }

                    // Segmented Tabs
                    val bulkCount = (if (bulkUnitType.isNotBlank() || (bulkPrice.toDoubleOrNull() ?: 0.0) > 0.0) 1 else 0) + extraBulkTiers.size
                    Surface(color = appColors.cardSurface, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickTabPill(
                                label = if (isBn) "বারকোড ভেরিয়েন্ট (${variants.size})" else "Barcode Variants (${variants.size})",
                                selected = activeTab == 0,
                                hasError = fieldErrors.hasVariantsError,
                                onClick = { activeTab = 0 },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("quick_variants_tab_variants")
                            )
                            QuickTabPill(
                                label = if (isBn) "বাল্ক / প্যাক স্তর ($bulkCount)" else "Bulk & Pack Tiers ($bulkCount)",
                                selected = activeTab == 1,
                                hasError = fieldErrors.hasBulkError,
                                onClick = { activeTab = 1 },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("quick_variants_tab_bulk")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                    // Body
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (activeTab == 0) {
                            if (variants.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = appColors.cardSurface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Inventory2,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text(
                                            text = if (isBn) "কোনো বারকোড ভেরিয়েন্ট নেই" else "No barcode variants yet",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "ভিন্ন প্যাক সাইজ, ওজন বা ফ্লেভারের নিজস্ব বারকোড ও স্টক গুণিতক যোগ করুন।"
                                            } else {
                                                "Add flavors, pack weights, or separate barcodes with automatic stock deduction."
                                            },
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                variants.forEachIndexed { idx, variant ->
                                    val nameErr = fieldErrors.variantNameErrors[idx]
                                    val barcodeErr = fieldErrors.variantBarcodeErrors[idx]
                                    val priceErr = fieldErrors.variantPriceErrors[idx]
                                    val costMrpErr = fieldErrors.variantCostMrpErrors[idx]
                                    val packQtyErr = fieldErrors.variantPackQtyErrors[idx]
                                    val hasErr = nameErr != null || barcodeErr != null || priceErr != null || costMrpErr != null || packQtyErr != null
                                    val parsedQty = variant.packQtyText.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
                                    val vUnitDisp = variant.unitLabel.trim().ifBlank { cleanBaseUnit }

                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                        border = BorderStroke(
                                            1.dp,
                                            if (hasErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "#${idx + 1} ${variant.name.ifBlank { if (isBn) "নতুন ভেরিয়েন্ট" else "New Variant" }}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                IconButton(
                                                    onClick = { variants.removeAt(idx) },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = "Delete variant",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }

                                            CompactOutlinedTextField(
                                                value = variant.name,
                                                onValueChange = {
                                                    variants[idx] = variant.copy(name = it)
                                                    errorBanner = null
                                                },
                                                label = if (isBn) "ভেরিয়েন্টের নাম *" else "Variant Name *",
                                                placeholder = "e.g. 500g Pouch / Masala 50g",
                                                errorText = nameErr,
                                                modifier = Modifier.fillMaxWidth()
                                            )

                                            CompactOutlinedTextField(
                                                value = variant.barcode,
                                                onValueChange = {
                                                    variants[idx] = variant.copy(barcode = it)
                                                    errorBanner = null
                                                },
                                                label = if (isBn) "ভেরিয়েন্ট বারকোড" else "Variant Barcode",
                                                errorText = barcodeErr,
                                                modifier = Modifier.fillMaxWidth(),
                                                trailingIcon = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(
                                                            onClick = {
                                                                val excluded = (variants.filterIndexed { i, _ -> i != idx }.map { it.barcode } +
                                                                    extraBulkTiers.map { it.barcode } + product.barcode + bulkBarcode + existingSecondaryBarcode).toSet()
                                                                variants[idx] = variant.copy(
                                                                    barcode = ProductFormValidator.generateUniqueBarcode(existingProducts, excluded)
                                                                )
                                                            },
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        ) {
                                                            Icon(Icons.Default.AutoAwesome, contentDescription = "Generate barcode", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                        }
                                                        IconButton(
                                                            onClick = { scanForVariantIdx = idx },
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        ) {
                                                            Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan barcode", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                        }
                                                    }
                                                }
                                            )

                                            PackPresetChipRow(
                                                presets = variantPresets,
                                                activeBasePackQty = variant.packQtyText.trim().toDoubleOrNull(),
                                                activeUnitLabel = variant.unitLabel,
                                                isBn = isBn,
                                                onSelectPreset = { preset ->
                                                    variants[idx] = variant.applyPreset(
                                                        preset = preset,
                                                        baseUnit = cleanBaseUnit,
                                                        baseSell = product.sellingPrice,
                                                        baseCost = product.costPrice,
                                                        baseMrp = product.mrp
                                                    )
                                                    errorBanner = null
                                                },
                                                tagPrefix = "quick_variant_${idx}_preset"
                                            )

                                            UnitQuickChipRow(
                                                options = ProductFormValidator.VARIANT_UNIT_OPTIONS,
                                                selectedUnit = variant.unitLabel,
                                                onSelectUnit = { u ->
                                                    variants[idx] = variant.onUnitChanged(u, cleanBaseUnit)
                                                    errorBanner = null
                                                }
                                            )

                                            val isSubUnit = VariantPackSizeHelper.isSubUnitConverted(variant.unitLabel, cleanBaseUnit)
                                            val qtyFieldUnit = if (isSubUnit) variant.unitLabel.trim() else cleanBaseUnit
                                            val packDescriptor = VariantPackSizeHelper.formatPackUnitDescriptor(
                                                basePackQty = parsedQty,
                                                unitLabel = variant.unitLabel,
                                                baseUnit = cleanBaseUnit,
                                                isBn = isBn
                                            )
                                            val packPriceHelper = VariantPackSizeHelper.formatPackPriceHelper(
                                                basePackQty = parsedQty,
                                                unitLabel = variant.unitLabel,
                                                baseUnit = cleanBaseUnit,
                                                isBn = isBn
                                            )

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CompactOutlinedTextField(
                                                    value = variant.unitLabel,
                                                    onValueChange = { u ->
                                                        variants[idx] = variant.onUnitChanged(u, cleanBaseUnit)
                                                        errorBanner = null
                                                    },
                                                    label = if (isBn) "একক" else "Unit",
                                                    placeholder = cleanBaseUnit,
                                                    helperText = if (isSubUnit) {
                                                        if (isBn) "স্বয়ংক্রিয় $cleanBaseUnit রূপান্তর" else "Auto-converts to $cleanBaseUnit"
                                                    } else null,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                CompactOutlinedTextField(
                                                    value = variant.displayQtyText,
                                                    onValueChange = { qtyText ->
                                                        variants[idx] = variant.onDisplayQtyChanged(
                                                            newDisplayText = qtyText,
                                                            baseUnit = cleanBaseUnit,
                                                            baseSell = product.sellingPrice,
                                                            baseCost = product.costPrice,
                                                            baseMrp = product.mrp
                                                        )
                                                        errorBanner = null
                                                    },
                                                    label = if (isBn) "প্যাক পরিমাণ ($qtyFieldUnit)" else "Pack Qty ($qtyFieldUnit)",
                                                    placeholder = if (isSubUnit) "250 or 500" else "1 or 0.5",
                                                    helperText = ProductVariantParser.formatStockMultiplierLabel(parsedQty, cleanBaseUnit, isBn),
                                                    errorText = packQtyErr,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    modifier = Modifier.weight(1f),
                                                    fieldModifier = Modifier.testTag("quick_variant_qty_input_$idx")
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CompactOutlinedTextField(
                                                    value = variant.sellingPriceText,
                                                    onValueChange = {
                                                        variants[idx] = variant.onSellingPriceChanged(it, product.sellingPrice)
                                                        errorBanner = null
                                                    },
                                                    label = if (isBn) "বিক্রি ₹ *" else "Sell ₹ *",
                                                    helperText = packPriceHelper,
                                                    errorText = priceErr,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    modifier = Modifier.weight(1f),
                                                    fieldModifier = Modifier.testTag("quick_variant_sell_input_$idx")
                                                )
                                                CompactOutlinedTextField(
                                                    value = variant.costPriceText,
                                                    onValueChange = {
                                                        variants[idx] = variant.onCostPriceChanged(it, product.costPrice)
                                                        errorBanner = null
                                                    },
                                                    label = if (isBn) "কেনা ₹" else "Cost ₹",
                                                    helperText = packPriceHelper,
                                                    errorText = costMrpErr,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    modifier = Modifier.weight(1f),
                                                    fieldModifier = Modifier.testTag("quick_variant_cost_input_$idx")
                                                )
                                                CompactOutlinedTextField(
                                                    value = variant.mrpText,
                                                    onValueChange = {
                                                        variants[idx] = variant.onMrpChanged(it, product.mrp)
                                                        errorBanner = null
                                                    },
                                                    label = "MRP ₹",
                                                    helperText = if (variant.mrpText.isNotBlank()) packPriceHelper else null,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }

                                            VariantPricingResetChip(
                                                variant = variant,
                                                baseSell = product.sellingPrice,
                                                baseCost = product.costPrice,
                                                baseMrp = product.mrp,
                                                isBn = isBn,
                                                onFixUnscaledCost = {
                                                    variants[idx] = variant.fixCostToScaled(product.costPrice)
                                                    errorBanner = null
                                                },
                                                onResetAllToScaled = {
                                                    variants[idx] = variant.resetPricesToScaled(
                                                        baseSell = product.sellingPrice,
                                                        baseCost = product.costPrice,
                                                        baseMrp = product.mrp
                                                    )
                                                    errorBanner = null
                                                }
                                            )

                                            val vSell = variant.sellingPriceText.toDoubleOrNull() ?: 0.0
                                            val vCost = variant.costPriceText.toDoubleOrNull() ?: 0.0
                                            val effectiveBaseCost = when {
                                                vCost > 0.0 -> vCost / parsedQty
                                                product.costPrice > 0.0 -> product.costPrice
                                                else -> 0.0
                                            }
                                            val variantMetrics = ProductFormValidator.calculatePackProfitMetrics(
                                                packPrice = vSell,
                                                packQuantity = parsedQty,
                                                baseCostPrice = effectiveBaseCost,
                                                retailSellingPrice = product.sellingPrice
                                            )
                                            if (variantMetrics != null) {
                                                RateHintPill(
                                                    text = ProductFormValidator.formatPackProfitBadgeText(
                                                        metrics = variantMetrics,
                                                        packUnitLabel = packDescriptor,
                                                        baseUnitLabel = cleanBaseUnit,
                                                        isBn = isBn,
                                                        isSingleBaseUnit = abs(parsedQty - 1.0) <= 1e-4,
                                                        packQuantity = parsedQty
                                                    ),
                                                    isWarning = variantMetrics.isSellingBelowCost
                                                )
                                            }
                                            val perBase = ProductVariantParser.formatRatePerBaseUnit(vSell, parsedQty, cleanBaseUnit)
                                            if (perBase != null && abs(parsedQty - 1.0) > 1e-4) {
                                                RateHintPill(
                                                    text = "${ProductVariantParser.formatStockMultiplierLabel(parsedQty, cleanBaseUnit, isBn)} • $perBase"
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    val excluded = (variants.map { it.barcode } +
                                        extraBulkTiers.map { it.barcode } +
                                        product.barcode + bulkBarcode + existingSecondaryBarcode).toSet()
                                    val autoBarcode = ProductFormValidator.generateUniqueBarcode(existingProducts, excluded)
                                    variants.add(
                                        EditableBarcodeVariant.createNew(
                                            barcode = autoBarcode,
                                            baseUnit = cleanBaseUnit,
                                            baseSell = product.sellingPrice,
                                            baseCost = product.costPrice,
                                            baseMrp = product.mrp
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_add_variant_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isBn) "নতুন বারকোড ভেরিয়েন্ট যোগ করুন" else "Add Barcode Variant", fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            // Bulk / Pack Tiers Tab
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = BorderStroke(
                                    1.dp,
                                    if (fieldErrors.bulkUnitError != null || fieldErrors.bulkQtyError != null || fieldErrors.bulkPriceError != null || fieldErrors.bulkMrpError != null || fieldErrors.bulkBarcodeError != null) {
                                        MaterialTheme.colorScheme.error
                                    } else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBn) "প্রাথমিক প্যাক / বাল্ক স্তর (#১)" else "Primary Pack / Bulk Tier (#1)",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (bulkUnitType.isNotBlank() || bulkQuantity.isNotBlank() || bulkPrice.isNotBlank() || bulkMrp.isNotBlank() || bulkBarcode.isNotBlank()) {
                                            TextButton(
                                                onClick = {
                                                    bulkUnitType = ""
                                                    bulkQuantity = ""
                                                    bulkPrice = ""
                                                    bulkMrp = ""
                                                    bulkBarcode = ""
                                                    isPrimaryBulkPriceAuto = true
                                                    isPrimaryBulkMrpAuto = true
                                                }
                                            ) {
                                                Text(if (isBn) "মুছুন" else "Clear", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                            }
                                        }
                                    }

                                    PackPresetChipRow(
                                        presets = bulkPresets,
                                        activeBasePackQty = bulkQuantity.trim().toDoubleOrNull(),
                                        activeUnitLabel = bulkUnitType,
                                        isBn = isBn,
                                        onSelectPreset = { preset ->
                                            bulkUnitType = preset.unitLabel
                                            bulkQuantity = ProductFormValidator.formatCleanNumber(preset.basePackQty)
                                            if ((isPrimaryBulkPriceAuto || bulkPrice.isBlank()) && product.sellingPrice > 0.0) {
                                                bulkPrice = VariantPackSizeHelper.formatScaledPrice(product.sellingPrice, preset.basePackQty)
                                                isPrimaryBulkPriceAuto = true
                                            }
                                            if ((isPrimaryBulkMrpAuto || bulkMrp.isBlank()) && product.mrp > 0.0) {
                                                bulkMrp = VariantPackSizeHelper.formatScaledPrice(product.mrp, preset.basePackQty)
                                                isPrimaryBulkMrpAuto = true
                                            }
                                            errorBanner = null
                                        },
                                        tagPrefix = "quick_primary_bulk_preset"
                                    )

                                    UnitQuickChipRow(
                                        options = ProductFormValidator.BULK_UNIT_OPTIONS,
                                        selectedUnit = bulkUnitType,
                                        disabledUnits = setOf(primaryNorm),
                                        onSelectUnit = { bulkUnitType = it; errorBanner = null }
                                    )

                                    CompactOutlinedTextField(
                                        value = bulkUnitType,
                                        onValueChange = { bulkUnitType = it; errorBanner = null },
                                        label = if (isBn) "প্যাক / বাল্ক একক" else "Pack / Bulk Unit",
                                        placeholder = "packet / pouch / bag / carton",
                                        errorText = fieldErrors.bulkUnitError,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CompactOutlinedTextField(
                                            value = bulkQuantity,
                                            onValueChange = { qtyText ->
                                                bulkQuantity = qtyText
                                                val parsed = qtyText.trim().toDoubleOrNull()
                                                if (parsed != null && parsed > 0.0) {
                                                    if (isPrimaryBulkPriceAuto && product.sellingPrice > 0.0) {
                                                        bulkPrice = VariantPackSizeHelper.formatScaledPrice(product.sellingPrice, parsed)
                                                    }
                                                    if (isPrimaryBulkMrpAuto && product.mrp > 0.0) {
                                                        bulkMrp = VariantPackSizeHelper.formatScaledPrice(product.mrp, parsed)
                                                    }
                                                }
                                                errorBanner = null
                                            },
                                            label = if (isBn) "পরিমাণ ($cleanBaseUnit)" else "Bulk Qty ($cleanBaseUnit)",
                                            placeholder = "0.5 or 24",
                                            errorText = fieldErrors.bulkQtyError,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompactOutlinedTextField(
                                            value = bulkPrice,
                                            onValueChange = { priceText ->
                                                bulkPrice = priceText
                                                val q = bulkQuantity.trim().toDoubleOrNull() ?: 0.0
                                                val p = priceText.trim().toDoubleOrNull()
                                                isPrimaryBulkPriceAuto = priceText.isBlank() ||
                                                    (q > 0.0 && p != null && VariantPackSizeHelper.matchesScaledPrice(p, product.sellingPrice, q))
                                                errorBanner = null
                                            },
                                            label = if (isBn) "দাম ₹" else "Bulk Price ₹",
                                            placeholder = "0.00",
                                            errorText = fieldErrors.bulkPriceError,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CompactOutlinedTextField(
                                            value = bulkMrp,
                                            onValueChange = { mrpText ->
                                                bulkMrp = mrpText
                                                val q = bulkQuantity.trim().toDoubleOrNull() ?: 0.0
                                                val m = mrpText.trim().toDoubleOrNull()
                                                isPrimaryBulkMrpAuto = mrpText.isBlank() ||
                                                    (q > 0.0 && m != null && VariantPackSizeHelper.matchesScaledPrice(m, product.mrp, q))
                                                errorBanner = null
                                            },
                                            label = if (isBn) "প্যাক MRP ₹" else "Pack MRP ₹",
                                            placeholder = "Optional",
                                            errorText = fieldErrors.bulkMrpError,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(0.85f)
                                        )
                                        CompactOutlinedTextField(
                                            value = bulkBarcode,
                                            onValueChange = { bulkBarcode = it; errorBanner = null },
                                            label = if (isBn) "প্যাক বারকোড" else "Pack Barcode",
                                            placeholder = "Optional",
                                            errorText = fieldErrors.bulkBarcodeError,
                                            modifier = Modifier.weight(1.35f),
                                            trailingIcon = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(
                                                        onClick = {
                                                            val excluded = (variants.map { it.barcode } + extraBulkTiers.map { it.barcode } + product.barcode + existingSecondaryBarcode).toSet()
                                                            bulkBarcode = ProductFormValidator.generateUniqueBarcode(existingProducts, excluded)
                                                        },
                                                        modifier = Modifier.minimumInteractiveComponentSize()
                                                    ) {
                                                        Icon(Icons.Default.AutoAwesome, contentDescription = "Generate barcode", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                    }
                                                    IconButton(
                                                        onClick = { scanForPrimaryBulk = true },
                                                        modifier = Modifier.minimumInteractiveComponentSize()
                                                    ) {
                                                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan barcode", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        )
                                    }

                                    val pQty = bulkQuantity.toDoubleOrNull() ?: 0.0
                                    val pPrice = bulkPrice.toDoubleOrNull() ?: 0.0
                                    val primaryBulkMetrics = ProductFormValidator.calculatePackProfitMetrics(
                                        packPrice = pPrice,
                                        packQuantity = pQty,
                                        baseCostPrice = product.costPrice,
                                        retailSellingPrice = product.sellingPrice
                                    )
                                    ProductVariantParser.formatRatePerBaseUnit(pPrice, pQty, cleanBaseUnit)?.let { rateLabel ->
                                        RateHintPill(
                                            text = rateLabel,
                                            isWarning = primaryBulkMetrics?.isHigherThanRetail ?: false
                                        )
                                    }
                                    if (primaryBulkMetrics != null) {
                                        val primaryBulkLabel = bulkUnitType.trim().ifBlank { if (isBn) "প্যাক" else "pack" }
                                        RateHintPill(
                                            text = ProductFormValidator.formatPackProfitBadgeText(
                                                metrics = primaryBulkMetrics,
                                                packUnitLabel = primaryBulkLabel,
                                                baseUnitLabel = cleanBaseUnit,
                                                isBn = isBn,
                                                isSingleBaseUnit = abs(pQty - 1.0) <= 1e-4,
                                                packQuantity = pQty
                                            ),
                                            isWarning = primaryBulkMetrics.isSellingBelowCost
                                        )
                                    }
                                }
                            }

                            extraBulkTiers.forEachIndexed { idx, tier ->
                                val tUnitErr = fieldErrors.extraBulkUnitErrors[idx]
                                val tQtyErr = fieldErrors.extraBulkQtyErrors[idx]
                                val tPriceErr = fieldErrors.extraBulkPriceErrors[idx]
                                val tMrpErr = fieldErrors.extraBulkMrpErrors[idx]
                                val tBarcodeErr = fieldErrors.extraBulkBarcodeErrors[idx]
                                val hasErr = tUnitErr != null || tQtyErr != null || tPriceErr != null || tMrpErr != null || tBarcodeErr != null

                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                    border = BorderStroke(
                                        1.dp,
                                        if (hasErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (isBn) "প্যাক / বাল্ক স্তর #${idx + 2}" else "Pack / Bulk Tier #${idx + 2}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.5.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            IconButton(
                                                onClick = { extraBulkTiers.removeAt(idx) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete tier", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }

                                        PackPresetChipRow(
                                            presets = bulkPresets,
                                            activeBasePackQty = tier.quantityText.trim().toDoubleOrNull(),
                                            activeUnitLabel = tier.unitType,
                                            isBn = isBn,
                                            onSelectPreset = { preset ->
                                                extraBulkTiers[idx] = tier.applyPreset(
                                                    preset = preset,
                                                    baseSell = product.sellingPrice,
                                                    baseMrp = product.mrp
                                                )
                                                errorBanner = null
                                            },
                                            tagPrefix = "quick_extra_bulk_${idx}_preset"
                                        )

                                        UnitQuickChipRow(
                                            options = ProductFormValidator.BULK_UNIT_OPTIONS,
                                            selectedUnit = tier.unitType,
                                            disabledUnits = setOf(primaryNorm),
                                            onSelectUnit = { extraBulkTiers[idx] = tier.copy(unitType = it) }
                                        )

                                        CompactOutlinedTextField(
                                            value = tier.unitType,
                                            onValueChange = { extraBulkTiers[idx] = tier.copy(unitType = it); errorBanner = null },
                                            label = if (isBn) "প্যাক / বাল্ক একক *" else "Pack / Bulk Unit *",
                                            errorText = tUnitErr,
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            CompactOutlinedTextField(
                                                value = tier.quantityText,
                                                onValueChange = { qtyText ->
                                                    extraBulkTiers[idx] = tier.onQuantityChanged(
                                                        newQtyText = qtyText,
                                                        baseSell = product.sellingPrice,
                                                        baseMrp = product.mrp
                                                    )
                                                    errorBanner = null
                                                },
                                                label = if (isBn) "পরিমাণ ($cleanBaseUnit) *" else "Qty ($cleanBaseUnit) *",
                                                placeholder = "0.5 or 5",
                                                errorText = tQtyErr,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f)
                                            )
                                            CompactOutlinedTextField(
                                                value = tier.priceText,
                                                onValueChange = { priceText ->
                                                    extraBulkTiers[idx] = tier.onPriceChanged(priceText, product.sellingPrice)
                                                    errorBanner = null
                                                },
                                                label = if (isBn) "দাম ₹ *" else "Price ₹ *",
                                                errorText = tPriceErr,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            CompactOutlinedTextField(
                                                value = tier.mrpText,
                                                onValueChange = { mrpText ->
                                                    extraBulkTiers[idx] = tier.onMrpChanged(mrpText, product.mrp)
                                                    errorBanner = null
                                                },
                                                label = if (isBn) "প্যাক MRP ₹" else "Pack MRP ₹",
                                                errorText = tMrpErr,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(0.85f)
                                            )
                                            CompactOutlinedTextField(
                                                value = tier.barcode,
                                                onValueChange = { extraBulkTiers[idx] = tier.copy(barcode = it); errorBanner = null },
                                                label = if (isBn) "প্যাক বারকোড" else "Pack Barcode",
                                                errorText = tBarcodeErr,
                                                modifier = Modifier.weight(1.35f),
                                                trailingIcon = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(
                                                            onClick = {
                                                                val excluded = (variants.map { it.barcode } +
                                                                    extraBulkTiers.filterIndexed { i, _ -> i != idx }.map { it.barcode } +
                                                                    product.barcode + bulkBarcode + existingSecondaryBarcode).toSet()
                                                                extraBulkTiers[idx] = tier.copy(
                                                                    barcode = ProductFormValidator.generateUniqueBarcode(existingProducts, excluded)
                                                                )
                                                            },
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        ) {
                                                            Icon(Icons.Default.AutoAwesome, contentDescription = "Generate barcode", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                        }
                                                        IconButton(
                                                            onClick = { scanForExtraBulkIdx = idx },
                                                            modifier = Modifier.minimumInteractiveComponentSize()
                                                        ) {
                                                            Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan barcode", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                        }
                                                    }
                                                }
                                            )
                                        }

                                        val tQty = tier.quantityText.toDoubleOrNull() ?: 0.0
                                        val tPrice = tier.priceText.toDoubleOrNull() ?: 0.0
                                        val extraBulkMetrics = ProductFormValidator.calculatePackProfitMetrics(
                                            packPrice = tPrice,
                                            packQuantity = tQty,
                                            baseCostPrice = product.costPrice,
                                            retailSellingPrice = product.sellingPrice
                                        )
                                        ProductVariantParser.formatRatePerBaseUnit(tPrice, tQty, cleanBaseUnit)?.let { rateLabel ->
                                            RateHintPill(
                                                text = rateLabel,
                                                isWarning = extraBulkMetrics?.isHigherThanRetail ?: false
                                            )
                                        }
                                        if (extraBulkMetrics != null) {
                                            val extraBulkLabel = tier.unitType.trim().ifBlank { if (isBn) "প্যাক" else "pack" }
                                            RateHintPill(
                                                text = ProductFormValidator.formatPackProfitBadgeText(
                                                    metrics = extraBulkMetrics,
                                                    packUnitLabel = extraBulkLabel,
                                                    baseUnitLabel = cleanBaseUnit,
                                                    isBn = isBn,
                                                    isSingleBaseUnit = abs(tQty - 1.0) <= 1e-4,
                                                    packQuantity = tQty
                                                ),
                                                isWarning = extraBulkMetrics.isSellingBelowCost
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { extraBulkTiers.add(EditableBulkTier()) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_add_bulk_tier_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isBn) "আরেকটি প্যাক / বাল্ক স্তর যোগ করুন" else "Add Pack / Bulk Tier", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (errorBanner != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = errorBanner!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                    // Footer
                    Surface(color = appColors.cardSurface, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onDismissRequest,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (isBn) "বাতিল" else "Cancel", fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { saveAndClose() },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("save_quick_variants_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text(
                                    text = if (isBn) "সংরক্ষণ করুন" else "Save Changes",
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
private fun QuickTabPill(
    label: String,
    selected: Boolean,
    hasError: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = when {
        hasError && selected -> MaterialTheme.colorScheme.error
        selected -> MaterialTheme.colorScheme.primary
        hasError -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.appColors.elevatedSurface
    }
    val content = when {
        hasError && selected -> MaterialTheme.colorScheme.onError
        selected -> MaterialTheme.colorScheme.onPrimary
        hasError -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = container,
        border = if (!selected) BorderStroke(1.dp, if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
