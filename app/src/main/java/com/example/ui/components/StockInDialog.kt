package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.ExpiryDetailHelper
import java.util.*

@Composable
fun StockInDialog(
    product: Product,
    presetQty: Double = 1.0,
    suppliersList: List<String> = listOf("Anath Ghosh", "Dabur wholesale", "GOLAM MOSTAFA"),
    onConfirmStockIn: (updatedProduct: Product, purchase: Purchase?, purchaseItem: PurchaseItem?, batch: ProductBatch?) -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var addQtyInput by remember {
        mutableStateOf(
            if (presetQty > 0) com.example.util.PurchaseBillHelper.formatQtyInput(presetQty, product.unitType).ifEmpty { "1" }
            else ""
        )
    }
    var costPriceInput by remember {
        mutableStateOf(
            if (product.costPrice > 0) com.example.util.PurchaseBillHelper.formatCostNumber(product.costPrice)
            else "20"
        )
    }
    var sellingPriceInput by remember {
        mutableStateOf(
            if (product.sellingPrice > 0) com.example.util.PurchaseBillHelper.formatInputNumber(product.sellingPrice)
            else "22"
        )
    }
    var expiryDateInput by remember {
        mutableStateOf(ExpiryDetailHelper.normalizeToIso(product.expiryDate) ?: "")
    }
    var batchNumberInput by remember { mutableStateOf("") }
    var mfgDateInput by remember { mutableStateOf("") }
    var selectedSupplier by remember { mutableStateOf<String?>(null) }

    var errorMessage by remember { mutableStateOf<String?>(null) }

    val tabletWidth = isTabletWidth()

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(
                        if (tabletWidth) Modifier.heightIn(max = 740.dp)
                        else Modifier.fillMaxHeight(0.92f)
                    )
                    .clip(RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background
            ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Stock-IN / Restock: ${product.nameEn.ifBlank { product.nameBn }}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = appColors.navyPrimary
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Add Stock Quantity Input Box
                    OutlinedTextField(
                        value = addQtyInput,
                        onValueChange = {
                            addQtyInput = com.example.util.PurchaseBillHelper.sanitizeQuantityInput(
                                raw = it,
                                unitType = product.unitType
                            )
                        },
                        placeholder = { Text("Add Stock Quantity (${product.unitType})", fontSize = 13.sp, color = appColors.textMuted) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (com.example.util.PurchaseBillHelper.allowsDecimalQuantity(product.unitType)) {
                                KeyboardType.Decimal
                            } else {
                                KeyboardType.Number
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = appColors.cardSurface,
                            unfocusedContainerColor = appColors.cardSurface,
                            focusedBorderColor = appColors.primaryButtonBg,
                            unfocusedBorderColor = appColors.cardBorder
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        singleLine = true
                    )

                    // Row: New Cost & New Selling
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = costPriceInput,
                            onValueChange = {
                                costPriceInput = com.example.util.PurchaseBillHelper.sanitizeCostInput(it)
                            },
                            label = { Text("New Cost (₹)", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface,
                                focusedBorderColor = appColors.primaryButtonBg,
                                unfocusedBorderColor = appColors.cardBorder
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = sellingPriceInput,
                            onValueChange = {
                                sellingPriceInput = com.example.util.PurchaseBillHelper.sanitizeDecimalInput(it)
                            },
                            label = { Text("New Selling (₹)", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.cardSurface,
                                unfocusedContainerColor = appColors.cardSurface,
                                focusedBorderColor = appColors.primaryButtonBg,
                                unfocusedBorderColor = appColors.cardBorder
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }

                    // Upgraded Expiry & Batch Detail Card
                    ProductExpiryDetailCard(
                        expiryDate = expiryDateInput,
                        onExpiryChange = { expiryDateInput = it },
                        isBn = isBn,
                        batchNumber = batchNumberInput,
                        onBatchNumberChange = { batchNumberInput = it },
                        showBatchField = true,
                        mfgDate = mfgDateInput,
                        onMfgDateChange = { mfgDateInput = it },
                        accentColor = appColors.primaryButtonBg,
                        testTags = ExpiryDetailTestTags(
                            expiryField = "stockin_expiry_input",
                            calendarButton = "stockin_expiry_calendar_button",
                            clearIcon = "stockin_expiry_clear_icon",
                            clearChip = "stockin_expiry_clear_button",
                            presetPrefix = "stockin_expiry_preset_",
                            batchField = "stockin_batch_input",
                            warningBanner = "stockin_expiry_warning_banner"
                        )
                    )

                    // Select Supplier Pills
                    Text("Select Supplier (Optional):", fontSize = 12.sp, color = appColors.textSecondary)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        suppliersList.forEach { supp ->
                            val isSel = selectedSupplier == supp
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSel) appColors.bottomBarSelectedPill else appColors.cardSurface,
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (isSel) appColors.primaryButtonBg else appColors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedSupplier = if (isSel) null else supp
                                    }
                            ) {
                                Text(
                                    text = supp,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = appColors.navyPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }

                    if (errorMessage != null) {
                        Text(errorMessage!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Footer Buttons
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismissRequest,
                            modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier
                        ) {
                            Text("Cancel", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold, color = appColors.navyPrimary)
                        }

                        Button(
                            onClick = {
                                val addedQty = com.example.util.PurchaseBillHelper.parseDecimalOrNull(addQtyInput) ?: 0.0
                                if (addedQty <= 0) {
                                    errorMessage = "Please enter a valid stock quantity > 0"
                                    return@Button
                                }

                                val parsedCost = com.example.util.PurchaseBillHelper.parseDecimalOrNull(costPriceInput) ?: product.costPrice
                                val parsedSelling = com.example.util.PurchaseBillHelper.parseDecimalOrNull(sellingPriceInput) ?: product.sellingPrice

                                val normalizedExpiry = ExpiryDetailHelper.normalizeToIso(expiryDateInput)
                                    ?: expiryDateInput.trim()

                                val updatedProd = product.copy(
                                    currentStock = product.currentStock + addedQty,
                                    costPrice = if (parsedCost > 0) parsedCost else product.costPrice,
                                    sellingPrice = if (parsedSelling > 0) parsedSelling else product.sellingPrice,
                                    expiryDate = normalizedExpiry.ifBlank { product.expiryDate }
                                )

                                val roundedSubtotal = com.example.util.PurchaseBillHelper.computeLineSubtotal(
                                    quantityInput = addQtyInput,
                                    unitCostInput = costPriceInput,
                                    fallbackCost = product.costPrice
                                )

                                val pId = UUID.randomUUID().toString()
                                val purchase = Purchase(
                                    id = pId,
                                    datetime = System.currentTimeMillis(),
                                    supplierName = selectedSupplier ?: "Direct Restock",
                                    totalAmount = roundedSubtotal,
                                    amountPaid = roundedSubtotal,
                                    paymentMode = "CASH",
                                    notes = "Restock: ${product.nameEn}"
                                )
                                val purchaseItem = PurchaseItem(
                                    id = UUID.randomUUID().toString(),
                                    purchaseId = pId,
                                    productId = product.id,
                                    productName = product.nameEn,
                                    quantity = addedQty,
                                    unitCost = parsedCost,
                                    subtotal = roundedSubtotal,
                                    batchNumber = batchNumberInput.trim(),
                                    expiryDate = normalizedExpiry
                                )

                                val batch = if (batchNumberInput.isNotBlank() || normalizedExpiry.isNotBlank() || mfgDateInput.isNotBlank()) {
                                    ProductBatch(
                                        id = UUID.randomUUID().toString(),
                                        productId = product.id,
                                        batchNumber = batchNumberInput.trim().ifBlank { "BATCH-${System.currentTimeMillis().toString().takeLast(6)}" },
                                        expiryDate = normalizedExpiry,
                                        costPrice = parsedCost,
                                        sellingPrice = parsedSelling,
                                        quantity = addedQty,
                                        mfgDate = mfgDateInput.trim()
                                    )
                                } else null

                                onConfirmStockIn(updatedProd, purchase, purchaseItem, batch)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (appColors.isDark) Color(0xFF881B38) else appColors.accentMaroon,
                                contentColor = Color.White
                            ),
                            modifier = if (tabletWidth) Modifier.heightIn(min = 48.dp) else Modifier,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            Text("Confirm Restock", fontSize = adaptiveBodySize(14.sp), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            }
        }
    }
}
