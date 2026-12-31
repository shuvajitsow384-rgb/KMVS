package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import androidx.core.content.ContextCompat
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.TABLET_MAX_CONTROL_WIDTH
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BulkTierInputSnapshot
import com.example.util.CategoryPolicy
import com.example.util.DualProductPhotoResult
import com.example.util.FormSectionTarget
import com.example.util.PhotoCompressor
import com.example.util.ProductFormErrorField
import com.example.util.ProductFormValidator
import com.example.util.ProductFullImageStore
import com.example.util.ProductVariantParser
import com.example.util.ProductVariantRecord
import com.example.util.VariantInputSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class BarcodeVariant(
    val barcode: String,
    val name: String,
    val unitPrice: Double,
    val costPrice: Double = 0.0,
    val mrp: Double = 0.0,
    val packQty: Double = 1.0,
    val unitLabel: String = "",
    val tierType: String = ProductVariantParser.TIER_TYPE_VARIANT,
    val isPrimaryBulk: Boolean = false
)

@Composable
fun AddEditProductDialog(
    initialProduct: Product? = null,
    isEditMode: Boolean = initialProduct != null && (initialProduct.nameEn.isNotBlank() || initialProduct.nameBn.isNotBlank()),
    existingProducts: List<Product> = emptyList(),
    managedCategories: List<String>? = null,
    externalCategorySelection: Pair<Int, String>? = null,
    externalCategoryRename: Triple<Int, String, String>? = null,
    onOpenCategoryManager: (() -> Unit)? = null,
    onSaveProduct: (Product) -> Unit,
    onSaveAndAddAnother: ((Product) -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val overlayHost = LocalFullScreenOverlayHost.current
    val currentView = LocalView.current
    val isHostedInsideDialog = findDialogWindowProvider(currentView) != null

    if (overlayHost != null && !isHostedInsideDialog) {
        val overlayToken = remember { Any() }
        val latestInitialProduct by rememberUpdatedState(initialProduct)
        val latestIsEditMode by rememberUpdatedState(isEditMode)
        val latestExistingProducts by rememberUpdatedState(existingProducts)
        val latestManagedCategories by rememberUpdatedState(managedCategories)
        val latestExternalCategorySelection by rememberUpdatedState(externalCategorySelection)
        val latestExternalCategoryRename by rememberUpdatedState(externalCategoryRename)
        val latestOnOpenCategoryManager by rememberUpdatedState(onOpenCategoryManager)
        val latestOnSave by rememberUpdatedState(onSaveProduct)
        val latestOnSaveAndAddAnother by rememberUpdatedState(onSaveAndAddAnother)
        val latestOnDismiss by rememberUpdatedState(onDismissRequest)

        DisposableEffect(overlayHost, overlayToken) {
            overlayHost.show(overlayToken) {
                var dismissRequestSignal by remember { mutableIntStateOf(0) }
                BackHandler(enabled = true) { dismissRequestSignal++ }
                AddEditProductModalBackdrop(
                    initialProduct = latestInitialProduct,
                    isEditMode = latestIsEditMode,
                    existingProducts = latestExistingProducts,
                    managedCategories = latestManagedCategories,
                    externalCategorySelection = latestExternalCategorySelection,
                    externalCategoryRename = latestExternalCategoryRename,
                    onOpenCategoryManager = latestOnOpenCategoryManager,
                    dismissRequestSignal = dismissRequestSignal,
                    onSaveProduct = { latestOnSave(it) },
                    onSaveAndAddAnother = latestOnSaveAndAddAnother,
                    onDismissRequest = { latestOnDismiss() }
                )
            }
            onDispose {
                overlayHost.dismiss(overlayToken)
            }
        }
    } else {
        var dismissRequestSignal by remember { mutableIntStateOf(0) }
        Dialog(
            onDismissRequest = { dismissRequestSignal++ },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            )
        ) {
            val view = LocalView.current
            DisposableEffect(view) {
                val dialogWindow = findDialogWindowProvider(view)?.window ?: (view.parent as? DialogWindowProvider)?.window
                if (dialogWindow != null) {
                    dialogWindow.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                    dialogWindow.setLayout(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                onDispose {}
            }

            AddEditProductModalBackdrop(
                initialProduct = initialProduct,
                isEditMode = isEditMode,
                existingProducts = existingProducts,
                managedCategories = managedCategories,
                externalCategorySelection = externalCategorySelection,
                externalCategoryRename = externalCategoryRename,
                onOpenCategoryManager = onOpenCategoryManager,
                dismissRequestSignal = dismissRequestSignal,
                onSaveProduct = onSaveProduct,
                onSaveAndAddAnother = onSaveAndAddAnother,
                onDismissRequest = onDismissRequest
            )
        }
    }
}

@Composable
private fun AddEditProductModalBackdrop(
    initialProduct: Product?,
    isEditMode: Boolean,
    existingProducts: List<Product>,
    managedCategories: List<String>?,
    externalCategorySelection: Pair<Int, String>?,
    externalCategoryRename: Triple<Int, String, String>?,
    onOpenCategoryManager: (() -> Unit)?,
    dismissRequestSignal: Int = 0,
    onSaveProduct: (Product) -> Unit,
    onSaveAndAddAnother: ((Product) -> Unit)?,
    onDismissRequest: () -> Unit
) {
    val isTablet = isTabletWidth()
    val safeModalInsets = WindowInsets.safeDrawing
        .union(WindowInsets.statusBars)
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.mandatorySystemGestures)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.50f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {} // Intentionally disabled: prevent accidental dismissal on backdrop tap
            )
            .windowInsetsPadding(safeModalInsets)
            .imePadding()
            .padding(
                horizontal = if (isTablet) 24.dp else 10.dp,
                vertical = if (isTablet) 16.dp else 12.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 700.dp)
                .fillMaxHeight(if (isTablet) 0.92f else 0.95f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.appColors.background,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ) {
            AddEditProductFormContent(
                initialProduct = initialProduct,
                isEditMode = isEditMode,
                existingProducts = existingProducts,
                managedCategories = managedCategories,
                externalCategorySelection = externalCategorySelection,
                externalCategoryRename = externalCategoryRename,
                onOpenCategoryManager = onOpenCategoryManager,
                isEmbeddedPane = false,
                dismissRequestSignal = dismissRequestSignal,
                onSaveProduct = onSaveProduct,
                onSaveAndAddAnother = onSaveAndAddAnother,
                onCancelOrClose = onDismissRequest
            )
        }
    }
}

private data class ProductFormDirtySnapshot(
    val nameEn: String,
    val nameBn: String,
    val category: String,
    val unitType: String,
    val costPrice: String,
    val sellingPrice: String,
    val mrp: String,
    val currentStock: String,
    val lowStockThreshold: String,
    val barcode: String,
    val imageUri: String,
    val expiryDate: String,
    val secondaryUnitType: String,
    val secondaryUnitRatio: String,
    val secondaryPackPrice: String,
    val secondaryBarcode: String,
    val wholesalePrice: String,
    val piecesPerBox: String,
    val boxPrice: String,
    val boxMrp: String,
    val bulkUnitType: String,
    val bulkQuantity: String,
    val bulkPrice: String,
    val bulkMrp: String,
    val bulkBarcode: String,
    val extraBulkTiers: List<EditableBulkTier>,
    val isOnlineVisible: Boolean,
    val onlineMinOrderQty: String,
    val onlineMaxOrderQty: String,
    val variants: List<EditableBarcodeVariant>
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AddEditProductFormContent(
    initialProduct: Product? = null,
    isEditMode: Boolean = initialProduct != null && (initialProduct.nameEn.isNotBlank() || initialProduct.nameBn.isNotBlank()),
    existingProducts: List<Product> = emptyList(),
    managedCategories: List<String>? = null,
    externalCategorySelection: Pair<Int, String>? = null,
    externalCategoryRename: Triple<Int, String, String>? = null,
    onOpenCategoryManager: (() -> Unit)? = null,
    isEmbeddedPane: Boolean = false,
    dismissRequestSignal: Int = 0,
    onSaveProduct: (Product) -> Unit,
    onSaveAndAddAnother: ((Product) -> Unit)? = null,
    onCancelOrClose: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }

    val fieldRequesters = remember {
        ProductFormErrorField.entries.associateWith { BringIntoViewRequester() }
    }

    var currentDraftId by remember {
        mutableStateOf(if (isEditMode) initialProduct?.id?.takeIf { it.isNotBlank() } else null)
    }
    val editingProductId = if (isEditMode) currentDraftId else null

    var showMoreDetails by remember { mutableStateOf(false) }
    var hasAttemptedSave by remember { mutableStateOf(false) }
    var formResetKey by remember { mutableIntStateOf(0) }

    // Core Quick-Add form states
    var nameEn by remember { mutableStateOf(initialProduct?.nameEn ?: "") }
    var nameBn by remember { mutableStateOf(initialProduct?.nameBn ?: "") }
    var hasUserEditedNameBn by remember { mutableStateOf(!initialProduct?.nameBn.isNullOrBlank()) }
    val defaultCategory = remember(managedCategories) {
        val list = managedCategories.orEmpty()
        list.firstOrNull { it.equals("Staples", ignoreCase = true) }
            ?: list.firstOrNull()
            ?: "Staples"
    }
    var category by remember {
        mutableStateOf(
            initialProduct?.category?.trim()?.ifBlank { defaultCategory } ?: defaultCategory
        )
    }

    LaunchedEffect(externalCategorySelection) {
        externalCategorySelection?.let { (_, picked) ->
            if (picked.isNotBlank()) category = picked
        }
    }
    LaunchedEffect(externalCategoryRename) {
        externalCategoryRename?.let { (_, oldName, replacementOrNewName) ->
            if (category.trim().equals(oldName, ignoreCase = true) && replacementOrNewName.isNotBlank()) {
                category = replacementOrNewName
            }
        }
    }
    var unitType by remember { mutableStateOf(initialProduct?.unitType?.ifBlank { "piece" } ?: "piece") }
    var costPrice by remember { mutableStateOf(ProductFormValidator.formatCostCleanNumber(initialProduct?.costPrice ?: 0.0)) }
    var sellingPrice by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.sellingPrice ?: 0.0)) }
    var mrp by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.mrp ?: 0.0)) }
    var currentStock by remember {
        mutableStateOf(
            if ((initialProduct?.currentStock ?: 0.0) > 0.0) {
                ProductFormValidator.formatCleanNumber(initialProduct!!.currentStock)
            } else "0"
        )
    }
    var lowStockThreshold by remember {
        mutableStateOf(
            ProductFormValidator.formatCleanNumber(initialProduct?.lowStockThreshold ?: 5.0).ifBlank { "5" }
        )
    }
    var barcode by remember { mutableStateOf(initialProduct?.barcode ?: "") }
    var imageUri by remember { mutableStateOf(initialProduct?.imageUri ?: "") }
    var expiryDate by remember { mutableStateOf(initialProduct?.expiryDate ?: "") }

    // More Details states
    val initialSecondaryAndBox = remember(initialProduct) {
        ProductFormValidator.resolveInitialSecondaryAndBoxPrices(initialProduct)
    }
    var secondaryUnitType by remember { mutableStateOf(initialProduct?.secondaryUnitType ?: "") }
    var secondaryUnitRatio by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.secondaryUnitRatio ?: 0.0)) }
    var secondaryPackPrice by remember { mutableStateOf(initialSecondaryAndBox.first) }
    var secondaryBarcode by remember {
        mutableStateOf(initialProduct?.let { ProductVariantParser.parseSecondaryBarcode(it) }.orEmpty())
    }
    var wholesalePrice by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.wholesalePrice ?: 0.0)) }
    var wholesaleMinQty by remember { mutableStateOf("") }
    var piecesPerBox by remember {
        mutableStateOf(
            if ((initialProduct?.piecesPerBox ?: 0) > 0) initialProduct!!.piecesPerBox.toString() else ""
        )
    }
    var boxPrice by remember { mutableStateOf(initialSecondaryAndBox.second) }
    var boxMrp by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.boxMrp ?: 0.0)) }
    val initialParsedBulkTiers = remember(initialProduct) {
        initialProduct?.let { ProductVariantParser.parseBulkTiers(it) }.orEmpty()
    }
    val initialPrimaryBulkMeta = remember(initialParsedBulkTiers) {
        initialParsedBulkTiers.firstOrNull { it.isPrimaryBulk }
    }
    var bulkUnitType by remember { mutableStateOf(initialProduct?.bulkUnitType ?: "") }
    var bulkQuantity by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.bulkQuantity ?: 0.0)) }
    var bulkPrice by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.bulkPrice ?: 0.0)) }
    var bulkMrp by remember {
        mutableStateOf(ProductFormValidator.formatCleanNumber(initialPrimaryBulkMeta?.mrp ?: 0.0))
    }
    var bulkBarcode by remember {
        mutableStateOf(initialPrimaryBulkMeta?.barcode.orEmpty())
    }
    val extraBulkTiers = remember {
        mutableStateListOf<EditableBulkTier>().apply {
            val initSell = initialProduct?.sellingPrice ?: 0.0
            val initMrp = initialProduct?.mrp ?: 0.0
            initialParsedBulkTiers.filter { !it.isPrimaryBulk }.forEach { tier ->
                val tQty = tier.effectivePackQty()
                add(
                    EditableBulkTier(
                        unitType = tier.unitLabel.ifBlank { tier.name },
                        quantityText = ProductFormValidator.formatCleanNumber(tQty),
                        priceText = ProductFormValidator.formatCleanNumber(tier.unitPrice),
                        mrpText = ProductFormValidator.formatCleanNumber(tier.mrp),
                        barcode = tier.barcode,
                        isPriceAutoScaled = tier.unitPrice <= 0.0 ||
                            com.example.util.VariantPackSizeHelper.matchesScaledPrice(tier.unitPrice, initSell, tQty),
                        isMrpAutoScaled = tier.mrp <= 0.0 ||
                            com.example.util.VariantPackSizeHelper.matchesScaledPrice(tier.mrp, initMrp, tQty)
                    )
                )
            }
        }
    }

    // Default "Show in Online Store" to ON for new products
    var isOnlineVisible by remember {
        mutableStateOf(if (isEditMode) (initialProduct?.isOnlineVisible ?: true) else true)
    }
    var onlineMinOrderQty by remember {
        mutableStateOf(
            ProductFormValidator.formatCleanNumber(initialProduct?.onlineMinOrderQty ?: 1.0).ifBlank { "1" }
        )
    }
    val initialOnlineMaxOrder = remember(initialProduct, isEditMode) {
        ProductFormValidator.resolveInitialOnlineMaxOrder(initialProduct, isEditMode)
    }
    var onlineMaxOrderQty by remember {
        mutableStateOf(initialOnlineMaxOrder.maxOrderText)
    }
    var isMaxOrderAutoSyncedToStock by remember {
        mutableStateOf(initialOnlineMaxOrder.isAutoSynced)
    }
    var isMaxOrderClampedByStock by remember {
        mutableStateOf(initialOnlineMaxOrder.wasClamped)
    }
    var expandErrorSignal by remember { mutableIntStateOf(0) }

    val variants = remember {
        mutableStateListOf<EditableBarcodeVariant>().apply {
            val initBaseUnit = initialProduct?.unitType?.trim()?.ifBlank { "piece" } ?: "piece"
            val initSell = initialProduct?.sellingPrice ?: 0.0
            val initCost = initialProduct?.costPrice ?: 0.0
            val initMrp = initialProduct?.mrp ?: 0.0
            ProductVariantParser.parseRawJson(initialProduct?.barcodeVariantsJson)
                .filter { !it.isBulkTier && !it.isSecondaryTier }
                .forEach { rec ->
                    add(
                        EditableBarcodeVariant.fromRecord(
                            rec = rec,
                            baseUnit = initBaseUnit,
                            baseSell = initSell,
                            baseCost = initCost,
                            baseMrp = initMrp
                        )
                    )
                }
        }
    }

    var showScannerForBarcode by remember { mutableStateOf(false) }
    var showScannerForSecondary by remember { mutableStateOf(false) }
    var showScannerForPrimaryBulk by remember { mutableStateOf(false) }
    var showScannerForExtraBulkIndex by remember { mutableStateOf<Int?>(null) }
    var showScannerForVariantIndex by remember { mutableStateOf<Int?>(null) }
    var showExpiryDatePicker by remember { mutableStateOf(false) }
    var showDiscardChangesDialog by remember { mutableStateOf(false) }
    var cameraPermissionNotice by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun captureCurrentDirtySnapshot(): ProductFormDirtySnapshot = ProductFormDirtySnapshot(
        nameEn = nameEn.trim(),
        nameBn = nameBn.trim(),
        category = category.trim(),
        unitType = unitType.trim(),
        costPrice = costPrice.trim(),
        sellingPrice = sellingPrice.trim(),
        mrp = mrp.trim(),
        currentStock = currentStock.trim(),
        lowStockThreshold = lowStockThreshold.trim(),
        barcode = barcode.trim(),
        imageUri = imageUri.trim(),
        expiryDate = expiryDate.trim(),
        secondaryUnitType = secondaryUnitType.trim(),
        secondaryUnitRatio = secondaryUnitRatio.trim(),
        secondaryPackPrice = secondaryPackPrice.trim(),
        secondaryBarcode = secondaryBarcode.trim(),
        wholesalePrice = wholesalePrice.trim(),
        piecesPerBox = piecesPerBox.trim(),
        boxPrice = boxPrice.trim(),
        boxMrp = boxMrp.trim(),
        bulkUnitType = bulkUnitType.trim(),
        bulkQuantity = bulkQuantity.trim(),
        bulkPrice = bulkPrice.trim(),
        bulkMrp = bulkMrp.trim(),
        bulkBarcode = bulkBarcode.trim(),
        extraBulkTiers = extraBulkTiers.toList(),
        isOnlineVisible = isOnlineVisible,
        onlineMinOrderQty = onlineMinOrderQty.trim(),
        onlineMaxOrderQty = onlineMaxOrderQty.trim(),
        variants = variants.toList()
    )

    var initialDirtySnapshot by remember { mutableStateOf(captureCurrentDirtySnapshot()) }
    val hasUnsavedChanges = captureCurrentDirtySnapshot() != initialDirtySnapshot

    fun requestCloseOrDiscard() {
        if (hasUnsavedChanges) {
            showDiscardChangesDialog = true
        } else {
            onCancelOrClose()
        }
    }

    LaunchedEffect(dismissRequestSignal) {
        if (dismissRequestSignal > 0) {
            requestCloseOrDiscard()
        }
    }

    val isSubDialogOpen = showScannerForBarcode ||
        showScannerForSecondary ||
        showScannerForPrimaryBulk ||
        showScannerForExtraBulkIndex != null ||
        showScannerForVariantIndex != null ||
        showExpiryDatePicker ||
        showDiscardChangesDialog

    BackHandler(enabled = !isSubDialogOpen && (!isEmbeddedPane || hasUnsavedChanges)) {
        requestCloseOrDiscard()
    }

    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    val availableCategories = remember(managedCategories, storeInfoState.productCategories, storeInfoState.categoriesCustomized, existingProducts) {
        val base = managedCategories
            ?.let { CategoryPolicy.deduplicateCaseInsensitive(it) }
            ?: CategoryPolicy.resolveAvailableCategories(
                configuredCategories = storeInfoState.productCategories,
                categoriesCustomized = storeInfoState.categoriesCustomized,
                products = existingProducts
            )
        if (base.isEmpty()) CategoryPolicy.DEFAULT_CATEGORIES else base
    }

    // Derived live analytics
    val parsedSelling = sellingPrice.trim().toDoubleOrNull() ?: 0.0
    val parsedCost = costPrice.trim().toDoubleOrNull() ?: 0.0
    val parsedMrp = mrp.trim().toDoubleOrNull() ?: 0.0
    val parsedStock = (currentStock.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val cleanBaseUnit = unitType.trim().ifBlank { "piece" }
    val pluralBaseUnit = ProductFormValidator.pluralizeUnit(cleanBaseUnit)

    // Auto-sync Max Order Qty to current stock whenever stock or online visibility changes
    LaunchedEffect(parsedStock, isOnlineVisible) {
        if (isOnlineVisible) {
            val synced = ProductFormValidator.syncOnlineMaxOrderWithStock(
                currentMaxOrderText = onlineMaxOrderQty,
                currentStock = parsedStock,
                isAutoSynced = isMaxOrderAutoSyncedToStock
            )
            onlineMaxOrderQty = synced.maxOrderText
            isMaxOrderAutoSyncedToStock = synced.isAutoSynced
            isMaxOrderClampedByStock = synced.wasClamped
        } else {
            isMaxOrderClampedByStock = false
        }
    }

    val pricingMetrics by remember(parsedSelling, parsedCost, parsedMrp) {
        derivedStateOf {
            ProductFormValidator.calculatePricingMetrics(parsedSelling, parsedCost, parsedMrp)
        }
    }

    val tierRates by remember(
        parsedSelling, parsedCost, piecesPerBox, boxPrice, bulkQuantity, bulkPrice,
        wholesalePrice, secondaryUnitRatio, secondaryPackPrice
    ) {
        derivedStateOf {
            ProductFormValidator.calculateTierRates(
                sellingPrice = parsedSelling,
                costPrice = parsedCost,
                piecesPerBox = piecesPerBox.trim().toIntOrNull() ?: 0,
                boxPrice = boxPrice.trim().toDoubleOrNull() ?: 0.0,
                bulkQuantity = bulkQuantity.trim().toDoubleOrNull() ?: 0.0,
                bulkPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0,
                wholesalePrice = wholesalePrice.trim().toDoubleOrNull() ?: 0.0,
                secondaryUnitRatio = secondaryUnitRatio.trim().toDoubleOrNull() ?: 0.0,
                secondaryPackPrice = secondaryPackPrice.trim().toDoubleOrNull() ?: 0.0
            )
        }
    }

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
    val variantBarcodesSnapshot = variantSnapshots.map { it.barcode }
    val extraBulkBarcodesSnapshot = extraBulkSnapshots.map { it.barcode }
    val barcodeConflicts = remember(
        barcode, secondaryBarcode, variantBarcodesSnapshot, bulkBarcode, extraBulkBarcodesSnapshot, existingProducts, editingProductId, isBn
    ) {
        ProductFormValidator.findBarcodeConflicts(
            mainBarcode = barcode,
            variantBarcodes = variantBarcodesSnapshot,
            existingProducts = existingProducts,
            editingProductId = editingProductId,
            isBengali = isBn,
            primaryBulkBarcode = bulkBarcode,
            extraBulkBarcodes = extraBulkBarcodesSnapshot,
            secondaryBarcode = secondaryBarcode
        )
    }

    val quickAddErrors = remember(
        nameEn, nameBn, sellingPrice, costPrice, mrp, currentStock, lowStockThreshold,
        expiryDate, barcodeConflicts.mainConflictMessage, hasAttemptedSave, isBn
    ) {
        ProductFormValidator.validateQuickAddFields(
            nameEn = nameEn,
            nameBn = nameBn,
            sellingPriceText = sellingPrice,
            costPriceText = costPrice,
            mrpText = mrp,
            currentStockText = currentStock,
            lowStockThresholdText = lowStockThreshold,
            expiryDateText = expiryDate,
            mainBarcodeConflict = barcodeConflicts.mainConflictMessage,
            includeRequiredErrors = hasAttemptedSave,
            isBengali = isBn
        )
    }

    val moreDetailsErrors = remember(
        unitType, parsedSelling, parsedStock,
        secondaryUnitType, secondaryUnitRatio, secondaryPackPrice, secondaryBarcode,
        wholesaleMinQty, wholesalePrice,
        piecesPerBox, boxPrice, boxMrp,
        bulkUnitType, bulkQuantity, bulkPrice, bulkMrp, bulkBarcode, extraBulkSnapshots,
        isOnlineVisible, onlineMinOrderQty, onlineMaxOrderQty,
        variantSnapshots, barcodeConflicts, isBn
    ) {
        ProductFormValidator.validateMoreDetailsFields(
            unitType = unitType,
            sellingPrice = parsedSelling,
            currentStock = parsedStock,
            secondaryUnitType = secondaryUnitType,
            secondaryUnitRatioText = secondaryUnitRatio,
            secondaryPackPriceText = secondaryPackPrice,
            wholesaleMinQtyText = wholesaleMinQty,
            wholesalePriceText = wholesalePrice,
            piecesPerBoxText = piecesPerBox,
            boxPriceText = boxPrice,
            boxMrpText = boxMrp,
            bulkUnitType = bulkUnitType,
            bulkQuantityText = bulkQuantity,
            bulkPriceText = bulkPrice,
            isOnlineVisible = isOnlineVisible,
            onlineMinOrderQtyText = onlineMinOrderQty,
            onlineMaxOrderQtyText = onlineMaxOrderQty,
            variants = variantSnapshots,
            variantBarcodeConflicts = barcodeConflicts.variantConflictMessages,
            isBengali = isBn,
            bulkMrpText = bulkMrp,
            bulkBarcodeText = bulkBarcode,
            bulkBarcodeConflict = barcodeConflicts.primaryBulkConflictMessage,
            extraBulkTiers = extraBulkSnapshots,
            extraBulkBarcodeConflicts = barcodeConflicts.extraBulkConflictMessages,
            secondaryBarcodeText = secondaryBarcode,
            secondaryBarcodeConflict = barcodeConflicts.secondaryConflictMessage
        )
    }

    val hasBoxValues = piecesPerBox.isNotBlank() || boxPrice.isNotBlank() || boxMrp.isNotBlank()
    val primaryDisabledUnits = remember(secondaryUnitType, bulkUnitType, hasBoxValues) {
        buildSet {
            secondaryUnitType.trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }?.let { add(it) }
            bulkUnitType.trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }?.let { add(it) }
            if (hasBoxValues) add("box")
        }
    }

    val configuredMoreSummary = remember(
        secondaryUnitType, secondaryUnitRatio, secondaryPackPrice, secondaryBarcode, wholesalePrice, wholesaleMinQty,
        piecesPerBox, boxPrice, bulkUnitType, bulkPrice, extraBulkTiers.size, variants.size, isOnlineVisible, isBn
    ) {
        buildList {
            if (secondaryUnitType.isNotBlank() ||
                (secondaryUnitRatio.toDoubleOrNull() ?: 0.0) > 0.0 ||
                (secondaryPackPrice.toDoubleOrNull() ?: 0.0) > 0.0 ||
                secondaryBarcode.isNotBlank()
            ) {
                add(if (isBn) "প্যাক" else "Secondary")
            }
            if ((wholesalePrice.toDoubleOrNull() ?: 0.0) > 0.0) {
                add(if (isBn) "পাইকারি" else "Wholesale")
            }
            if ((piecesPerBox.toIntOrNull() ?: 0) > 0 || (boxPrice.toDoubleOrNull() ?: 0.0) > 0.0) {
                add(if (isBn) "বক্স" else "Box")
            }
            val totalBulkCount = (if (bulkUnitType.isNotBlank() || (bulkPrice.toDoubleOrNull() ?: 0.0) > 0.0) 1 else 0) + extraBulkTiers.size
            if (totalBulkCount > 0) {
                add(
                    if (totalBulkCount > 1) {
                        if (isBn) "$totalBulkCount বাল্ক/প্যাক" else "$totalBulkCount Bulk Tiers"
                    } else {
                        if (isBn) "বাল্ক" else "Bulk"
                    }
                )
            }
            if (isOnlineVisible) {
                add(if (isBn) "অনলাইন" else "Online")
            }
            if (variants.isNotEmpty()) {
                add(if (isBn) "${variants.size} ভেরিয়েন্ট" else "${variants.size} Variants")
            }
        }
    }

    // Dual-resolution photo staging: holds the sharp 1000px full image generated from the ORIGINAL
    // camera/gallery file until Save commits it to ProductFullImageStore + Firestore product_full_images.
    var pendingFullPhoto by remember(initialProduct?.id, formResetKey) {
        mutableStateOf<DualProductPhotoResult?>(null)
    }
    var pendingCameraCapture by remember { mutableStateOf<Pair<File, Uri>?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pendingCameraCapture?.first?.let { tempFile ->
                runCatching { tempFile.delete() }
            }
        }
    }

    // Launchers: Gallery (zero-permission PickVisualMedia) & Full-Resolution Camera (TakePicture via FileProvider)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val dual = withContext(Dispatchers.IO) {
                    PhotoCompressor.compressUriToDualProductPhotos(context, uri)
                }
                if (dual != null) {
                    imageUri = dual.thumbnailBase64
                    pendingFullPhoto = dual
                    cameraPermissionNotice = null
                } else {
                    cameraPermissionNotice = if (isBn) {
                        "ছবিটি পড়া যায়নি। অনুগ্রহ করে অন্য একটি ছবি বেছে নিন।"
                    } else {
                        "Could not process this photo. Please try another image."
                    }
                }
            }
        }
    }

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capture = pendingCameraCapture
        pendingCameraCapture = null
        if (success && capture != null) {
            coroutineScope.launch {
                val dual = withContext(Dispatchers.IO) {
                    try {
                        PhotoCompressor.compressUriToDualProductPhotos(context, capture.second)
                    } finally {
                        runCatching { capture.first.delete() }
                    }
                }
                if (dual != null) {
                    imageUri = dual.thumbnailBase64
                    pendingFullPhoto = dual
                    cameraPermissionNotice = null
                } else {
                    cameraPermissionNotice = if (isBn) {
                        "ক্যামেরার ছবি সংরক্ষণ করা যায়নি। আবার চেষ্টা করুন।"
                    } else {
                        "Could not compress camera photo. Please try again."
                    }
                }
            }
        } else if (capture != null) {
            runCatching { capture.first.delete() }
        }
    }

    val launchFullResCamera = {
        pendingCameraCapture?.first?.let { oldFile -> runCatching { oldFile.delete() } }
        val created = runCatching { PhotoCompressor.createProductCameraTempFile(context) }.getOrNull()
        if (created != null) {
            pendingCameraCapture = created
            cameraPermissionNotice = null
            cameraCaptureLauncher.launch(created.second)
        } else {
            cameraPermissionNotice = if (isBn) {
                "ক্যামেরার জন্য ফাইল তৈরি করা যায়নি। আবার চেষ্টা করুন।"
            } else {
                "Could not prepare camera file. Please try again."
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchFullResCamera()
        } else {
            cameraPermissionNotice = if (isBn) {
                "ক্যামেরা দিয়ে ছবি তুলতে অনুমতির প্রয়োজন।"
            } else {
                "Camera permission denied. Enable camera access or use Gallery."
            }
        }
    }

    val onCaptureFromCamera = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchFullResCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun submitProduct(saveAndAddAnother: Boolean) {
        hasAttemptedSave = true
        val validation = ProductFormValidator.validateProductForm(
            nameEn = nameEn,
            nameBn = nameBn,
            sellingPriceText = sellingPrice,
            costPriceText = costPrice,
            mrpText = mrp,
            currentStockText = currentStock,
            lowStockThresholdText = lowStockThreshold,
            expiryDateText = expiryDate,
            secondaryUnitRatioText = secondaryUnitRatio,
            wholesaleMinQtyText = wholesaleMinQty,
            wholesalePriceText = wholesalePrice,
            piecesPerBoxText = piecesPerBox,
            boxPriceText = boxPrice,
            boxMrpText = boxMrp,
            bulkQuantityText = bulkQuantity,
            bulkPriceText = bulkPrice,
            isOnlineVisible = isOnlineVisible,
            onlineMinOrderQtyText = onlineMinOrderQty,
            onlineMaxOrderQtyText = onlineMaxOrderQty,
            mainBarcode = barcode,
            variants = variantSnapshots,
            existingProducts = existingProducts,
            editingProductId = editingProductId,
            isBengali = isBn,
            unitType = unitType,
            secondaryUnitType = secondaryUnitType,
            secondaryPackPriceText = secondaryPackPrice,
            bulkUnitType = bulkUnitType,
            bulkMrpText = bulkMrp,
            bulkBarcodeText = bulkBarcode,
            extraBulkTiers = extraBulkSnapshots,
            secondaryBarcodeText = secondaryBarcode
        )

        if (!validation.isValid) {
            errorMessage = validation.errorMessage
            val expandingMore = validation.targetSection == FormSectionTarget.MORE_DETAILS
            if (expandingMore) {
                showMoreDetails = true
                expandErrorSignal++
            }
            val targetField = validation.firstErrorField
            if (targetField != null) {
                coroutineScope.launch {
                    if (expandingMore) {
                        delay(200)
                    }
                    fieldRequesters[targetField]?.bringIntoView()
                }
            }
            return
        }

        val resolvedBaseUnit = unitType.trim().ifBlank { "piece" }
        val resolvedBaseCost = costPrice.trim().toDoubleOrNull() ?: 0.0
        val variantRecords = variants.map { v ->
            val packQtyVal = v.packQtyText.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
            ProductVariantRecord(
                barcode = v.barcode.trim(),
                name = v.name.trim(),
                unitPrice = v.sellingPriceText.trim().toDoubleOrNull() ?: 0.0,
                costPrice = v.costPriceText.trim().toDoubleOrNull() ?: 0.0,
                mrp = v.mrpText.trim().toDoubleOrNull() ?: 0.0,
                packQty = packQtyVal,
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
                val tierUsed = tier.unitType.isNotBlank() ||
                    (tier.quantityText.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                    (tier.priceText.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                    (tier.mrpText.trim().toDoubleOrNull() ?: 0.0) > 0.0 ||
                    tier.barcode.isNotBlank()
                if (tierUsed) {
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
        val parsedPiecesPerBox = piecesPerBox.trim().toIntOrNull() ?: 0
        val parsedBoxPrice = boxPrice.trim().toDoubleOrNull() ?: 0.0
        val parsedSecondaryPackPrice = secondaryPackPrice.trim().toDoubleOrNull() ?: 0.0
        val parsedSecondaryRatio = secondaryUnitRatio.trim().toDoubleOrNull() ?: 0.0
        val cleanSecondaryUnit = secondaryUnitType.trim()
        val secondaryTierRecord = secondaryBarcode.trim().takeIf { it.isNotEmpty() }?.let { secCode ->
            val resolvedUnitLabel = cleanSecondaryUnit.ifBlank { "packet" }
            ProductVariantRecord(
                barcode = secCode,
                name = resolvedUnitLabel,
                unitPrice = parsedSecondaryPackPrice,
                costPrice = 0.0,
                mrp = 0.0,
                packQty = if (parsedSecondaryRatio > 0.0) parsedSecondaryRatio else 1.0,
                unitLabel = resolvedUnitLabel,
                tierType = ProductVariantParser.TIER_TYPE_SECONDARY,
                isPrimaryBulk = false
            )
        }
        val serializedVariantsJson = ProductVariantParser.serializeToJson(
            variants = variantRecords,
            bulkTiers = bulkRecords,
            baseUnit = resolvedBaseUnit,
            productCostPrice = resolvedBaseCost,
            secondaryTier = secondaryTierRecord
        )

        val resolvedBoxPrice = ProductFormValidator.resolveSavedBoxPrice(
            boxPrice = parsedBoxPrice,
            piecesPerBox = parsedPiecesPerBox,
            secondaryPackPrice = parsedSecondaryPackPrice
        )
        val finalMaxOrderQty = if (isOnlineVisible) {
            if (onlineMaxOrderQty.isBlank() || isMaxOrderAutoSyncedToStock) {
                parsedStock
            } else {
                ProductFormValidator.clampOnlineMaxOrderQty(onlineMaxOrderQty, parsedStock).clampedValue
            }
        } else {
            onlineMaxOrderQty.trim().toDoubleOrNull() ?: parsedStock
        }

        val savedProduct = Product(
            id = currentDraftId ?: UUID.randomUUID().toString(),
            nameEn = nameEn.trim(),
            nameBn = nameBn.trim(),
            category = category.trim().ifBlank { "Other" },
            unitType = resolvedBaseUnit,
            costPrice = resolvedBaseCost,
            sellingPrice = sellingPrice.trim().toDoubleOrNull() ?: 0.0,
            currentStock = currentStock.trim().toDoubleOrNull() ?: 0.0,
            lowStockThreshold = lowStockThreshold.trim().toDoubleOrNull() ?: 5.0,
            barcode = barcode.trim(),
            secondaryUnitType = secondaryUnitType.trim(),
            secondaryUnitRatio = secondaryUnitRatio.trim().toDoubleOrNull() ?: 0.0,
            imageUri = imageUri.trim(),
            expiryDate = expiryDate.trim(),
            wholesalePrice = wholesalePrice.trim().toDoubleOrNull() ?: 0.0,
            wholesaleMinQty = 0.0,
            piecesPerBox = parsedPiecesPerBox,
            boxPrice = resolvedBoxPrice,
            boxMrp = boxMrp.trim().toDoubleOrNull() ?: 0.0,
            mrp = mrp.trim().toDoubleOrNull() ?: 0.0,
            barcodeVariantsJson = serializedVariantsJson,
            isOnlineVisible = isOnlineVisible,
            onlineMinOrderQty = onlineMinOrderQty.trim().toDoubleOrNull() ?: 1.0,
            onlineMaxOrderQty = finalMaxOrderQty,
            bulkUnitType = bulkUnitType.trim(),
            bulkQuantity = bulkQuantity.trim().toDoubleOrNull() ?: 0.0,
            bulkPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0,
            lowStockDismissed = initialProduct?.takeIf { it.id == currentDraftId }?.lowStockDismissed ?: false,
            needsSync = true
        )

        val stagedFull = pendingFullPhoto
        if (stagedFull != null && savedProduct.imageUri.isNotBlank()) {
            ProductFullImageStore.stagePendingUpload(
                context = context,
                productId = savedProduct.id,
                thumbUri = savedProduct.imageUri,
                fullBase64 = stagedFull.fullBase64,
                width = stagedFull.fullWidth,
                height = stagedFull.fullHeight
            )
        } else if (savedProduct.imageUri.isBlank() && !initialProduct?.imageUri.isNullOrBlank()) {
            ProductFullImageStore.clearLocalAndMarkDelete(context, savedProduct.id)
        }

        if (saveAndAddAnother && onSaveAndAddAnother != null) {
            onSaveAndAddAnother(savedProduct)
            // Clear form fields while preserving Category and Primary Unit selection
            currentDraftId = null
            nameEn = ""
            nameBn = ""
            hasUserEditedNameBn = false
            sellingPrice = ""
            mrp = ""
            costPrice = ""
            currentStock = "0"
            lowStockThreshold = "5"
            barcode = ""
            imageUri = ""
            pendingFullPhoto = null
            expiryDate = ""
            secondaryUnitType = ""
            secondaryUnitRatio = ""
            secondaryPackPrice = ""
            secondaryBarcode = ""
            wholesaleMinQty = ""
            wholesalePrice = ""
            piecesPerBox = ""
            boxPrice = ""
            boxMrp = ""
            bulkUnitType = ""
            bulkQuantity = ""
            bulkPrice = ""
            bulkMrp = ""
            bulkBarcode = ""
            extraBulkTiers.clear()
            isOnlineVisible = true
            onlineMinOrderQty = "1"
            onlineMaxOrderQty = "0"
            isMaxOrderAutoSyncedToStock = true
            isMaxOrderClampedByStock = false
            variants.clear()
            showMoreDetails = false
            hasAttemptedSave = false
            errorMessage = null
            cameraPermissionNotice = null
            formResetKey++
            initialDirtySnapshot = captureCurrentDirtySnapshot()

            coroutineScope.launch {
                scrollState.animateScrollTo(0)
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = if (isBn) "সংরক্ষিত হয়েছে" else "Saved",
                    duration = SnackbarDuration.Short
                )
            }
        } else {
            onSaveProduct(savedProduct)
        }
    }

    // Barcode Scanner Dialogs
    if (showScannerForBarcode) {
        BarcodeScannerDialog(
            onDismissRequest = { showScannerForBarcode = false },
            onBarcodeScanned = { code ->
                barcode = code
                showScannerForBarcode = false
            }
        )
    }

    if (showScannerForSecondary) {
        BarcodeScannerDialog(
            onDismissRequest = { showScannerForSecondary = false },
            onBarcodeScanned = { code ->
                secondaryBarcode = code
                showScannerForSecondary = false
            }
        )
    }

    if (showScannerForPrimaryBulk) {
        BarcodeScannerDialog(
            onDismissRequest = { showScannerForPrimaryBulk = false },
            onBarcodeScanned = { code ->
                bulkBarcode = code
                showScannerForPrimaryBulk = false
            }
        )
    }

    if (showScannerForExtraBulkIndex != null) {
        val targetIdx = showScannerForExtraBulkIndex!!
        BarcodeScannerDialog(
            onDismissRequest = { showScannerForExtraBulkIndex = null },
            onBarcodeScanned = { code ->
                if (targetIdx in extraBulkTiers.indices) {
                    extraBulkTiers[targetIdx] = extraBulkTiers[targetIdx].copy(barcode = code)
                }
                showScannerForExtraBulkIndex = null
            }
        )
    }

    if (showScannerForVariantIndex != null) {
        val targetIdx = showScannerForVariantIndex!!
        BarcodeScannerDialog(
            onDismissRequest = { showScannerForVariantIndex = null },
            onBarcodeScanned = { code ->
                if (targetIdx in variants.indices) {
                    variants[targetIdx] = variants[targetIdx].copy(barcode = code)
                }
                showScannerForVariantIndex = null
            }
        )
    }

    // M3 Calendar DatePickerDialog for Expiry Date
    if (showExpiryDatePicker) {
        val initialMillis = remember(expiryDate) {
            ProductFormValidator.expiryStringToUtcPickerMillis(expiryDate) ?: System.currentTimeMillis()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showExpiryDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            expiryDate = ProductFormValidator.utcPickerMillisToIsoDate(millis)
                        }
                        showExpiryDatePicker = false
                    }
                ) {
                    Text(if (isBn) "নির্বাচন" else "Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExpiryDatePicker = false }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // Unsaved Changes Discard Confirmation Disclaimer
    if (showDiscardChangesDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardChangesDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = if (isBn) "পরিবর্তন বাতিল করবেন?" else "Discard unsaved changes?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isEditMode) {
                        if (isBn) {
                            "আপনি এই পণ্যে কিছু পরিবর্তন করেছেন যা এখনো সংরক্ষিত হয়নি। এখন বন্ধ করলে আপনার পরিবর্তনগুলো মুছে যাবে।"
                        } else {
                            "You have unsaved edits for this product. Closing now will discard your changes."
                        }
                    } else {
                        if (isBn) {
                            "আপনি এখনো এই নতুন পণ্যটি সংরক্ষণ করেননি। এখন বন্ধ করলে আপনার লেখা সমস্ত তথ্য মুছে যাবে।"
                        } else {
                            "You haven't saved this new product yet. Closing now will discard all entered details."
                        }
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardChangesDialog = false
                        onCancelOrClose()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_discard_product_button")
                ) {
                    Text(
                        text = if (isBn) "হ্যাঁ, বাতিল করুন" else "Discard",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDiscardChangesDialog = false },
                    modifier = Modifier.testTag("keep_editing_product_button")
                ) {
                    Text(
                        text = if (isBn) "লেখা চালিয়ে যান" else "Keep Editing",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
    }

    val appColors = MaterialTheme.appColors
    val formBackdropColor = appColors.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(formBackdropColor)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Pinned Header Bar (never clipped, 48dp Close button)
            Surface(
                color = appColors.cardSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isEditMode) Icons.Default.Edit else Icons.Default.Inventory2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isEditMode) {
                                    if (isBn) "পণ্য পরিবর্তন করুন" else "Edit Product"
                                } else {
                                    if (isBn) "নতুন পণ্য যোগ করুন" else "Add New Product"
                                },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isBn) "মূল তথ্য দিন, বিস্তারিত চাইলে নিচে খুলুন" else "Quick essentials below • expand More Details if needed",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { requestCloseOrDiscard() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_product_dialog_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isBn) "বন্ধ করুন" else "Close dialog",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            // Scrollable Grouped-Card Form Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(
                        horizontal = if (isTablet) 16.dp else 12.dp,
                        vertical = 14.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isEmbeddedPane) Modifier.widthIn(max = TABLET_MAX_CONTROL_WIDTH) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Card 1: Basic Information (Names + Category)
                    ProductFormSectionCard(
                        title = if (isBn) "মূল তথ্য" else "Basic Information",
                        icon = Icons.Default.Inventory2
                    ) {
                        val autoSuggestEnabled = nameEn.isNotBlank() && (!hasUserEditedNameBn || nameBn.isBlank())
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.NAME_EN)),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactOutlinedTextField(
                                value = nameEn,
                                onValueChange = {
                                    nameEn = it
                                    errorMessage = null
                                },
                                label = "Name (English) *",
                                placeholder = "e.g. Parle-G 100g",
                                errorText = quickAddErrors.nameEnError,
                                modifier = Modifier.weight(1f),
                                fieldModifier = Modifier.testTag("product_name_en_input")
                            )
                            CompactOutlinedTextField(
                                value = nameBn,
                                onValueChange = {
                                    nameBn = it
                                    hasUserEditedNameBn = it.isNotBlank()
                                    errorMessage = null
                                },
                                label = if (isBn) "নাম (বাংলা)" else "Name (Bengali)",
                                placeholder = "পার্লে-জি",
                                helperText = if (isBn) "ঐচ্ছিক — Auto ট্যাপ করুন" else "Optional — tap Auto",
                                modifier = Modifier.weight(1f),
                                fieldModifier = Modifier.testTag("product_name_bn_input"),
                                trailingIcon = {
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (autoSuggestEnabled) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (autoSuggestEnabled) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            }
                                        ),
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .clickable(enabled = autoSuggestEnabled) {
                                                val suggested = ProductFormValidator.resolveAutoBengaliName(
                                                    englishName = nameEn,
                                                    currentBengaliName = nameBn,
                                                    userEditedBengali = hasUserEditedNameBn
                                                )
                                                if (suggested.isNotBlank()) {
                                                    nameBn = suggested
                                                    hasUserEditedNameBn = false
                                                }
                                            }
                                            .testTag("bengali_auto_suggest_button")
                                    ) {
                                        Text(
                                            text = "Auto",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (autoSuggestEnabled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            )
                        }

                        var categoryExpanded by remember { mutableStateOf(false) }
                        val typedCategoryClean = CategoryPolicy.normalizeCategoryName(category)
                        val isCustomTypedCategory = typedCategoryClean.isNotEmpty() &&
                            !typedCategoryClean.equals(CategoryPolicy.RESERVED_ALL_ITEMS, ignoreCase = true) &&
                            availableCategories.none { it.equals(typedCategoryClean, ignoreCase = true) }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            CompactOutlinedTextField(
                                value = category,
                                onValueChange = { category = it },
                                label = if (isBn) "বিভাগ" else "Category",
                                helperText = if (isBn) {
                                    "তালিকা থেকে বেছে নিন, লিখুন অথবা বিভাগ সম্পাদনা করুন"
                                } else {
                                    "Select, type custom, or manage categories"
                                },
                                trailingIcon = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(end = 4.dp)
                                    ) {
                                        if (onOpenCategoryManager != null) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { onOpenCategoryManager() }
                                                    .testTag("category_field_manage_button")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Tune,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Text(
                                                        text = if (isBn) "পরিচালনা" else "Manage",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = { categoryExpanded = true },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("product_category_dropdown_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDropDown,
                                                contentDescription = if (isBn) "বিভাগ তালিকা খুলুন" else "Select category"
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                fieldModifier = Modifier.testTag("product_category_input")
                            )
                            DropdownMenu(
                                expanded = categoryExpanded,
                                onDismissRequest = { categoryExpanded = false },
                                modifier = Modifier
                                    .heightIn(max = 280.dp)
                                    .widthIn(min = 240.dp)
                            ) {
                                if (onOpenCategoryManager != null) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        text = {
                                            Text(
                                                text = if (isBn) {
                                                    "বিভাগ পরিচালনা করুন (যোগ / এডিট / মুছুন)"
                                                } else {
                                                    "Manage Categories (Add / Edit / Delete)"
                                                },
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            categoryExpanded = false
                                            onOpenCategoryManager()
                                        },
                                        modifier = Modifier.testTag("dropdown_manage_categories_item")
                                    )
                                    HorizontalDivider()
                                }

                                if (isCustomTypedCategory) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        text = {
                                            Text(
                                                text = if (isBn) {
                                                    "\"$typedCategoryClean\" ব্যবহার করুন"
                                                } else {
                                                    "Use \"$typedCategoryClean\""
                                                },
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            category = typedCategoryClean
                                            categoryExpanded = false
                                        }
                                    )
                                    HorizontalDivider()
                                }

                                availableCategories.forEach { cat ->
                                    val isCurrent = typedCategoryClean.equals(cat, ignoreCase = true)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = cat,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        trailingIcon = if (isCurrent) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            category = cat
                                            categoryExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Card 2: Unit & Pricing (with live margin badge in header + detailed preview)
                    ProductFormSectionCard(
                        title = if (isBn) "একক, দাম ও স্টক" else "Unit, Pricing & Stock",
                        icon = Icons.Default.Payments,
                        trailingBadge = {
                            PricingMarginHeaderPill(
                                metrics = pricingMetrics,
                                sellingPrice = parsedSelling,
                                isBn = isBn
                            )
                        }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isBn) "মূল একক" else "Primary Unit",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            UnitQuickChipRow(
                                options = ProductFormValidator.PRIMARY_UNIT_OPTIONS,
                                selectedUnit = unitType,
                                disabledUnits = primaryDisabledUnits,
                                onSelectUnit = { unitType = it },
                                tagPrefix = "primary_unit_chip"
                            )
                            CompactOutlinedTextField(
                                value = unitType,
                                onValueChange = { unitType = it },
                                label = if (isBn) "এককের নাম" else "Unit Name",
                                placeholder = "piece / kg / packet",
                                helperText = if (isBn) "বিলিং ও স্টকের মূল একক ($cleanBaseUnit)" else "Base unit for billing & stock ($cleanBaseUnit)",
                                modifier = Modifier.fillMaxWidth(),
                                fieldModifier = Modifier.testTag("product_unit_name_input")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactOutlinedTextField(
                                value = sellingPrice,
                                onValueChange = {
                                    sellingPrice = com.example.util.PurchaseBillHelper.sanitizeDecimalInput(it)
                                    errorMessage = null
                                },
                                label = if (isBn) "বিক্রি দাম ₹ / $cleanBaseUnit *" else "Selling ₹ / $cleanBaseUnit *",
                                placeholder = "0.00",
                                errorText = quickAddErrors.sellingPriceError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.SELLING_PRICE)),
                                fieldModifier = Modifier.testTag("product_selling_price_input")
                            )
                            CompactOutlinedTextField(
                                value = mrp,
                                onValueChange = {
                                    mrp = com.example.util.PurchaseBillHelper.sanitizeDecimalInput(it)
                                    errorMessage = null
                                },
                                label = if (isBn) "MRP ₹ / $cleanBaseUnit" else "MRP ₹ / $cleanBaseUnit",
                                placeholder = "0.00",
                                errorText = quickAddErrors.mrpError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.MRP)),
                                fieldModifier = Modifier.testTag("product_mrp_input")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactOutlinedTextField(
                                value = costPrice,
                                onValueChange = {
                                    costPrice = com.example.util.PurchaseBillHelper.sanitizeCostInput(it)
                                    errorMessage = null
                                },
                                label = if (isBn) "কেনা দাম ₹ / $cleanBaseUnit" else "Cost ₹ / $cleanBaseUnit",
                                placeholder = "0.00",
                                errorText = quickAddErrors.costPriceError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.COST_PRICE)),
                                fieldModifier = Modifier.testTag("product_cost_price_input")
                            )
                            CompactOutlinedTextField(
                                value = currentStock,
                                onValueChange = {
                                    currentStock = com.example.util.PurchaseBillHelper.sanitizeQuantityInput(it, unitType)
                                    errorMessage = null
                                },
                                label = if (isBn) "স্টক ($pluralBaseUnit)" else "Stock ($pluralBaseUnit)",
                                placeholder = "0",
                                errorText = quickAddErrors.currentStockError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1f)
                                    .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.STOCK)),
                                fieldModifier = Modifier.testTag("product_stock_input")
                            )
                        }

                        LivePricingInsightsCard(
                            metrics = pricingMetrics,
                            sellingPrice = parsedSelling,
                            isBn = isBn
                        )
                    }

                    // Card 3: Stock Alert, Barcode & Expiry (smart 2-column row on tablets)
                    ProductFormSectionCard(
                        title = if (isBn) "বারকোড, সতর্কতা ও মেয়াদ" else "Barcode, Alert & Expiry",
                        icon = Icons.Default.QrCodeScanner
                    ) {
                        val barcodeTrailing: @Composable () -> Unit = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        barcode = ProductFormValidator.generateUniqueBarcode(
                                            existingProducts = existingProducts,
                                            extraExcluded = variants.map { it.barcode }.toSet()
                                        )
                                        errorMessage = null
                                    },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("generate_main_barcode_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = if (isBn) "বারকোড তৈরি করুন" else "Generate barcode",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { showScannerForBarcode = true },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("scan_main_barcode_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QrCodeScanner,
                                        contentDescription = if (isBn) "বারকোড স্ক্যান করুন" else "Scan barcode",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        if (isTablet) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CompactOutlinedTextField(
                                    value = lowStockThreshold,
                                    onValueChange = {
                                        lowStockThreshold = it
                                        errorMessage = null
                                    },
                                    label = if (isBn) "কম স্টক সতর্কতা" else "Low Stock Alert",
                                    helperText = if (isBn) "সতর্কতা সীমা ($pluralBaseUnit)" else "Alert threshold in $pluralBaseUnit",
                                    errorText = quickAddErrors.lowStockError,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(0.85f)
                                        .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.LOW_STOCK)),
                                    fieldModifier = Modifier.testTag("product_low_stock_input")
                                )
                                CompactOutlinedTextField(
                                    value = barcode,
                                    onValueChange = {
                                        barcode = it
                                        errorMessage = null
                                    },
                                    label = if (isBn) "মূল বারকোড" else "Main Barcode",
                                    placeholder = "8901234567890",
                                    helperText = if (isBn) "স্ক্যান, টাইপ বা EAN-13 তৈরি করুন" else "Scan, type, or auto-generate EAN-13",
                                    errorText = quickAddErrors.barcodeError,
                                    modifier = Modifier
                                        .weight(1.35f)
                                        .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.BARCODE)),
                                    fieldModifier = Modifier.testTag("product_barcode_input"),
                                    trailingIcon = barcodeTrailing
                                )
                            }
                        } else {
                            CompactOutlinedTextField(
                                value = lowStockThreshold,
                                onValueChange = {
                                    lowStockThreshold = it
                                    errorMessage = null
                                },
                                label = if (isBn) "কম স্টক সতর্কতা সীমা" else "Low Stock Alert Limit",
                                helperText = if (isBn) "সতর্কতা সীমা ($pluralBaseUnit)" else "Alert threshold in $pluralBaseUnit",
                                errorText = quickAddErrors.lowStockError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.LOW_STOCK)),
                                fieldModifier = Modifier.testTag("product_low_stock_input")
                            )
                            CompactOutlinedTextField(
                                value = barcode,
                                onValueChange = {
                                    barcode = it
                                    errorMessage = null
                                },
                                label = if (isBn) "মূল বারকোড" else "Main Barcode",
                                placeholder = "8901234567890",
                                helperText = if (isBn) "স্ক্যান, টাইপ বা নতুন EAN-13 তৈরি করুন" else "Scan, type, or auto-generate EAN-13",
                                errorText = quickAddErrors.barcodeError,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.BARCODE)),
                                fieldModifier = Modifier.testTag("product_barcode_input"),
                                trailingIcon = barcodeTrailing
                            )
                        }

                        ExpiryDateFieldWithPresets(
                            expiryDate = expiryDate,
                            onExpiryChange = {
                                expiryDate = it
                                errorMessage = null
                            },
                            onOpenDatePicker = { showExpiryDatePicker = true },
                            isBn = isBn,
                            errorText = quickAddErrors.expiryDateError,
                            modifier = Modifier.bringIntoViewRequester(fieldRequesters.getValue(ProductFormErrorField.EXPIRY))
                        )
                    }

                    // Card 4: Product Photo & Online Store Visibility
                    ProductFormSectionCard(
                        title = if (isBn) "পণ্যের ছবি ও অনলাইন স্টোর" else "Product Photo & Online Store",
                        icon = Icons.Default.AddPhotoAlternate
                    ) {
                        ProductPhotoSection(
                            imageUri = imageUri,
                            isBn = isBn,
                            cameraPermissionNotice = cameraPermissionNotice,
                            onCaptureFromCamera = onCaptureFromCamera,
                            onPickFromGallery = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onClearPhoto = {
                                imageUri = ""
                                pendingFullPhoto = null
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        OnlineVisibilityQuickToggleRow(
                            isOnlineVisible = isOnlineVisible,
                            isBn = isBn,
                            onToggle = { visible ->
                                isOnlineVisible = visible
                                errorMessage = null
                                if (visible) {
                                    val synced = ProductFormValidator.syncOnlineMaxOrderWithStock(
                                        currentMaxOrderText = onlineMaxOrderQty,
                                        currentStock = parsedStock,
                                        isAutoSynced = isMaxOrderAutoSyncedToStock
                                    )
                                    onlineMaxOrderQty = synced.maxOrderText
                                    isMaxOrderAutoSyncedToStock = synced.isAutoSynced
                                    isMaxOrderClampedByStock = synced.wasClamped
                                } else {
                                    isMaxOrderClampedByStock = false
                                }
                            }
                        )
                    }

                    // Card 5: More Details Expandable Toggle Banner
                    val moreHasErrors = moreDetailsErrors.hasAnyError
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showMoreDetails = !showMoreDetails }
                            .testTag("more_details_toggle_button"),
                        shape = RoundedCornerShape(16.dp),
                        color = when {
                            moreHasErrors -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                            showMoreDetails -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else -> appColors.cardSurface
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                moreHasErrors -> MaterialTheme.colorScheme.error
                                showMoreDetails -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f)
                            }
                        ),
                        shadowElevation = 0.5.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (moreHasErrors) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Tune,
                                            contentDescription = null,
                                            tint = if (moreHasErrors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = if (isBn) "আরও বিবরণ (পাইকারি, বক্স, বাল্ক ও ভেরিয়েন্ট)" else "More Details",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (moreHasErrors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = when {
                                            moreHasErrors -> moreDetailsErrors.firstErrorMessage
                                                ?: (if (isBn) "ভুল সংশোধন করুন" else "Fix validation errors")
                                            configuredMoreSummary.isNotEmpty() -> configuredMoreSummary.joinToString(" • ")
                                            else -> if (isBn) "প্যাক, পাইকারি, বক্স, বাল্ক, অনলাইন ও ভেরিয়েন্ট" else "Packaging, Wholesale, Box, Bulk, Online & Variants"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (moreHasErrors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showMoreDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showMoreDetails) "Collapse details" else "Expand details",
                                tint = if (moreHasErrors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    AnimatedVisibility(visible = showMoreDetails) {
                        MoreDetailsAccordionContent(
                            isBn = isBn,
                            unitType = unitType,
                            sellingPrice = parsedSelling,
                            costPrice = parsedCost,
                            currentStock = parsedStock,
                            mrp = parsedMrp,
                            secondaryUnitType = secondaryUnitType,
                            onSecondaryUnitTypeChange = {
                                secondaryUnitType = it
                                errorMessage = null
                            },
                            secondaryUnitRatio = secondaryUnitRatio,
                            onSecondaryUnitRatioChange = {
                                secondaryUnitRatio = it
                                errorMessage = null
                            },
                            secondaryPackPrice = secondaryPackPrice,
                            onSecondaryPackPriceChange = {
                                secondaryPackPrice = it
                                errorMessage = null
                            },
                            secondaryBarcode = secondaryBarcode,
                            onSecondaryBarcodeChange = {
                                secondaryBarcode = it
                                errorMessage = null
                            },
                            onGenerateSecondaryBarcode = {
                                val excluded = (variants.map { it.barcode } + extraBulkTiers.map { it.barcode } + barcode + bulkBarcode).toSet()
                                secondaryBarcode = ProductFormValidator.generateUniqueBarcode(
                                    existingProducts = existingProducts,
                                    extraExcluded = excluded
                                )
                                errorMessage = null
                            },
                            onScanSecondaryBarcode = { showScannerForSecondary = true },
                            wholesaleMinQty = wholesaleMinQty,
                            onWholesaleMinQtyChange = {
                                wholesaleMinQty = it
                                errorMessage = null
                            },
                            wholesalePrice = wholesalePrice,
                            onWholesalePriceChange = {
                                wholesalePrice = it
                                errorMessage = null
                            },
                            piecesPerBox = piecesPerBox,
                            onPiecesPerBoxChange = {
                                piecesPerBox = it
                                errorMessage = null
                            },
                            boxPrice = boxPrice,
                            onBoxPriceChange = {
                                boxPrice = it
                                errorMessage = null
                            },
                            boxMrp = boxMrp,
                            onBoxMrpChange = {
                                boxMrp = it
                                errorMessage = null
                            },
                            bulkUnitType = bulkUnitType,
                            onBulkUnitTypeChange = {
                                bulkUnitType = it
                                errorMessage = null
                            },
                            bulkQuantity = bulkQuantity,
                            onBulkQuantityChange = {
                                bulkQuantity = it
                                errorMessage = null
                            },
                            bulkPrice = bulkPrice,
                            onBulkPriceChange = {
                                bulkPrice = it
                                errorMessage = null
                            },
                            bulkMrp = bulkMrp,
                            onBulkMrpChange = {
                                bulkMrp = it
                                errorMessage = null
                            },
                            bulkBarcode = bulkBarcode,
                            onBulkBarcodeChange = {
                                bulkBarcode = it
                                errorMessage = null
                            },
                            onGenerateBulkBarcode = {
                                val excluded = (variants.map { it.barcode } + extraBulkTiers.map { it.barcode } + barcode + secondaryBarcode).toSet()
                                bulkBarcode = ProductFormValidator.generateUniqueBarcode(
                                    existingProducts = existingProducts,
                                    extraExcluded = excluded
                                )
                                errorMessage = null
                            },
                            onScanBulkBarcode = { showScannerForPrimaryBulk = true },
                            extraBulkTiers = extraBulkTiers,
                            onGenerateExtraBulkBarcode = { idx ->
                                if (idx in extraBulkTiers.indices) {
                                    val otherExtra = extraBulkTiers.filterIndexed { i, _ -> i != idx }.map { it.barcode }
                                    val excluded = (variants.map { it.barcode } + otherExtra + barcode + bulkBarcode + secondaryBarcode).toSet()
                                    extraBulkTiers[idx] = extraBulkTiers[idx].copy(
                                        barcode = ProductFormValidator.generateUniqueBarcode(
                                            existingProducts = existingProducts,
                                            extraExcluded = excluded
                                        )
                                    )
                                }
                            },
                            onScanExtraBulkBarcode = { idx -> showScannerForExtraBulkIndex = idx },
                            isOnlineVisible = isOnlineVisible,
                            onOnlineVisibleChange = { visible ->
                                isOnlineVisible = visible
                                errorMessage = null
                                if (visible) {
                                    val synced = ProductFormValidator.syncOnlineMaxOrderWithStock(
                                        currentMaxOrderText = onlineMaxOrderQty,
                                        currentStock = parsedStock,
                                        isAutoSynced = isMaxOrderAutoSyncedToStock
                                    )
                                    onlineMaxOrderQty = synced.maxOrderText
                                    isMaxOrderAutoSyncedToStock = synced.isAutoSynced
                                    isMaxOrderClampedByStock = synced.wasClamped
                                } else {
                                    isMaxOrderClampedByStock = false
                                }
                            },
                            onlineMinOrderQty = onlineMinOrderQty,
                            onOnlineMinOrderQtyChange = {
                                onlineMinOrderQty = it
                                errorMessage = null
                            },
                            onlineMaxOrderQty = onlineMaxOrderQty,
                            onOnlineMaxOrderQtyChange = { newText ->
                                if (newText.isBlank()) {
                                    onlineMaxOrderQty = ""
                                    isMaxOrderClampedByStock = false
                                    isMaxOrderAutoSyncedToStock = false
                                } else {
                                    val clamped = ProductFormValidator.clampOnlineMaxOrderQty(newText, parsedStock)
                                    onlineMaxOrderQty = clamped.clampedText
                                    isMaxOrderClampedByStock = clamped.wasClamped
                                    val matchesStock = (parsedStock <= 0.0 && clamped.clampedValue <= 0.0) ||
                                        (parsedStock > 0.0 && kotlin.math.abs(clamped.clampedValue - parsedStock) <= 0.0001)
                                    isMaxOrderAutoSyncedToStock = clamped.wasClamped || matchesStock
                                }
                                errorMessage = null
                            },
                            isMaxOrderClampedByStock = isMaxOrderClampedByStock,
                            isMaxOrderAutoSynced = isMaxOrderAutoSyncedToStock,
                            onMatchStockMaxOrder = {
                                onlineMaxOrderQty = ProductFormValidator.formatStockQuantity(parsedStock)
                                isMaxOrderAutoSyncedToStock = true
                                isMaxOrderClampedByStock = false
                                errorMessage = null
                            },
                            variants = variants,
                            fieldErrors = moreDetailsErrors,
                            expandErrorSignal = expandErrorSignal,
                            tierRates = tierRates,
                            onGenerateVariantBarcode = { idx ->
                                if (idx in variants.indices) {
                                    val otherVariantCodes = variants
                                        .filterIndexed { i, _ -> i != idx }
                                        .map { it.barcode }
                                    val extraCodes = extraBulkTiers.map { it.barcode }
                                    val newCode = ProductFormValidator.generateUniqueBarcode(
                                        existingProducts = existingProducts,
                                        extraExcluded = (otherVariantCodes + extraCodes + barcode + bulkBarcode + secondaryBarcode).toSet()
                                    )
                                    variants[idx] = variants[idx].copy(barcode = newCode)
                                }
                            },
                            onGenerateNewVariantBarcode = {
                                val excluded = (variants.map { it.barcode } +
                                    extraBulkTiers.map { it.barcode } +
                                    barcode + bulkBarcode + secondaryBarcode).toSet()
                                ProductFormValidator.generateUniqueBarcode(
                                    existingProducts = existingProducts,
                                    extraExcluded = excluded
                                )
                            },
                            onScanVariantBarcode = { idx -> showScannerForVariantIndex = idx },
                            resetKey = formResetKey,
                            sectionRequesters = fieldRequesters
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            if (errorMessage != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))

            // Pinned Footer Action Bar (comfortable padding, clear of navigation bar)
            Surface(
                color = appColors.cardSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                val showAddAnother = !isEditMode && onSaveAndAddAnother != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = if (showAddAnother) Arrangement.spacedBy(8.dp) else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { requestCloseOrDiscard() },
                        contentPadding = PaddingValues(horizontal = if (showAddAnother) 10.dp else 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cancel_product_button")
                    ) {
                        Text(
                            text = if (isBn) "বাতিল" else "Cancel",
                            fontSize = if (isTablet) 14.sp else 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    if (showAddAnother) {
                        Spacer(modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { submitProduct(saveAndAddAnother = true) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_and_add_another_button")
                        ) {
                            Text(
                                text = if (isBn) "সংরক্ষণ ও আরেকটি" else "Save & Add Another",
                                fontSize = if (isTablet) 13.5.sp else 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Button(
                        onClick = { submitProduct(saveAndAddAnother = false) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = if (showAddAnother) 16.dp else 20.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("save_product_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(
                            text = if (isEditMode) {
                                if (isBn) "আপডেট করুন" else "Update Product"
                            } else {
                                if (isBn) "পণ্য সংরক্ষণ" else "Save Product"
                            },
                            fontSize = if (isTablet) 14.sp else 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 72.dp, start = 16.dp, end = 16.dp)
                .testTag("add_product_snackbar_host")
        )
    }
}
