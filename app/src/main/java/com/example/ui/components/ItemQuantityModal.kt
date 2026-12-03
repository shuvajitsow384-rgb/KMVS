package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.ui.i18n.LanguageManager
import com.example.ui.model.CartItem
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PosCartLogic
import com.example.util.SaleCostCalculator
import java.util.UUID

private fun formatCleanQty(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        String.format(java.util.Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')
    }
}

private fun presetsForUnit(unit: String): List<Pair<String, Double>> {
    val activeUnit = unit.trim().ifBlank { "piece" }
    return when (activeUnit.lowercase()) {
        "kg", "kilogram", "kilograms" -> listOf(
            "100 g" to 0.1,
            "250 g" to 0.25,
            "500 g" to 0.5,
            "1 kg" to 1.0,
            "2 kg" to 2.0,
            "5 kg" to 5.0
        )
        "ltr", "liter", "liters", "litre", "litres", "l" -> listOf(
            "100 ml" to 0.1,
            "250 ml" to 0.25,
            "500 ml" to 0.5,
            "1 ltr" to 1.0,
            "2 ltr" to 2.0,
            "5 ltr" to 5.0
        )
        "gm", "g", "gms", "gram", "grams" -> listOf(
            "50 g" to 50.0,
            "100 g" to 100.0,
            "250 g" to 250.0,
            "500 g" to 500.0,
            "1 kg" to 1000.0,
            "2 kg" to 2000.0
        )
        "ml", "milliliter", "millilitre" -> listOf(
            "100 ml" to 100.0,
            "250 ml" to 250.0,
            "500 ml" to 500.0,
            "1 ltr" to 1000.0,
            "2 ltr" to 2000.0,
            "5 ltr" to 5000.0
        )
        else -> listOf(
            "1 $activeUnit" to 1.0,
            "2 $activeUnit" to 2.0,
            "5 $activeUnit" to 5.0,
            "10 $activeUnit" to 10.0,
            "20 $activeUnit" to 20.0,
            "40 $activeUnit" to 40.0
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemQuantityModal(
    product: Product,
    existingCartItem: CartItem? = null,
    alreadyInCartPrimaryQty: Double = 0.0,
    isGlobalWholesaleMode: Boolean = false,
    onDismissRequest: () -> Unit,
    onAddToCart: (CartItem) -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val isVariantItem = existingCartItem?.variantBarcode?.isNotBlank() == true
    val hasSecondaryUnit = !isVariantItem && product.secondaryUnitType.isNotBlank() && product.secondaryUnitRatio > 1.0

    val selectableUnits = remember(product, existingCartItem?.id, existingCartItem?.unitType, isVariantItem) {
        if (isVariantItem) {
            listOf(existingCartItem!!.unitType)
        } else {
            PosCartLogic.getSelectableUnits(product).let { units ->
                val existingUnit = existingCartItem?.unitType?.trim().orEmpty()
                if (existingUnit.isNotBlank() && units.none { it.equals(existingUnit, ignoreCase = true) }) {
                    units + existingUnit
                } else {
                    units
                }
            }
        }
    }

    val initialUnit = existingCartItem?.unitType?.takeIf { it.isNotBlank() }
        ?: selectableUnits.firstOrNull()
        ?: product.unitType.ifBlank { "piece" }

    var selectedUnit by remember(product.id, existingCartItem?.id, existingCartItem?.unitType) {
        mutableStateOf(initialUnit)
    }

    // Quantity state
    val initialQty = remember(product.id, existingCartItem?.id, existingCartItem?.quantity) {
        (existingCartItem?.quantity ?: 1.0).coerceAtLeast(0.001)
    }

    // 0 = Quick Presets, 1 = Exact Qty / Weight, 2 = Buy by Amount (₹)
    // In edit mode, reopen Buy by Amount if line was entered by amount, or preset/Exact Qty otherwise.
    var selectedTab by remember(product.id, existingCartItem?.id, existingCartItem?.quantity, existingCartItem?.unitType, existingCartItem?.exactSubtotal) {
        val defaultTab = when {
            existingCartItem?.exactSubtotal != null -> 2
            existingCartItem == null || presetsForUnit(initialUnit).any { kotlin.math.abs(initialQty - it.second) < 1e-6 } -> 0
            else -> 1
        }
        mutableIntStateOf(defaultTab)
    }
    var quantity by remember(product.id, existingCartItem?.id, existingCartItem?.quantity) { mutableStateOf(initialQty) }
    var exactInputText by remember(product.id, existingCartItem?.id, existingCartItem?.quantity) { mutableStateOf(formatCleanQty(initialQty)) }
    var exactAmountRupees by remember(product.id, existingCartItem?.id, existingCartItem?.exactSubtotal) {
        mutableStateOf(existingCartItem?.exactSubtotal)
    }

    val activeUnit = if (isVariantItem) existingCartItem!!.unitType else selectedUnit

    // Wholesale applies only when the line's Wholesale chip is on, or global wholesale mode is on.
    // Never switch prices automatically when the quantity changes.
    val isWholesaleActive = !isVariantItem &&
        product.wholesalePrice > 0.0 &&
        (if (existingCartItem != null) existingCartItem.isWholesaleApplied else isGlobalWholesaleMode)

    val isBoxUnit = !isVariantItem && activeUnit.equals("box", ignoreCase = true) && product.boxPrice > 0.0
    val matchedBulkTier = if (!isVariantItem) PosCartLogic.resolveBulkTier(product, unitType = activeUnit) else null
    val isBulkUnit = !isVariantItem && (
        matchedBulkTier != null ||
            (product.bulkUnitType.isNotBlank() &&
                activeUnit.equals(product.bulkUnitType.trim(), ignoreCase = true) &&
                product.bulkPrice > 0.0)
        )

    val unitPrice = if (isVariantItem) {
        existingCartItem!!.unitPrice
    } else {
        PosCartLogic.resolveEffectiveUnitPrice(
            product = product,
            unitType = activeUnit,
            isWholesale = isWholesaleActive
        )
    }

    // Default amount input in ₹ (e.g. 10 or 50)
    var amountInputText by remember(product.id, existingCartItem?.id, existingCartItem?.quantity, existingCartItem?.unitType, existingCartItem?.exactSubtotal) {
        val initialAmt = existingCartItem?.exactSubtotal ?: (initialQty * unitPrice)
        mutableStateOf(
            if (initialAmt > 0) {
                if (initialAmt % 1.0 == 0.0) "${initialAmt.toInt()}" else "%.2f".format(java.util.Locale.US, initialAmt).trimEnd('0').trimEnd('.')
            } else "10"
        )
    }

    val isLooseUnit = PosCartLogic.isWeightOrVolumeUnit(activeUnit)
    val liveBuyByAmount = remember(selectedTab, amountInputText, unitPrice, activeUnit) {
        if (selectedTab == 2) {
            val rupees = amountInputText.toDoubleOrNull() ?: 0.0
            PosCartLogic.computeBuyByAmount(
                targetAmount = rupees,
                unitPrice = unitPrice,
                unitType = activeUnit
            )
        } else null
    }

    fun applyBuyByAmount(targetAmt: Double, unit: String, price: Double) {
        val res = PosCartLogic.computeBuyByAmount(targetAmt, price, unit)
        if (res != null) {
            quantity = res.quantity
            exactInputText = formatCleanQty(res.quantity)
            exactAmountRupees = res.exactSubtotalToStore
        } else {
            exactAmountRupees = null
        }
    }

    val displayedQuantity = if (selectedTab == 2) {
        liveBuyByAmount?.quantity ?: 0.0
    } else {
        quantity
    }

    val calculatedTotal = when {
        selectedTab == 2 -> liveBuyByAmount?.actualPrice ?: 0.0
        else -> displayedQuantity * unitPrice
    }

    // Stock representation with secondary unit breakdown (e.g. 185 pcs (≈ 9 packets + 5 pcs))
    val stockText = remember(product.currentStock, product.secondaryUnitRatio, product.unitType, product.secondaryUnitType, hasSecondaryUnit) {
        if (hasSecondaryUnit && product.secondaryUnitRatio > 1.0 && !PosCartLogic.isWeightOrVolumeUnit(product.secondaryUnitType)) {
            val total = product.currentStock.toInt()
            val ratio = product.secondaryUnitRatio.toInt().coerceAtLeast(1)
            val packets = total / ratio
            val remainingPieces = total % ratio
            "${formatCleanQty(product.currentStock)} ${product.unitType} (≈ $packets ${product.secondaryUnitType}s + $remainingPieces ${product.unitType})"
        } else {
            "${formatCleanQty(product.currentStock)} ${product.unitType}"
        }
    }

    // Presets list based on active unit type
    val presets = remember(activeUnit) { presetsForUnit(activeUnit) }

    // Stock is checked at Pay time, never when adding to bill.

    val appColors = MaterialTheme.appColors

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .padding(16.dp),
                shape = RoundedCornerShape(24.dp),
                color = appColors.cardSurface,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                // Header Row: Product Name + Close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val displayName = if (isBn && product.nameBn.isNotBlank()) product.nameBn else product.nameEn
                    Text(
                        text = displayName.ifBlank { product.nameBn },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    IconButton(
                        onClick = onDismissRequest,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("quantity_dialog_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Subtitle Row: Rate & Stock
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Rate: ",
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                        val formattedRate = if (unitPrice % 1.0 == 0.0) "₹${unitPrice.toInt()}" else "₹%.2f".format(unitPrice)
                        Text(
                            text = "$formattedRate / $activeUnit",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "Stock: $stockText",
                        fontSize = 11.sp,
                        color = appColors.textSecondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f, fill = false).padding(start = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Multi-Unit Selection (primary / secondary / box / bulk)
                if (!isVariantItem && selectableUnits.size > 1) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = 2
                    ) {
                        selectableUnits.forEach { unitOption ->
                            val isSelectedUnit = activeUnit.equals(unitOption, ignoreCase = true)
                            val optionPrice = PosCartLogic.resolveEffectiveUnitPrice(
                                product = product,
                                unitType = unitOption,
                                isWholesale = isWholesaleActive
                            )
                            val optionPriceFormatted = if (optionPrice % 1.0 == 0.0) {
                                "${optionPrice.toInt()}"
                            } else {
                                String.format(java.util.Locale.US, "%.2f", optionPrice).trimEnd('0').trimEnd('.')
                            }
                            val baseFactor = PosCartLogic.toBaseMultiplier(product, unitOption)
                            val isBulkOpt = PosCartLogic.isBulkTierUnit(product, unitOption)
                            val pillLabel = when {
                                unitOption.equals(product.unitType, ignoreCase = true) -> {
                                    "$unitOption (₹$optionPriceFormatted/$unitOption)"
                                }
                                isBulkOpt || baseFactor > 1.0 -> {
                                    val baseShort = if (product.unitType.equals("piece", ignoreCase = true)) "pcs" else product.unitType
                                    if (unitOption.contains("(")) {
                                        "$unitOption • ₹$optionPriceFormatted"
                                    } else {
                                        "$unitOption (₹$optionPriceFormatted • ${formatCleanQty(baseFactor)} $baseShort)"
                                    }
                                }
                                else -> {
                                    "$unitOption (₹$optionPriceFormatted/$unitOption)"
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelectedUnit) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                border = if (!isSelectedUnit) BorderStroke(1.dp, appColors.cardBorder) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        selectedUnit = unitOption
                                        if (selectedTab == 2) {
                                            val currentTarget = amountInputText.toDoubleOrNull() ?: 0.0
                                            if (currentTarget > 0.0) {
                                                applyBuyByAmount(currentTarget, unitOption, optionPrice)
                                            } else {
                                                amountInputText = formatCleanQty(optionPrice)
                                                applyBuyByAmount(optionPrice, unitOption, optionPrice)
                                            }
                                        } else {
                                            quantity = 1.0
                                            exactInputText = "1"
                                            exactAmountRupees = null
                                            amountInputText = formatCleanQty(optionPrice)
                                        }
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = pillLabel,
                                        color = if (isSelectedUnit) MaterialTheme.colorScheme.onPrimary else appColors.textSecondary,
                                        fontWeight = if (isSelectedUnit) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }

                // Segmented Control (3 tabs: Quick Presets | Exact Qty / Weight | Buy by Amount (₹))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = appColors.elevatedSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Tab 0: Quick Presets
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selectedTab == 0) appColors.cardSurface else Color.Transparent,
                            border = if (selectedTab == 0) BorderStroke(1.dp, appColors.cardBorder) else null,
                            shadowElevation = if (selectedTab == 0) 2.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedTab = 0 }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = if (isBn) "দ্রুত প্রিসেট" else "Quick Presets",
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selectedTab == 0) appColors.textPrimary else appColors.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // Tab 1: Exact Qty / Weight
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selectedTab == 1) appColors.cardSurface else Color.Transparent,
                            border = if (selectedTab == 1) BorderStroke(1.dp, appColors.cardBorder) else null,
                            shadowElevation = if (selectedTab == 1) 2.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedTab = 1 }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = if (isBn) "সঠিক পরিমাণ /\nওজন" else "Exact Qty /\nWeight",
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selectedTab == 1) appColors.textPrimary else appColors.textSecondary,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 14.sp
                                )
                            }
                        }

                        // Tab 2: Buy by Amount (₹)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selectedTab == 2) appColors.cardSurface else Color.Transparent,
                            border = if (selectedTab == 2) BorderStroke(1.dp, appColors.cardBorder) else null,
                            shadowElevation = if (selectedTab == 2) 2.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    selectedTab = 2
                                    val rupees = amountInputText.toDoubleOrNull() ?: 0.0
                                    if (rupees > 0.0 && unitPrice > 0.0) {
                                        applyBuyByAmount(rupees, activeUnit, unitPrice)
                                    }
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = if (isBn) "টাকা দিয়ে ক্রয়\n(₹)" else "Buy by Amount\n(₹)",
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selectedTab == 2) appColors.textPrimary else appColors.textSecondary,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Tab Content
                when (selectedTab) {
                    0 -> { // Quick Presets
                        Text(
                            text = if (isBn) "একটি দ্রুত পরিমাণ বা ওজন নির্বাচন করুন:" else "Select a quick preset quantity or weight:",
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        // 3 columns x 2 rows
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val row1 = presets.take(3)
                            val row2 = presets.drop(3).take(3)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row1.forEach { (label, value) ->
                                    val isSelected = kotlin.math.abs(quantity - value) < 1e-6
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                        border = if (!isSelected) BorderStroke(1.dp, appColors.cardBorder) else null,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                quantity = value
                                                exactInputText = formatCleanQty(value)
                                                exactAmountRupees = null
                                            }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row2.forEach { (label, value) ->
                                    val isSelected = kotlin.math.abs(quantity - value) < 1e-6
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                        border = if (!isSelected) BorderStroke(1.dp, appColors.cardBorder) else null,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                quantity = value
                                                exactInputText = formatCleanQty(value)
                                                exactAmountRupees = null
                                            }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> { // Exact Qty / Weight
                        Text(
                            text = if (isBn) "সঠিক পরিমাণ বা ওজন লিখুন:" else "Enter exact weight or quantity:",
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = exactInputText,
                            onValueChange = { input ->
                                exactInputText = input
                                exactAmountRupees = null
                                input.toDoubleOrNull()?.let {
                                    if (it > 0) quantity = it
                                }
                            },
                            label = { Text("Quantity / Weight ($activeUnit)") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("exact_quantity_input"),
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = appColors.textPrimary
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.elevatedSurface,
                                unfocusedContainerColor = appColors.elevatedSurface,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = appColors.cardBorder,
                                focusedLabelColor = MaterialTheme.colorScheme.primary,
                                unfocusedLabelColor = appColors.textSecondary,
                                focusedTextColor = appColors.textPrimary,
                                unfocusedTextColor = appColors.textPrimary
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                    }

                    2 -> { // Buy by Amount (₹)
                        Text(
                            text = if (isBn) "নির্দিষ্ট টাকায় কিনতে চাইলে লিখুন (যেমন ৫০ টাকার):" else "Customer wants fixed money worth (e.g. ₹50 worth):",
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        // Target Amount Card Container
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = if (isBn) "কাঙ্ক্ষিত টাকার পরিমাণ (₹)" else "Target Amount (₹)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.textSecondary
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                // Large Input Box
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.cardSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "₹",
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textPrimary
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        BasicTextField(
                                            value = amountInputText,
                                            onValueChange = { input ->
                                                amountInputText = input
                                                val rupees = input.toDoubleOrNull() ?: 0.0
                                                applyBuyByAmount(rupees, activeUnit, unitPrice)
                                            },
                                            textStyle = TextStyle(
                                                fontSize = 22.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.textPrimary
                                            ),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("buy_amount_input")
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Quick Amount Chips: ₹10, ₹20, ₹50, ₹100, ₹200, ₹500
                                val quickAmounts = listOf(10.0, 20.0, 50.0, 100.0, 200.0, 500.0)
                                val parsedInputAmt = amountInputText.toDoubleOrNull()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    quickAmounts.forEach { amt ->
                                        val isChipSelected = parsedInputAmt != null && kotlin.math.abs(parsedInputAmt - amt) < 1e-6
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isChipSelected) MaterialTheme.colorScheme.primary else appColors.cardSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChipSelected) MaterialTheme.colorScheme.primary else appColors.cardBorder
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    amountInputText = "${amt.toInt()}"
                                                    applyBuyByAmount(amt, activeUnit, unitPrice)
                                                }
                                                .testTag("buy_amount_chip_${amt.toInt()}")
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(vertical = 7.dp)
                                            ) {
                                                Text(
                                                    text = "₹${amt.toInt()}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isChipSelected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Formula breakdown row
                                val breakdownQtyText = if (isLooseUnit) {
                                    val readable = PosCartLogic.formatReadableWeightOrVolume(displayedQuantity, activeUnit)
                                    if (readable != null) {
                                        "${formatCleanQty(displayedQuantity)} $activeUnit ($readable)"
                                    } else {
                                        "${formatCleanQty(displayedQuantity)} $activeUnit"
                                    }
                                } else {
                                    "${kotlin.math.round(displayedQuantity).toLong().coerceAtLeast(0L)} $activeUnit"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$breakdownQtyText × ₹${"%.2f".format(unitPrice)}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "= ₹${"%.2f".format(calculatedTotal)}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = appColors.textPrimary
                                    )
                                }

                                // Live Whole-Unit Change / Minimum-1-Unit / Scale Weight Status Pill
                                liveBuyByAmount?.let { result ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    val (pillBg, pillBorder, pillTextColor, pillMessage) = when {
                                        result.isAutoMinUnit -> {
                                            val actualStr = if (result.actualPrice % 1.0 == 0.0) "${result.actualPrice.toInt()}" else "%.2f".format(result.actualPrice)
                                            val shortStr = if (result.shortfallAmount % 1.0 == 0.0) "${result.shortfallAmount.toInt()}" else "%.2f".format(result.shortfallAmount)
                                            BuyAmountStatusStyle(
                                                bg = appColors.lightGoldTint,
                                                border = appColors.warningAccent.copy(alpha = 0.45f),
                                                fg = appColors.warningAccent,
                                                text = if (isBn) {
                                                    "সর্বনিম্ন ১ $activeUnit (₹$actualStr) নির্বাচিত • আরও ₹$shortStr প্রয়োজন"
                                                } else {
                                                    "Minimum 1 $activeUnit (₹$actualStr) selected • ₹$shortStr more needed"
                                                }
                                            )
                                        }
                                        result.isDiscreteUnit && result.changeAmount > 0.0 -> {
                                            val changeStr = if (result.changeAmount % 1.0 == 0.0) "${result.changeAmount.toInt()}" else "%.2f".format(result.changeAmount)
                                            BuyAmountStatusStyle(
                                                bg = appColors.lightGreenTint,
                                                border = appColors.successGreen.copy(alpha = 0.45f),
                                                fg = appColors.successGreen,
                                                text = if (isBn) {
                                                    "পূর্ণ সংখ্যা: ${result.quantity.toLong()} $activeUnit • ফেরত/বাকি: ₹$changeStr"
                                                } else {
                                                    "Whole units: ${result.quantity.toLong()} $activeUnit • Change to return: ₹$changeStr"
                                                }
                                            )
                                        }
                                        result.isDiscreteUnit -> {
                                            BuyAmountStatusStyle(
                                                bg = appColors.lightGreenTint,
                                                border = appColors.successGreen.copy(alpha = 0.45f),
                                                fg = appColors.successGreen,
                                                text = if (isBn) {
                                                    "সঠিক হিসাব: ${result.quantity.toLong()} $activeUnit • কোনো ভাঙতি নেই"
                                                } else {
                                                    "Exact match: ${result.quantity.toLong()} $activeUnit • No change left"
                                                }
                                            )
                                        }
                                        else -> {
                                            val readable = PosCartLogic.formatReadableWeightOrVolume(result.quantity, activeUnit)
                                                ?: "${formatCleanQty(result.quantity)} $activeUnit"
                                            BuyAmountStatusStyle(
                                                bg = appColors.infoTint,
                                                border = appColors.infoAccent.copy(alpha = 0.45f),
                                                fg = appColors.infoAccent,
                                                text = if (isBn) {
                                                    "সঠিক ওজন/পরিমাণ: $readable (ঠিক ₹${"%.2f".format(result.actualPrice)})"
                                                } else {
                                                    "Exact scale weight: $readable (exact ₹${"%.2f".format(result.actualPrice)})"
                                                }
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = pillBg,
                                        border = BorderStroke(1.dp, pillBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("buy_amount_status_badge")
                                    ) {
                                        Text(
                                            text = pillMessage,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = pillTextColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Tier Pricing Indicators (based on selected unit or active wholesale mode, never quantity)
                if (isWholesaleActive || isBoxUnit || isBulkUnit) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.lightGoldTint
                    ) {
                        Text(
                            text = when {
                                isWholesaleActive -> if (isBn) "🎉 পাইকারি দর যুক্ত হয়েছে!" else "🎉 Wholesale Pricing Applied!"
                                isBulkUnit -> if (isBn) "🎉 বাল্ক ডিসকাউন্ট যুক্ত হয়েছে!" else "🎉 Bulk Pricing Tier Applied!"
                                else -> if (isBn) "🎉 বক্স মূল্য যুক্ত হয়েছে!" else "🎉 Box Pricing Applied!"
                            },
                            color = appColors.warningAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Summary Box using theme primary palette
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (isBn) "নির্বাচিত পরিমাণ" else "SELECTED QUANTITY",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val formattedQ = if (isLooseUnit) {
                                formatCleanQty(displayedQuantity)
                            } else if (displayedQuantity <= 0.0) {
                                "0"
                            } else {
                                kotlin.math.round(displayedQuantity).toLong().coerceAtLeast(1L).toString()
                            }
                            val displayUnit = if (activeUnit.lowercase() == "piece") "pc" else activeUnit
                            Text(
                                text = "$formattedQ $displayUnit",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary,
                                modifier = Modifier.testTag("selected_quantity_value")
                            )
                            if (isLooseUnit) {
                                val readableWeight = PosCartLogic.formatReadableWeightOrVolume(displayedQuantity, activeUnit)
                                if (readableWeight != null) {
                                    Text(
                                        text = "≈ $readableWeight",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (isBn) "গণনাকৃত মূল্য" else "CALCULATED PRICE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val priceFormatted = if (calculatedTotal % 1.0 == 0.0) "${calculatedTotal.toInt()}" else "%.2f".format(calculatedTotal)
                            Text(
                                text = "₹$priceFormatted",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("calculated_price_value")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Action Buttons: Cancel | Add to Bill (or Update Bill)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clickable { onDismissRequest() }
                            .testTag("quantity_dialog_cancel")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (isBn) "বাতিল" else "Cancel",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (selectedTab == 2 && liveBuyByAmount == null) {
                                val msg = if (isBn) "সঠিক টাকা লিখুন" else "Enter a valid amount"
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (displayedQuantity <= 0.0) {
                                val msg = if (isBn) "সঠিক পরিমাণ লিখুন" else "Enter a valid quantity"
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            val finalQty: Double
                            val storedExactSubtotal: Double?
                            if (selectedTab == 2 && liveBuyByAmount != null) {
                                finalQty = liveBuyByAmount.quantity
                                storedExactSubtotal = liveBuyByAmount.exactSubtotalToStore
                            } else {
                                finalQty = PosCartLogic.normalizeQuantityForUnit(displayedQuantity, activeUnit)
                                storedExactSubtotal = null
                            }
                            val resolvedCostPrice = if (isVariantItem && (existingCartItem?.costPrice ?: 0.0) > 0.0) {
                                existingCartItem!!.costPrice
                            } else {
                                SaleCostCalculator.resolveUnitCost(
                                    product = product,
                                    soldUnitType = activeUnit,
                                    variantBarcode = existingCartItem?.variantBarcode ?: ""
                                )
                            }
                            val resolvedMrp = when {
                                isVariantItem -> existingCartItem!!.mrp
                                matchedBulkTier != null && matchedBulkTier.mrp > 0.0 -> matchedBulkTier.mrp
                                isBoxUnit && product.boxMrp > 0.0 -> product.boxMrp
                                else -> product.mrp
                            }
                            val cartItem = CartItem(
                                id = existingCartItem?.id ?: UUID.randomUUID().toString(),
                                product = product,
                                unitType = activeUnit,
                                quantity = finalQty,
                                unitPrice = unitPrice,
                                costPrice = resolvedCostPrice,
                                mrp = resolvedMrp,
                                variantBarcode = existingCartItem?.variantBarcode ?: "",
                                isWholesaleApplied = isWholesaleActive,
                                isBoxApplied = isBoxUnit,
                                isBulkApplied = isBulkUnit,
                                exactSubtotal = storedExactSubtotal
                            )
                            onAddToCart(cartItem)
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("add_to_bill_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (existingCartItem != null) Icons.Default.Check else Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (existingCartItem != null) {
                                if (isBn) "বিল আপডেট করুন" else "Update Bill"
                            } else {
                                if (isBn) "বিলে যোগ করুন" else "Add to Bill"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = adaptiveBodySize(14.sp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
        }
    }
}

private data class BuyAmountStatusStyle(
    val bg: Color,
    val border: Color,
    val fg: Color,
    val text: String
)
