package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.auth.AuthManager
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.StockOutEntry
import com.example.data.sync.SyncStatus
import com.example.ui.components.*
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.ExpiryUrgency
import com.example.util.ExpiryUtils
import com.example.util.HardwareScannerManager
import com.example.util.PhotoCompressor
import com.example.util.ProductMarginCalculator
import com.example.util.ProductVariantParser
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun StockScreen(
    viewModel: StoreViewModel,
    currentUserOverride: com.example.data.auth.AuthUser? = null
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali

    val products by viewModel.products.collectAsState()
    val managedCategories by viewModel.managedCategories.collectAsState()
    val isUpdatingCategories by viewModel.isUpdatingCategories.collectAsState()
    val allBatches by viewModel.allBatches.collectAsState()
    val syncStatus by viewModel.syncStatus.collectAsState()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsState()
    val lastSyncTime by viewModel.lastSyncTimestamp.collectAsState()
    val lastSyncError by viewModel.lastError.collectAsState()
    val shop2Summary by viewModel.shop2AccountSummary.collectAsState()
    val storeInfo by com.example.data.store.StoreInfoManager.state.collectAsState()
    val shop2DisplayName = storeInfo.shop2Name.trim().ifBlank { if (isBn) "দোকান ২" else "Shop 2" }
    val authCurrentUser by AuthManager.getInstance(context).currentUser.collectAsState()
    val currentUser = currentUserOverride ?: authCurrentUser
    val canViewCostPrice = currentUser?.canViewCostPrice != false

    val isTablet = isTabletWidth()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All Items") }
    var filterOnlyLowStock by rememberSaveable { mutableStateOf(false) }
    val openLowStockFilterRequested by viewModel.openLowStockFilterRequested.collectAsState()
    LaunchedEffect(openLowStockFilterRequested) {
        if (openLowStockFilterRequested) {
            filterOnlyLowStock = true
            viewModel.consumeOpenLowStockFilterRequest()
        }
    }
    var filterExpiryOnly by rememberSaveable { mutableStateOf(false) }
    var filterDiscountsOnly by rememberSaveable { mutableStateOf(false) }
    var sortMode by rememberSaveable { mutableStateOf("Default") } // Default, Stock Low-High, Cost High-Low, Name A-Z
    var valuationMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Cost Value, 1 = Retail Value, 2 = Est. Profit

    // Dialog states
    var showAddDialog by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var previewPhotoProduct by remember { mutableStateOf<Product?>(null) }
    var managingBatchesProduct by remember { mutableStateOf<Product?>(null) }
    var stockOutProduct by remember { mutableStateOf<Product?>(null) }
    var stockOutInitialQty by remember { mutableDoubleStateOf(0.0) }
    var stockOutInitialReason by remember { mutableStateOf<String?>(null) }
    var stockOutTargetBatchId by remember { mutableStateOf<String?>(null) }
    var stockOutTargetBatchLabel by remember { mutableStateOf<String?>(null) }
    var stockInProduct by remember { mutableStateOf<Product?>(null) }
    var fixStockProduct by remember { mutableStateOf<Product?>(null) }
    var historyProduct by remember { mutableStateOf<Product?>(null) }
    var printLabelProduct by remember { mutableStateOf<Product?>(null) }
    var managingVariantsProduct by remember { mutableStateOf<Product?>(null) }
    var managingVariantsInitialTab by remember { mutableIntStateOf(0) }
    var showStockOutReport by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var productToDelete by remember { mutableStateOf<Product?>(null) }
    var showReorderHubDialog by remember { mutableStateOf(false) }
    var showPurchaseHistoryDialog by remember { mutableStateOf(false) }
    var showEditPurchaseBillDialog by remember { mutableStateOf(false) }
    var showExpiryAlertDialog by remember { mutableStateOf(false) }
    var showOfflineSyncDialog by remember { mutableStateOf(false) }
    var showManageCategoriesDialog by remember { mutableStateOf(false) }
    var showShop2HubDialog by rememberSaveable { mutableStateOf(false) }
    var showRecoveryReviewDialog by remember { mutableStateOf(false) }
    var categoryManagerFromProductForm by remember { mutableStateOf(false) }
    var categoryOverrideSignal by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var categoryRenameSignal by remember { mutableStateOf<Triple<Int, String, String>?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    var barcodeToCreateProduct by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        HardwareScannerManager.setCaptureScreenActive("STOCK", true)
        onDispose {
            HardwareScannerManager.setCaptureScreenActive("STOCK", false)
            HardwareScannerManager.setOtherTextFieldFocused("STOCK_MODAL", false)
        }
    }

    val isStockModalOpen = showAddDialog ||
        editingProduct != null ||
        barcodeToCreateProduct != null ||
        showBarcodeScanner ||
        managingBatchesProduct != null ||
        stockOutProduct != null ||
        stockInProduct != null ||
        fixStockProduct != null ||
        historyProduct != null ||
        printLabelProduct != null ||
        managingVariantsProduct != null ||
        showStockOutReport ||
        showReorderHubDialog ||
        showPurchaseHistoryDialog ||
        showEditPurchaseBillDialog ||
        showExpiryAlertDialog ||
        showOfflineSyncDialog ||
        showManageCategoriesDialog ||
        showShop2HubDialog ||
        showRecoveryReviewDialog

    DisposableEffect(isStockModalOpen) {
        HardwareScannerManager.setOtherTextFieldFocused("STOCK_MODAL", isStockModalOpen)
        onDispose { }
    }

    LaunchedEffect(products) {
        HardwareScannerManager.scanEvents.collect { scannedBarcode ->
            val match = HardwareScannerManager.findProductByBarcode(products, scannedBarcode)
            if (match != null) {
                editingProduct = match.product
                HardwareScannerManager.soundFeedback(context)
            } else {
                val result = snackbarHostState.showSnackbar(
                    message = "Barcode not found: $scannedBarcode",
                    actionLabel = "Add product",
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) {
                    barcodeToCreateProduct = scannedBarcode
                }
            }
        }
    }

    // Calculations for Stock Screen Overview
    val totalCostValuation = remember(products) {
        products.sumOf { it.currentStock.coerceAtLeast(0.0) * it.costPrice.coerceAtLeast(0.0) }
    }
    val totalRetailValuation = remember(products) {
        products.sumOf { it.currentStock.coerceAtLeast(0.0) * it.sellingPrice.coerceAtLeast(0.0) }
    }
    val potentialProfit = remember(totalRetailValuation, totalCostValuation) {
        totalRetailValuation - totalCostValuation
    }
    val profitMarginPercent = remember(totalRetailValuation, totalCostValuation) {
        if (totalCostValuation > 0.0 && totalRetailValuation > 0.0) {
            ProductMarginCalculator.calculateMarginFromTotals(totalRetailValuation, totalCostValuation).roundToInt()
        } else 0
    }
    val totalUnitsInStock = remember(products) {
        products.sumOf { it.currentStock.coerceAtLeast(0.0) }
    }

    val lowStockUrgentList = remember(products) {
        products
            .filter { com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(it) }
            .sortedWith(
                compareBy<Product> { if (it.currentStock <= 0.0) 0 else 1 }
                    .thenBy {
                        val threshold = it.lowStockThreshold.coerceAtLeast(1.0)
                        it.currentStock / threshold
                    }
                    .thenBy { it.nameEn.lowercase() }
            )
    }
    val outOfStockCount = remember(lowStockUrgentList) {
        lowStockUrgentList.count { it.currentStock <= 0.0 }
    }
    val lowStockCount = lowStockUrgentList.size
    LaunchedEffect(lowStockCount) {
        if (lowStockCount == 0 && filterOnlyLowStock) {
            filterOnlyLowStock = false
        }
    }
    val discountCount = remember(products) {
        products.count { it.mrp > it.sellingPrice && it.sellingPrice > 0 }
    }

    val estReorderCost = remember(lowStockUrgentList) {
        lowStockUrgentList.sumOf { p ->
            val current = p.currentStock.coerceAtLeast(0.0)
            val target = (p.lowStockThreshold.coerceAtLeast(1.0) * 2.0)
            val suggested = (target - current).coerceAtLeast(1.0)
            suggested * p.costPrice.coerceAtLeast(0.0)
        }
    }

    val lowStockPreviewText = remember(lowStockUrgentList, isBn) {
        if (lowStockUrgentList.isEmpty()) {
            ""
        } else {
            val topItems = lowStockUrgentList.take(2).joinToString(", ") { p ->
                val name = if (isBn && p.nameBn.isNotBlank()) p.nameBn else p.nameEn
                if (p.currentStock <= 0.0) {
                    "$name (OUT)"
                } else {
                    "$name (${ExpiryUtils.formatCompactQty(p.currentStock)} ${p.unitType})"
                }
            }
            if (lowStockUrgentList.size > 2) {
                "$topItems +${lowStockUrgentList.size - 2} more"
            } else {
                topItems
            }
        }
    }

    // Batch & Date-Aware Expiry Calculations (30-day threshold)
    val batchesByProduct = remember(allBatches) { allBatches.groupBy { it.productId } }
    val isRepairingProducts by viewModel.isRepairingProducts.collectAsState()
    val recoveryInspection by viewModel.productRecoveryInspection.collectAsState()
    val recoverableProductsCount = recoveryInspection.activeCount
    val expirySummary = remember(products, allBatches) {
        ExpiryUtils.buildExpirySummary(products, allBatches, thresholdDays = 30)
    }
    val expiryAlerts = expirySummary.activeItems
    val expiredAlertsCount = expirySummary.expiredItems.size
    val expiringSoonAlertsCount = expirySummary.soonItems.size
    val expiryIssueCount = expirySummary.totalIssueCount
    val expiryTrackedCount = expirySummary.totalActiveTracked
    val expiryAtRiskCost = expirySummary.expiredRiskValue + expirySummary.soonRiskValue
    val expiryChipCount = if (expiryIssueCount > 0) expiryIssueCount else expiryTrackedCount

    LaunchedEffect(expiryChipCount) {
        if (expiryChipCount == 0 && filterExpiryOnly) {
            filterExpiryOnly = false
        }
    }

    LaunchedEffect(lowStockCount) {
        if (lowStockCount == 0 && filterOnlyLowStock) {
            filterOnlyLowStock = false
        }
    }

    val hasActiveFilters = searchQuery.isNotBlank() ||
        selectedCategory != "All Items" ||
        filterOnlyLowStock ||
        filterExpiryOnly ||
        filterDiscountsOnly

    // Filtering logic
    val filteredProducts = remember(
        products,
        batchesByProduct,
        expiryIssueCount,
        searchQuery,
        selectedCategory,
        filterOnlyLowStock,
        filterExpiryOnly,
        filterDiscountsOnly,
        sortMode
    ) {
        products.filter { prod ->
            val matchesSearch = searchQuery.isBlank() ||
                prod.nameEn.contains(searchQuery, ignoreCase = true) ||
                prod.nameBn.contains(searchQuery, ignoreCase = true) ||
                prod.barcode.contains(searchQuery, ignoreCase = true) ||
                prod.barcodeVariantsJson.contains(searchQuery, ignoreCase = true)

            val matchesCategory = selectedCategory == "All Items" || prod.category.equals(selectedCategory, ignoreCase = true)
            val matchesLowStock = !filterOnlyLowStock || com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(prod)
            val prodBatches = batchesByProduct[prod.id].orEmpty()
            val matchesExpiry = if (!filterExpiryOnly) {
                true
            } else if (expiryIssueCount > 0) {
                ExpiryUtils.productHasUrgentExpiry(prod, prodBatches, thresholdDays = 30)
            } else {
                ExpiryUtils.productHasExpiryData(prod, prodBatches)
            }
            val matchesDiscount = !filterDiscountsOnly || (prod.mrp > prod.sellingPrice && prod.sellingPrice > 0)

            matchesSearch && matchesCategory && matchesLowStock && matchesExpiry && matchesDiscount
        }.sortedWith { p1, p2 ->
            when (sortMode) {
                "Stock Low-High" -> p1.currentStock.compareTo(p2.currentStock)
                "Cost High-Low" -> p2.costPrice.compareTo(p1.costPrice)
                "Name A-Z" -> p1.nameEn.compareTo(p2.nameEn)
                else -> 0
            }
        }
    }

    // Category list with product counts (populated categories A-Z, then empty managed categories A-Z)
    val dynamicCategories = remember(managedCategories, products) {
        val catMap = mutableMapOf<String, Int>()
        products.forEach { p ->
            val rawCat = com.example.util.CategoryPolicy.normalizeCategoryName(p.category).ifBlank { "Other" }
            val matchedKey = managedCategories.firstOrNull { it.equals(rawCat, ignoreCase = true) } ?: rawCat
            catMap[matchedKey] = (catMap[matchedKey] ?: 0) + 1
        }
        val allNames = com.example.util.CategoryPolicy.deduplicateCaseInsensitive(
            managedCategories + catMap.keys
        ).sortedWith(
            compareByDescending<String> { (catMap[it] ?: 0) > 0 }
                .thenBy { it.lowercase() }
        )
        listOf("All Items" to products.size) + allNames.map { it to (catMap[it] ?: 0) }
    }

    // Dialogs
    if (showReorderHubDialog) {
        ReorderHubDialog(
            products = products,
            onRestockProduct = { targetProduct, addedQty ->
                viewModel.saveProduct(targetProduct.copy(currentStock = targetProduct.currentStock + addedQty)) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync restock",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onCustomRestock = { targetProduct, _ ->
                stockInProduct = targetProduct
            },
            onDismissAlertsWithFeedback = { ids, onOutcome ->
                viewModel.setLowStockDismissed(ids, dismissed = true) { res ->
                    val outcome = res.getOrNull()
                    if (outcome != null) {
                        onOutcome(outcome.syncedToCloud, outcome.statusMessage)
                    } else {
                        onOutcome(false, res.exceptionOrNull()?.message)
                    }
                }
            },
            onRestoreAlertsWithFeedback = { ids, onOutcome ->
                viewModel.setLowStockDismissed(ids, dismissed = false) { res ->
                    val outcome = res.getOrNull()
                    if (outcome != null) {
                        onOutcome(outcome.syncedToCloud, outcome.statusMessage)
                    } else {
                        onOutcome(false, res.exceptionOrNull()?.message)
                    }
                }
            },
            syncStatus = syncStatus,
            pendingSyncCount = pendingSyncCount,
            lastSyncTimestamp = lastSyncTime,
            lastSyncError = lastSyncError,
            onSyncNow = { viewModel.triggerManualSync() },
            onDismissRequest = { showReorderHubDialog = false }
        )
    }

    if (showPurchaseHistoryDialog) {
        val purchases by viewModel.purchases.collectAsState()
        val allPurchaseItems by viewModel.allPurchaseItems.collectAsState()
        PurchaseHistoryDialog(
            purchases = purchases,
            allPurchaseItems = allPurchaseItems,
            onEditPurchase = { purch, items ->
                viewModel.openPurchaseBillEditDraft(purch, items)
                showEditPurchaseBillDialog = true
            },
            onDeletePurchase = { pId -> viewModel.deletePurchase(pId) },
            onDismissRequest = { showPurchaseHistoryDialog = false }
        )
    }

    if (showShop2HubDialog) {
        Shop2TransferHubDialog(
            viewModel = viewModel,
            isBn = isBn,
            onDismissRequest = { showShop2HubDialog = false }
        )
    }

    if (showEditPurchaseBillDialog) {
        val suppliers by viewModel.suppliers.collectAsState()
        val purchaseBillDraft by viewModel.purchaseBillDraft.collectAsState()
        val isSavingPurchaseBill by viewModel.isSavingPurchaseBill.collectAsState()
        val cashBalances by viewModel.cashBalances.collectAsState()
        val cashLedgerEntries by viewModel.cashLedgerEntries.collectAsState()
        val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
        val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
        val allPurchases by viewModel.purchases.collectAsState()
        val reserveAvailable = cashBalances?.reserveBalance ?: 0.0
        val drawerAvailable = remember(
            cashLedgerEntries,
            cashRegisterClosings,
            cashDrawerMovements,
            allPurchases
        ) {
            viewModel.buildLiveGallaSummary().expectedCash
        }
        SupplierPurchaseBillDialog(
            suppliers = suppliers,
            products = products,
            draftState = purchaseBillDraft,
            onDraftChange = { transform ->
                viewModel.updateSupplierPurchaseBillDraft(transform)
            },
            onClearDraft = {
                viewModel.clearSupplierPurchaseBillDraft()
            },
            managedCategories = managedCategories,
            isSaving = isSavingPurchaseBill,
            drawerAvailable = drawerAvailable,
            reserveAvailable = reserveAvailable,
            onSaveNewProduct = { newProd, onResult ->
                viewModel.saveProduct(newProd, onResult)
            },
            onDismissRequest = {
                if (!isSavingPurchaseBill) {
                    showEditPurchaseBillDialog = false
                }
            },
            onSavePurchaseBillWithCashPlan = { purchase, items, _, priceUpdates, cashPlan, includeOwnerAdded ->
                viewModel.updatePurchase(
                    purchase = purchase,
                    items = items,
                    priceUpdates = priceUpdates,
                    cashSourcePlan = cashPlan,
                    includeOwnerAddedCash = includeOwnerAdded,
                    onError = { errMsg ->
                        Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                    },
                    onComplete = {
                        viewModel.clearSupplierPurchaseBillDraft()
                        showEditPurchaseBillDialog = false
                        Toast.makeText(
                            context,
                            if (isBn) "ক্রয় বিল আপডেট হয়েছে" else "Purchase bill updated",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            },
            onSavePurchaseBill = { _, _, _, _ -> }
        )
    }

    if (stockInProduct != null) {
        val suppliers by viewModel.suppliers.collectAsState()
        val suppNames = suppliers.map { it.name }.filter { it.isNotBlank() }.ifEmpty { listOf("Anath Ghosh", "Dabur wholesale", "GOLAM MOSTAFA") }
        StockInDialog(
            product = stockInProduct!!,
            suppliersList = suppNames,
            onConfirmStockIn = { updatedProd, purchase, purchaseItem, batch ->
                viewModel.saveProduct(updatedProd) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync stock update",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                if (purchase != null && purchaseItem != null) {
                    viewModel.recordPurchase(purchase, listOf(purchaseItem))
                }
                if (batch != null) {
                    viewModel.saveBatch(batch)
                }
                stockInProduct = null
            },
            onDismissRequest = { stockInProduct = null }
        )
    }

    if (historyProduct != null) {
        val purchases by viewModel.purchases.collectAsState()
        val allPurchaseItems by viewModel.allPurchaseItems.collectAsState()
        ProductPurchaseHistoryDialog(
            product = historyProduct!!,
            purchases = purchases,
            allPurchaseItems = allPurchaseItems,
            onOpenStockIn = {
                stockInProduct = historyProduct
                historyProduct = null
            },
            onDismissRequest = { historyProduct = null }
        )
    }

    if (fixStockProduct != null) {
        FixStockDialog(
            product = fixStockProduct!!,
            onConfirmFix = { updatedProd, reason ->
                viewModel.saveProduct(updatedProd) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync stock adjustment",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                fixStockProduct = null
            },
            onDismissRequest = { fixStockProduct = null }
        )
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            onDismissRequest = { showBarcodeScanner = false },
            onBarcodeScanned = { scannedCode ->
                val resolvedMatch = com.example.util.HardwareScannerManager.findProductByBarcode(products, scannedCode)
                searchQuery = resolvedMatch?.let { m ->
                    m.variantBarcode.ifBlank { m.product.barcode.ifBlank { m.product.nameEn } }
                } ?: scannedCode
                showBarcodeScanner = false
            }
        )
    }

    if (showAddDialog) {
        AddEditProductDialog(
            initialProduct = null,
            isEditMode = false,
            existingProducts = products,
            managedCategories = managedCategories,
            externalCategorySelection = categoryOverrideSignal,
            externalCategoryRename = categoryRenameSignal,
            onOpenCategoryManager = {
                categoryManagerFromProductForm = true
                showManageCategoriesDialog = true
            },
            onSaveProduct = { newProduct ->
                viewModel.saveProduct(newProduct) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync product",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                showAddDialog = false
            },
            onSaveAndAddAnother = { newProduct ->
                viewModel.saveProduct(newProduct) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync product",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismissRequest = { showAddDialog = false }
        )
    }

    if (showExpiryAlertDialog) {
        val storeNameLabel = com.example.data.store.StoreInfoManager.getReceiptStoreProfile(context).storeName
        ExpiryAlertDialog(
            products = products,
            batches = allBatches,
            storeName = storeNameLabel,
            isExpiryFilterActive = filterExpiryOnly,
            onToggleStockListFilter = { enable -> filterExpiryOnly = enable },
            onWriteOffExpired = { targetProduct, targetBatch, recommendedQty ->
                stockOutInitialQty = recommendedQty
                stockOutInitialReason = "EXPIRED"
                stockOutTargetBatchId = targetBatch?.id
                stockOutTargetBatchLabel = targetBatch?.batchNumber?.ifBlank { "DEFAULT" }
                stockOutProduct = targetProduct
            },
            onManageBatches = { targetProduct ->
                managingBatchesProduct = targetProduct
            },
            onEditProduct = { targetProduct ->
                editingProduct = targetProduct
            },
            onQuickUpdateExpiry = { productId, batchId, newDate ->
                viewModel.updateQuickExpiry(productId, batchId, newDate) { res ->
                    val msg = if (res.isSuccess) {
                        if (newDate.isBlank()) {
                            if (isBn) "মেয়াদের তারিখ মুছে ফেলা হয়েছে" else "Expiry date cleared"
                        } else {
                            if (isBn) "মেয়াদের তারিখ আপডেট হয়েছে" else "Expiry date updated"
                        }
                    } else {
                        res.exceptionOrNull()?.message ?: "Failed to update expiry"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onClearSoldOutExpiry = { productId ->
                viewModel.clearSoldOutExpiryDates(listOf(productId)) { res ->
                    val msg = if (res.isSuccess) {
                        if (isBn) "পুরনো মেয়াদের তারিখ সরানো হয়েছে" else "Old expiry date cleared"
                    } else {
                        res.exceptionOrNull()?.message ?: "Failed to clear date"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onClearAllSoldOutExpiries = {
                viewModel.clearSoldOutExpiryDates(null) { res ->
                    val count = res.getOrDefault(0)
                    val msg = if (res.isSuccess) {
                        if (isBn) "${count}টি স্টক শূন্য পণ্যের তারিখ মুছে ফেলা হয়েছে" else "Cleared old expiry dates from $count sold-out item(s)"
                    } else {
                        res.exceptionOrNull()?.message ?: "Failed to clear sold-out dates"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onReconcileStuckBatches = {
                viewModel.reconcileStuckBatches { res ->
                    val count = res.getOrDefault(0)
                    val msg = if (res.isSuccess) {
                        if (isBn) "${count}টি পণ্যের পুরনো ব্যাচ স্টকের সাথে মিলানো হয়েছে" else "Synced stuck batches for $count product(s)"
                    } else {
                        res.exceptionOrNull()?.message ?: "Failed to sync batches"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onApplyClearancePrice = { productId, batchId, newPrice ->
                viewModel.applyClearancePrice(productId, batchId, newPrice) { res ->
                    val msg = if (res.isSuccess) {
                        if (isBn) "ক্লিয়ারেন্স মূল্য ₹${"%.2f".format(newPrice)} সেভ হয়েছে" else "Clearance price ₹${"%.2f".format(newPrice)} applied"
                    } else {
                        res.exceptionOrNull()?.message ?: "Failed to update price"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onDismissRequest = { showExpiryAlertDialog = false }
        )
    }

    if (editingProduct != null) {
        AddEditProductDialog(
            initialProduct = editingProduct,
            isEditMode = true,
            existingProducts = products,
            managedCategories = managedCategories,
            externalCategorySelection = categoryOverrideSignal,
            externalCategoryRename = categoryRenameSignal,
            onOpenCategoryManager = {
                categoryManagerFromProductForm = true
                showManageCategoriesDialog = true
            },
            onSaveProduct = { updatedProduct ->
                viewModel.saveProduct(updatedProduct) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync product changes",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                editingProduct = null
            },
            onDismissRequest = { editingProduct = null }
        )
    }

    if (showRecoveryReviewDialog) {
        ProductRecoveryReviewDialog(
            inspection = recoveryInspection,
            isBn = isBn,
            isBusy = isRepairingProducts,
            onApplyCandidateFix = { candidate, restoreStock ->
                viewModel.applyProductRecoveryCandidate(
                    candidate = candidate,
                    restoreStockFromBatches = restoreStock
                ) { res ->
                    res.onSuccess { updated ->
                        val msg = if (restoreStock && candidate.hasZeroStockWithBatch) {
                            if (isBn) "${candidate.displayName}-এর স্টক ফেরত এসেছে" else "Restored stock for ${candidate.displayName}"
                        } else {
                            if (isBn) "${updated.nameEn.ifBlank { candidate.displayName }} মেরামত হয়েছে" else "Fixed ${candidate.displayName}"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Fix failed", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onKeepZeroAndClearBatches = { candidate ->
                viewModel.keepZeroStockAndClearBatches(candidate) { res ->
                    res.onSuccess { cleared ->
                        val msg = if (isBn) {
                            "${candidate.displayName}-এর স্টক ০ রাখা হয়েছে ($cleared টি পুরনো ব্যাচ পরিষ্কার)"
                        } else {
                            "Kept 0 stock & cleared $cleared old batch(es) for ${candidate.displayName}"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to clear batches", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onEditProduct = { productToEdit ->
                showRecoveryReviewDialog = false
                editingProduct = productToEdit
            },
            onDismissCandidate = { candidate ->
                viewModel.dismissProductRecovery(candidate)
                Toast.makeText(
                    context,
                    if (isBn) "${candidate.displayName} উপেক্ষা করা হয়েছে" else "Dismissed ${candidate.displayName}",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onUndismissCandidate = { candidate ->
                viewModel.undismissProductRecovery(candidate.productId)
            },
            onFixSafeAll = { safeCandidates ->
                viewModel.repairSafeProductMetadata(safeCandidates) { res ->
                    res.onSuccess { report ->
                        Toast.makeText(context, report.toSummaryText(isBn), Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Repair failed", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismissAll = { candidates ->
                viewModel.dismissAllProductRecoveries(candidates)
                Toast.makeText(
                    context,
                    if (isBn) "${candidates.size} টি আইটেম উপেক্ষা করা হয়েছে" else "Dismissed ${candidates.size} item(s)",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismissRequest = { showRecoveryReviewDialog = false }
        )
    }

    if (managingBatchesProduct != null) {
        val targetProduct = managingBatchesProduct!!
        val productBatches = allBatches.filter { it.productId == targetProduct.id }
        BatchManagementDialog(
            product = targetProduct,
            batches = productBatches,
            onSaveBatch = { batch -> viewModel.saveBatch(batch) },
            onDeleteBatch = { batchId -> viewModel.deleteBatch(batchId) },
            onDismissRequest = { managingBatchesProduct = null }
        )
    }

    if (stockOutProduct != null) {
        StockOutDialog(
            product = stockOutProduct!!,
            initialQty = stockOutInitialQty,
            initialReasonId = stockOutInitialReason,
            targetBatchLabel = stockOutTargetBatchLabel,
            onConfirmStockOut = { plan, onResult ->
                viewModel.recordStockOut(plan, targetBatchId = stockOutTargetBatchId) { result ->
                    onResult(result)
                    if (result.isSuccess) {
                        Toast.makeText(
                            context,
                            if (plan.linkedExpense != null) {
                                "Stock reduced & recorded as ${plan.linkedExpense.category}"
                            } else {
                                "Stock reduced"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                        stockOutProduct = null
                        stockOutInitialQty = 0.0
                        stockOutInitialReason = null
                        stockOutTargetBatchId = null
                        stockOutTargetBatchLabel = null
                    }
                }
            },
            onDismissRequest = {
                stockOutProduct = null
                stockOutInitialQty = 0.0
                stockOutInitialReason = null
                stockOutTargetBatchId = null
                stockOutTargetBatchLabel = null
            }
        )
    }

    if (showOfflineSyncDialog) {
        val cloudDiagnosticsState by viewModel.cloudDiagnosticsState.collectAsState()
        val isDirectionalSyncBusy by viewModel.isDirectionalCloudSyncRunning.collectAsState()
        val defaultDbMigrationProgress by viewModel.defaultDbMigrationProgress.collectAsState()
        val isExportingFullLocalDb by viewModel.isExportingFullLocalDb.collectAsState()
        OfflineLocalModeDialog(
            syncStatus = syncStatus,
            currentUser = currentUser,
            lastSyncTimestamp = lastSyncTime ?: 0L,
            onSyncNow = { viewModel.triggerManualSync() },
            onDismissRequest = { showOfflineSyncDialog = false },
            diagnosticsState = cloudDiagnosticsState,
            onVerifyCloud = { viewModel.verifyCloudServerCounts(force = true, bypassQuotaPause = true) },
            onResumeFromQuotaPause = { viewModel.resumeFromQuotaPauseAndSync() },
            onForceUploadToCloud = {
                viewModel.forceUploadLocalDataToCloud { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onPullFromCloud = {
                viewModel.pullAllDataFromCloud { res ->
                    val msg = res.fold(
                        onSuccess = { s ->
                            if (isBn) {
                                "ক্লাউড থেকে আনা হয়েছে: ${s.products} পণ্য, ${s.batches} ব্যাচ, ${s.customers} গ্রাহক, ${s.suppliers} মহাজন, ${s.sales} বিল, ${s.ledgers} খাতা এন্ট্রি"
                            } else {
                                "Pulled from cloud: ${s.products} products, ${s.batches} batches, ${s.customers} customers, ${s.suppliers} suppliers, ${s.sales} bills, ${s.ledgers} ledgers"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "ডাউনলোড ব্যর্থ হয়েছে" else "Pull from cloud failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isDirectionalSyncBusy = isDirectionalSyncBusy,
            defaultDbMigrationProgress = defaultDbMigrationProgress,
            onResumeDefaultDbMigration = {
                viewModel.startOrResumeDefaultDbMigrationUpload { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onTestDefaultDbWriteRead = {
                viewModel.testDefaultDbWriteAndRead { res ->
                    val msg = res.fold(
                        onSuccess = { probe ->
                            if (isBn) {
                                "${probe.databaseId} এ ১টি রাইট ও ১টি রিড সফল হয়েছে"
                            } else {
                                "1 write & 1 read succeeded on ${probe.databaseId}"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "পরীক্ষা ব্যর্থ হয়েছে" else "Preflight test failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onExportFullLocalDatabaseToUri = { uri ->
                viewModel.exportFullLocalDatabaseToUri(uri = uri) { res ->
                    val msg = res.fold(
                        onSuccess = { summary ->
                            if (isBn) {
                                "সম্পূর্ণ লোকাল ডাটাবেজ সেভ হয়েছে: ${summary.tableCount}টি টেবিল, ${summary.totalRecords}টি রেকর্ড"
                            } else {
                                "Full local database saved: ${summary.totalRecords} records across ${summary.tableCount} tables"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "এক্সপোর্ট ব্যর্থ হয়েছে" else "Full local DB export failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onCheckTabletStatus = {
                viewModel.checkTabletMigrationStatus { res ->
                    val msg = res.fold(
                        onSuccess = { unlocked ->
                            if (unlocked) {
                                if (isBn) "ট্যাবলেট মাইগ্রেশন নিশ্চিত হয়েছে! ফোন আনলক হয়েছে।" else "Tablet migration confirmed! Phone unlocked safely."
                            } else {
                                if (isBn) "ট্যাবলেট ফ্ল্যাগ এখনো পাওয়া যায়নি। ট্যাবলেটে Sync Now চাপুন অথবা ফোন আনলক করুন।" else "Tablet completion flag not found yet. Tap Sync Now on tablet or Unlock Phone."
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "স্ট্যাটাস যাচাই ব্যর্থ হয়েছে" else "Status check failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onUnlockPhoneAfterTabletMigration = {
                viewModel.unlockPhoneAfterTabletMigration { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "ফোন আনলক ব্যর্থ হয়েছে" else "Unlock failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isExportingLocalDb = isExportingFullLocalDb
        )
    }

    if (printLabelProduct != null) {
        PrintLabelDialog(
            product = printLabelProduct!!,
            viewModel = viewModel,
            onUpdateProduct = { updatedProduct ->
                printLabelProduct = updatedProduct
            },
            onDismissRequest = { printLabelProduct = null }
        )
    }

    if (managingVariantsProduct != null) {
        QuickManageVariantsDialog(
            product = managingVariantsProduct!!,
            existingProducts = products,
            initialTab = managingVariantsInitialTab,
            onSaveProduct = { updatedProduct ->
                viewModel.saveProduct(updatedProduct)
                Toast.makeText(
                    context,
                    if (isBn) "ভেরিয়েন্ট ও প্যাক টায়ার সংরক্ষিত হয়েছে" else "Variants & pack tiers saved",
                    Toast.LENGTH_SHORT
                ).show()
                managingVariantsProduct = null
            },
            onDismissRequest = { managingVariantsProduct = null }
        )
    }

    if (showStockOutReport) {
        val stockOutEntries by viewModel.stockOutEntries.collectAsState()
        StockOutReportDialog(
            entries = stockOutEntries,
            onDismissRequest = { showStockOutReport = false }
        )
    }

    if (productToDelete != null) {
        AlertDialog(
            onDismissRequest = { productToDelete = null },
            title = { Text(if (isBn) "পণ্য মুছুন?" else "Delete Product?") },
            text = {
                Text(
                    if (isBn) "আপনি কি নিশ্চিত যে '${productToDelete?.nameEn}' মুছে ফেলতে চান?"
                    else "Are you sure you want to delete '${productToDelete?.nameEn}'?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        productToDelete?.let { prod ->
                            viewModel.deleteProduct(prod.id) { res ->
                                if (res.isSuccess) {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "'${prod.nameEn}' মুছে ফেলা হয়েছে" else "Deleted '${prod.nameEn}'",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        res.exceptionOrNull()?.message ?: if (isBn) "পণ্য মুছে ফেলা যায়নি" else "Failed to delete product",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                        productToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isBn) "মুছুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { productToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    if (barcodeToCreateProduct != null) {
        AddEditProductDialog(
            initialProduct = Product(
                id = UUID.randomUUID().toString(),
                barcode = barcodeToCreateProduct!!
            ),
            isEditMode = false,
            existingProducts = products,
            managedCategories = managedCategories,
            externalCategorySelection = categoryOverrideSignal,
            externalCategoryRename = categoryRenameSignal,
            onOpenCategoryManager = {
                categoryManagerFromProductForm = true
                showManageCategoriesDialog = true
            },
            onSaveProduct = { newProduct ->
                viewModel.saveProduct(newProduct) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync product",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                barcodeToCreateProduct = null
            },
            onSaveAndAddAnother = { newProduct ->
                viewModel.saveProduct(newProduct) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync product",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismissRequest = { barcodeToCreateProduct = null }
        )
    }

    if (showManageCategoriesDialog) {
        ManageCategoriesDialog(
            categories = managedCategories,
            products = products,
            isUpdating = isUpdatingCategories,
            activeSelectedCategory = if (categoryManagerFromProductForm) null else selectedCategory,
            allowTapToSelect = categoryManagerFromProductForm,
            onSelectCategory = if (categoryManagerFromProductForm) {
                { picked ->
                    categoryOverrideSignal = ((categoryOverrideSignal?.first ?: 0) + 1) to picked
                    showManageCategoriesDialog = false
                }
            } else {
                null
            },
            onAddCategory = { newCat, cb ->
                viewModel.addProductCategory(newCat, cb)
            },
            onRenameCategory = { oldName, newName, cb ->
                viewModel.renameProductCategory(oldName, newName) { res ->
                    res.onSuccess { outcome ->
                        if (selectedCategory.equals(outcome.oldName, ignoreCase = true)) {
                            selectedCategory = outcome.newName
                        }
                        categoryRenameSignal = Triple(
                            (categoryRenameSignal?.first ?: 0) + 1,
                            outcome.oldName,
                            outcome.newName
                        )
                    }
                    cb(res)
                }
            },
            onDeleteCategory = { targetName, replacementName, cb ->
                viewModel.deleteProductCategory(targetName, replacementName) { res ->
                    res.onSuccess { outcome ->
                        if (selectedCategory.equals(outcome.deletedName, ignoreCase = true)) {
                            selectedCategory = "All Items"
                        }
                        val fallbackCat = outcome.replacementName
                            ?: managedCategories.firstOrNull { !it.equals(outcome.deletedName, ignoreCase = true) }
                            ?: "Other"
                        categoryRenameSignal = Triple(
                            (categoryRenameSignal?.first ?: 0) + 1,
                            outcome.deletedName,
                            fallbackCat
                        )
                    }
                    cb(res)
                }
            },
            onRestoreDefaults = { cb ->
                viewModel.restoreDefaultCategories(cb)
            },
            onDismissRequest = { showManageCategoriesDialog = false }
        )
    }

    if (previewPhotoProduct != null) {
        val previewProd = previewPhotoProduct!!
        com.example.ui.components.ProductPhotoPreviewDialog(
            product = previewProd,
            isBn = previewProd.nameBn.isNotBlank(),
            resolveFullImageFile = { viewModel.resolveProductFullImageFile(it) },
            onDismissRequest = { previewPhotoProduct = null }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.appColors.background)
        ) {
            // Inset Rounded Maroon Header Card (Inventory Overview)
            val headerMaroonTop = if (MaterialTheme.appColors.isDark) Color(0xFF881B38) else MaterialTheme.appColors.accentMaroon
            val headerMaroonBottom = if (MaterialTheme.appColors.isDark) Color(0xFF5A1126) else Color(0xFF6B152E)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                shape = RoundedCornerShape(18.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                colors = CardDefaults.cardColors(containerColor = headerMaroonTop)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(headerMaroonTop, headerMaroonBottom)
                            )
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val displayedValuation = when (valuationMode) {
                            1 -> totalRetailValuation
                            2 -> potentialProfit
                            else -> totalCostValuation
                        }
                        val valuationTag = when (valuationMode) {
                            1 -> if (isBn) "বিক্রয়" else "Retail"
                            2 -> if (isBn) "লাভ" else "Profit"
                            else -> if (isBn) "ক্রয়" else "Cost"
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { valuationMode = (valuationMode + 1) % 3 }
                                .padding(end = 8.dp)
                                .testTag("inventory_valuation_toggle")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isBn) "ইনভেন্টরি ওভারভিউ" else "Inventory Overview",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.White.copy(alpha = 0.18f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = valuationTag,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.appColors.accentGold
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Icon(
                                            imageVector = Icons.Default.SwapHoriz,
                                            contentDescription = "Switch valuation metric",
                                            tint = MaterialTheme.appColors.accentGold,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            Text(
                                text = "₹${"%.2f".format(displayedValuation)}",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )

                            val compactSubText = if (!canViewCostPrice) {
                                if (isBn) {
                                    "খুচরা মূল্য: ₹${"%.0f".format(totalRetailValuation)}"
                                } else {
                                    "Retail Value: ₹${"%.0f".format(totalRetailValuation)}"
                                }
                            } else {
                                when (valuationMode) {
                                    1 -> if (isBn) {
                                        "ক্রয় মূল্য: ₹${"%.0f".format(totalCostValuation)}"
                                    } else {
                                        "Cost Value: ₹${"%.0f".format(totalCostValuation)}"
                                    }
                                    2 -> if (isBn) {
                                        "$profitMarginPercent% মার্জিন"
                                    } else {
                                        "$profitMarginPercent% margin"
                                    }
                                    else -> if (isBn) {
                                        "খুচরা মূল্য: ₹${"%.0f".format(totalRetailValuation)} (+$profitMarginPercent%)"
                                    } else {
                                        "Retail Value: ₹${"%.0f".format(totalRetailValuation)} (+$profitMarginPercent%)"
                                    }
                                }
                            }

                            Text(
                                text = compactSubText,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Live Cloud Sync Badge (clickable -> OfflineLocalModeDialog)
                            val (syncDotColor, syncIcon, syncLabel) = when (syncStatus) {
                                SyncStatus.LIVE_ACTIVE -> Triple(Color(0xFF4ADE80), Icons.Default.CloudDone, if (isBn) "লাইভ" else "Live")
                                SyncStatus.SYNCING -> Triple(Color(0xFF38BDF8), Icons.Default.Sync, if (isBn) "সিঙ্ক" else "Sync")
                                SyncStatus.ERROR -> Triple(Color(0xFFF87171), Icons.Default.CloudOff, if (isBn) "ত্রুটি" else "Err")
                                SyncStatus.OFFLINE -> Triple(Color(0xFFFBBF24), Icons.Default.CloudOff, if (isBn) "লোকাল" else "Local")
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                modifier = Modifier
                                    .heightIn(min = 30.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showOfflineSyncDialog = true }
                                    .testTag("stock_sync_status_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .background(syncDotColor, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = syncIcon,
                                        contentDescription = "Cloud Sync Status",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = syncLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            // Gold Total Items Badge (clickable to clear active filters)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.appColors.accentGold,
                                modifier = Modifier
                                    .heightIn(min = 30.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (hasActiveFilters) {
                                            searchQuery = ""
                                            selectedCategory = "All Items"
                                            filterOnlyLowStock = false
                                            filterExpiryOnly = false
                                            filterDiscountsOnly = false
                                            Toast.makeText(
                                                context,
                                                if (isBn) "সকল ফিল্টার পরিষ্কার করা হয়েছে" else "Cleared all active filters",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            Toast.makeText(
                                                context,
                                                if (isBn) "মোট ${products.size} টি পণ্য (${outOfStockCount} টি স্টক শেষ)" else "${products.size} SKUs • $outOfStockCount out of stock",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                    .testTag("stock_total_items_badge")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = if (hasActiveFilters) {
                                            if (isBn) "${filteredProducts.size}/${products.size} পণ্য" else "${filteredProducts.size}/${products.size} Items"
                                        } else {
                                            if (isBn) "${products.size} পণ্য" else "${products.size} Items"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1F1600),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item { Spacer(modifier = Modifier.height(4.dp)) }

                if (recoverableProductsCount > 0) {
                    val onlyStockMismatches = recoveryInspection.activeCandidates.all { it.hasOnlyStockMismatch }
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showRecoveryReviewDialog = true }
                                .testTag("stock_repair_products_card"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.lightGoldTint),
                            border = BorderStroke(1.dp, MaterialTheme.appColors.accentGold.copy(alpha = 0.65f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.appColors.accentGold.copy(alpha = 0.22f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Sync,
                                            contentDescription = null,
                                            tint = MaterialTheme.appColors.navyPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            onlyStockMismatches && isBn ->
                                                "$recoverableProductsCount টি পণ্যের স্টক ও ব্যাচ অমিল"
                                            onlyStockMismatches ->
                                                "$recoverableProductsCount Product Stock/Batch Mismatch"
                                            isBn ->
                                                "$recoverableProductsCount টি পণ্যের নাম/স্টক/দাম যাচাইযোগ্য"
                                            else ->
                                                "$recoverableProductsCount Products Missing Name, Stock or Price"
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.navyPrimary
                                    )
                                    Text(
                                        text = when {
                                            onlyStockMismatches && isBn ->
                                                "স্টক ০ কিন্তু পুরনো ব্যাচে পরিমাণ আছে। স্টক ০ রাখতে বা ফেরত আনতে যাচাই করুন।"
                                            onlyStockMismatches ->
                                                "Zero stock with active batches detected. Review to keep 0 or restore."
                                            isBn ->
                                                "ব্যাচ ও বিল থেকে প্রতিটি পণ্যের তথ্য যাচাই করে ঠিক বা উপেক্ষা করুন।"
                                            else ->
                                                "Inspect affected items to fix, clear stale batches, or dismiss cleanly."
                                        },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.appColors.textSecondary
                                    )
                                }
                                Button(
                                    onClick = { showRecoveryReviewDialog = true },
                                    enabled = !isRepairingProducts,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.appColors.navyPrimary,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("stock_repair_products_button")
                                ) {
                                    Text(
                                        text = if (isRepairingProducts) {
                                            if (isBn) "অপেক্ষা..." else "Working..."
                                        } else {
                                            if (isBn) "যাচাই ও ঠিক" else "Review & Fix"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 1: Low Stock & Restock Alert Card (Shown only when low-stock or out-of-stock items exist)
                if (lowStockCount > 0) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { filterOnlyLowStock = !filterOnlyLowStock }
                                .testTag("restocking_alert_card"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.restockAlertTint),
                            border = BorderStroke(if (filterOnlyLowStock) 2.dp else 1.dp, MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.appColors.lightRedTint,
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Warning,
                                                contentDescription = "Low stock warning",
                                                tint = MaterialTheme.appColors.dangerAccent,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val restockHeadline = if (isBn) {
                                                "$lowStockCount টি পণ্য রিস্টক প্রয়োজন"
                                            } else if (lowStockCount == 1) {
                                                "1 Item Needs Restocking"
                                            } else {
                                                "$lowStockCount Items Need Restocking"
                                            }
                                            Text(
                                                text = restockHeadline,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = MaterialTheme.appColors.dangerAccent,
                                                modifier = Modifier.weight(1f, fill = false),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (outOfStockCount > 0) Color(0xFFDC2626) else MaterialTheme.appColors.dangerAccent.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = if (isBn) "$outOfStockCount শেষ" else "$outOfStockCount OUT",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (outOfStockCount > 0) Color.White else MaterialTheme.appColors.dangerAccent,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        Text(
                                            text = if (isBn) {
                                                "আনুমানিক রিস্টক খরচ: ₹${"%.2f".format(estReorderCost)}"
                                            } else {
                                                "Est. Reorder Cost: ₹${"%.2f".format(estReorderCost)}"
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.appColors.dangerAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (lowStockPreviewText.isNotBlank()) {
                                            Text(
                                                text = lowStockPreviewText,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.appColors.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Button(
                                    onClick = { showReorderHubDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .testTag("reorder_hub_button")
                                ) {
                                    Text(
                                        text = if (isBn) "রি-অর্ডার হাব >" else "Reorder Hub >",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Expiry Alert Management Card (Shown only when expired or expiring-soon items exist)
                if (expiryIssueCount > 0) {
                    item {
                    val hasExpired = expiredAlertsCount > 0
                    val hasExpiringSoon = expiringSoonAlertsCount > 0
                    val expiryCardBg = when {
                        hasExpired -> MaterialTheme.appColors.lightRedTint
                        hasExpiringSoon -> MaterialTheme.appColors.lightGoldTint
                        else -> MaterialTheme.appColors.lightGoldTint
                    }
                    val expiryCardBorder = when {
                        hasExpired -> MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f)
                        hasExpiringSoon -> MaterialTheme.appColors.accentGold.copy(alpha = 0.6f)
                        else -> MaterialTheme.appColors.cardBorder
                    }
                    val expiryIconBg = when {
                        hasExpired -> MaterialTheme.appColors.lightRedTint
                        hasExpiringSoon -> MaterialTheme.appColors.lightGoldTint
                        else -> MaterialTheme.appColors.lightGoldTint
                    }
                    val expiryIconTint = when {
                        hasExpired -> MaterialTheme.appColors.dangerAccent
                        hasExpiringSoon -> MaterialTheme.appColors.accentGold
                        else -> MaterialTheme.appColors.accentGold
                    }
                    val expiryTitleColor = when {
                        hasExpired -> MaterialTheme.appColors.dangerAccent
                        else -> MaterialTheme.appColors.warningAccent
                    }

                    val topUrgentAlert = expiryAlerts.firstOrNull {
                        it.urgency == ExpiryUrgency.EXPIRED || it.urgency == ExpiryUrgency.EXPIRING_SOON
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showExpiryAlertDialog = true }
                            .testTag("expiry_alert_card"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = expiryCardBg),
                        border = BorderStroke(if (filterExpiryOnly) 2.dp else 1.dp, expiryCardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = expiryIconBg,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = when {
                                                hasExpired -> Icons.Default.EventBusy
                                                hasExpiringSoon -> Icons.Default.HourglassTop
                                                expiryTrackedCount > 0 -> Icons.Default.EventAvailable
                                                else -> Icons.Default.HourglassEmpty
                                            },
                                            contentDescription = "Expiry alert icon",
                                            tint = expiryIconTint,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (isBn) "মেয়াদ সতর্কতা ব্যবস্থাপনা" else "Expiry Alert Management",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = expiryTitleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (hasExpired) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFFDC2626)
                                            ) {
                                                Text(
                                                    text = if (isBn) "$expiredAlertsCount মেয়াদোত্তীর্ণ" else "$expiredAlertsCount EXPIRED",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }

                                    val expiryStatusLine = when {
                                        hasExpired || hasExpiringSoon -> {
                                            if (isBn) {
                                                "$expiringSoonAlertsCount টি শীঘ্রই শেষ (৩০দিন) • ঝুঁকি ₹${"%.0f".format(expiryAtRiskCost)}"
                                            } else {
                                                "$expiringSoonAlertsCount expiring soon (≤30d) • Risk ₹${"%.0f".format(expiryAtRiskCost)}"
                                            }
                                        }
                                        expiryTrackedCount > 0 -> {
                                            if (isBn) {
                                                "0 টি শীঘ্রই শেষ • $expiryTrackedCount টি তারিখ/ব্যাচ ট্র্যাকড"
                                            } else {
                                                "0 expiring soon • $expiryTrackedCount dated items safe"
                                            }
                                        }
                                        else -> {
                                            if (isBn) "0 টি শীঘ্রই মেয়াদ শেষ • পণ্যে তারিখ যোগ করুন" else "0 expiring soon • No urgent expiry risks"
                                        }
                                    }

                                    Text(
                                        text = expiryStatusLine,
                                        fontSize = 11.sp,
                                        color = if (hasExpired) MaterialTheme.appColors.dangerAccent else MaterialTheme.appColors.warningAccent,
                                        fontWeight = if (hasExpired || hasExpiringSoon) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    if (topUrgentAlert != null) {
                                        val alertProductName = if (isBn && topUrgentAlert.product.nameBn.isNotBlank()) {
                                            topUrgentAlert.product.nameBn
                                        } else {
                                            topUrgentAlert.product.nameEn
                                        }
                                        val daysTag = when {
                                            (topUrgentAlert.daysRemaining ?: 0) < 0 -> {
                                                if (isBn) "${-(topUrgentAlert.daysRemaining ?: 0)} দিন আগে শেষ" else "expired ${-(topUrgentAlert.daysRemaining ?: 0)}d ago"
                                            }
                                            topUrgentAlert.daysRemaining == 0 -> {
                                                if (isBn) "আজই শেষ" else "expires today"
                                            }
                                            else -> {
                                                if (isBn) "${topUrgentAlert.daysRemaining} দিনে শেষ" else "${topUrgentAlert.daysRemaining}d left"
                                            }
                                        }
                                        Text(
                                            text = "$alertProductName ($daysTag)",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.appColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Button(
                                onClick = { showExpiryAlertDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = when {
                                        hasExpired -> Color(0xFFB91C1C)
                                        hasExpiringSoon -> Color(0xFFB45309)
                                        else -> MaterialTheme.appColors.primaryButtonBg
                                    },
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("expiry_view_items_button")
                            ) {
                                Text(
                                    text = if (isBn) "দেখুন" else "View Items",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    }
                }

                item { Spacer(modifier = Modifier.height(6.dp)) }

                // Section 3: Search Bar
                item {
                    Box(modifier = Modifier.padding(horizontal = 14.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search stock items...", fontSize = adaptiveBodySize(13.sp, 14.sp), color = MaterialTheme.appColors.textMuted) },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.appColors.textMuted)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = null, tint = MaterialTheme.appColors.textMuted)
                                    }
                                } else {
                                    IconButton(onClick = { showBarcodeScanner = true }) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = MaterialTheme.appColors.navyPrimary)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.appColors.cardSurface,
                                unfocusedContainerColor = MaterialTheme.appColors.cardSurface,
                                focusedBorderColor = MaterialTheme.appColors.navyPrimary,
                                unfocusedBorderColor = MaterialTheme.appColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            singleLine = true
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }

                // Section 4: Quick Filter Pills (Low Stock, Expiry, Discounts)
                item {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (lowStockCount > 0) {
                            item {
                                FilterChip(
                                    selected = filterOnlyLowStock,
                                    onClick = { filterOnlyLowStock = !filterOnlyLowStock },
                                    label = {
                                        Text(
                                            text = if (isBn) "কম স্টক ($lowStockCount)" else "Low Stock ($lowStockCount)",
                                            fontSize = 12.sp
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.appColors.lightRedTint,
                                        selectedLabelColor = MaterialTheme.appColors.dangerAccent
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }

                        if (expiryChipCount > 0) {
                            item {
                                FilterChip(
                                    selected = filterExpiryOnly,
                                    onClick = { filterExpiryOnly = !filterExpiryOnly },
                                    label = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (filterExpiryOnly) {
                                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(2.dp))
                                            }
                                            Text(
                                                text = if (isBn) "মেয়াদ ⌛ ($expiryChipCount)" else "Expiry ⌛ ($expiryChipCount)",
                                                fontSize = 12.sp
                                            )
                                        }
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = if (expiredAlertsCount > 0) MaterialTheme.appColors.lightRedTint else MaterialTheme.appColors.lightGoldTint,
                                        selectedLabelColor = if (expiredAlertsCount > 0) MaterialTheme.appColors.dangerAccent else MaterialTheme.appColors.warningAccent
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }

                        item {
                            FilterChip(
                                selected = filterDiscountsOnly,
                                onClick = { filterDiscountsOnly = !filterDiscountsOnly },
                                label = {
                                    Text(
                                        text = if (isBn) "ছাড় 🏷️ ($discountCount)" else "Discounts 🏷️ ($discountCount)",
                                        fontSize = 12.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
                                    selectedLabelColor = Color.White
                                ),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }

                // Shop 2 Stock Transfer entry banner
                item(key = "stock_shop2_transfer_entry") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.appColors.cardSurface,
                        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showShop2HubDialog = true }
                            .testTag("stock_shop2_transfer_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.appColors.bottomBarSelectedPill,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.LocalShipping,
                                            contentDescription = "Stock Transfer to Shop 2",
                                            tint = MaterialTheme.appColors.navyPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (isBn) "$shop2DisplayName-এ স্টক ট্রান্সফার" else "Stock Transfer to $shop2DisplayName",
                                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.navyPrimary
                                    )
                                    val subLine = buildList {
                                        if (shop2Summary.inTransitCount > 0) {
                                            add(if (isBn) "${shop2Summary.inTransitCount} টি পথে" else "${shop2Summary.inTransitCount} In Transit")
                                        }
                                        if (shop2Summary.pendingShortagesCount > 0) {
                                            add(if (isBn) "${shop2Summary.pendingShortagesCount} টি ঘাটতি" else "${shop2Summary.pendingShortagesCount} Short/Dmg")
                                        }
                                        if (shop2Summary.dueAmount > 0.005) {
                                            add("Due ₹${com.example.util.StockTransferEngine.formatRupees(shop2Summary.dueAmount)}")
                                        } else if (shop2Summary.advanceLeft > 0.005) {
                                            add("Adv ₹${com.example.util.StockTransferEngine.formatRupees(shop2Summary.advanceLeft)}")
                                        }
                                    }.joinToString(" • ").ifBlank {
                                        if (isBn) "স্টক পাঠান, রিসিভ ও হিসাব দেখুন" else "Send stock, receive & manage $shop2DisplayName account"
                                    }
                                    Text(
                                        text = subLine,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Open Shop 2 Transfer",
                                tint = MaterialTheme.appColors.navyPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(8.dp)) }

                // Section 5: Alphabetical Category Chips & 3 Action Icon Buttons
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(dynamicCategories) { (catName, catCount) ->
                                val isSelected = selectedCategory == catName
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedCategory = catName },
                                    label = { Text("$catName ($catCount)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.appColors.cardSurface,
                                        labelColor = MaterialTheme.appColors.navyPrimary,
                                        selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
                                        selectedLabelColor = Color.White
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSelected,
                                        borderColor = MaterialTheme.appColors.cardBorder,
                                        selectedBorderColor = MaterialTheme.appColors.primaryButtonBg
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // 4 Action Icon Buttons (Manage Categories, Sort, Purchase History, Loss Report)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // 0. Manage Categories Button
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.appColors.bottomBarSelectedPill,
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                                modifier = Modifier
                                    .size(if (isTablet) 48.dp else 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        categoryManagerFromProductForm = false
                                        showManageCategoriesDialog = true
                                    }
                                    .testTag("manage_categories_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.Category,
                                        contentDescription = if (isBn) "বিভাগ পরিচালনা করুন" else "Manage Categories",
                                        tint = MaterialTheme.appColors.navyPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // 1. Sort Button
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.appColors.bottomBarSelectedPill,
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                                modifier = Modifier
                                    .size(if (isTablet) 48.dp else 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        sortMode = when (sortMode) {
                                            "Default" -> "Stock Low-High"
                                            "Stock Low-High" -> "Cost High-Low"
                                            "Cost High-Low" -> "Name A-Z"
                                            else -> "Default"
                                        }
                                        Toast.makeText(context, "Sorted by: $sortMode", Toast.LENGTH_SHORT).show()
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.FilterList, contentDescription = "Sort", tint = MaterialTheme.appColors.navyPrimary, modifier = Modifier.size(18.dp))
                                }
                            }

                            // 2. Purchase History & Invoices Button
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.appColors.bottomBarSelectedPill,
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                                modifier = Modifier
                                    .size(if (isTablet) 48.dp else 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showPurchaseHistoryDialog = true }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.ReceiptLong, contentDescription = "Purchase Invoices", tint = MaterialTheme.appColors.navyPrimary, modifier = Modifier.size(18.dp))
                                }
                            }

                            // 3. Loss / Stock-OUT Report Button
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.appColors.bottomBarSelectedPill,
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                                modifier = Modifier
                                    .size(if (isTablet) 48.dp else 40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showStockOutReport = true }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.LocalOffer, contentDescription = "Loss Report", tint = MaterialTheme.appColors.navyPrimary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(10.dp)) }

                // Section 6: Product Item List (Matching Screenshot 3 & 4)
                if (filteredProducts.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (isBn) "কোনো পণ্য পাওয়া যায়নি" else "No stock items found",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.appColors.textSecondary,
                                    fontWeight = FontWeight.Medium
                                )
                                if (products.isEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isBn) "নতুন পণ্য যোগ করতে + বোতামে ট্যাপ করুন" else "Tap + Add Product to start adding inventory",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.appColors.textSecondary.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(filteredProducts, key = { it.id }) { product ->
                        val prodBatches = batchesByProduct[product.id].orEmpty()
                        ProductStockCard(
                            product = product,
                            productBatches = prodBatches,
                            isTablet = isTablet,
                            canViewCostPrice = canViewCostPrice,
                            onPhotoClick = { previewPhotoProduct = product },
                            onStockIn = { stockInProduct = product },
                            onStockOut = { stockOutProduct = product },
                            onManageBatches = { managingBatchesProduct = product },
                            onManageVariants = { initialTab ->
                                managingVariantsInitialTab = initialTab
                                managingVariantsProduct = product
                            },
                            onViewHistory = { historyProduct = product },
                            onPrintLabel = { printLabelProduct = product },
                            onFixStock = { fixStockProduct = product },
                            onEdit = { editingProduct = product },
                            onDelete = { productToDelete = product }
                        )
                    }
                }
            }
        }

        // Maroon Circular Floating Action Button (+ button), bottom right above bottom bar
        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = if (MaterialTheme.appColors.isDark) Color(0xFF881B38) else MaterialTheme.appColors.accentMaroon,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 20.dp, end = 20.dp)
                .testTag("add_product_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Item", modifier = Modifier.size(28.dp))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductStockCard(
    product: Product,
    productBatches: List<ProductBatch>,
    isTablet: Boolean = false,
    canViewCostPrice: Boolean = true,
    onPhotoClick: () -> Unit,
    onStockIn: () -> Unit,
    onStockOut: () -> Unit,
    onManageBatches: () -> Unit,
    onManageVariants: (initialTab: Int) -> Unit,
    onViewHistory: () -> Unit,
    onPrintLabel: () -> Unit,
    onFixStock: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isLowStock = com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(product)
    val isDismissedLowStock = com.example.util.LowStockAlertPolicy.isDismissedLowStockAlert(product)
    val productMargin = ProductMarginCalculator.calculateProductMargin(product)
    val profitAmount = productMargin?.profitPerBaseUnit ?: 0.0
    val marginPercent = productMargin?.marginPercent
    val displayName = product.nameBn.ifBlank { product.nameEn }
    val parsedBulkTiers = remember(product.bulkUnitType, product.bulkQuantity, product.bulkPrice, product.barcodeVariantsJson) {
        ProductVariantParser.parseBulkTiers(product)
    }
    val parsedVariants = remember(product.barcodeVariantsJson, product.sellingPrice, product.costPrice, product.mrp) {
        ProductVariantParser.parseBarcodeVariants(product)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        elevation = CardDefaults.cardElevation(1.dp),
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top Section: Photo with Zoom Icon, One Bold Name (Bengali first), Category • Unit, Barcode Chip, Expiry & Discount Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                // Image Thumbnail with Zoom Icon (clickable to preview)
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPhotoClick() }
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.appColors.bottomBarSelectedPill,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (product.imageUri.isNotBlank()) {
                            com.example.ui.components.SafeBase64OrAsyncImage(
                                imageData = product.imageUri,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                maxDimensionPx = 220,
                                preferRgb565 = true,
                                modifier = Modifier.fillMaxSize(),
                                fallbackContent = {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.appColors.textMuted)
                                    }
                                }
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.appColors.textMuted)
                            }
                        }
                    }

                    // Zoom icon overlay
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .size(18.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom Photo", tint = Color.White, modifier = Modifier.size(11.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.navyPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = "${product.category} • Unit: ${product.unitType}",
                        fontSize = 11.sp,
                        color = MaterialTheme.appColors.textSecondary
                    )

                    if (product.barcode.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.appColors.bottomBarSelectedPill
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = MaterialTheme.appColors.navyPrimary, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = product.barcode,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.navyPrimary
                                )
                            }
                        }
                    }
                }

                // Badges on Top Right (Date-parsed Expiry & Discount)
                val expiryBadge = remember(product.expiryDate, productBatches) {
                    ExpiryUtils.getProductExpiryBadge(product, productBatches, thresholdDays = 30)
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (expiryBadge != null) {
                        val (expBg, expTextColor, expLabel) = when (expiryBadge.urgency) {
                            ExpiryUrgency.EXPIRED -> Triple(
                                MaterialTheme.appColors.lightRedTint,
                                MaterialTheme.appColors.dangerAccent,
                                "Expired: ${expiryBadge.formattedDate}"
                            )
                            ExpiryUrgency.EXPIRING_SOON -> Triple(
                                MaterialTheme.appColors.lightGoldTint,
                                MaterialTheme.appColors.warningAccent,
                                if (expiryBadge.daysRemaining == 0) "Exp Today" else "Exp ${expiryBadge.daysRemaining}d: ${expiryBadge.formattedDate}"
                            )
                            ExpiryUrgency.SAFE, ExpiryUrgency.INVALID_OR_NONE -> Triple(
                                MaterialTheme.appColors.lightGreenTint,
                                MaterialTheme.appColors.successGreen,
                                "Exp: ${expiryBadge.formattedDate}"
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = expBg
                        ) {
                            Text(
                                text = expLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = expTextColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (product.expiryDate.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.appColors.bottomBarSelectedPill
                        ) {
                            Text(
                                text = "Exp: ${product.expiryDate}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (!product.isOnlineVisible) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.appColors.lightGoldTint,
                            modifier = Modifier.testTag("stock_hidden_online_badge_${product.id}")
                        ) {
                            Text(
                                text = "Hidden Online",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.warningAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (product.mrp > product.sellingPrice && product.sellingPrice > 0) {
                        val savings = product.mrp - product.sellingPrice
                        val savePct = Math.round((savings / product.mrp) * 100)
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.appColors.lightGreenTint
                        ) {
                            Text(
                                text = "🏷️ -₹${"%.2f".format(savings)} ($savePct%)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.successGreen,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Cost & Struck-through MRP + Save chip
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (canViewCostPrice) {
                    Text(
                        text = "Cost: ₹${com.example.util.StockTransferEngine.formatUnitPrice(product.costPrice)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.appColors.textSecondary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                if (product.mrp > product.sellingPrice && product.sellingPrice > 0) {
                    val savings = product.mrp - product.sellingPrice
                    val savePct = Math.round((savings / product.mrp) * 100)
                    Text(
                        text = "MRP: ₹${"%.2f".format(product.mrp)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.appColors.textSecondary,
                        textDecoration = TextDecoration.LineThrough,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.appColors.lightGreenTint,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Text(
                            text = "Save ₹${"%.2f".format(savings)} ($savePct% off)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.successGreen,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Selling Price (Gold) & Profit Chip (Green)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Selling: ₹${"%.2f".format(product.sellingPrice)} / ${product.unitType}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.appColors.accentGold
                )

                if (canViewCostPrice) {
                    val isNegativeMargin = (marginPercent ?: 0.0) < 0.0
                    val chipBg = when {
                        marginPercent == null -> MaterialTheme.appColors.elevatedSurface
                        isNegativeMargin -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.appColors.lightGreenTint
                    }
                    val chipTint = when {
                        marginPercent == null -> MaterialTheme.appColors.textSecondary
                        isNegativeMargin -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.appColors.successGreen
                    }
                    val chipText = if (marginPercent != null) {
                        "Profit: ₹${"%.2f".format(profitAmount)} (${"%.1f".format(marginPercent)}%)"
                    } else {
                        "No cost price"
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = chipBg
                    ) {
                        Text(
                            text = chipText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = chipTint,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Bulk Pack Tiers & Barcode Variant Chips (tappable to open quick Variants & Packs modal)
            if (parsedBulkTiers.isNotEmpty() || parsedVariants.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                val maxVisibleChips = 4
                val combinedRecords = remember(parsedBulkTiers, parsedVariants) {
                    parsedBulkTiers + parsedVariants
                }
                val visibleRecords = combinedRecords.take(maxVisibleChips)
                val overflowCount = (combinedRecords.size - visibleRecords.size).coerceAtLeast(0)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    visibleRecords.forEachIndexed { idx, record ->
                        val isBulk = record.isBulkTier
                        val chipBg = if (isBulk) MaterialTheme.appColors.bottomBarSelectedPill else MaterialTheme.appColors.elevatedSurface
                        val chipBorder = if (isBulk) MaterialTheme.appColors.navyPrimary.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        val chipTextColor = if (isBulk) MaterialTheme.appColors.navyPrimary else MaterialTheme.colorScheme.primary
                        val label = ProductVariantParser.formatChipLabel(record, product.unitType)
                        Surface(
                            onClick = { onManageVariants(if (isBulk) 1 else 0) },
                            shape = RoundedCornerShape(8.dp),
                            color = chipBg,
                            border = BorderStroke(1.dp, chipBorder),
                            modifier = Modifier.testTag("stock_pack_variant_chip_${product.id}_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isBulk) Icons.Default.Inventory2 else Icons.Default.QrCode2,
                                    contentDescription = null,
                                    tint = chipTextColor,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = label,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = chipTextColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (overflowCount > 0) {
                        Surface(
                            onClick = { onManageVariants(0) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.appColors.elevatedSurface,
                            border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                        ) {
                            Text(
                                text = "+$overflowCount more",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textSecondary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Small Green Stock Chip (Red when active alert; neutral muted when dismissed)
            val stockChipBg = when {
                isLowStock -> MaterialTheme.appColors.lightRedTint
                isDismissedLowStock -> MaterialTheme.appColors.elevatedSurface
                else -> MaterialTheme.appColors.lightGreenTint
            }
            val stockChipBorder = when {
                isLowStock -> MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f)
                isDismissedLowStock -> MaterialTheme.appColors.cardBorder
                else -> MaterialTheme.appColors.successGreen.copy(alpha = 0.45f)
            }
            val stockChipTint = when {
                isLowStock -> MaterialTheme.appColors.dangerAccent
                isDismissedLowStock -> MaterialTheme.appColors.textSecondary
                else -> MaterialTheme.appColors.successGreen
            }
            val stockChipIcon = when {
                isLowStock -> Icons.Default.Warning
                isDismissedLowStock -> Icons.Default.Inventory2
                else -> Icons.Default.CheckCircle
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = stockChipBg,
                border = BorderStroke(1.dp, stockChipBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = stockChipIcon,
                        contentDescription = null,
                        tint = stockChipTint,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val stockStr = if (product.currentStock % 1.0 == 0.0) product.currentStock.toInt().toString() else product.currentStock.toString()
                    val unitLabel = if (product.unitType.equals("piece", ignoreCase = true)) "pcs" else product.unitType
                    val stockText = "Stock: $stockStr $unitLabel"
                    val secondaryText = if (product.secondaryUnitRatio > 1.0 && product.secondaryUnitType.isNotBlank() && product.currentStock >= 0) {
                        val fullSec = (product.currentStock / product.secondaryUnitRatio).toInt()
                        val rem = (product.currentStock % product.secondaryUnitRatio).toInt()
                        val secUnitLabel = if (product.secondaryUnitType.equals("packet", ignoreCase = true)) "packets"
                                           else if (product.secondaryUnitType.equals("box", ignoreCase = true)) "boxes"
                                           else product.secondaryUnitType
                        " (≈ $fullSec $secUnitLabel + $rem $unitLabel)"
                    } else ""

                    Text(
                        text = "$stockText$secondaryText",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = stockChipTint
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.appColors.cardBorder)
            Spacer(modifier = Modifier.height(8.dp))

            // Row 1: Two wide buttons - Stock-IN (green tint) & Stock-OUT (red tint)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onStockIn,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.successGreen.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.appColors.lightGreenTint,
                        contentColor = MaterialTheme.appColors.successGreen
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .then(if (isTablet) Modifier.heightIn(min = 48.dp) else Modifier),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stock-IN", fontSize = if (isTablet) 14.sp else 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onStockOut,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.appColors.lightRedTint,
                        contentColor = MaterialTheme.appColors.dangerAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .then(if (isTablet) Modifier.heightIn(min = 48.dp) else Modifier),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stock-OUT", fontSize = if (isTablet) 14.sp else 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Row 2: Compact buttons - Batches, History, Label on the left; Fix Stock, Edit, Delete on the right
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactCardActionChip(
                        icon = Icons.Default.Layers,
                        label = "Batches",
                        tint = MaterialTheme.appColors.accentGold,
                        isTablet = isTablet,
                        onClick = onManageBatches
                    )
                    val variantsBadgeCount = parsedVariants.size + parsedBulkTiers.size
                    CompactCardActionChip(
                        icon = Icons.Default.QrCode2,
                        label = if (variantsBadgeCount > 0) "Variants ($variantsBadgeCount)" else "Variants",
                        tint = MaterialTheme.colorScheme.primary,
                        isTablet = isTablet,
                        modifier = Modifier.testTag("stock_variants_button_${product.id}"),
                        onClick = {
                            val defaultTab = if (parsedVariants.isEmpty() && parsedBulkTiers.isNotEmpty()) 1 else 0
                            onManageVariants(defaultTab)
                        }
                    )
                    CompactCardActionChip(
                        icon = Icons.Default.History,
                        label = "History",
                        tint = MaterialTheme.appColors.navyPrimary,
                        isTablet = isTablet,
                        onClick = onViewHistory
                    )
                    CompactCardActionChip(
                        icon = Icons.Default.Print,
                        label = "Label",
                        tint = MaterialTheme.appColors.navyPrimary,
                        isTablet = isTablet,
                        onClick = onPrintLabel
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactCardActionChip(
                        icon = Icons.Default.Tune,
                        label = "Fix Stock",
                        tint = MaterialTheme.appColors.navyPrimary,
                        isTablet = isTablet,
                        onClick = onFixStock
                    )
                    CompactCardActionChip(
                        icon = Icons.Default.Edit,
                        label = "Edit",
                        tint = MaterialTheme.appColors.navyPrimary,
                        isTablet = isTablet,
                        onClick = onEdit
                    )
                    Surface(
                        onClick = onDelete,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.appColors.lightRedTint,
                        border = BorderStroke(1.dp, MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.heightIn(min = if (isTablet) 40.dp else 32.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.appColors.dangerAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactCardActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    isTablet: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.appColors.cardSurface,
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
        modifier = modifier.heightIn(min = if (isTablet) 40.dp else 32.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (isTablet) 10.dp else 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(if (isTablet) 14.dp else 12.dp)
            )
            Text(
                text = label,
                fontSize = if (isTablet) 12.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.appColors.navyPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
