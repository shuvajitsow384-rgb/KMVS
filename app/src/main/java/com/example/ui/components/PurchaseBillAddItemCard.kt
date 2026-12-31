package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Product
import com.example.data.model.PurchaseItem
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.util.ExpiryDetailHelper
import com.example.util.MarginHealth
import com.example.util.ProductFormValidator
import com.example.util.PurchaseBillHelper
import com.example.util.PurchaseBillLineDraft
import com.example.util.StockTransferEngine
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseBillAddItemCard(
    products: List<Product>,
    selectedProduct: Product?,
    productSearchQuery: String,
    isSearchOpen: Boolean,
    itemQtyInput: String,
    itemCostInput: String,
    itemMrpInput: String,
    itemSellingPriceInput: String,
    expiryInputText: String,
    editingIndex: Int?,
    billLines: List<PurchaseBillLineDraft>,
    isBn: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSearchOpenChange: (Boolean) -> Unit,
    onSelectProduct: (Product) -> Unit,
    onClearSelection: () -> Unit,
    onQtyChange: (String) -> Unit,
    onCostChange: (String) -> Unit,
    onMrpChange: (String) -> Unit,
    onSellingPriceChange: (String) -> Unit,
    onExpiryChange: (String) -> Unit,
    onOpenNewProduct: (prefillName: String) -> Unit,
    onOpenBarcodeScanner: () -> Unit,
    onAddOrUpdateLine: (PurchaseBillLineDraft) -> Unit,
    onEditLine: (Int) -> Unit,
    onCancelEdit: () -> Unit,
    onRemoveLine: (Int) -> Unit,
    batchNumberInput: String = "",
    onBatchNumberChange: (String) -> Unit = {},
    mfgDateInput: String = "",
    onMfgDateChange: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors

    val filteredProducts = remember(products, productSearchQuery) {
        PurchaseBillHelper.filterCatalogProducts(products, productSearchQuery, limit = 40)
    }

    val unitAllowsDecimals = remember(selectedProduct?.unitType) {
        PurchaseBillHelper.allowsDecimalQuantity(selectedProduct?.unitType)
    }
    val costVal = PurchaseBillHelper.parseDecimalOrZero(itemCostInput)
    val mrpVal = PurchaseBillHelper.parseDecimalOrZero(itemMrpInput)
    val sellingVal = PurchaseBillHelper.parseDecimalOrZero(itemSellingPriceInput)
    val marginPreview = remember(costVal, mrpVal, sellingVal) {
        PurchaseBillHelper.computeMarginPreview(costVal, mrpVal, sellingVal)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.dp, appColors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Card Header + New Product Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "বিলে পণ্য যোগ করুন:" else "Add Items to Bill:",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )

                OutlinedButton(
                    onClick = {
                        val prefill = if (selectedProduct == null) productSearchQuery.trim() else ""
                        onOpenNewProduct(prefill)
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("purchase_new_product_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isBn) "নতুন পণ্য" else "New Product",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Live Editable Search Field + Clear + Working Barcode Scanner
            OutlinedTextField(
                value = productSearchQuery,
                onValueChange = { next ->
                    onSearchQueryChange(next)
                    onSearchOpenChange(true)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused && selectedProduct == null) {
                            onSearchOpenChange(true)
                        }
                    }
                    .testTag("purchase_product_search_input"),
                singleLine = true,
                placeholder = {
                    Text(
                        text = if (isBn) "নাম বা বারকোড দিয়ে খুঁজুন..." else "Search product by name or barcode...",
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = appColors.textSecondary
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (productSearchQuery.isNotBlank() || selectedProduct != null) {
                            IconButton(
                                onClick = {
                                    onClearSelection()
                                    onSearchOpenChange(true)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("purchase_clear_product_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "মুছে ফেলুন" else "Clear search",
                                    tint = appColors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenBarcodeScanner,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("purchase_scan_barcode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = if (isBn) "বারকোড স্ক্যান করুন" else "Scan Barcode",
                                tint = appColors.accentMaroon
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = appColors.accentMaroon,
                    unfocusedBorderColor = appColors.cardBorder,
                    focusedContainerColor = appColors.cardSurface,
                    unfocusedContainerColor = appColors.elevatedSurface
                )
            )

            // Embedded Live Search Results Panel
            AnimatedVisibility(visible = isSearchOpen) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = appColors.elevatedSurface,
                    border = BorderStroke(1.dp, appColors.cardBorder),
                    tonalElevation = 2.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(appColors.subtleSurface)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) {
                                    "${filteredProducts.size}টি পণ্য পাওয়া গেছে"
                                } else {
                                    "${filteredProducts.size} catalog match${if (filteredProducts.size == 1) "" else "es"}"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textSecondary
                            )
                            TextButton(
                                onClick = { onSearchOpenChange(false) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = if (isBn) "বন্ধ করুন" else "Hide",
                                    fontSize = 11.sp,
                                    color = appColors.accentMaroon
                                )
                            }
                        }

                        if (filteredProducts.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = if (isBn) "কোনো পণ্য খুঁজে পাওয়া যায়নি" else "No matching product found",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = { onOpenNewProduct(productSearchQuery.trim()) },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (productSearchQuery.isNotBlank()) {
                                            if (isBn) "\"${productSearchQuery.trim()}\" যোগ করুন" else "Create \"${productSearchQuery.trim()}\""
                                        } else {
                                            if (isBn) "নতুন পণ্য তৈরি করুন" else "Create New Product"
                                        },
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                filteredProducts.forEachIndexed { idx, prod ->
                                    val displayName = prod.nameEn.ifBlank { prod.nameBn }
                                    val secondaryName = if (prod.nameEn.isNotBlank() && prod.nameBn.isNotBlank() && prod.nameBn != prod.nameEn) prod.nameBn else ""
                                    val stockColor = when {
                                        prod.lowStockDismissed && prod.currentStock <= prod.lowStockThreshold -> appColors.textSecondary
                                        prod.currentStock <= 0.0 -> appColors.dangerAccent
                                        prod.currentStock <= prod.lowStockThreshold -> appColors.warningAccent
                                        else -> appColors.successGreen
                                    }
                                    val stockLabel = "Stock: ${ProductFormValidator.formatCleanNumber(prod.currentStock).ifEmpty { "0" }} ${prod.unitType}"

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectProduct(prod) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("purchase_search_result_${prod.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = displayName,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = stockColor.copy(alpha = 0.15f)
                                            ) {
                                                Text(
                                                    text = stockLabel,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = stockColor,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }

                                        if (secondaryName.isNotBlank()) {
                                            Text(
                                                text = secondaryName,
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(3.dp))
                                        val mrpText = if (prod.mrp > 0.0) "₹${ProductFormValidator.formatCleanNumber(prod.mrp)}" else "—"
                                        val sellText = if (prod.sellingPrice > 0.0) "₹${ProductFormValidator.formatCleanNumber(prod.sellingPrice)}" else "—"
                                        val costText = if (prod.costPrice > 0.0) "₹${StockTransferEngine.formatUnitPrice(prod.costPrice)}" else "—"
                                        Text(
                                            text = "Cost: $costText  •  MRP: $mrpText  •  Sell: $sellText",
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                    if (idx < filteredProducts.lastIndex) {
                                        HorizontalDivider(color = appColors.divider)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Selected Product Context Strip
            AnimatedVisibility(visible = selectedProduct != null && !isSearchOpen) {
                selectedProduct?.let { prod ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = prod.nameEn.ifBlank { prod.nameBn },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val stockStr = ProductFormValidator.formatCleanNumber(prod.currentStock).ifEmpty { "0" }
                                val oldMrp = if (prod.mrp > 0.0) "₹${ProductFormValidator.formatCleanNumber(prod.mrp)}" else "—"
                                val oldSell = if (prod.sellingPrice > 0.0) "₹${ProductFormValidator.formatCleanNumber(prod.sellingPrice)}" else "—"
                                Text(
                                    text = "Stock: $stockStr ${prod.unitType} • Old MRP: $oldMrp • Old Sell: $oldSell",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary
                                )
                            }
                            TextButton(
                                onClick = { onSearchOpenChange(true) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (isBn) "বদলান" else "Change",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.accentMaroon
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Row 1: Quantity & Purchase Cost
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = itemQtyInput,
                    onValueChange = {
                        onQtyChange(
                            PurchaseBillHelper.sanitizeQuantityInput(
                                raw = it,
                                unitType = selectedProduct?.unitType
                            )
                        )
                    },
                    label = {
                        Text(
                            text = "Qty (${selectedProduct?.unitType ?: "pcs"})",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (unitAllowsDecimals) KeyboardType.Decimal else KeyboardType.Number
                    ),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("purchase_item_qty_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = itemCostInput,
                    onValueChange = { onCostChange(PurchaseBillHelper.sanitizeCostInput(it)) },
                    label = {
                        Text(
                            text = if (isBn) "ক্রয় মূল্য (₹)" else "Cost (₹)",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("purchase_item_cost_input"),
                    shape = RoundedCornerShape(10.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Row 2: New MRP & New Selling Price
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = itemMrpInput,
                    onValueChange = { onMrpChange(PurchaseBillHelper.sanitizeDecimalInput(it)) },
                    label = {
                        Text(
                            text = if (isBn) "নতুন MRP (₹)" else "New MRP (₹)",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = { Text("0.00", fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("purchase_item_mrp_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = itemSellingPriceInput,
                    onValueChange = { onSellingPriceChange(PurchaseBillHelper.sanitizeDecimalInput(it)) },
                    label = {
                        Text(
                            text = if (isBn) "নতুন বিক্রয় দাম (₹)" else "New Selling Price (₹)",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = { Text("0.00", fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("purchase_item_selling_price_input"),
                    shape = RoundedCornerShape(10.dp)
                )
            }

            // Live Profit Margin Badge
            AnimatedVisibility(visible = marginPreview.health != MarginHealth.NEUTRAL) {
                val (bgColor, borderColor, textColor, icon) = when (marginPreview.health) {
                    MarginHealth.HEALTHY -> QuadStyle(
                        appColors.lightGreenTint,
                        appColors.successGreen.copy(alpha = 0.4f),
                        appColors.successGreen,
                        Icons.Default.TrendingUp
                    )
                    MarginHealth.LOW -> QuadStyle(
                        appColors.lightGoldTint,
                        appColors.warningAccent.copy(alpha = 0.4f),
                        appColors.warningAccent,
                        Icons.Default.TrendingUp
                    )
                    MarginHealth.NEGATIVE, MarginHealth.ABOVE_MRP -> QuadStyle(
                        appColors.lightRedTint,
                        appColors.dangerAccent.copy(alpha = 0.4f),
                        appColors.dangerAccent,
                        Icons.Default.Warning
                    )
                    MarginHealth.NEUTRAL -> QuadStyle(
                        appColors.elevatedSurface,
                        appColors.cardBorder,
                        appColors.textSecondary,
                        Icons.Default.TrendingUp
                    )
                }

                val unitLabel = selectedProduct?.unitType ?: "unit"
                val profitFormatted = String.format(Locale.US, "%.2f", marginPreview.profitPerUnit)
                val pctFormatted = String.format(Locale.US, "%.1f", marginPreview.marginPercent)
                val badgeText = when (marginPreview.health) {
                    MarginHealth.ABOVE_MRP -> if (isBn) {
                        "সতর্কতা: বিক্রয় দাম (₹$itemSellingPriceInput) MRP (₹$itemMrpInput)-এর বেশি!"
                    } else {
                        "Selling price exceeds MRP • Profit: ₹$profitFormatted/$unitLabel ($pctFormatted%)"
                    }
                    MarginHealth.NEGATIVE -> if (isBn) {
                        "ক্ষতি: বিক্রয় দাম ক্রয় মূল্যের চেয়ে কম (₹$profitFormatted/$unitLabel)"
                    } else {
                        "Loss: ₹$profitFormatted/$unitLabel ($pctFormatted%)"
                    }
                    MarginHealth.LOW -> if (isBn) {
                        "কম লাভ: +₹$profitFormatted/$unitLabel ($pctFormatted%)"
                    } else {
                        "Low margin: +₹$profitFormatted/$unitLabel ($pctFormatted%)"
                    }
                    MarginHealth.HEALTHY -> if (isBn) {
                        "লাভ: +₹$profitFormatted/$unitLabel ($pctFormatted% মার্জিন)"
                    } else {
                        "Profit: +₹$profitFormatted/$unitLabel ($pctFormatted% margin)"
                    }
                    MarginHealth.NEUTRAL -> ""
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("purchase_margin_badge"),
                    shape = RoundedCornerShape(8.dp),
                    color = bgColor,
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Upgraded Expiry & Batch Detail Card
            ProductExpiryDetailCard(
                expiryDate = expiryInputText,
                onExpiryChange = onExpiryChange,
                isBn = isBn,
                batchNumber = batchNumberInput,
                onBatchNumberChange = onBatchNumberChange,
                showBatchField = true,
                mfgDate = mfgDateInput,
                onMfgDateChange = onMfgDateChange,
                accentColor = appColors.accentMaroon,
                testTags = ExpiryDetailTestTags(
                    expiryField = "purchase_expiry_input",
                    calendarButton = "purchase_expiry_picker_button",
                    clearIcon = "purchase_expiry_clear_icon",
                    clearChip = "purchase_expiry_clear_chip",
                    presetPrefix = "purchase_expiry_chip_",
                    batchField = "purchase_batch_number_input",
                    warningBanner = "purchase_expiry_warning_banner"
                )
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Add / Update Bill Item Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (editingIndex != null) {
                    OutlinedButton(
                        onClick = onCancelEdit,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel", fontSize = 13.sp)
                    }
                }

                Button(
                    onClick = {
                        val prod = selectedProduct
                        if (prod == null) {
                            Toast.makeText(
                                context,
                                if (isBn) "অনুগ্রহ করে একটি পণ্য খুঁজুন বা নির্বাচন করুন" else "Please search and select a product first",
                                Toast.LENGTH_SHORT
                            ).show()
                            onSearchOpenChange(true)
                            return@Button
                        }
                        val qty = PurchaseBillHelper.parseDecimalOrNull(itemQtyInput)
                        if (qty == null || qty <= 0.0) {
                            Toast.makeText(
                                context,
                                if (isBn) "সঠিক পরিমাণ লিখুন (> 0)" else "Enter a valid quantity (> 0)",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@Button
                        }
                        if (!unitAllowsDecimals && kotlin.math.abs(qty - qty.toLong()) > 1e-6) {
                            val unitName = prod.unitType.ifBlank { "this unit" }
                            Toast.makeText(
                                context,
                                if (isBn) "$unitName এর জন্য পূর্ণ সংখ্যা দিন" else "Whole numbers only for $unitName",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@Button
                        }
                        val cost = PurchaseBillHelper.parseDecimalOrNull(itemCostInput) ?: prod.costPrice
                        if (cost < 0.0) {
                            Toast.makeText(context, "Cost cannot be negative", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        val newMrp = PurchaseBillHelper.parseDecimalOrNull(itemMrpInput) ?: prod.mrp
                        val newSell = PurchaseBillHelper.parseDecimalOrNull(itemSellingPriceInput) ?: prod.sellingPrice

                        val normalizedExpiry = ExpiryDetailHelper.normalizeToIso(expiryInputText)
                            ?: expiryInputText.trim()
                        val existingId = editingIndex?.let { idx -> billLines.getOrNull(idx)?.purchaseItem?.id }
                        val lineSubtotal = PurchaseBillHelper.computeLineSubtotal(
                            quantityInput = itemQtyInput,
                            unitCostInput = itemCostInput,
                            fallbackCost = prod.costPrice
                        )
                        val preservedCostInput = itemCostInput.trim().trimEnd('.').ifBlank {
                            PurchaseBillHelper.formatCostNumber(cost)
                        }
                        val line = PurchaseBillLineDraft(
                            purchaseItem = PurchaseItem(
                                id = existingId ?: UUID.randomUUID().toString(),
                                purchaseId = "",
                                productId = prod.id,
                                productName = prod.nameEn.ifBlank { prod.nameBn },
                                quantity = qty,
                                unitCost = cost,
                                subtotal = lineSubtotal,
                                batchNumber = batchNumberInput.trim(),
                                expiryDate = normalizedExpiry
                            ),
                            unitType = prod.unitType,
                            newMrp = newMrp,
                            newSellingPrice = newSell,
                            mfgDate = mfgDateInput.trim(),
                            unitCostInput = preservedCostInput
                        )
                        onAddOrUpdateLine(line)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("purchase_add_item_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (editingIndex != null) Color(0xFF047857) else appColors.primaryButtonBg,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = if (editingIndex != null) Icons.Default.Check else Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            editingIndex != null -> if (isBn) "আইটেম আপডেট করুন" else "Update Bill Item"
                            else -> if (isBn) "বিল তালিকায় যোগ করুন" else "Add Item to Bill List"
                        },
                        fontSize = adaptiveBodySize(14.sp),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Editable Active Bill Items List
            if (billLines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = appColors.divider)
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = if (isBn) "বিলের পণ্য তালিকা (${billLines.size})" else "Bill Items (${billLines.size})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    billLines.forEachIndexed { index, draft ->
                        val item = draft.purchaseItem
                        val isCurrentlyEditing = editingIndex == index
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCurrentlyEditing) appColors.lightGreenTint else appColors.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isCurrentlyEditing) appColors.successGreen else appColors.cardBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.productName,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "₹${PurchaseBillHelper.formatCurrency(item.subtotal)}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.accentMaroon
                                        )
                                    }

                                    val qtyLabel = PurchaseBillHelper.formatQtyInput(item.quantity, draft.unitType).ifEmpty { "0" }
                                    val costLabel = StockTransferEngine.formatUnitPrice(item.unitCost)
                                    val mrpLabel = if (draft.newMrp > 0.0) "MRP ₹${PurchaseBillHelper.formatInputNumber(draft.newMrp)}" else null
                                    val sellLabel = if (draft.newSellingPrice > 0.0) "Sell ₹${PurchaseBillHelper.formatInputNumber(draft.newSellingPrice)}" else null
                                    val metaParts = listOfNotNull(
                                        "$qtyLabel ${draft.unitType} × ₹$costLabel",
                                        mrpLabel,
                                        sellLabel,
                                        item.batchNumber.takeIf { it.isNotBlank() }?.let { "Batch $it" },
                                        item.expiryDate.takeIf { it.isNotBlank() }?.let { "Exp $it" }
                                    )
                                    Text(
                                        text = metaParts.joinToString(" • "),
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                }

                                IconButton(
                                    onClick = { onEditLine(index) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("purchase_edit_line_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = if (isBn) "সম্পাদনা করুন" else "Edit item",
                                        tint = appColors.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onRemoveLine(index) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("purchase_remove_line_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = if (isBn) "মুছে ফেলুন" else "Remove item",
                                        tint = appColors.dangerAccent,
                                        modifier = Modifier.size(18.dp)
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

private data class QuadStyle(
    val bg: Color,
    val border: Color,
    val text: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)
