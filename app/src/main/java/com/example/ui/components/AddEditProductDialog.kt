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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Tune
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
import com.example.util.FormSectionTarget
import com.example.util.PhotoCompressor
import com.example.util.ProductFormErrorField
import com.example.util.ProductFormValidator
import com.example.util.VariantInputSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class BarcodeVariant(
    val barcode: String,
    val name: String,
    val unitPrice: Double,
    val costPrice: Double = 0.0,
    val mrp: Double = 0.0
)

@Composable
fun AddEditProductDialog(
    initialProduct: Product? = null,
    isEditMode: Boolean = initialProduct != null && (initialProduct.nameEn.isNotBlank() || initialProduct.nameBn.isNotBlank()),
    existingProducts: List<Product> = emptyList(),
    onSaveProduct: (Product) -> Unit,
    onSaveAndAddAnother: ((Product) -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val overlayHost = LocalFullScreenOverlayHost.current
    val currentView = LocalView.current
    val isHostedInsideDialog = (currentView.parent as? DialogWindowProvider) != null

    if (overlayHost != null && !isHostedInsideDialog) {
        val overlayToken = remember { Any() }
        val latestInitialProduct by rememberUpdatedState(initialProduct)
        val latestIsEditMode by rememberUpdatedState(isEditMode)
        val latestExistingProducts by rememberUpdatedState(existingProducts)
        val latestOnSave by rememberUpdatedState(onSaveProduct)
        val latestOnSaveAndAddAnother by rememberUpdatedState(onSaveAndAddAnother)
        val latestOnDismiss by rememberUpdatedState(onDismissRequest)

        DisposableEffect(overlayHost, overlayToken) {
            overlayHost.show(overlayToken) {
                BackHandler(enabled = true) { latestOnDismiss() }
                AddEditProductModalBackdrop(
                    initialProduct = latestInitialProduct,
                    isEditMode = latestIsEditMode,
                    existingProducts = latestExistingProducts,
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

            AddEditProductModalBackdrop(
                initialProduct = initialProduct,
                isEditMode = isEditMode,
                existingProducts = existingProducts,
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
                onClick = onDismissRequest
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
                isEmbeddedPane = false,
                onSaveProduct = onSaveProduct,
                onSaveAndAddAnother = onSaveAndAddAnother,
                onCancelOrClose = onDismissRequest
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AddEditProductFormContent(
    initialProduct: Product? = null,
    isEditMode: Boolean = initialProduct != null && (initialProduct.nameEn.isNotBlank() || initialProduct.nameBn.isNotBlank()),
    existingProducts: List<Product> = emptyList(),
    isEmbeddedPane: Boolean = false,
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
    var category by remember { mutableStateOf(initialProduct?.category?.ifBlank { "Staples" } ?: "Staples") }
    var unitType by remember { mutableStateOf(initialProduct?.unitType?.ifBlank { "piece" } ?: "piece") }
    var costPrice by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.costPrice ?: 0.0)) }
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
    var wholesalePrice by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.wholesalePrice ?: 0.0)) }
    var wholesaleMinQty by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.wholesaleMinQty ?: 0.0)) }
    var piecesPerBox by remember {
        mutableStateOf(
            if ((initialProduct?.piecesPerBox ?: 0) > 0) initialProduct!!.piecesPerBox.toString() else ""
        )
    }
    var boxPrice by remember { mutableStateOf(initialSecondaryAndBox.second) }
    var boxMrp by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.boxMrp ?: 0.0)) }
    var bulkUnitType by remember { mutableStateOf(initialProduct?.bulkUnitType ?: "") }
    var bulkQuantity by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.bulkQuantity ?: 0.0)) }
    var bulkPrice by remember { mutableStateOf(ProductFormValidator.formatCleanNumber(initialProduct?.bulkPrice ?: 0.0)) }

    // Default "Show in Online Store" to OFF for new products
    var isOnlineVisible by remember {
        mutableStateOf(if (isEditMode) (initialProduct?.isOnlineVisible ?: false) else false)
    }
    var onlineMinOrderQty by remember {
        mutableStateOf(
            ProductFormValidator.formatCleanNumber(initialProduct?.onlineMinOrderQty ?: 1.0).ifBlank { "1" }
        )
    }
    val initialStockNum = (initialProduct?.currentStock ?: 0.0).coerceAtLeast(0.0)
    val initialRawMaxOrder = ProductFormValidator.formatCleanNumber(initialProduct?.onlineMaxOrderQty ?: 50.0).ifBlank { "50" }
    val initialClampedMax = remember(initialProduct, isEditMode) {
        if (isEditMode && (initialProduct?.isOnlineVisible == true)) {
            ProductFormValidator.clampOnlineMaxOrderQty(initialRawMaxOrder, initialStockNum)
        } else {
            null
        }
    }
    var onlineMaxOrderQty by remember {
        mutableStateOf(initialClampedMax?.clampedText ?: initialRawMaxOrder)
    }
    var isMaxOrderClampedByStock by remember {
        mutableStateOf(initialClampedMax?.wasClamped ?: false)
    }
    var expandErrorSignal by remember { mutableIntStateOf(0) }

    val variants = remember {
        mutableStateListOf<EditableBarcodeVariant>().apply {
            val jsonStr = initialProduct?.barcodeVariantsJson
            if (!jsonStr.isNullOrBlank() && jsonStr != "[]") {
                try {
                    val array = JSONArray(jsonStr)
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        add(
                            EditableBarcodeVariant(
                                barcode = obj.optString("barcode", ""),
                                name = obj.optString("name", ""),
                                sellingPriceText = ProductFormValidator.formatCleanNumber(obj.optDouble("unitPrice", 0.0)),
                                costPriceText = ProductFormValidator.formatCleanNumber(obj.optDouble("costPrice", 0.0)),
                                mrpText = ProductFormValidator.formatCleanNumber(obj.optDouble("mrp", 0.0))
                            )
                        )
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    var showScannerForBarcode by remember { mutableStateOf(false) }
    var showScannerForVariantIndex by remember { mutableStateOf<Int?>(null) }
    var showExpiryDatePicker by remember { mutableStateOf(false) }
    var cameraPermissionNotice by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val availableCategories = remember(existingProducts) {
        (ProductFormValidator.PREDEFINED_CATEGORIES +
            existingProducts.mapNotNull { it.category.trim().takeIf { c -> c.isNotEmpty() } })
            .distinct()
    }

    // Derived live analytics
    val parsedSelling = sellingPrice.trim().toDoubleOrNull() ?: 0.0
    val parsedCost = costPrice.trim().toDoubleOrNull() ?: 0.0
    val parsedMrp = mrp.trim().toDoubleOrNull() ?: 0.0
    val parsedStock = (currentStock.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val cleanBaseUnit = unitType.trim().ifBlank { "piece" }
    val pluralBaseUnit = ProductFormValidator.pluralizeUnit(cleanBaseUnit)

    // Keep Max Order Qty clamped to current stock whenever stock or online visibility changes
    LaunchedEffect(parsedStock, isOnlineVisible) {
        if (isOnlineVisible) {
            val clamped = ProductFormValidator.clampOnlineMaxOrderQty(onlineMaxOrderQty, parsedStock)
            if (clamped.wasClamped) {
                onlineMaxOrderQty = clamped.clampedText
                isMaxOrderClampedByStock = true
            } else {
                val parsedMax = onlineMaxOrderQty.trim().toDoubleOrNull()
                if (parsedMax != null && parsedMax < parsedStock) {
                    isMaxOrderClampedByStock = false
                }
            }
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
            mrpText = it.mrpText
        )
    }
    val variantBarcodesSnapshot = variantSnapshots.map { it.barcode }
    val barcodeConflicts = remember(barcode, variantBarcodesSnapshot, existingProducts, editingProductId, isBn) {
        ProductFormValidator.findBarcodeConflicts(
            mainBarcode = barcode,
            variantBarcodes = variantBarcodesSnapshot,
            existingProducts = existingProducts,
            editingProductId = editingProductId,
            isBengali = isBn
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
        secondaryUnitType, secondaryUnitRatio, secondaryPackPrice,
        wholesaleMinQty, wholesalePrice,
        piecesPerBox, boxPrice, boxMrp,
        bulkUnitType, bulkQuantity, bulkPrice,
        isOnlineVisible, onlineMinOrderQty, onlineMaxOrderQty,
        variantSnapshots, barcodeConflicts.variantConflictMessages, isBn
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
            isBengali = isBn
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
        secondaryUnitType, secondaryUnitRatio, secondaryPackPrice, wholesalePrice, wholesaleMinQty,
        piecesPerBox, boxPrice, bulkUnitType, bulkPrice, variants.size, isOnlineVisible, isBn
    ) {
        buildList {
            if (secondaryUnitType.isNotBlank() || (secondaryUnitRatio.toDoubleOrNull() ?: 0.0) > 0.0 || (secondaryPackPrice.toDoubleOrNull() ?: 0.0) > 0.0) {
                add(if (isBn) "প্যাক" else "Secondary")
            }
            if ((wholesalePrice.toDoubleOrNull() ?: 0.0) > 0.0 || wholesaleMinQty.isNotBlank()) {
                add(if (isBn) "পাইকারি" else "Wholesale")
            }
            if ((piecesPerBox.toIntOrNull() ?: 0) > 0 || (boxPrice.toDoubleOrNull() ?: 0.0) > 0.0) {
                add(if (isBn) "বক্স" else "Box")
            }
            if (bulkUnitType.isNotBlank() || (bulkPrice.toDoubleOrNull() ?: 0.0) > 0.0) {
                add(if (isBn) "বাল্ক" else "Bulk")
            }
            if (isOnlineVisible) {
                add(if (isBn) "অনলাইন" else "Online")
            }
            if (variants.isNotEmpty()) {
                add(if (isBn) "${variants.size} ভেরিয়েন্ট" else "${variants.size} Variants")
            }
        }
    }

    // Launchers: Gallery (zero-permission PickVisualMedia) & Camera Preview (runtime CAMERA permission)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val base64 = withContext(Dispatchers.IO) {
                    PhotoCompressor.compressUriToBase64(context, uri)
                }
                if (!base64.isNullOrEmpty()) {
                    imageUri = base64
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

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            coroutineScope.launch {
                val base64 = withContext(Dispatchers.IO) {
                    PhotoCompressor.compressBitmapToBase64(bitmap)
                }
                if (!base64.isNullOrEmpty()) {
                    imageUri = base64
                    cameraPermissionNotice = null
                } else {
                    cameraPermissionNotice = if (isBn) {
                        "ক্যামেরার ছবি সংরক্ষণ করা যায়নি। আবার চেষ্টা করুন।"
                    } else {
                        "Could not compress camera photo. Please try again."
                    }
                }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            cameraPermissionNotice = null
            cameraPreviewLauncher.launch(null)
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
            cameraPermissionNotice = null
            cameraPreviewLauncher.launch(null)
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
            bulkUnitType = bulkUnitType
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

        val variantsArray = JSONArray()
        for (v in variants) {
            val vSell = v.sellingPriceText.trim().toDoubleOrNull() ?: 0.0
            if (v.name.isBlank() && v.barcode.isBlank() && vSell <= 0.0) continue
            val obj = JSONObject().apply {
                put("barcode", v.barcode.trim())
                put("name", v.name.trim())
                put("unitPrice", vSell)
                put("costPrice", v.costPriceText.trim().toDoubleOrNull() ?: 0.0)
                put("mrp", v.mrpText.trim().toDoubleOrNull() ?: 0.0)
            }
            variantsArray.put(obj)
        }

        val parsedPiecesPerBox = piecesPerBox.trim().toIntOrNull() ?: 0
        val parsedBoxPrice = boxPrice.trim().toDoubleOrNull() ?: 0.0
        val parsedSecondaryPackPrice = secondaryPackPrice.trim().toDoubleOrNull() ?: 0.0
        val resolvedBoxPrice = ProductFormValidator.resolveSavedBoxPrice(
            boxPrice = parsedBoxPrice,
            piecesPerBox = parsedPiecesPerBox,
            secondaryPackPrice = parsedSecondaryPackPrice
        )
        val finalMaxOrderQty = if (isOnlineVisible) {
            ProductFormValidator.clampOnlineMaxOrderQty(onlineMaxOrderQty, parsedStock).clampedValue
        } else {
            onlineMaxOrderQty.trim().toDoubleOrNull() ?: 50.0
        }

        val savedProduct = Product(
            id = currentDraftId ?: UUID.randomUUID().toString(),
            nameEn = nameEn.trim(),
            nameBn = nameBn.trim(),
            category = category.trim().ifBlank { "Other" },
            unitType = unitType.trim().ifBlank { "piece" },
            costPrice = costPrice.trim().toDoubleOrNull() ?: 0.0,
            sellingPrice = sellingPrice.trim().toDoubleOrNull() ?: 0.0,
            currentStock = currentStock.trim().toDoubleOrNull() ?: 0.0,
            lowStockThreshold = lowStockThreshold.trim().toDoubleOrNull() ?: 5.0,
            barcode = barcode.trim(),
            secondaryUnitType = secondaryUnitType.trim(),
            secondaryUnitRatio = secondaryUnitRatio.trim().toDoubleOrNull() ?: 0.0,
            imageUri = imageUri.trim(),
            expiryDate = expiryDate.trim(),
            wholesalePrice = wholesalePrice.trim().toDoubleOrNull() ?: 0.0,
            wholesaleMinQty = wholesaleMinQty.trim().toDoubleOrNull() ?: 0.0,
            piecesPerBox = parsedPiecesPerBox,
            boxPrice = resolvedBoxPrice,
            boxMrp = boxMrp.trim().toDoubleOrNull() ?: 0.0,
            mrp = mrp.trim().toDoubleOrNull() ?: 0.0,
            barcodeVariantsJson = variantsArray.toString(),
            isOnlineVisible = isOnlineVisible,
            onlineMinOrderQty = onlineMinOrderQty.trim().toDoubleOrNull() ?: 1.0,
            onlineMaxOrderQty = finalMaxOrderQty,
            bulkUnitType = bulkUnitType.trim(),
            bulkQuantity = bulkQuantity.trim().toDoubleOrNull() ?: 0.0,
            bulkPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0,
            needsSync = true
        )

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
            expiryDate = ""
            secondaryUnitType = ""
            secondaryUnitRatio = ""
            secondaryPackPrice = ""
            wholesaleMinQty = ""
            wholesalePrice = ""
            piecesPerBox = ""
            boxPrice = ""
            boxMrp = ""
            bulkUnitType = ""
            bulkQuantity = ""
            bulkPrice = ""
            isOnlineVisible = false
            onlineMinOrderQty = "1"
            onlineMaxOrderQty = "50"
            isMaxOrderClampedByStock = false
            variants.clear()
            showMoreDetails = false
            hasAttemptedSave = false
            errorMessage = null
            cameraPermissionNotice = null
            formResetKey++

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
                        onClick = onCancelOrClose,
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
                        Box(modifier = Modifier.fillMaxWidth()) {
                            CompactOutlinedTextField(
                                value = category,
                                onValueChange = { category = it },
                                label = if (isBn) "বিভাগ" else "Category",
                                helperText = if (isBn) "তালিকা থেকে বেছে নিন বা লিখুন" else "Select from list or type a custom category",
                                trailingIcon = {
                                    IconButton(
                                        onClick = { categoryExpanded = true },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = if (isBn) "বিভাগ তালিকা খুলুন" else "Select category"
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                fieldModifier = Modifier.testTag("product_category_input")
                            )
                            DropdownMenu(
                                expanded = categoryExpanded,
                                onDismissRequest = { categoryExpanded = false }
                            ) {
                                availableCategories.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat) },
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
                                    sellingPrice = it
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
                                    mrp = it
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
                                    costPrice = it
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
                                    currentStock = it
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

                    // Card 4: Product Photo
                    ProductFormSectionCard(
                        title = if (isBn) "পণ্যের ছবি" else "Product Photo",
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
                            onClearPhoto = { imageUri = "" }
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
                            isOnlineVisible = isOnlineVisible,
                            onOnlineVisibleChange = { visible ->
                                isOnlineVisible = visible
                                errorMessage = null
                                if (visible) {
                                    val clamped = ProductFormValidator.clampOnlineMaxOrderQty(onlineMaxOrderQty, parsedStock)
                                    onlineMaxOrderQty = clamped.clampedText
                                    isMaxOrderClampedByStock = clamped.wasClamped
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
                                val clamped = ProductFormValidator.clampOnlineMaxOrderQty(newText, parsedStock)
                                onlineMaxOrderQty = clamped.clampedText
                                isMaxOrderClampedByStock = clamped.wasClamped
                                errorMessage = null
                            },
                            isMaxOrderClampedByStock = isMaxOrderClampedByStock,
                            variants = variants,
                            fieldErrors = moreDetailsErrors,
                            expandErrorSignal = expandErrorSignal,
                            tierRates = tierRates,
                            onGenerateVariantBarcode = { idx ->
                                if (idx in variants.indices) {
                                    val otherVariantCodes = variants
                                        .filterIndexed { i, _ -> i != idx }
                                        .map { it.barcode }
                                    val newCode = ProductFormValidator.generateUniqueBarcode(
                                        existingProducts = existingProducts,
                                        extraExcluded = (otherVariantCodes + barcode).toSet()
                                    )
                                    variants[idx] = variants[idx].copy(barcode = newCode)
                                }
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
                        onClick = onCancelOrClose,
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
