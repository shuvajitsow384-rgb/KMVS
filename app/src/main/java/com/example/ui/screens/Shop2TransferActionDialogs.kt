package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockTransfer
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.TransferProductQuantityModal
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.HardwareScannerManager
import com.example.util.Shop2AccountSummary
import com.example.util.Shop2PaymentMode
import com.example.util.Shop2ReceivePaymentOption
import com.example.util.StockOutAccountingHelper
import com.example.util.StockTransferEngine
import com.example.util.StockTransferItemLine
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

private data class DraftLineInput(
    val lineId: String,
    val productId: String,
    val productName: String,
    val unitType: String,
    val baseUnitType: String = "",
    val unitMultiplier: Double = 1.0,
    val qtyText: String,
    val priceText: String,
    val originalUnitPrice: Double = 0.0,
    val priceEdited: Boolean = false
)

@Composable
fun NewStockTransferDialog(
    products: List<Product>,
    shop2Name: String = "Shop 2",
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSendTransfer: (transferId: String, lines: List<StockTransferItemLine>, note: String) -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    val draftTransferId = remember { UUID.randomUUID().toString() }

    var searchQuery by remember { mutableStateOf("") }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var modalProduct by remember { mutableStateOf<Product?>(null) }
    var modalSuggestedUnit by remember { mutableStateOf<String?>(null) }
    var noteText by remember { mutableStateOf("") }
    var phonePaneTab by remember { mutableIntStateOf(0) } // 0 = Add Items, 1 = Transfer Cart
    val draftInputs = remember { androidx.compose.runtime.mutableStateListOf<DraftLineInput>() }

    val activeProducts = remember(products) {
        products.filter { !it.isDeleted }
            .sortedWith(compareByDescending<Product> { it.currentStock > 0.0005 }.thenBy { it.nameEn.lowercase() })
    }
    val productsById = remember(activeProducts) { activeProducts.associateBy { it.id } }

    val filteredProducts = remember(activeProducts, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) activeProducts
        else activeProducts.filter { p ->
            p.nameEn.contains(q, ignoreCase = true) ||
                p.nameBn.contains(q, ignoreCase = true) ||
                p.category.contains(q, ignoreCase = true) ||
                p.barcode.contains(q, ignoreCase = true)
        }
    }

    fun openQuantityModal(product: Product, suggestedUnit: String? = null) {
        if (product.currentStock <= 0.0005) return
        modalProduct = product
        modalSuggestedUnit = suggestedUnit
    }

    val draftLineByProductId = remember(draftInputs.toList()) {
        draftInputs.associateBy { it.productId }
    }

    val draftLines = remember(draftInputs.toList(), productsById) {
        draftInputs.map { item ->
            val prod = productsById[item.productId]
            val qty = item.qtyText.toDoubleOrNull() ?: 0.0
            val unitPrice = if (!item.priceEdited) {
                item.originalUnitPrice
            } else {
                item.priceText.toDoubleOrNull() ?: -1.0
            }
            val baseUnit = item.baseUnitType.trim()
                .ifBlank { prod?.unitType?.trim().orEmpty() }
                .ifBlank { item.unitType }
            val mult = StockTransferEngine.preserveMultiplier(item.unitMultiplier)
            val baseQty = StockTransferEngine.calculateBaseQty(qty.coerceAtLeast(0.0), mult)
            StockTransferItemLine(
                lineId = item.lineId,
                productId = item.productId,
                productName = item.productName,
                unitType = item.unitType,
                baseUnitType = baseUnit,
                unitMultiplier = mult,
                sentQty = qty,
                receivedQty = qty,
                shortQty = 0.0,
                baseSentQty = baseQty,
                baseReceivedQty = baseQty,
                baseShortQty = 0.0,
                unitPrice = unitPrice,
                sentTotal = StockTransferEngine.calculateLineTotal(qty.coerceAtLeast(0.0), unitPrice.coerceAtLeast(0.0))
            )
        }
    }

    val validationError = remember(draftLines, productsById) {
        if (draftLines.isEmpty()) null
        else StockTransferEngine.validateDraftLinesAgainstStock(draftLines, productsById)
    }

    val grandTotal = remember(draftLines) {
        StockTransferEngine.roundMoney(draftLines.sumOf { it.sentTotal })
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            onDismissRequest = { showBarcodeScanner = false },
            onBarcodeScanned = { scanned ->
                val match = HardwareScannerManager.findProductByBarcode(activeProducts, scanned)
                if (match != null && match.product.currentStock > 0.0005) {
                    openQuantityModal(match.product, suggestedUnit = match.unitType)
                } else {
                    searchQuery = scanned
                }
                showBarcodeScanner = false
            }
        )
    }

    modalProduct?.let { targetProduct ->
        val existingIdx = draftInputs.indexOfFirst { it.productId == targetProduct.id }
        val existingLine = if (existingIdx >= 0) draftInputs[existingIdx] else null
        val existingQty = existingLine?.qtyText?.toDoubleOrNull()?.takeIf { it > 0.0 }
        val customEditedPrice = if (existingLine != null && existingLine.priceEdited) {
            existingLine.priceText.toDoubleOrNull()?.takeIf { it >= 0.0 }
        } else null

        TransferProductQuantityModal(
            product = targetProduct,
            initialUnit = existingLine?.unitType ?: modalSuggestedUnit,
            initialQty = existingQty,
            customSameUnitPrice = customEditedPrice,
            isEditing = existingLine != null,
            isBn = isBn,
            onDismissRequest = {
                modalProduct = null
                modalSuggestedUnit = null
            },
            onConfirm = { unitType, baseUnitType, unitMultiplier, qty, unitCostPrice, keepPriceEdited ->
                val cleanPrice = StockTransferEngine.preserveUnitPrice(unitCostPrice)
                val qtyStr = StockOutAccountingHelper.formatCleanQty(qty)
                val priceStr = StockTransferEngine.formatUnitPrice(cleanPrice)
                if (existingIdx >= 0 && existingLine != null) {
                    draftInputs[existingIdx] = existingLine.copy(
                        unitType = unitType,
                        baseUnitType = baseUnitType,
                        unitMultiplier = unitMultiplier,
                        qtyText = qtyStr,
                        priceText = priceStr,
                        originalUnitPrice = if (keepPriceEdited) existingLine.originalUnitPrice else cleanPrice,
                        priceEdited = keepPriceEdited
                    )
                } else {
                    draftInputs.add(
                        DraftLineInput(
                            lineId = "line_${UUID.randomUUID().toString().take(8)}",
                            productId = targetProduct.id,
                            productName = targetProduct.nameEn.ifBlank { targetProduct.nameBn }.ifBlank { "Product" },
                            unitType = unitType,
                            baseUnitType = baseUnitType,
                            unitMultiplier = unitMultiplier,
                            qtyText = qtyStr,
                            priceText = priceStr,
                            originalUnitPrice = cleanPrice,
                            priceEdited = false
                        )
                    )
                }
                modalProduct = null
                modalSuggestedUnit = null
                Toast.makeText(
                    context,
                    if (isBn) "যোগ করা হয়েছে" else "Added",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = if (isTablet) {
                    Modifier
                        .fillMaxWidth(0.95f)
                        .widthIn(max = 1040.dp)
                        .fillMaxHeight(0.92f)
                } else {
                    Modifier.fillMaxSize()
                },
                shape = if (isTablet) RoundedCornerShape(18.dp) else RoundedCornerShape(0.dp),
                color = appColors.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appColors.cardSurface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "$shop2Name-এ স্টক পাঠান" else "New Stock Transfer to $shop2Name",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.navyPrimary
                            )
                            Text(
                                text = if (isBn) "ক্রয়মূল্য স্বয়ংক্রিয়ভাবে পূরণ হয় (দরকার হলে পরিবর্তন করুন)" else "Auto-filled with purchase price (editable if needed)",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = { if (!isBusy) onDismiss() },
                            enabled = !isBusy,
                            modifier = Modifier.testTag("new_transfer_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = appColors.textPrimary)
                        }
                    }

                    HorizontalDivider(color = appColors.cardBorder)

                    if (!isTablet) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(appColors.cardSurface)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = phonePaneTab == 0,
                                onClick = { phonePaneTab = 0 },
                                label = {
                                    Text(
                                        if (isBn) "পণ্য যোগ করুন" else "Add Items",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = phonePaneTab == 1,
                                onClick = { phonePaneTab = 1 },
                                label = {
                                    Text(
                                        if (isBn) "তালিকা (${draftInputs.size})" else "Transfer List (${draftInputs.size})",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            )
                        }
                        HorizontalDivider(color = appColors.cardBorder)
                    }

                    // Body
                    if (isTablet) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Left: Product picker
                            Column(modifier = Modifier.weight(0.46f).fillMaxHeight()) {
                                TransferProductPickerPane(
                                    searchQuery = searchQuery,
                                    onSearchChange = { searchQuery = it },
                                    onScanClick = { showBarcodeScanner = true },
                                    products = filteredProducts,
                                    draftLineByProductId = draftLineByProductId,
                                    isBn = isBn,
                                    onPickProduct = { prod -> openQuantityModal(prod) }
                                )
                            }
                            // Right: Cart & summary
                            Column(modifier = Modifier.weight(0.54f).fillMaxHeight()) {
                                TransferDraftCartPane(
                                    draftInputs = draftInputs,
                                    productsById = productsById,
                                    noteText = noteText,
                                    onNoteChange = { noteText = it },
                                    isBn = isBn
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            if (phonePaneTab == 0) {
                                TransferProductPickerPane(
                                    searchQuery = searchQuery,
                                    onSearchChange = { searchQuery = it },
                                    onScanClick = { showBarcodeScanner = true },
                                    products = filteredProducts,
                                    draftLineByProductId = draftLineByProductId,
                                    isBn = isBn,
                                    onPickProduct = { prod -> openQuantityModal(prod) }
                                )
                            } else {
                                TransferDraftCartPane(
                                    draftInputs = draftInputs,
                                    productsById = productsById,
                                    noteText = noteText,
                                    onNoteChange = { noteText = it },
                                    isBn = isBn
                                )
                            }
                        }
                    }

                    // Footer validation + totals + Send button
                    Surface(
                        color = appColors.cardSurface,
                        tonalElevation = 4.dp,
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (validationError != null) {
                                Surface(
                                    color = appColors.lightRedTint,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = validationError,
                                        color = appColors.dangerAccent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    val itemUnit = if (draftInputs.size == 1) "item" else "items"
                                    Text(
                                        text = if (isBn) "মোট (${draftInputs.size} আইটেম)" else "Total (${draftInputs.size} $itemUnit)",
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = "₹${StockTransferEngine.formatRupees(grandTotal)}",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.navyPrimary
                                    )
                                }
                                Button(
                                    onClick = {
                                        onSendTransfer(draftTransferId, draftLines, noteText.trim())
                                    },
                                    enabled = !isBusy && draftInputs.isNotEmpty() && validationError == null,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = appColors.primaryButtonBg,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("send_stock_transfer_button")
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = if (isBn) "স্টক পাঠান (In Transit)" else "Send Stock",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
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
private fun TransferProductPickerPane(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onScanClick: () -> Unit,
    products: List<Product>,
    draftLineByProductId: Map<String, DraftLineInput>,
    isBn: Boolean,
    onPickProduct: (Product) -> Unit
) {
    val appColors = MaterialTheme.appColors
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    if (isBn) "পণ্য বা বারকোড খুঁজুন..." else "Search products or barcode...",
                    fontSize = adaptiveBodySize(13.sp, 14.sp)
                )
            },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
            trailingIcon = {
                Row {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                    IconButton(onClick = onScanClick) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan barcode", tint = appColors.navyPrimary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("shop2_product_search_input")
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            items(products, key = { it.id }) { prod ->
                val inStock = prod.currentStock > 0.0005
                val existingDraft = draftLineByProductId[prod.id]
                val displayName = prod.nameEn.ifBlank { prod.nameBn }.ifBlank { "Product" }
                val stockText = "${StockOutAccountingHelper.formatCleanQty(prod.currentStock)} ${prod.unitType}"
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = inStock) { onPickProduct(prod) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (inStock) appColors.cardSurface else appColors.elevatedSurface.copy(alpha = 0.6f)
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (existingDraft != null) appColors.navyPrimary.copy(alpha = 0.6f) else appColors.cardBorder
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = adaptiveBodySize(14.sp, 15.sp),
                                color = if (inStock) appColors.textPrimary else appColors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${if (isBn) "স্টক:" else "Stock:"} $stockText • ${if (isBn) "ক্রয়মূল্য:" else "Cost:"} ₹${StockTransferEngine.formatUnitPrice(prod.costPrice)}",
                                fontSize = 12.sp,
                                color = if (inStock) appColors.textSecondary else appColors.dangerAccent
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (existingDraft != null) {
                            val draftQty = (existingDraft.qtyText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                            val draftBaseUnit = existingDraft.baseUnitType.ifBlank { prod.unitType.ifBlank { "pcs" } }
                            val qtyBadge = StockTransferEngine.formatQtyWithBase(
                                qty = draftQty,
                                unitType = existingDraft.unitType,
                                unitMultiplier = existingDraft.unitMultiplier,
                                baseUnitType = draftBaseUnit
                            )
                            Surface(
                                color = appColors.bottomBarSelectedPill,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "+$qtyBadge",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.navyPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        } else if (!inStock) {
                            Text(
                                text = if (isBn) "স্টক নেই" else "Out of stock",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.dangerAccent
                            )
                        } else {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Add product",
                                tint = appColors.navyPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferDraftCartPane(
    draftInputs: androidx.compose.runtime.snapshots.SnapshotStateList<DraftLineInput>,
    productsById: Map<String, Product>,
    noteText: String,
    onNoteChange: (String) -> Unit,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (draftInputs.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isBn) "পাঠানোর জন্য তালিকা থেকে পণ্য যোগ করুন" else "Tap products to add them to this transfer",
                    color = appColors.textSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                itemsIndexed(draftInputs, key = { _, entry -> entry.lineId }) { idx, item ->
                    val prod = productsById[item.productId]
                    val maxStock = prod?.currentStock ?: 0.0
                    val mult = StockTransferEngine.preserveMultiplier(item.unitMultiplier)
                    val baseUnit = item.baseUnitType.ifBlank { prod?.unitType?.ifBlank { item.unitType } ?: item.unitType }
                    val baseShort = StockTransferEngine.shortBaseUnitLabel(baseUnit)
                    val allowDecimal = StockOutAccountingHelper.allowsDecimalQuantity(item.unitType)
                    val qtyNum = item.qtyText.toDoubleOrNull() ?: 0.0
                    val baseReq = StockTransferEngine.calculateBaseQty(qtyNum.coerceAtLeast(0.0), mult)
                    val priceNum = if (!item.priceEdited) item.originalUnitPrice else (item.priceText.toDoubleOrNull() ?: 0.0)
                    val lineTotal = StockTransferEngine.calculateLineTotal(qtyNum.coerceAtLeast(0.0), priceNum.coerceAtLeast(0.0))
                    val exceedsStock = baseReq > maxStock + 1e-4

                    Card(
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, if (exceedsStock) appColors.dangerAccent else appColors.cardBorder),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.productName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = adaptiveBodySize(14.sp, 15.sp),
                                        color = appColors.textPrimary
                                    )
                                    val qtySummary = StockTransferEngine.formatQtyWithBase(
                                        qty = qtyNum.coerceAtLeast(0.0),
                                        unitType = item.unitType,
                                        unitMultiplier = mult,
                                        baseUnitType = baseUnit
                                    )
                                    Text(
                                        text = "$qtySummary • ${if (isBn) "স্টক:" else "Available:"} ${StockOutAccountingHelper.formatCleanQty(maxStock)} $baseShort",
                                        fontSize = 11.sp,
                                        color = if (exceedsStock) appColors.dangerAccent else appColors.textSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { draftInputs.removeAt(idx) }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove item", tint = appColors.dangerAccent)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Qty stepper + input
                                IconButton(
                                    onClick = {
                                        val step = if (allowDecimal) 0.5 else 1.0
                                        val next = StockTransferEngine.roundQty((qtyNum - step).coerceAtLeast(0.0))
                                        if (next <= 0.0005) {
                                            draftInputs.removeAt(idx)
                                        } else {
                                            draftInputs[idx] = item.copy(qtyText = StockOutAccountingHelper.formatCleanQty(next))
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Decrease quantity")
                                }

                                OutlinedTextField(
                                    value = item.qtyText,
                                    onValueChange = { raw ->
                                        draftInputs[idx] = item.copy(qtyText = raw)
                                    },
                                    label = { Text(item.unitType, fontSize = 11.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = if (allowDecimal) KeyboardType.Decimal else KeyboardType.Number
                                    ),
                                    modifier = Modifier.weight(1f)
                                )

                                IconButton(
                                    onClick = {
                                        val step = if (allowDecimal) 0.5 else 1.0
                                        val maxInUnit = if (mult > 0.0) maxStock / mult else maxStock
                                        val cappedMax = if (!allowDecimal) {
                                            floor(maxInUnit + 1e-4)
                                        } else {
                                            StockTransferEngine.roundQty(maxInUnit)
                                        }
                                        val next = StockTransferEngine.roundQty(min(qtyNum + step, cappedMax.coerceAtLeast(0.0)))
                                        draftInputs[idx] = item.copy(qtyText = StockOutAccountingHelper.formatCleanQty(next))
                                    }
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Increase quantity")
                                }

                                // Editable unit purchase price
                                OutlinedTextField(
                                    value = item.priceText,
                                    onValueChange = { raw ->
                                        draftInputs[idx] = item.copy(priceText = raw, priceEdited = true)
                                    },
                                    label = { Text(if (isBn) "দাম (₹)" else "Rate (₹)", fontSize = 11.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1.1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (exceedsStock) {
                                        if (isBn) "স্টকের বেশি দেওয়া যাবে না" else "Cannot exceed available stock"
                                    } else "",
                                    fontSize = 11.sp,
                                    color = appColors.dangerAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${if (isBn) "মোট:" else "Line Total:"} ₹${StockTransferEngine.formatRupees(lineTotal)}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.navyPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = noteText,
            onValueChange = onNoteChange,
            label = { Text(if (isBn) "নোট (ঐচ্ছিক)" else "Transfer Note (optional)") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReceiveStockTransferDialog(
    transfer: StockTransfer,
    accountSummary: Shop2AccountSummary,
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirmReceive: (
        receivedQtyByLineId: Map<String, Double>,
        receivedBaseQtyByLineId: Map<String, Double>,
        paymentOption: Shop2ReceivePaymentOption,
        partPayAmount: Double,
        note: String
    ) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val isTablet = isTabletWidth()
    val lines = remember(transfer.id, transfer.itemsJson) {
        StockTransferEngine.itemsFromJson(transfer.itemsJson)
    }

    val qtyTextMap = remember(transfer.id) {
        mutableStateMapOf<String, String>().apply {
            lines.forEach { put(it.lineId, StockOutAccountingHelper.formatCleanQty(it.sentQty)) }
        }
    }
    val receiveInBaseMap = remember(transfer.id) {
        mutableStateMapOf<String, Boolean>().apply {
            lines.forEach { put(it.lineId, false) }
        }
    }
    var selectedOption by remember { mutableStateOf(Shop2ReceivePaymentOption.CASH) }
    var partAmountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }

    val parsedQtyMap = mutableMapOf<String, Double>()
    val parsedBaseQtyMap = mutableMapOf<String, Double>()
    lines.forEach { line ->
        val raw = qtyTextMap[line.lineId]?.trim()
        val parsed = if (raw.isNullOrEmpty()) 0.0 else (raw.toDoubleOrNull() ?: -1.0)
        val inBaseMode = line.isMultiUnitLine() && (receiveInBaseMap[line.lineId] == true)
        if (inBaseMode) {
            parsedBaseQtyMap[line.lineId] = parsed
            parsedQtyMap[line.lineId] = if (parsed < 0.0) {
                parsed
            } else {
                StockTransferEngine.roundQty(parsed / line.effectiveUnitMultiplier())
            }
        } else {
            parsedQtyMap[line.lineId] = parsed
        }
    }

    val draftResult = StockTransferEngine.buildReceiveDraftResult(
        transfer = transfer,
        receivedQtyByLineId = parsedQtyMap,
        receivedBaseQtyByLineId = parsedBaseQtyMap
    )
    val settlement = StockTransferEngine.computeAdvanceFirstSettlement(
        billTotal = draftResult.receivedTotalAmount,
        advanceAvailable = accountSummary.advanceLeft,
        option = selectedOption,
        partPayAmountInput = partAmountText.toDoubleOrNull() ?: 0.0
    )

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = if (isTablet) {
                    Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 760.dp)
                        .heightIn(max = 780.dp)
                } else {
                    Modifier.fillMaxSize()
                },
                shape = if (isTablet) RoundedCornerShape(18.dp) else RoundedCornerShape(0.dp),
                color = appColors.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appColors.cardSurface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "মাল গ্রহণ নিশ্চিত করুন (${transfer.transferNumber})" else "Receive Stock (${transfer.transferNumber})",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.navyPrimary
                            )
                            Text(
                                text = if (isBn) "কম পেলে পরিমাণ কমান; বাকিটা ঘাটতি/নষ্ট হিসেবে সেভ হবে" else "Edit received qty if short; difference saved as Short/Damaged",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                        }
                        IconButton(onClick = { if (!isBusy) onDismiss() }, enabled = !isBusy) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                    HorizontalDivider(color = appColors.cardBorder)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        lines.forEach { line ->
                            val isMultiUnit = line.isMultiUnitLine()
                            val mult = line.effectiveUnitMultiplier()
                            val baseUnit = line.effectiveBaseUnitType()
                            val baseSent = line.effectiveBaseSentQty()
                            val inBaseMode = isMultiUnit && (receiveInBaseMap[line.lineId] == true)
                            val activeInputUnit = if (inBaseMode) baseUnit else line.unitType
                            val maxInputQty = if (inBaseMode) baseSent else line.sentQty
                            val allowDecimal = StockOutAccountingHelper.allowsDecimalQuantity(activeInputUnit)
                            val rawText = qtyTextMap[line.lineId] ?: ""
                            val curQty = rawText.toDoubleOrNull() ?: 0.0
                            val curBaseQty = if (inBaseMode) curQty else StockTransferEngine.calculateBaseQty(curQty, mult)
                            val baseShortQty = StockTransferEngine.roundQty((baseSent - curBaseQty).coerceAtLeast(0.0))
                            val recLineTotal = if (inBaseMode) {
                                StockTransferEngine.calculateLineTotalFromBaseQty(curBaseQty.coerceAtLeast(0.0), mult, line.unitPrice)
                            } else {
                                StockTransferEngine.calculateLineTotal(curQty.coerceAtLeast(0.0), line.unitPrice)
                            }
                            val overSent = curQty > maxInputQty + 1e-4

                            Card(
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = BorderStroke(1.dp, if (overSent) appColors.dangerAccent else appColors.cardBorder),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = line.productName,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = appColors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "₹${StockTransferEngine.formatRupees(recLineTotal)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = appColors.navyPrimary
                                        )
                                    }
                                    Text(
                                        text = "${if (isBn) "পাঠানো:" else "Sent:"} ${StockTransferEngine.formatLineQtyDisplay(line.sentQty, line, useBaseQty = baseSent)} × ₹${StockTransferEngine.formatUnitPrice(line.unitPrice)}",
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                    if (isMultiUnit) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FilterChip(
                                                selected = !inBaseMode,
                                                onClick = {
                                                    if (inBaseMode) {
                                                        val converted = StockTransferEngine.roundQty((curQty / mult).coerceIn(0.0, line.sentQty))
                                                        receiveInBaseMap[line.lineId] = false
                                                        qtyTextMap[line.lineId] = StockOutAccountingHelper.formatCleanQty(converted)
                                                    }
                                                },
                                                label = { Text(line.unitType, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("receive_unit_pack_${line.lineId}")
                                            )
                                            FilterChip(
                                                selected = inBaseMode,
                                                onClick = {
                                                    if (!inBaseMode) {
                                                        val converted = StockTransferEngine.calculateBaseQty(curQty.coerceIn(0.0, line.sentQty), mult)
                                                        receiveInBaseMap[line.lineId] = true
                                                        qtyTextMap[line.lineId] = StockOutAccountingHelper.formatCleanQty(converted)
                                                    }
                                                },
                                                label = { Text(baseUnit, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("receive_unit_base_${line.lineId}")
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val step = if (allowDecimal) 0.5 else 1.0
                                                val next = StockTransferEngine.roundQty((curQty - step).coerceAtLeast(0.0))
                                                qtyTextMap[line.lineId] = StockOutAccountingHelper.formatCleanQty(next)
                                            }
                                        ) {
                                            Icon(Icons.Default.Remove, contentDescription = "Decrease received")
                                        }
                                        OutlinedTextField(
                                            value = rawText,
                                            onValueChange = { qtyTextMap[line.lineId] = it },
                                            label = { Text(if (isBn) "প্রাপ্ত ($activeInputUnit)" else "Received ($activeInputUnit)", fontSize = 11.sp) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = if (allowDecimal) KeyboardType.Decimal else KeyboardType.Number
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("receive_qty_input_${line.lineId}")
                                        )
                                        IconButton(
                                            onClick = {
                                                val step = if (allowDecimal) 0.5 else 1.0
                                                val next = StockTransferEngine.roundQty(min(curQty + step, maxInputQty))
                                                qtyTextMap[line.lineId] = StockOutAccountingHelper.formatCleanQty(next)
                                            }
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = "Increase received")
                                        }
                                    }
                                    if (overSent) {
                                        Text(
                                            text = if (isBn) "পাঠানো পরিমাণের বেশি হতে পারে না" else "Cannot exceed sent quantity",
                                            fontSize = 11.sp,
                                            color = appColors.dangerAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    } else if (baseShortQty > 0.0005) {
                                        val sentTotalLine = StockTransferEngine.calculateLineTotal(line.sentQty, line.unitPrice)
                                        val shortLossAmt = StockTransferEngine.roundMoney((sentTotalLine - recLineTotal).coerceAtLeast(0.0))
                                        val unitShortQty = if (abs(mult - 1.0) <= 1e-4) baseShortQty else StockTransferEngine.roundQty(baseShortQty / mult)
                                        val previewShortLine = line.copy(
                                            shortQty = unitShortQty,
                                            baseShortQty = baseShortQty
                                        )
                                        Text(
                                            text = "${if (isBn) "ঘাটতি/নষ্ট:" else "Short/Damaged:"} ${StockTransferEngine.formatShortQtyLabel(previewShortLine)} (₹${StockTransferEngine.formatRupees(shortLossAmt)})",
                                            fontSize = 11.sp,
                                            color = appColors.warningAccent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        // Totals + Advance-First Settlement
                        Card(
                            colors = CardDefaults.cardColors(containerColor = appColors.elevatedSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isBn) "প্রাপ্ত মালের মূল্য:" else "Received Bill Total:", fontWeight = FontWeight.SemiBold)
                                    Text("₹${StockTransferEngine.formatRupees(draftResult.receivedTotalAmount)}", fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                                }
                                if (draftResult.shortTotalAmount > 0.005) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(if (isBn) "ঘাটতি/নষ্ট (রিভিউয়ের জন্য):" else "Short/Damaged (for review):", fontSize = 12.sp, color = appColors.warningAccent)
                                        Text("₹${StockTransferEngine.formatRupees(draftResult.shortTotalAmount)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.warningAccent)
                                    }
                                }
                                if (accountSummary.advanceLeft > 0.005) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(if (isBn) "অগ্রিম ব্যালেন্স ব্যবহার:" else "Advance Applied First:", fontSize = 13.sp, color = appColors.successGreen, fontWeight = FontWeight.SemiBold)
                                        Text("-₹${StockTransferEngine.formatRupees(settlement.advanceApplied)}", fontSize = 13.sp, color = appColors.successGreen, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(if (isBn) "এখন প্রদেয়:" else "Remaining Payable:", fontWeight = FontWeight.Bold)
                                    Text("₹${StockTransferEngine.formatRupees(settlement.remainingPayable)}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = appColors.navyPrimary)
                                }
                            }
                        }

                        if (settlement.remainingPayable > 0.005) {
                            Text(
                                text = if (isBn) "পেমেন্ট মাধ্যম:" else "Payment Option:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = appColors.textPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val options = listOf(
                                    Shop2ReceivePaymentOption.CASH to if (isBn) "নগদ (গল্লা)" else "Cash (Galla)",
                                    Shop2ReceivePaymentOption.UPI to "UPI / Bank",
                                    Shop2ReceivePaymentOption.CREDIT to if (isBn) "বাকি (Credit)" else "Credit (Due)",
                                    Shop2ReceivePaymentOption.PART_CASH to if (isBn) "আংশিক নগদ + বাকি" else "Part Cash + Credit",
                                    Shop2ReceivePaymentOption.PART_UPI to if (isBn) "আংশিক UPI + বাকি" else "Part UPI + Credit"
                                )
                                options.forEach { (opt, label) ->
                                    FilterChip(
                                        selected = selectedOption == opt,
                                        onClick = { selectedOption = opt },
                                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = appColors.primaryButtonBg,
                                            selectedLabelColor = Color.White
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }

                            if (selectedOption == Shop2ReceivePaymentOption.PART_CASH || selectedOption == Shop2ReceivePaymentOption.PART_UPI) {
                                OutlinedTextField(
                                    value = partAmountText,
                                    onValueChange = { partAmountText = it },
                                    label = {
                                        Text(
                                            if (isBn) "এখন কত টাকা দিচ্ছে (সর্বোচ্চ ₹${StockTransferEngine.formatRupees(settlement.remainingPayable)})"
                                            else "Part Payment Amount (max ₹${StockTransferEngine.formatRupees(settlement.remainingPayable)})"
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            Surface(
                                color = appColors.lightGreenTint,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = if (isBn) "অগ্রিম ব্যালেন্স থেকে সম্পূর্ণ পরিশোধ — গল্লা বা ব্যাংকে নতুন টাকা যোগ হবে না।" else "Fully covered by existing Advance — no extra Cash or UPI entry added.",
                                    color = appColors.successGreen,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text(if (isBn) "নোট (ঐচ্ছিক)" else "Note (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Surface(
                        color = appColors.cardSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val err = draftResult.errorMessage ?: settlement.errorMessage
                            if (err != null) {
                                Text(
                                    text = err,
                                    color = appColors.dangerAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { if (!isBusy) onDismiss() },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text(if (isBn) "বাতিল" else "Back")
                                }
                                Button(
                                    onClick = {
                                        onConfirmReceive(
                                            parsedQtyMap,
                                            parsedBaseQtyMap,
                                            selectedOption,
                                            partAmountText.toDoubleOrNull() ?: 0.0,
                                            noteText.trim()
                                        )
                                    },
                                    enabled = !isBusy && draftResult.isValid && settlement.isValid,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = appColors.successGreen,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .heightIn(min = 48.dp)
                                        .testTag("confirm_receive_transfer_button")
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(if (isBn) "রিসিভ নিশ্চিত করুন" else "Confirm Received", fontWeight = FontWeight.Bold)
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
fun RecordShop2PaymentDialog(
    accountSummary: Shop2AccountSummary,
    shop2Name: String = "Shop 2",
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onSavePayment: (paymentId: String, amount: Double, paymentMode: String, note: String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val paymentId = remember { UUID.randomUUID().toString() }
    var amountText by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(Shop2PaymentMode.CASH) }
    var noteText by remember { mutableStateOf("") }

    val parsedAmount = amountText.toDoubleOrNull() ?: 0.0
    val isValidAmount = parsedAmount > 0.005

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = if (isBn) "$shop2Name পেমেন্ট / অগ্রিম জমা" else "$shop2Name Payment / Advance",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = appColors.elevatedSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, appColors.cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = when {
                                accountSummary.dueAmount > 0.005 -> if (isBn) "বর্তমান বাকি:" else "Current Due:"
                                accountSummary.advanceLeft > 0.005 -> if (isBn) "অগ্রিম জমা:" else "Advance Left:"
                                else -> if (isBn) "ব্যালেন্স:" else "Balance:"
                            },
                            fontSize = 13.sp,
                            color = appColors.textSecondary
                        )
                        Text(
                            text = when {
                                accountSummary.dueAmount > 0.005 -> "₹${StockTransferEngine.formatRupees(accountSummary.dueAmount)}"
                                accountSummary.advanceLeft > 0.005 -> "₹${StockTransferEngine.formatRupees(accountSummary.advanceLeft)}"
                                else -> "₹0"
                            },
                            fontWeight = FontWeight.Bold,
                            color = when {
                                accountSummary.dueAmount > 0.005 -> appColors.accentMaroon
                                accountSummary.advanceLeft > 0.005 -> appColors.successGreen
                                else -> appColors.textPrimary
                            }
                        )
                    }
                }

                if (accountSummary.dueAmount > 0.005) {
                    TextButton(
                        onClick = { amountText = StockTransferEngine.formatRupees(accountSummary.dueAmount) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "সম্পূর্ণ বাকি বসান (₹${StockTransferEngine.formatRupees(accountSummary.dueAmount)})" else "Fill Full Due (₹${StockTransferEngine.formatRupees(accountSummary.dueAmount)})")
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(if (isBn) "টাকার পরিমাণ (₹)" else "Amount (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shop2_payment_amount_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = selectedMode == Shop2PaymentMode.CASH,
                        onClick = { selectedMode = Shop2PaymentMode.CASH },
                        label = { Text(if (isBn) "নগদ (গল্লায় যোগ)" else "Cash (Daily Galla)") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = selectedMode == Shop2PaymentMode.UPI,
                        onClick = { selectedMode = Shop2PaymentMode.UPI },
                        label = { Text(if (isBn) "UPI / ব্যাংক" else "UPI / Bank") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(if (isBn) "নোট (ঐচ্ছিক)" else "Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSavePayment(paymentId, parsedAmount, selectedMode, noteText.trim()) },
                enabled = !isBusy && isValidAmount,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_shop2_payment_button")
            ) {
                Text(if (isBn) "সেভ করুন" else "Save Payment")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isBusy) onDismiss() },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
fun CancelStockTransferConfirmDialog(
    transfer: StockTransfer,
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirmCancel: (reason: String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(if (isBn) "ট্রান্সফার বাতিল করবেন?" else "Cancel Transfer ${transfer.transferNumber}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isBn) "পাঠানো সব স্টক মূল দোকানের স্টকে ফেরত যোগ হবে।" else "All sent items will be returned to Main Shop stock immediately.",
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(if (isBn) "কারণ (ঐচ্ছিক)" else "Reason (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmCancel(reason.trim()) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.dangerAccent, contentColor = Color.White),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "বাতিল ও স্টক ফেরত" else "Cancel & Return Stock")
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!isBusy) onDismiss() }, enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (isBn) "থাক" else "Keep")
            }
        }
    )
}

@Composable
fun ReverseShop2PaymentConfirmDialog(
    payment: Shop2Payment,
    shop2Name: String = "Shop 2",
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirmReverse: (reason: String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(if (isBn) "ভুল পেমেন্ট রিভার্স করবেন?" else "Reverse Payment?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isBn) {
                        "₹${StockTransferEngine.formatRupees(payment.amount)} (${payment.paymentMode}) রিভার্স করলে গল্লা/ব্যাংক ব্যালেন্স এবং $shop2Name-এর হিসাব আপডেট হবে।"
                    } else {
                        "Reversing ₹${StockTransferEngine.formatRupees(payment.amount)} (${payment.paymentMode}) will undo its Daily Galla / UPI Bank entry and update $shop2Name's balance."
                    },
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(if (isBn) "কারণ (ঐচ্ছিক)" else "Reason (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmReverse(reason.trim()) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.dangerAccent, contentColor = Color.White),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isBn) "হ্যাঁ, রিভার্স করুন" else "Yes, Reverse")
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!isBusy) onDismiss() }, enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (isBn) "না" else "Keep")
            }
        }
    )
}

@Composable
fun ResolveShop2ShortageDialog(
    shortage: Shop2ShortageItem,
    isBusy: Boolean,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onResolve: (writeOffAsLoss: Boolean, note: String) -> Unit
) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(if (isBn) "ঘাটতি / নষ্ট সমাধান" else "Resolve Short / Damaged") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${shortage.productName} • ${StockOutAccountingHelper.formatCleanQty(shortage.shortQty)} ${shortage.unitType} (₹${StockTransferEngine.formatRupees(shortage.lossAmount)})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = if (isBn) {
                        "• ক্ষতি হিসেবে লিখুন: নষ্ট/ক্ষতি রেকর্ড হবে (স্টক আবার কমবে না)।\n• স্টকে ফেরত নিন: এই পরিমাণ মূল দোকানের স্টকে যোগ হবে।"
                    } else {
                        "• Write off as Loss: records Damaged/Loss expense (does NOT deduct stock again).\n• Return to Stock: adds quantity back to Main Shop inventory."
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.appColors.textSecondary
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(if (isBn) "নোট (ঐচ্ছিক)" else "Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onResolve(false, note.trim()) },
                    enabled = !isBusy,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "স্টকে ফেরত" else "Return to Stock")
                }
                Button(
                    onClick = { onResolve(true, note.trim()) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.dangerAccent, contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isBn) "ক্ষতি (Loss)" else "Write Off Loss")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!isBusy) onDismiss() }, enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (isBn) "বন্ধ করুন" else "Close")
            }
        }
    )
}
