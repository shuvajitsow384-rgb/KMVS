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
import java.util.UUID

@Composable
fun StockScreen(
    viewModel: StoreViewModel,
    currentUserOverride: com.example.data.auth.AuthUser? = null
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali

    val products by viewModel.products.collectAsState()
    val allBatches by viewModel.allBatches.collectAsState()
    val stockOutEntries by viewModel.stockOutEntries.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val allPurchaseItems by viewModel.allPurchaseItems.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val syncStatus by viewModel.syncStatus.collectAsState()
    val lastSyncTime by viewModel.lastSyncTimestamp.collectAsState()
    val authCurrentUser by AuthManager.getInstance(context).currentUser.collectAsState()
    val currentUser = currentUserOverride ?: authCurrentUser
    val canViewCostPrice = currentUser?.canViewCostPrice != false

    val isTablet = isTabletWidth()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All Items") }
    var filterOnlyLowStock by rememberSaveable { mutableStateOf(false) }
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
    var stockInProduct by remember { mutableStateOf<Product?>(null) }
    var fixStockProduct by remember { mutableStateOf<Product?>(null) }
    var historyProduct by remember { mutableStateOf<Product?>(null) }
    var printLabelProduct by remember { mutableStateOf<Product?>(null) }
    var showStockOutReport by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var productToDelete by remember { mutableStateOf<Product?>(null) }
    var showReorderHubDialog by remember { mutableStateOf(false) }
    var showPurchaseHistoryDialog by remember { mutableStateOf(false) }
    var showExpiryAlertDialog by remember { mutableStateOf(false) }
    var showOfflineSyncDialog by remember { mutableStateOf(false) }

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
        showStockOutReport ||
        showReorderHubDialog ||
        showPurchaseHistoryDialog ||
        showExpiryAlertDialog ||
        showOfflineSyncDialog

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
    val profitMarginPercent = remember(potentialProfit, totalCostValuation) {
        if (totalCostValuation > 0.0) Math.round((potentialProfit / totalCostValuation) * 100.0).toInt() else 0
    }
    val totalUnitsInStock = remember(products) {
        products.sumOf { it.currentStock.coerceAtLeast(0.0) }
    }

    val lowStockUrgentList = remember(products) {
        products
            .filter { it.currentStock <= it.lowStockThreshold }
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
    val expiryAlerts = remember(products, allBatches) {
        ExpiryUtils.collectExpiryAlerts(products, allBatches, thresholdDays = 30)
    }
    val expiredAlertsCount = remember(expiryAlerts) {
        expiryAlerts.count { it.urgency == ExpiryUrgency.EXPIRED }
    }
    val expiringSoonAlertsCount = remember(expiryAlerts) {
        expiryAlerts.count { it.urgency == ExpiryUrgency.EXPIRING_SOON }
    }
    val expiryIssueCount = expiredAlertsCount + expiringSoonAlertsCount
    val expiryTrackedCount = expiryAlerts.size
    val expiryAtRiskCost = remember(expiryAlerts) {
        expiryAlerts
            .filter { it.urgency == ExpiryUrgency.EXPIRED || it.urgency == ExpiryUrgency.EXPIRING_SOON }
            .sumOf { it.costValue }
    }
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
            val matchesLowStock = !filterOnlyLowStock || (prod.currentStock <= prod.lowStockThreshold)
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

    // Category list with product counts in alphabetical order
    val dynamicCategories = remember(products) {
        val catMap = mutableMapOf<String, Int>()
        products.forEach { p ->
            val cat = p.category.trim().ifBlank { "Other" }
            catMap[cat] = (catMap[cat] ?: 0) + 1
        }
        listOf("All Items" to products.size) +
            catMap.entries
                .sortedBy { it.key.lowercase() }
                .map { it.key to it.value }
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
            onCustomRestock = { targetProduct, suggestedQty ->
                stockInProduct = targetProduct
            },
            onDismissRequest = { showReorderHubDialog = false }
        )
    }

    if (showPurchaseHistoryDialog) {
        PurchaseHistoryDialog(
            purchases = purchases,
            allPurchaseItems = allPurchaseItems,
            onDeletePurchase = { pId -> viewModel.deletePurchase(pId) },
            onDismissRequest = { showPurchaseHistoryDialog = false }
        )
    }

    if (stockInProduct != null) {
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
                searchQuery = scannedCode
                showBarcodeScanner = false
            }
        )
    }

    if (showAddDialog) {
        AddEditProductDialog(
            initialProduct = null,
            isEditMode = false,
            existingProducts = products,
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

    if (editingProduct != null) {
        AddEditProductDialog(
            initialProduct = editingProduct,
            isEditMode = true,
            existingProducts = products,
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
            onConfirmStockOut = { plan, onResult ->
                viewModel.recordStockOut(plan) { result ->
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
                    }
                }
            },
            onDismissRequest = {
                stockOutProduct = null
                stockOutInitialQty = 0.0
                stockOutInitialReason = null
            }
        )
    }

    if (showExpiryAlertDialog) {
        ExpiryAlertDialog(
            products = products,
            batches = allBatches,
            isExpiryFilterActive = filterExpiryOnly,
            onToggleStockListFilter = { enable -> filterExpiryOnly = enable },
            onWriteOffExpired = { targetProduct, recommendedQty ->
                showExpiryAlertDialog = false
                stockOutInitialQty = recommendedQty
                stockOutInitialReason = "EXPIRED"
                stockOutProduct = targetProduct
            },
            onManageBatches = { targetProduct ->
                showExpiryAlertDialog = false
                managingBatchesProduct = targetProduct
            },
            onEditProduct = { targetProduct ->
                showExpiryAlertDialog = false
                editingProduct = targetProduct
            },
            onDismissRequest = { showExpiryAlertDialog = false }
        )
    }

    if (showOfflineSyncDialog) {
        OfflineLocalModeDialog(
            syncStatus = syncStatus,
            currentUser = currentUser,
            lastSyncTimestamp = lastSyncTime ?: 0L,
            onSyncNow = { viewModel.triggerManualSync() },
            onDismissRequest = { showOfflineSyncDialog = false }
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

    if (showStockOutReport) {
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
                                if (res.isFailure) {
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

    if (previewPhotoProduct != null) {
        StockPhotoPreviewDialog(
            product = previewPhotoProduct!!,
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

                                    Column {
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

                        // 3 Action Icon Buttons (Sort, Purchase History, Loss Report)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            // 1. Sort Button
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.appColors.bottomBarSelectedPill,
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                                modifier = Modifier
                                    .size(if (isTablet) 48.dp else 38.dp)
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
                                    .size(if (isTablet) 48.dp else 38.dp)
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
                                    .size(if (isTablet) 48.dp else 38.dp)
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
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { viewModel.seedSampleProducts() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.appColors.primaryButtonBg,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(if (isBn) "নমুনা পণ্য লোড করুন" else "Load Sample Products")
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
    onViewHistory: () -> Unit,
    onPrintLabel: () -> Unit,
    onFixStock: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isLowStock = product.currentStock <= 0.0 || product.currentStock <= product.lowStockThreshold
    val profitAmount = (product.sellingPrice - product.costPrice).coerceAtLeast(0.0)
    val profitPercent = if (product.costPrice > 0) Math.round((profitAmount / product.costPrice) * 100) else 0
    val displayName = product.nameBn.ifBlank { product.nameEn }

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
                            val bitmap = remember(product.imageUri) {
                                if (product.imageUri.startsWith("data:image")) PhotoCompressor.base64ToBitmap(product.imageUri) else null
                            }
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                AsyncImage(
                                    model = product.imageUri,
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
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
                        text = "Cost: ₹${"%.2f".format(product.costPrice)}",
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
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.appColors.lightGreenTint
                    ) {
                        Text(
                            text = "Profit: ₹${"%.2f".format(profitAmount)} ($profitPercent%)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.successGreen,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Bulk Pricing row if present
            if (product.bulkPrice > 0 && product.bulkQuantity > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                val bulkQtyStr = if (product.bulkQuantity % 1.0 == 0.0) product.bulkQuantity.toInt().toString() else product.bulkQuantity.toString()
                val mainUnitLabel = if (product.unitType.equals("piece", ignoreCase = true)) "pcs" else product.unitType
                Text(
                    text = "Bulk: ₹${"%.2f".format(product.bulkPrice)} ($bulkQtyStr $mainUnitLabel / ${product.bulkUnitType.ifBlank { "packet" }})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.appColors.navyPrimary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Small Green Stock Chip (Red when 0 or low)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isLowStock) MaterialTheme.appColors.lightRedTint else MaterialTheme.appColors.lightGreenTint,
                border = BorderStroke(
                    1.dp,
                    if (isLowStock) MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f)
                    else MaterialTheme.appColors.successGreen.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isLowStock) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (isLowStock) MaterialTheme.appColors.dangerAccent else MaterialTheme.appColors.successGreen,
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
                        color = if (isLowStock) MaterialTheme.appColors.dangerAccent else MaterialTheme.appColors.successGreen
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
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.appColors.cardSurface,
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
        modifier = Modifier.heightIn(min = if (isTablet) 40.dp else 32.dp)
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

@Composable
private fun StockPhotoPreviewDialog(
    product: Product,
    onDismissRequest: () -> Unit
) {
    val isTablet = isTabletWidth()
    val displayName = product.nameBn.ifBlank { product.nameEn }
    val bitmap = remember(product.imageUri) {
        if (product.imageUri.startsWith("data:image")) {
            PhotoCompressor.base64ToBitmap(product.imageUri)
        } else null
    }
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.92f)
                    .padding(16.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.appColors.cardSurface,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = displayName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.appColors.navyPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.size(if (isTablet) 48.dp else 36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.appColors.textSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp, max = 420.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.appColors.bottomBarSelectedPill),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (product.imageUri.isNotBlank()) {
                            AsyncImage(
                                model = product.imageUri,
                                contentDescription = displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Inventory2,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.textMuted,
                                modifier = Modifier.size(64.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
