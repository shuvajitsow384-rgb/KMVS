package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.Supplier
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillPhotoHelper
import com.example.util.ExpiryDetailHelper
import com.example.util.HardwareScannerManager
import com.example.util.ProductPriceUpdate
import com.example.util.PurchaseBillHelper
import com.example.util.PurchaseBillLineDraft
import java.util.Locale
import java.util.UUID

@Composable
fun SupplierPurchaseBillDialog(
    suppliers: List<Supplier>,
    products: List<Product>,
    initialSupplier: Supplier? = null,
    onDismissRequest: () -> Unit,
    onSaveNewProduct: (Product, onSaved: (Result<Unit>) -> Unit) -> Unit = { _, cb -> cb(Result.success(Unit)) },
    onSavePurchaseBill: (
        purchase: Purchase,
        items: List<PurchaseItem>,
        supplierPaymentAmt: Double,
        priceUpdates: Map<String, ProductPriceUpdate>
    ) -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var selectedSupplier by remember { mutableStateOf(initialSupplier ?: suppliers.firstOrNull()) }
    var supplierDropdownExpanded by remember { mutableStateOf(false) }

    var productSearchQuery by remember { mutableStateOf("") }
    var selectedProduct by remember { mutableStateOf<Product?>(null) }
    var isSearchOpen by remember { mutableStateOf(false) }

    var itemQtyInput by remember { mutableStateOf("1") }
    var itemCostInput by remember { mutableStateOf("") }
    var itemMrpInput by remember { mutableStateOf("") }
    var itemSellingPriceInput by remember { mutableStateOf("") }
    var expiryInputText by remember { mutableStateOf("") }
    var batchNumberInput by remember { mutableStateOf("") }
    var mfgDateInput by remember { mutableStateOf("") }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    var showBarcodeScanner by remember { mutableStateOf(false) }
    var newProductInitialDraft by remember { mutableStateOf<Product?>(null) }
    var showNewProductDialog by remember { mutableStateOf(false) }

    val billLines = remember { mutableStateListOf<PurchaseBillLineDraft>() }
    var billPhotos by remember { mutableStateOf<List<String>>(emptyList()) }

    var deliveryChargesInput by remember { mutableStateOf("0") }
    var paidNowInput by remember { mutableStateOf("0") }
    var invoiceNoInput by remember { mutableStateOf("") }

    val goodsSubtotal = billLines.sumOf { it.purchaseItem.subtotal }
    val deliveryCharges = deliveryChargesInput.toDoubleOrNull() ?: 0.0
    val todayBillTotal = goodsSubtotal + deliveryCharges
    val prevCreditDue = selectedSupplier?.balance ?: 0.0
    val totalPayableOutstanding = todayBillTotal + prevCreditDue

    val paidNowAmount = paidNowInput.toDoubleOrNull() ?: 0.0
    val remainingSupplierDue = (totalPayableOutstanding - paidNowAmount).coerceAtLeast(0.0)

    val tabletWidth = isTabletWidth()

    fun selectProductIntoForm(prod: Product) {
        selectedProduct = prod
        productSearchQuery = prod.nameEn.ifBlank { prod.nameBn }
        isSearchOpen = false
        itemQtyInput = "1"
        itemCostInput = PurchaseBillHelper.formatInputNumber(prod.costPrice)
        itemMrpInput = PurchaseBillHelper.formatInputNumber(prod.mrp)
        itemSellingPriceInput = PurchaseBillHelper.formatInputNumber(prod.sellingPrice)
        expiryInputText = ExpiryDetailHelper.normalizeToIso(prod.expiryDate) ?: prod.expiryDate
        batchNumberInput = ""
        mfgDateInput = ""
    }

    fun resetItemForm() {
        selectedProduct = null
        productSearchQuery = ""
        itemQtyInput = "1"
        itemCostInput = ""
        itemMrpInput = ""
        itemSellingPriceInput = ""
        expiryInputText = ""
        batchNumberInput = ""
        mfgDateInput = ""
        editingIndex = null
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            onDismissRequest = { showBarcodeScanner = false },
            onBarcodeScanned = { scannedCode ->
                showBarcodeScanner = false
                val cleanCode = scannedCode.trim()
                val match = HardwareScannerManager.findProductByBarcode(products, cleanCode)
                if (match != null) {
                    selectProductIntoForm(match.product)
                    Toast.makeText(
                        context,
                        if (isBn) "পাওয়া গেছে: ${match.product.nameEn.ifBlank { match.product.nameBn }}" else "Matched: ${match.product.nameEn.ifBlank { match.product.nameBn }}",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        if (isBn) "নতুন বারকোড ($cleanCode) — পণ্য তৈরি করুন" else "Barcode $cleanCode not found — add new product",
                        Toast.LENGTH_SHORT
                    ).show()
                    newProductInitialDraft = Product(barcode = cleanCode)
                    showNewProductDialog = true
                }
            }
        )
    }

    if (showNewProductDialog) {
        AddEditProductDialog(
            initialProduct = newProductInitialDraft,
            isEditMode = false,
            existingProducts = products,
            onSaveProduct = { newProd ->
                onSaveNewProduct(newProd) { res ->
                    res.onSuccess {
                        selectProductIntoForm(newProd)
                        showNewProductDialog = false
                        newProductInitialDraft = null
                        Toast.makeText(
                            context,
                            if (isBn) "নতুন পণ্য ক্যাটালগে যোগ হয়েছে" else "Product created and selected",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: "Failed to save product",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismissRequest = {
                showNewProductDialog = false
                newProductInitialDraft = null
            }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(if (tabletWidth) Modifier.heightIn(max = 780.dp) else Modifier)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(vertical = 12.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.background,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ReceiptLong,
                                contentDescription = null,
                                tint = appColors.accentMaroon,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isBn) "মহাজন ক্রয়ের বিল (Supplier Bill)" else "Supplier Purchase Bill",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                    ) {
                        // Supplier Selector Box
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) "মহাজন নির্বাচন:" else "Supplier Account:",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textSecondary
                                    )

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.lightRedTint
                                    ) {
                                        Text(
                                            text = "Prev Credit Due: ₹${String.format(Locale.US, "%.2f", prevCreditDue)}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.dangerAccent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedTextField(
                                        value = selectedSupplier?.let { "${it.name} (${it.phone})" }
                                            ?: (if (isBn) "মহাজন সিলেক্ট করুন" else "Select Supplier"),
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = {
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { supplierDropdownExpanded = true },
                                        enabled = false,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            disabledTextColor = appColors.textPrimary,
                                            disabledBorderColor = appColors.cardBorder,
                                            disabledContainerColor = appColors.elevatedSurface,
                                            disabledTrailingIconColor = appColors.textSecondary
                                        )
                                    )

                                    DropdownMenu(
                                        expanded = supplierDropdownExpanded,
                                        onDismissRequest = { supplierDropdownExpanded = false }
                                    ) {
                                        suppliers.forEach { sup ->
                                            DropdownMenuItem(
                                                text = { Text("${sup.name} (${sup.phone}) • Dues: ₹${sup.balance.toInt()}") },
                                                onClick = {
                                                    selectedSupplier = sup
                                                    supplierDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Upgraded Add Items to Bill Card
                        PurchaseBillAddItemCard(
                            products = products,
                            selectedProduct = selectedProduct,
                            productSearchQuery = productSearchQuery,
                            isSearchOpen = isSearchOpen,
                            itemQtyInput = itemQtyInput,
                            itemCostInput = itemCostInput,
                            itemMrpInput = itemMrpInput,
                            itemSellingPriceInput = itemSellingPriceInput,
                            expiryInputText = expiryInputText,
                            editingIndex = editingIndex,
                            billLines = billLines,
                            isBn = isBn,
                            onSearchQueryChange = { next ->
                                productSearchQuery = next
                                val currentSelectedName = selectedProduct?.let { it.nameEn.ifBlank { it.nameBn } }
                                if (selectedProduct != null && next != currentSelectedName) {
                                    selectedProduct = null
                                }
                            },
                            onSearchOpenChange = { open -> isSearchOpen = open },
                            onSelectProduct = { prod -> selectProductIntoForm(prod) },
                            onClearSelection = {
                                selectedProduct = null
                                productSearchQuery = ""
                                itemCostInput = ""
                                itemMrpInput = ""
                                itemSellingPriceInput = ""
                                expiryInputText = ""
                                batchNumberInput = ""
                                mfgDateInput = ""
                                editingIndex = null
                            },
                            onQtyChange = { itemQtyInput = it },
                            onCostChange = { itemCostInput = it },
                            onMrpChange = { itemMrpInput = it },
                            onSellingPriceChange = { itemSellingPriceInput = it },
                            onExpiryChange = { expiryInputText = it },
                            batchNumberInput = batchNumberInput,
                            onBatchNumberChange = { batchNumberInput = it },
                            mfgDateInput = mfgDateInput,
                            onMfgDateChange = { mfgDateInput = it },
                            onOpenNewProduct = { prefillName ->
                                newProductInitialDraft = if (prefillName.isNotBlank()) {
                                    Product(nameEn = prefillName)
                                } else {
                                    null
                                }
                                showNewProductDialog = true
                            },
                            onOpenBarcodeScanner = { showBarcodeScanner = true },
                            onAddOrUpdateLine = { draft ->
                                val targetIndex = editingIndex
                                if (targetIndex != null && targetIndex in billLines.indices) {
                                    billLines[targetIndex] = draft
                                    Toast.makeText(
                                        context,
                                        if (isBn) "আইটেম আপডেট করা হয়েছে" else "Bill item updated",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    billLines.add(draft)
                                    Toast.makeText(
                                        context,
                                        if (isBn) "বিল তালিকায় যোগ হয়েছে" else "Item added to bill",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                resetItemForm()
                            },
                            onEditLine = { idx ->
                                val line = billLines.getOrNull(idx) ?: return@PurchaseBillAddItemCard
                                val prod = products.find { it.id == line.purchaseItem.productId }
                                selectedProduct = prod ?: Product(
                                    id = line.purchaseItem.productId,
                                    nameEn = line.purchaseItem.productName,
                                    unitType = line.unitType,
                                    costPrice = line.purchaseItem.unitCost,
                                    mrp = line.newMrp,
                                    sellingPrice = line.newSellingPrice
                                )
                                productSearchQuery = line.purchaseItem.productName
                                isSearchOpen = false
                                itemQtyInput = PurchaseBillHelper.formatInputNumber(line.purchaseItem.quantity).ifEmpty { "1" }
                                itemCostInput = PurchaseBillHelper.formatInputNumber(line.purchaseItem.unitCost)
                                itemMrpInput = PurchaseBillHelper.formatInputNumber(line.newMrp)
                                itemSellingPriceInput = PurchaseBillHelper.formatInputNumber(line.newSellingPrice)
                                expiryInputText = line.purchaseItem.expiryDate
                                batchNumberInput = line.purchaseItem.batchNumber
                                mfgDateInput = line.mfgDate
                                editingIndex = idx
                            },
                            onCancelEdit = { resetItemForm() },
                            onRemoveLine = { idx ->
                                if (idx in billLines.indices) {
                                    billLines.removeAt(idx)
                                    if (editingIndex == idx) {
                                        resetItemForm()
                                    } else if (editingIndex != null && editingIndex!! > idx) {
                                        editingIndex = editingIndex!! - 1
                                    }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Delivery / Other Charges
                        OutlinedTextField(
                            value = deliveryChargesInput,
                            onValueChange = { deliveryChargesInput = PurchaseBillHelper.sanitizeDecimalInput(it) },
                            label = { Text(if (isBn) "পরিবহন / অন্যান্য খরচ (₹)" else "Delivery / Other Charges (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface
                            )
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Payment & Outstanding Summary Box
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.lightGoldTint),
                            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("Payment & Outstanding Calculation:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.warningAccent)
                                Spacer(modifier = Modifier.height(6.dp))

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Goods / Items Subtotal:", fontSize = 11.sp, color = appColors.textSecondary)
                                    Text("₹%.2f".format(goodsSubtotal), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Delivery / Other Charges:", fontSize = 11.sp, color = appColors.textSecondary)
                                    Text("₹%.2f".format(deliveryCharges), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Today's New Purchase Bill:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.warningAccent)
                                    Text("₹%.2f".format(todayBillTotal), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.warningAccent)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Previous Credit Balance Due:", fontSize = 11.sp, color = appColors.dangerAccent)
                                    Text("₹%.2f".format(prevCreditDue), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.dangerAccent)
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(appColors.warningAccent.copy(alpha = 0.35f)))
                                Spacer(modifier = Modifier.height(4.dp))

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Total Payable Outstanding:", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                    Text("₹%.2f".format(totalPayableOutstanding), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = appColors.warningAccent)
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = false,
                                        onClick = { paidNowInput = "%.2f".format(todayBillTotal) },
                                        label = { Text("Today's Bill (₹${todayBillTotal.toInt()})", fontSize = 10.sp) }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { paidNowInput = "%.2f".format(totalPayableOutstanding) },
                                        label = { Text("Full Outstanding (₹${totalPayableOutstanding.toInt()})", fontSize = 10.sp) }
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = { paidNowInput = "0" },
                                        label = { Text("Pay Nothing (Credit All)", fontSize = 10.sp) }
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                OutlinedTextField(
                                    value = paidNowInput,
                                    onValueChange = { paidNowInput = PurchaseBillHelper.sanitizeDecimalInput(it) },
                                    label = { Text("Amount Paid Now to Supplier (₹)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = appColors.cardSurface, unfocusedContainerColor = appColors.cardSurface)
                                )

                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Remaining Supplier Due: ₹%.2f".format(remainingSupplierDue), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.dangerAccent)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Working Bill Photos / Invoice Snapshots (Camera + Multi-Gallery up to 4 + Zoom Preview)
                        BillPhotoAttachmentsSection(
                            photos = billPhotos,
                            onPhotosChange = { billPhotos = it },
                            isBn = isBn
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = invoiceNoInput,
                            onValueChange = { invoiceNoInput = it },
                            label = { Text("Bill / Invoice No / Note (Optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = appColors.cardSurface, unfocusedContainerColor = appColors.cardSurface)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Bottom Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("purchase_bill_cancel_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Cancel", fontSize = adaptiveBodySize(14.sp))
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Button(
                            onClick = {
                                val sup = selectedSupplier
                                if (sup == null) {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "মহাজন নির্বাচন করুন" else "Please select a supplier",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                if (billLines.isEmpty() && deliveryCharges <= 0.0) {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "কমপক্ষে একটি পণ্য যোগ করুন" else "Please add at least one item to the bill",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Button
                                }
                                val purchaseId = UUID.randomUUID().toString()
                                val purchaseObj = Purchase(
                                    id = purchaseId,
                                    datetime = System.currentTimeMillis(),
                                    supplierId = sup.id,
                                    supplierName = sup.name,
                                    totalAmount = todayBillTotal,
                                    amountPaid = paidNowAmount,
                                    paidVia = "CASH",
                                    dueAmount = (todayBillTotal - paidNowAmount).coerceAtLeast(0.0),
                                    previousBalance = prevCreditDue,
                                    paymentMode = "CASH",
                                    notes = invoiceNoInput,
                                    billPhotosJson = BillPhotoHelper.encodePhotosToJson(billPhotos)
                                )
                                val itemsWithPurchaseId = billLines.map { line ->
                                    line.purchaseItem.copy(purchaseId = purchaseId)
                                }
                                val priceUpdates = billLines.associate { line ->
                                    line.purchaseItem.productId to ProductPriceUpdate(
                                        newMrp = line.newMrp.takeIf { it > 0.0 },
                                        newSellingPrice = line.newSellingPrice.takeIf { it > 0.0 },
                                        expiryDate = line.purchaseItem.expiryDate,
                                        mfgDate = line.mfgDate
                                    )
                                }
                                onSavePurchaseBill(purchaseObj, itemsWithPurchaseId, paidNowAmount, priceUpdates)
                            },
                            modifier = Modifier
                                .heightIn(min = if (tabletWidth) TABLET_MIN_TOUCH_TARGET else 48.dp)
                                .testTag("purchase_bill_save_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF881337))
                        ) {
                            Text(
                                "Save Purchase Bill (₹%.2f)".format(todayBillTotal),
                                fontSize = adaptiveBodySize(14.sp),
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
