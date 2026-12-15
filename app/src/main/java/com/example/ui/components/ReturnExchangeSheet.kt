package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AssignmentReturn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Customer
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillDiscountCalculator
import com.example.util.PosCartLogic
import com.example.util.ReturnExchangeCalculator
import java.util.UUID
import kotlin.math.abs

private data class ReplacementCartLine(
    val product: Product,
    val unitType: String,
    val unitPrice: Double,
    val quantity: Double
) {
    val lineKey: String
        get() = replacementLineKey(product.id, unitType)

    val subtotal: Double
        get() = ReturnExchangeCalculator.round2(unitPrice * quantity)
}

private data class QtyEditTarget(
    val isReplacement: Boolean,
    val key: String,
    val title: String,
    val unitType: String,
    val maxAllowed: Double?
)

private fun replacementLineKey(productId: String, unitType: String): String =
    "${productId.trim()}|${unitType.trim().lowercase()}"

private fun nextReplacementStepUp(currentQty: Double, unitType: String): Double {
    return if (PosCartLogic.isGramOrMlUnit(unitType)) {
        PosCartLogic.nextIncrementQty(currentQty, unitType)
    } else {
        val step = ReturnExchangeCalculator.stepForUnit(unitType)
        ReturnExchangeCalculator.roundQty(currentQty + step)
    }
}

private fun nextReplacementStepDown(currentQty: Double, unitType: String): Double {
    return if (PosCartLogic.isGramOrMlUnit(unitType)) {
        PosCartLogic.nextDecrementQty(currentQty, unitType)
    } else {
        val step = ReturnExchangeCalculator.stepForUnit(unitType)
        val next = ReturnExchangeCalculator.roundQty(currentQty - step)
        if (next <= 0.0005) 0.0 else next
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReturnItemsSelectionDialog(
    sale: Sale,
    saleItems: List<SaleItem>,
    products: List<Product> = emptyList(),
    saleReturns: List<SaleReturn> = emptyList(),
    allReturnItems: List<ReturnItem> = emptyList(),
    linkedCustomer: Customer? = null,
    staffId: String = "",
    staffName: String = "",
    onDismissRequest: () -> Unit,
    onConfirmReturn: (SaleReturn, List<ReturnItem>) -> Unit
) {
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors

    var isReturnOnly by remember { mutableStateOf(true) }
    val returnQuantities = remember(sale.id) { mutableStateMapOf<String, Double>() }
    val replacementLines = remember(sale.id) { mutableStateMapOf<String, ReplacementCartLine>() }
    val selectedCatalogUnits = remember(sale.id) { mutableStateMapOf<String, String>() }
    var replacementSearch by remember { mutableStateOf("") }
    var showReplacementPicker by remember { mutableStateOf(false) }

    val hasRegisteredCustomer = sale.customerId.isNotBlank()
    val defaultSettlementMode = remember(sale.id, sale.paymentMode, hasRegisteredCustomer) {
        when {
            hasRegisteredCustomer && sale.paymentMode.equals("CREDIT", ignoreCase = true) -> ReturnExchangeCalculator.MODE_KHATA
            sale.paymentMode.equals("UPI", ignoreCase = true) -> ReturnExchangeCalculator.MODE_UPI
            else -> ReturnExchangeCalculator.MODE_CASH
        }
    }
    var settlementMode by remember(sale.id) { mutableStateOf(defaultSettlementMode) }
    var noteText by remember(sale.id) { mutableStateOf("") }
    var qtyEditTarget by remember { mutableStateOf<QtyEditTarget?>(null) }
    var qtyEditInput by remember { mutableStateOf("") }

    val remainingByItemId = remember(sale.id, saleItems, saleReturns, allReturnItems) {
        ReturnExchangeCalculator.computeRemainingQuantitiesForSale(
            saleId = sale.id,
            saleItems = saleItems,
            allReturns = saleReturns,
            allReturnItems = allReturnItems
        )
    }

    val itemDiscountShares = remember(sale, saleItems) {
        BillDiscountCalculator.resolveItemDiscountShares(sale, saleItems)
    }

    val totalReturnValue = ReturnExchangeCalculator.round2(
        saleItems.sumOf { item ->
            val maxRem = remainingByItemId[item.id] ?: item.quantity
            val qty = (returnQuantities[item.id] ?: 0.0).coerceIn(0.0, maxRem)
            val share = itemDiscountShares[item.id] ?: 0.0
            BillDiscountCalculator.calculateReturnRefundForItem(item, qty, share)
        }
    )

    val totalReplacementValue = if (isReturnOnly) {
        0.0
    } else {
        ReturnExchangeCalculator.round2(replacementLines.values.sumOf { it.subtotal })
    }

    val settlement = remember(totalReturnValue, totalReplacementValue) {
        ReturnExchangeCalculator.calculateSettlement(totalReturnValue, totalReplacementValue)
    }

    val anyRemainingAvailable = remember(remainingByItemId) {
        remainingByItemId.values.any { it > 0.0005 }
    }

    val filteredCatalog = remember(products, replacementSearch) {
        val q = replacementSearch.trim()
        val list = if (q.isBlank()) {
            products.take(25)
        } else {
            products.filter { prod ->
                prod.nameEn.contains(q, ignoreCase = true) ||
                    prod.nameBn.contains(q, ignoreCase = true) ||
                    prod.barcode.contains(q, ignoreCase = true) ||
                    prod.category.contains(q, ignoreCase = true)
            }.take(30)
        }
        list
    }

    val hasSelectedReturnItems = totalReturnValue > 0.005
    val canSubmit = hasSelectedReturnItems && (isReturnOnly || replacementLines.isNotEmpty())

    // Direct numeric quantity editor for decimal/gram/pack return or replacement quantities
    if (qtyEditTarget != null) {
        val target = qtyEditTarget!!
        AlertDialog(
            onDismissRequest = { qtyEditTarget = null },
            title = { Text(target.title, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!target.isReplacement && target.maxAllowed != null) {
                        Text(
                            text = if (isBn) {
                                "সর্বোচ্চ ফেরতযোগ্য: ${ReturnExchangeCalculator.formatQuantity(target.maxAllowed, target.unitType)}"
                            } else {
                                "Max returnable: ${ReturnExchangeCalculator.formatQuantity(target.maxAllowed, target.unitType)}"
                            },
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                    } else if (target.isReplacement) {
                        Text(
                            text = if (isBn) {
                                "ইউনিট: ${target.unitType}"
                            } else {
                                "Unit: ${target.unitType}"
                            },
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                    }
                    OutlinedTextField(
                        value = qtyEditInput,
                        onValueChange = { raw ->
                            if (raw.isEmpty() || raw.matches(Regex("^\\d*\\.?\\d{0,3}$"))) {
                                qtyEditInput = raw
                            }
                        },
                        label = {
                            Text(
                                if (target.isReplacement) {
                                    if (isBn) "প্রতিস্থাপন পরিমাণ (${target.unitType})" else "Replacement Qty (${target.unitType})"
                                } else {
                                    if (isBn) "ফেরত পরিমাণ (${target.unitType})" else "Return Qty (${target.unitType})"
                                }
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = qtyEditInput.toDoubleOrNull() ?: 0.0
                        if (target.isReplacement) {
                            if (parsed <= 0.0005) {
                                replacementLines.remove(target.key)
                            } else {
                                replacementLines[target.key]?.let { existing ->
                                    val normalized = if (PosCartLogic.isWeightOrVolumeUnit(existing.unitType)) {
                                        ReturnExchangeCalculator.roundQty(parsed)
                                    } else {
                                        PosCartLogic.normalizeQuantityForUnit(parsed, existing.unitType)
                                    }
                                    replacementLines[target.key] = existing.copy(quantity = normalized)
                                }
                            }
                        } else {
                            val maxVal = target.maxAllowed ?: Double.MAX_VALUE
                            returnQuantities[target.key] = ReturnExchangeCalculator.roundQty(parsed.coerceIn(0.0, maxVal))
                        }
                        qtyEditTarget = null
                    }
                ) {
                    Text(if (isBn) "প্রয়োগ" else "Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { qtyEditTarget = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .heightIn(max = if (tabletWidth) 780.dp else 740.dp)
                    .padding(vertical = 12.dp)
                    .testTag("return_items_selection_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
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
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isReturnOnly) appColors.lightRedTint else appColors.bottomBarSelectedPill,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isReturnOnly) Icons.Default.AssignmentReturn else Icons.Default.SwapHoriz,
                                        contentDescription = null,
                                        tint = if (isReturnOnly) appColors.dangerAccent else appColors.navyPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBn) "ফেরত ও প্রতিস্থাপন" else "Return & Replacement",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = "Bill ${BengaliReceiptTranslator.formatBillNumber(sale.id)} • ${sale.customerName.ifBlank { "Walk-in Customer" }}",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(onClick = onDismissRequest) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = appColors.textSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Mode Toggle Pills: Return Only vs Replace / Exchange
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isReturnOnly) Color(0xFFDC2626) else appColors.cardSurface,
                            border = BorderStroke(1.dp, if (isReturnOnly) Color(0xFFDC2626) else appColors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clickable { isReturnOnly = true }
                                .testTag("mode_return_only_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = null,
                                    tint = if (isReturnOnly) Color.White else appColors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "শুধুমাত্র ফেরত" else "Return Only",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (isReturnOnly) Color.White else appColors.textPrimary
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (!isReturnOnly) appColors.primaryButtonBg else appColors.cardSurface,
                            border = BorderStroke(1.dp, if (!isReturnOnly) appColors.primaryButtonBg else appColors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clickable {
                                    isReturnOnly = false
                                    showReplacementPicker = true
                                }
                                .testTag("mode_replace_exchange_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = null,
                                    tint = if (!isReturnOnly) Color.White else appColors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "বদল / প্রতিস্থাপন" else "Replace / Exchange",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (!isReturnOnly) Color.White else appColors.textPrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Scrollable Body: Step 1 (Return Items), Step 2 (Replacement Picker), Step 3 (Settlement & Note)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Step 1 Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "১. ফেরত আইটেম নির্বাচন করুন:" else "1. Select Items to Return:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = appColors.navyPrimary
                            )
                            if (anyRemainingAvailable) {
                                Text(
                                    text = if (isBn) "বাকি সব ফেরত" else "Return All Remaining",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = appColors.infoAccent,
                                    modifier = Modifier
                                        .clickable {
                                            saleItems.forEach { item ->
                                                val rem = remainingByItemId[item.id] ?: 0.0
                                                if (rem > 0.0005) {
                                                    returnQuantities[item.id] = rem
                                                }
                                            }
                                        }
                                        .testTag("return_all_remaining_button")
                                )
                            }
                        }

                        if (!anyRemainingAvailable) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.lightRedTint,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (isBn) {
                                        "এই বিলের সমস্ত আইটেম ইতিমধ্যে ফেরত দেওয়া হয়েছে।"
                                    } else {
                                        "All items on this bill have already been returned."
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.dangerAccent,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        // Step 1 Items
                        saleItems.forEach { item ->
                            val maxRem = remainingByItemId[item.id] ?: 0.0
                            val alreadyRet = ReturnExchangeCalculator.roundQty((item.quantity - maxRem).coerceAtLeast(0.0))
                            val currentQty = (returnQuantities[item.id] ?: 0.0).coerceIn(0.0, maxRem)
                            val itemShare = itemDiscountShares[item.id] ?: 0.0
                            val netUnitRate = BillDiscountCalculator.effectiveNetUnitPrice(item, itemShare)
                            val step = ReturnExchangeCalculator.stepForUnit(item.unitType)
                            val isDisabled = maxRem <= 0.0005
                            val displayName = if (isBn) item.productNameBn.ifBlank { item.productNameEn } else item.productNameEn.ifBlank { item.productNameBn }

                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (currentQty > 0.0005) appColors.lightRedTint.copy(alpha = 0.4f) else appColors.elevatedSurface
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (currentQty > 0.0005) appColors.dangerAccent.copy(alpha = 0.5f) else appColors.cardBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(displayName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = appColors.textPrimary)
                                            Text(
                                                text = buildString {
                                                    append("Sold: ${ReturnExchangeCalculator.formatQuantity(item.quantity, item.unitType)} @ ₹${"%.2f".format(item.unitPrice)}")
                                                    if (itemShare > 0.005) {
                                                        append(" (Net ₹${"%.2f".format(netUnitRate)})")
                                                    }
                                                },
                                                fontSize = 11.sp,
                                                color = appColors.textSecondary
                                            )
                                            if (alreadyRet > 0.0005) {
                                                Text(
                                                    text = if (isDisabled) {
                                                        if (isBn) "সম্পূর্ণ ফেরত হয়েছে" else "Fully returned"
                                                    } else {
                                                        if (isBn) {
                                                            "আগে ফেরত: ${ReturnExchangeCalculator.formatQuantity(alreadyRet)} • বাকি: ${ReturnExchangeCalculator.formatQuantity(maxRem, item.unitType)}"
                                                        } else {
                                                            "Returned: ${ReturnExchangeCalculator.formatQuantity(alreadyRet)} • Remaining: ${ReturnExchangeCalculator.formatQuantity(maxRem, item.unitType)}"
                                                        }
                                                    },
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isDisabled) appColors.dangerAccent else appColors.accentGold
                                                )
                                            }
                                        }

                                        if (!isDisabled) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (currentQty > 0.0005) appColors.bottomBarSelectedPill else appColors.cardSurface,
                                                border = BorderStroke(1.dp, if (currentQty > 0.0005) appColors.primaryButtonBg else appColors.cardBorder),
                                                modifier = Modifier.clickable {
                                                    returnQuantities[item.id] = if (currentQty > 0.0005) 0.0 else minOf(1.0, maxRem)
                                                }
                                            ) {
                                                Text(
                                                    text = if (currentQty > 0.0005) (if (isBn) "নির্বাচিত" else "Selected") else (if (isBn) "নির্বাচন" else "Select"),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (currentQty > 0.0005) appColors.navyPrimary else appColors.textPrimary,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (!isDisabled) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = appColors.cardSurface,
                                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clickable {
                                                            if (currentQty > 0.0) {
                                                                returnQuantities[item.id] = ReturnExchangeCalculator.roundQty((currentQty - step).coerceAtLeast(0.0))
                                                            }
                                                        }
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(Icons.Default.Remove, contentDescription = "Decrease", modifier = Modifier.size(15.dp))
                                                    }
                                                }

                                                Spacer(modifier = Modifier.width(8.dp))

                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = appColors.cardSurface,
                                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                                    modifier = Modifier.clickable {
                                                        qtyEditInput = if (currentQty > 0.0) ReturnExchangeCalculator.formatQuantity(currentQty) else ""
                                                        qtyEditTarget = QtyEditTarget(
                                                            isReplacement = false,
                                                            key = item.id,
                                                            title = displayName,
                                                            unitType = item.unitType,
                                                            maxAllowed = maxRem
                                                        )
                                                    }
                                                ) {
                                                    Text(
                                                        text = ReturnExchangeCalculator.formatQuantity(currentQty, item.unitType),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }

                                                Spacer(modifier = Modifier.width(8.dp))

                                                Surface(
                                                    shape = CircleShape,
                                                    color = appColors.cardSurface,
                                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clickable {
                                                            if (currentQty < maxRem) {
                                                                returnQuantities[item.id] = ReturnExchangeCalculator.roundQty((currentQty + step).coerceAtMost(maxRem))
                                                            }
                                                        }
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(Icons.Default.Add, contentDescription = "Increase", modifier = Modifier.size(15.dp))
                                                    }
                                                }
                                            }

                                            val lineRefund = BillDiscountCalculator.calculateReturnRefundForItem(
                                                item = item,
                                                returnQty = currentQty,
                                                itemDiscountShare = itemShare
                                            )
                                            Text(
                                                text = "₹${"%.2f".format(lineRefund)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = if (lineRefund > 0.0) appColors.dangerAccent else appColors.textSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Step 2: Replacement Product Picker (Replace / Exchange mode only)
                        if (!isReturnOnly) {
                            HorizontalDivider(color = appColors.divider)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "২. প্রতিস্থাপন পণ্য নির্বাচন করুন:" else "2. Pick Replacement Product(s):",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = appColors.navyPrimary
                                )
                                Text(
                                    text = if (showReplacementPicker) {
                                        if (isBn) "তালিকা লুকান" else "Hide Catalog"
                                    } else {
                                        if (isBn) "+ পণ্য যোগ করুন" else "+ Browse Catalog"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = appColors.infoAccent,
                                    modifier = Modifier
                                        .clickable { showReplacementPicker = !showReplacementPicker }
                                        .testTag("toggle_replacement_catalog_button")
                                )
                            }

                            // Selected Replacement Lines
                            if (replacementLines.isEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.lightGoldTint,
                                    border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "প্রতিস্থাপন সম্পূর্ণ করতে নিচের তালিকা থেকে অন্তত একটি পণ্য যোগ করুন।"
                                        } else {
                                            "Select at least one replacement product below to calculate the exchange difference."
                                        },
                                        fontSize = 11.5.sp,
                                        color = appColors.textPrimary,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            } else {
                                replacementLines.values.toList().forEach { line ->
                                    val key = line.lineKey
                                    val pName = if (isBn) line.product.nameBn.ifBlank { line.product.nameEn } else line.product.nameEn.ifBlank { line.product.nameBn }
                                    val selectableUnits = PosCartLogic.getSelectableUnits(line.product)
                                    val baseUnit = line.product.unitType.ifBlank { "piece" }
                                    val neededBase = ReturnExchangeCalculator.roundQty(
                                        line.quantity * PosCartLogic.toBaseMultiplier(line.product, line.unitType)
                                    )
                                    val exceedsStock = neededBase > line.product.currentStock + 0.0005
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = appColors.bottomBarSelectedPill.copy(alpha = 0.45f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (exceedsStock) appColors.warningAccent.copy(alpha = 0.7f) else appColors.primaryButtonBg.copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(pName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = appColors.textPrimary)
                                                    Text(
                                                        text = "₹${"%.2f".format(line.unitPrice)} / ${line.unitType} • Stock: ${ReturnExchangeCalculator.formatQuantity(line.product.currentStock, baseUnit)}",
                                                        fontSize = 11.sp,
                                                        color = if (exceedsStock) appColors.dangerAccent else appColors.textSecondary
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = appColors.cardSurface,
                                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .clickable {
                                                                val next = nextReplacementStepDown(line.quantity, line.unitType)
                                                                if (next <= 0.0005) replacementLines.remove(key)
                                                                else replacementLines[key] = line.copy(quantity = next)
                                                            }
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(Icons.Default.Remove, contentDescription = "Less", modifier = Modifier.size(14.dp))
                                                        }
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = appColors.cardSurface,
                                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                                        modifier = Modifier
                                                            .padding(horizontal = 6.dp)
                                                            .clickable {
                                                                qtyEditInput = ReturnExchangeCalculator.formatQuantity(line.quantity)
                                                                qtyEditTarget = QtyEditTarget(
                                                                    isReplacement = true,
                                                                    key = key,
                                                                    title = pName,
                                                                    unitType = line.unitType,
                                                                    maxAllowed = null
                                                                )
                                                            }
                                                    ) {
                                                        Text(
                                                            text = ReturnExchangeCalculator.formatQuantity(line.quantity, line.unitType),
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 11.5.sp,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = appColors.cardSurface,
                                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .clickable {
                                                                replacementLines[key] = line.copy(
                                                                    quantity = nextReplacementStepUp(line.quantity, line.unitType)
                                                                )
                                                            }
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(Icons.Default.Add, contentDescription = "More", modifier = Modifier.size(14.dp))
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "₹${"%.2f".format(line.subtotal)}",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = appColors.navyPrimary
                                                    )
                                                    IconButton(
                                                        onClick = { replacementLines.remove(key) },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = appColors.dangerAccent, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }

                                            if (selectableUnits.size > 1) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    selectableUnits.forEach { unitOpt ->
                                                        val isUnitSelected = unitOpt.equals(line.unitType, ignoreCase = true)
                                                        val unitPrice = PosCartLogic.resolveRetailUnitPrice(line.product, unitOpt)
                                                        FilterChip(
                                                            selected = isUnitSelected,
                                                            onClick = {
                                                                if (!isUnitSelected) {
                                                                    val newKey = replacementLineKey(line.product.id, unitOpt)
                                                                    val convertedQty = if (PosCartLogic.isGramOrMlUnit(unitOpt)) {
                                                                        100.0
                                                                    } else {
                                                                        PosCartLogic.normalizeQuantityForUnit(line.quantity, unitOpt)
                                                                    }
                                                                    replacementLines.remove(key)
                                                                    val existingTarget = replacementLines[newKey]
                                                                    if (existingTarget != null) {
                                                                        replacementLines[newKey] = existingTarget.copy(
                                                                            quantity = ReturnExchangeCalculator.roundQty(existingTarget.quantity + convertedQty)
                                                                        )
                                                                    } else {
                                                                        replacementLines[newKey] = ReplacementCartLine(
                                                                            product = line.product,
                                                                            unitType = unitOpt,
                                                                            unitPrice = unitPrice,
                                                                            quantity = convertedQty
                                                                        )
                                                                    }
                                                                }
                                                            },
                                                            label = {
                                                                Text(
                                                                    text = "$unitOpt (₹${"%.0f".format(unitPrice)})",
                                                                    fontSize = 10.5.sp,
                                                                    fontWeight = FontWeight.SemiBold
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                            }

                                            if (exceedsStock) {
                                                Text(
                                                    text = if (isBn) {
                                                        "সতর্কতা: পর্যাপ্ত স্টক নেই (প্রয়োজন ${ReturnExchangeCalculator.formatQuantity(neededBase, baseUnit)})"
                                                    } else {
                                                        "Low stock notice: needs ${ReturnExchangeCalculator.formatQuantity(neededBase, baseUnit)}, available ${ReturnExchangeCalculator.formatQuantity(line.product.currentStock, baseUnit)}"
                                                    },
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = appColors.warningAccent
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Catalog Search Picker
                            if (showReplacementPicker) {
                                OutlinedTextField(
                                    value = replacementSearch,
                                    onValueChange = { replacementSearch = it },
                                    placeholder = {
                                        Text(
                                            if (isBn) "পণ্যের নাম বা বারকোড খুঁজুন..." else "Search product name or barcode...",
                                            fontSize = 12.sp
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = appColors.elevatedSurface,
                                        unfocusedContainerColor = appColors.elevatedSurface
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("replacement_product_search_input")
                                )

                                if (filteredCatalog.isEmpty()) {
                                    Text(
                                        text = if (isBn) "কোনো পণ্য পাওয়া যায়নি" else "No matching products found in inventory.",
                                        fontSize = 11.5.sp,
                                        color = appColors.textSecondary,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        filteredCatalog.take(12).forEach { prod ->
                                            val pName = if (isBn) prod.nameBn.ifBlank { prod.nameEn } else prod.nameEn.ifBlank { prod.nameBn }
                                            val selectableUnits = PosCartLogic.getSelectableUnits(prod)
                                            val fallbackUnit = PosCartLogic.resolveQuickAddUnit(prod)
                                                .takeIf { u -> selectableUnits.any { it.equals(u, ignoreCase = true) } }
                                                ?: selectableUnits.firstOrNull()
                                                ?: prod.unitType.ifBlank { "piece" }
                                            val chosenUnit = selectedCatalogUnits[prod.id] ?: fallbackUnit
                                            val resolvedPrice = PosCartLogic.resolveRetailUnitPrice(prod, chosenUnit)
                                            val chosenKey = replacementLineKey(prod.id, chosenUnit)
                                            val alreadyAdded = replacementLines[chosenKey]
                                            val baseUnit = prod.unitType.ifBlank { "piece" }

                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = appColors.cardSurface,
                                                border = BorderStroke(1.dp, appColors.cardBorder),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        val prev = replacementLines[chosenKey]?.quantity ?: 0.0
                                                        val nextQty = nextReplacementStepUp(prev, chosenUnit)
                                                        replacementLines[chosenKey] = ReplacementCartLine(
                                                            product = prod,
                                                            unitType = chosenUnit,
                                                            unitPrice = resolvedPrice,
                                                            quantity = nextQty
                                                        )
                                                    }
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(pName, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(
                                                                text = "₹${"%.2f".format(resolvedPrice)} / $chosenUnit • Stock: ${ReturnExchangeCalculator.formatQuantity(prod.currentStock, baseUnit)}",
                                                                fontSize = 10.5.sp,
                                                                color = if (prod.currentStock <= 0.0) appColors.dangerAccent else appColors.textSecondary
                                                            )
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = if (alreadyAdded != null) appColors.lightGreenTint else appColors.bottomBarSelectedPill
                                                        ) {
                                                            Text(
                                                                text = if (alreadyAdded != null) "+ ${ReturnExchangeCalculator.formatQuantity(alreadyAdded.quantity, alreadyAdded.unitType)}" else (if (isBn) "+ যোগ" else "+ Add"),
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (alreadyAdded != null) appColors.successGreen else appColors.navyPrimary,
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                            )
                                                        }
                                                    }

                                                    if (selectableUnits.size > 1) {
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            selectableUnits.forEach { unitOpt ->
                                                                val isSelected = unitOpt.equals(chosenUnit, ignoreCase = true)
                                                                val unitPrice = PosCartLogic.resolveRetailUnitPrice(prod, unitOpt)
                                                                FilterChip(
                                                                    selected = isSelected,
                                                                    onClick = { selectedCatalogUnits[prod.id] = unitOpt },
                                                                    label = {
                                                                        Text(
                                                                            text = "$unitOpt ₹${"%.0f".format(unitPrice)}",
                                                                            fontSize = 10.5.sp
                                                                        )
                                                                    }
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
                        }

                        // Step 3: Settlement Mode & Note
                        HorizontalDivider(color = appColors.divider)

                        val showSettlementModeSelector = isReturnOnly || !settlement.isEvenExchange
                        if (showSettlementModeSelector) {
                            Text(
                                text = when {
                                    isReturnOnly || settlement.isRefundToCustomer ->
                                        if (isBn) "ফেরত পরিশোধের মাধ্যম:" else "Refund Settlement Mode:"
                                    else ->
                                        if (isBn) "অতিরিক্ত আদায়ের মাধ্যম:" else "Collect Difference Via:"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = appColors.navyPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val modes = buildList {
                                    add(ReturnExchangeCalculator.MODE_CASH to (if (isBn) "নগদ (Cash)" else "Cash"))
                                    add(ReturnExchangeCalculator.MODE_UPI to "UPI")
                                    if (hasRegisteredCustomer) {
                                        add(ReturnExchangeCalculator.MODE_KHATA to (if (isBn) "খাতা (Khata)" else "Khata"))
                                    }
                                }
                                modes.forEach { (modeKey, modeLabel) ->
                                    val selected = settlementMode.equals(modeKey, ignoreCase = true)
                                    FilterChip(
                                        selected = selected,
                                        onClick = { settlementMode = modeKey },
                                        label = { Text(modeLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settlement_mode_${modeKey.lowercase()}")
                                    )
                                }
                            }

                            if (hasRegisteredCustomer && settlementMode == ReturnExchangeCalculator.MODE_KHATA && linkedCustomer != null && !settlement.isEvenExchange) {
                                val previewDelta = if (settlement.isCollectFromCustomer) settlement.netDelta else -abs(settlement.netDelta)
                                val nextBal = ReturnExchangeCalculator.round2(linkedCustomer.balance + previewDelta)
                                Text(
                                    text = if (isBn) {
                                        "খাতা ব্যালেন্স পরিবর্তন: ₹${"%.2f".format(linkedCustomer.balance)} → ₹${"%.2f".format(nextBal)}"
                                    } else {
                                        "Khata Balance Preview: ₹${"%.2f".format(linkedCustomer.balance)} → ₹${"%.2f".format(nextBal)}"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.accentGold
                                )
                            }
                        }

                        // Quick Reason Chips + Note
                        val quickReasons = if (isBn) {
                            listOf("ভুল আইটেম", "পণ্য বদল", "মানের সমস্যা", "গ্রাহক ফেরত")
                        } else {
                            listOf("Wrong item", "Brand/size swap", "Quality issue", "Changed mind")
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            quickReasons.forEach { reason ->
                                FilterChip(
                                    selected = noteText.equals(reason, ignoreCase = true),
                                    onClick = { noteText = if (noteText == reason) "" else reason },
                                    label = { Text(reason, fontSize = 11.sp) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text(if (isBn) "কারণ / নোট (ঐচ্ছিক)" else "Reason / Note (optional)", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Bottom Settlement Summary Card
                    val summaryBg = when {
                        !isReturnOnly && settlement.isCollectFromCustomer -> appColors.lightGreenTint
                        settlement.isRefundToCustomer -> appColors.lightRedTint
                        else -> appColors.elevatedSurface
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = summaryBg,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isBn) "মোট ফেরত মূল্য:" else "Total Returned Value:",
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )
                                Text(
                                    text = "₹${"%.2f".format(totalReturnValue)}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.dangerAccent
                                )
                            }
                            if (!isReturnOnly) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isBn) "প্রতিস্থাপন পণ্যের মূল্য:" else "Replacement Value:",
                                        fontSize = 12.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text(
                                        text = "₹${"%.2f".format(totalReplacementValue)}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.navyPrimary
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val netTitle = when {
                                    isReturnOnly -> if (isBn) "গ্রাহককে ফেরত ($settlementMode):" else "Refund to Customer ($settlementMode):"
                                    settlement.isCollectFromCustomer -> if (isBn) "গ্রাহকের থেকে আদায় ($settlementMode):" else "Collect Extra ($settlementMode):"
                                    settlement.isRefundToCustomer -> if (isBn) "পার্থক্য ফেরত ($settlementMode):" else "Refund Difference ($settlementMode):"
                                    else -> if (isBn) "সমমূল্য বিনিময়:" else "Even Exchange:"
                                }
                                val netValueText = when {
                                    isReturnOnly -> "₹${"%.2f".format(totalReturnValue)}"
                                    settlement.isCollectFromCustomer -> "+₹${"%.2f".format(settlement.netDelta)}"
                                    settlement.isRefundToCustomer -> "-₹${"%.2f".format(abs(settlement.netDelta))}"
                                    else -> "₹0.00"
                                }
                                val netColor = when {
                                    !isReturnOnly && settlement.isCollectFromCustomer -> appColors.successGreen
                                    isReturnOnly || settlement.isRefundToCustomer -> appColors.dangerAccent
                                    else -> appColors.navyPrimary
                                }
                                Text(
                                    text = netTitle,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = netValueText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = netColor
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            val prefix = if (isReturnOnly) "RET" else "EXC"
                            val retId = "$prefix-${UUID.randomUUID().toString().take(8).uppercase()}"

                            val returnedItemsList = saleItems.mapNotNull { item ->
                                val maxRem = remainingByItemId[item.id] ?: item.quantity
                                val qty = ReturnExchangeCalculator.roundQty((returnQuantities[item.id] ?: 0.0).coerceIn(0.0, maxRem))
                                if (qty > 0.0005) {
                                    val share = itemDiscountShares[item.id] ?: 0.0
                                    val lineRefund = BillDiscountCalculator.calculateReturnRefundForItem(item, qty, share)
                                    val netUnitPrice = if (qty > 0.0) BillDiscountCalculator.round2(lineRefund / qty) else item.unitPrice
                                    ReturnItem(
                                        id = UUID.randomUUID().toString(),
                                        returnId = retId,
                                        productId = item.productId,
                                        productNameEn = item.productNameEn,
                                        productNameBn = item.productNameBn,
                                        unitType = item.unitType,
                                        quantity = qty,
                                        unitPrice = netUnitPrice,
                                        subtotal = lineRefund,
                                        action = ReturnExchangeCalculator.ACTION_REFUND
                                    )
                                } else null
                            }

                            val replacementItemsList = if (isReturnOnly) {
                                emptyList()
                            } else {
                                replacementLines.values.filter { it.quantity > 0.0005 }.map { line ->
                                    ReturnItem(
                                        id = UUID.randomUUID().toString(),
                                        returnId = retId,
                                        productId = line.product.id,
                                        productNameEn = line.product.nameEn,
                                        productNameBn = line.product.nameBn,
                                        unitType = line.unitType,
                                        quantity = line.quantity,
                                        unitPrice = line.unitPrice,
                                        subtotal = line.subtotal,
                                        action = ReturnExchangeCalculator.ACTION_REPLACE
                                    )
                                }
                            }

                            val combinedItems = returnedItemsList + replacementItemsList
                            if (returnedItemsList.isNotEmpty() && (isReturnOnly || replacementItemsList.isNotEmpty())) {
                                val resolvedMode = if (!isReturnOnly && settlement.isEvenExchange) {
                                    ReturnExchangeCalculator.MODE_EXCHANGE
                                } else if (!hasRegisteredCustomer && settlementMode == ReturnExchangeCalculator.MODE_KHATA) {
                                    ReturnExchangeCalculator.MODE_CASH
                                } else {
                                    settlementMode
                                }
                                val saleReturn = SaleReturn(
                                    id = retId,
                                    saleId = sale.id,
                                    voucherNumber = retId,
                                    datetime = System.currentTimeMillis(),
                                    customerId = sale.customerId,
                                    customerName = sale.customerName.ifBlank { "Walk-in Customer" },
                                    totalRefundAmount = if (isReturnOnly) totalReturnValue else settlement.signedRefundAmount,
                                    returnedAmount = totalReturnValue,
                                    exchangeAmount = if (isReturnOnly) 0.0 else totalReplacementValue,
                                    paymentMode = resolvedMode,
                                    type = if (isReturnOnly) ReturnExchangeCalculator.TYPE_RETURN else ReturnExchangeCalculator.TYPE_REPLACE,
                                    note = noteText.trim().ifBlank { if (isReturnOnly) "Return Only" else "Replace / Exchange" },
                                    staffId = staffId,
                                    staffName = staffName
                                )
                                onConfirmReturn(saleReturn, combinedItems)
                            }
                        },
                        enabled = canSubmit,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isReturnOnly) Color(0xFFDC2626) else appColors.primaryButtonBg,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("confirm_return_exchange_button")
                    ) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isReturnOnly) {
                                if (isBn) "ফেরত নিশ্চিত করুন" else "Confirm Return"
                            } else {
                                if (isBn) "প্রতিস্থাপন নিশ্চিত করুন" else "Confirm Replacement"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = adaptiveBodySize(14.sp)
                        )
                    }
                }
            }
        }
    }
}
