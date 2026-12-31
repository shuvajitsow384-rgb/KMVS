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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.util.PosCartLogic
import com.example.util.StockOutAccountingHelper
import com.example.util.StockTransferEngine
import kotlin.math.abs

private fun formatTransferModalCleanQty(value: Double): String {
    return StockOutAccountingHelper.formatCleanQty(value)
}

private fun transferPresetsForUnit(unit: String): List<Pair<String, Double>> {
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
fun TransferProductQuantityModal(
    product: Product,
    initialUnit: String? = null,
    initialQty: Double? = null,
    customSameUnitPrice: Double? = null,
    isEditing: Boolean = false,
    isBn: Boolean = false,
    onDismissRequest: () -> Unit,
    onConfirm: (
        unitType: String,
        baseUnitType: String,
        unitMultiplier: Double,
        quantity: Double,
        unitCostPrice: Double,
        keepPriceEdited: Boolean
    ) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val baseUnit = product.unitType.trim().ifBlank { "piece" }

    val selectableUnits = remember(product, initialUnit) {
        PosCartLogic.getSelectableUnits(product).let { units ->
            val target = initialUnit?.trim().orEmpty()
            if (target.isNotBlank() && units.none { it.equals(target, ignoreCase = true) }) {
                units + target
            } else {
                units
            }
        }
    }

    val resolvedInitialUnit = initialUnit?.trim()?.takeIf { it.isNotBlank() }
        ?: selectableUnits.firstOrNull()
        ?: baseUnit

    var selectedUnit by remember(product.id, resolvedInitialUnit) {
        mutableStateOf(resolvedInitialUnit)
    }

    val defaultQty = remember(product.id, product.currentStock, initialQty, resolvedInitialUnit) {
        when {
            initialQty != null && initialQty > 0.0 -> initialQty
            StockOutAccountingHelper.allowsDecimalQuantity(resolvedInitialUnit) &&
                product.currentStock in 0.001..0.999 -> StockTransferEngine.roundQty(product.currentStock)
            else -> 1.0
        }
    }

    // 0 = Quick Presets, 1 = Exact Qty / Weight
    var selectedTab by remember(product.id, defaultQty, resolvedInitialUnit, isEditing) {
        val defaultTab = if (!isEditing || transferPresetsForUnit(resolvedInitialUnit).any { abs(defaultQty - it.second) < 1e-6 }) {
            0
        } else {
            1
        }
        mutableIntStateOf(defaultTab)
    }

    var quantity by remember(product.id, defaultQty) { mutableStateOf(defaultQty) }
    var exactInputText by remember(product.id, defaultQty) { mutableStateOf(formatTransferModalCleanQty(defaultQty)) }

    val activeUnit = selectedUnit
    val isLooseUnit = PosCartLogic.isWeightOrVolumeUnit(activeUnit)
    val activeMultiplier = remember(product, activeUnit) {
        StockTransferEngine.resolveUnitMultiplier(product, activeUnit)
    }

    val sameAsEditedInitialUnit = isEditing &&
        customSameUnitPrice != null &&
        activeUnit.equals(resolvedInitialUnit, ignoreCase = true)

    val unitCostPrice = remember(product, activeUnit, sameAsEditedInitialUnit, customSameUnitPrice) {
        if (sameAsEditedInitialUnit) {
            StockTransferEngine.preserveUnitPrice(customSameUnitPrice ?: 0.0)
        } else {
            StockTransferEngine.resolveTransferUnitCost(product, activeUnit)
        }
    }

    val activeQtyRaw = if (selectedTab == 1) {
        exactInputText.trim().toDoubleOrNull()
    } else {
        quantity
    }
    val validEnteredQty = activeQtyRaw?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    val requestedBaseQty = StockTransferEngine.calculateBaseQty(validEnteredQty, activeMultiplier)
    val availableBaseStock = StockTransferEngine.roundQty(product.currentStock.coerceAtLeast(0.0))

    val discreteUnitFractionalError = activeQtyRaw != null &&
        validEnteredQty > 0.0 &&
        !StockOutAccountingHelper.allowsDecimalQuantity(activeUnit) &&
        abs(validEnteredQty - validEnteredQty.toLong()) > 1e-4

    val discreteBaseFractionalError = activeQtyRaw != null &&
        validEnteredQty > 0.0 &&
        !StockOutAccountingHelper.allowsDecimalQuantity(baseUnit) &&
        abs(requestedBaseQty - requestedBaseQty.toLong()) > 1e-4

    val exceedsStock = validEnteredQty > 0.0 && requestedBaseQty > availableBaseStock + 1e-4

    val baseShort = StockTransferEngine.shortBaseUnitLabel(baseUnit)
    val validationMessage: String? = when {
        activeQtyRaw == null || validEnteredQty <= 0.0 -> {
            if (isBn) "০ এর বেশি সঠিক পরিমাণ লিখুন" else "Enter a valid quantity greater than 0"
        }
        discreteUnitFractionalError -> {
            if (isBn) "$activeUnit-এর জন্য পূর্ণ সংখ্যা লিখুন" else "Whole numbers only for $activeUnit"
        }
        discreteBaseFractionalError -> {
            if (isBn) "মোট পরিমাণ পূর্ণ $baseUnit হতে হবে" else "Total quantity must be whole $baseUnit"
        }
        exceedsStock -> {
            val availStr = formatTransferModalCleanQty(availableBaseStock)
            val reqBaseStr = formatTransferModalCleanQty(requestedBaseQty)
            if (abs(activeMultiplier - 1.0) > 1e-4 && !activeUnit.equals(baseUnit, ignoreCase = true)) {
                val reqUnitStr = formatTransferModalCleanQty(validEnteredQty)
                if (isBn) {
                    "স্টকের চেয়ে বেশি: $reqUnitStr $activeUnit = $reqBaseStr $baseShort, স্টকে আছে $availStr $baseShort"
                } else {
                    "Exceeds stock: $reqUnitStr $activeUnit = $reqBaseStr $baseShort, only $availStr $baseShort available"
                }
            } else {
                if (isBn) {
                    "স্টকের চেয়ে বেশি: $reqBaseStr $baseUnit চাওয়া হয়েছে, স্টকে আছে $availStr $baseUnit"
                } else {
                    "Exceeds stock: requested $reqBaseStr $baseUnit, only $availStr $baseUnit available"
                }
            }
        }
        else -> null
    }

    val calculatedTotal = if (validationMessage == null || exceedsStock) {
        StockTransferEngine.calculateLineTotal(validEnteredQty, unitCostPrice)
    } else {
        0.0
    }

    val presets = remember(activeUnit) { transferPresetsForUnit(activeUnit) }
    val stockDisplayText = "${formatTransferModalCleanQty(product.currentStock)} $baseUnit"

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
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
                            text = displayName.ifBlank { product.nameBn }.ifBlank { "Product" },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("transfer_quantity_dialog_close")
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

                    // Subtitle Row: Purchase Cost Rate & Stock
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isBn) "ক্রয়দর: " else "Cost: ",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                            Text(
                                text = "₹${StockTransferEngine.formatUnitPrice(unitCostPrice)} / $activeUnit",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            text = "${if (isBn) "স্টক:" else "Stock:"} $stockDisplayText",
                            fontSize = 11.sp,
                            color = appColors.textSecondary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(start = 8.dp)
                                .testTag("transfer_modal_stock_label")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Unit Buttons (when product has more than 1 unit)
                    if (selectableUnits.size > 1) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 2
                        ) {
                            selectableUnits.forEach { unitOption ->
                                val isSelectedUnit = activeUnit.equals(unitOption, ignoreCase = true)
                                val useEditedCost = isEditing &&
                                    customSameUnitPrice != null &&
                                    unitOption.equals(resolvedInitialUnit, ignoreCase = true)
                                val optionCost = if (useEditedCost) {
                                    StockTransferEngine.preserveUnitPrice(customSameUnitPrice ?: 0.0)
                                } else {
                                    StockTransferEngine.resolveTransferUnitCost(product, unitOption)
                                }
                                val optionCostFormatted = StockTransferEngine.formatUnitPrice(optionCost)
                                val baseFactor = StockTransferEngine.resolveUnitMultiplier(product, unitOption)
                                val pillLabel = when {
                                    unitOption.equals(baseUnit, ignoreCase = true) -> {
                                        "$unitOption (₹$optionCostFormatted/$unitOption)"
                                    }
                                    PosCartLogic.isBulkTierUnit(product, unitOption) || baseFactor > 1.0 -> {
                                        if (unitOption.contains("(")) {
                                            "$unitOption • ₹$optionCostFormatted"
                                        } else {
                                            "$unitOption (₹$optionCostFormatted • ${formatTransferModalCleanQty(baseFactor)} $baseShort)"
                                        }
                                    }
                                    else -> {
                                        "$unitOption (₹$optionCostFormatted/$unitOption)"
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelectedUnit) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                    border = if (!isSelectedUnit) BorderStroke(1.dp, appColors.cardBorder) else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            selectedUnit = unitOption
                                            val resetQty = 1.0
                                            quantity = resetQty
                                            exactInputText = formatTransferModalCleanQty(resetQty)
                                        }
                                        .testTag("transfer_unit_option_${unitOption.lowercase()}")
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

                    // Segmented Control (ONLY 2 tabs: Quick Presets | Exact Qty / Weight)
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
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selectedTab == 0) appColors.cardSurface else Color.Transparent,
                                border = if (selectedTab == 0) BorderStroke(1.dp, appColors.cardBorder) else null,
                                shadowElevation = if (selectedTab == 0) 2.dp else 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable { selectedTab = 0 }
                                    .testTag("transfer_tab_quick_presets")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = if (isBn) "দ্রুত প্রিসেট" else "Quick Presets",
                                        fontSize = 12.sp,
                                        fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selectedTab == 0) appColors.textPrimary else appColors.textSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selectedTab == 1) appColors.cardSurface else Color.Transparent,
                                border = if (selectedTab == 1) BorderStroke(1.dp, appColors.cardBorder) else null,
                                shadowElevation = if (selectedTab == 1) 2.dp else 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable { selectedTab = 1 }
                                    .testTag("transfer_tab_exact_qty")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = if (isBn) "সঠিক পরিমাণ / ওজন" else "Exact Qty / Weight",
                                        fontSize = 12.sp,
                                        fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selectedTab == 1) appColors.textPrimary else appColors.textSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    when (selectedTab) {
                        0 -> {
                            Text(
                                text = if (isBn) "একটি দ্রুত পরিমাণ বা ওজন নির্বাচন করুন:" else "Select a quick preset quantity or weight:",
                                fontSize = 12.sp,
                                color = appColors.textSecondary
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val row1 = presets.take(3)
                                val row2 = presets.drop(3).take(3)

                                listOf(row1, row2).forEach { rowPresets ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowPresets.forEach { (label, value) ->
                                            val isSelected = abs(quantity - value) < 1e-6
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else appColors.elevatedSurface,
                                                border = if (!isSelected) BorderStroke(1.dp, appColors.cardBorder) else null,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .clickable {
                                                        quantity = value
                                                        exactInputText = formatTransferModalCleanQty(value)
                                                    }
                                                    .testTag("transfer_preset_${label.replace(" ", "_")}")
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
                                                ) {
                                                    Text(
                                                        text = label,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        fontSize = 13.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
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
                                    input.trim().toDoubleOrNull()?.let {
                                        if (it > 0) quantity = it
                                    }
                                },
                                label = { Text("Quantity / Weight ($activeUnit)") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("transfer_exact_quantity_input"),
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
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = if (StockOutAccountingHelper.allowsDecimalQuantity(activeUnit)) {
                                        KeyboardType.Decimal
                                    } else {
                                        KeyboardType.Number
                                    }
                                )
                            )
                        }
                    }

                    if (validationMessage != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightRedTint,
                            border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("transfer_modal_validation_error")
                        ) {
                            Text(
                                text = validationMessage,
                                color = appColors.dangerAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bottom Summary Card (matching POS style)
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "নির্বাচিত পরিমাণ" else "SELECTED QUANTITY",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                val formattedQ = if (validEnteredQty <= 0.0) {
                                    "0"
                                } else if (isLooseUnit || abs(validEnteredQty - validEnteredQty.toLong()) > 1e-4) {
                                    formatTransferModalCleanQty(validEnteredQty)
                                } else {
                                    validEnteredQty.toLong().toString()
                                }
                                Text(
                                    text = "$formattedQ $activeUnit",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary,
                                    modifier = Modifier.testTag("transfer_selected_quantity_value")
                                )
                                if (abs(activeMultiplier - 1.0) > 1e-4 && !activeUnit.equals(baseUnit, ignoreCase = true) && validEnteredQty > 0.0) {
                                    Text(
                                        text = "= ${formatTransferModalCleanQty(requestedBaseQty)} $baseShort",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else if (isLooseUnit && validEnteredQty > 0.0) {
                                    val readableWeight = PosCartLogic.formatReadableWeightOrVolume(validEnteredQty, activeUnit)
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
                                Text(
                                    text = "₹${StockTransferEngine.formatRupees(calculatedTotal)}",
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("transfer_calculated_price_value")
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Action Buttons: Cancel | Add to Transfer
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
                                .testTag("transfer_quantity_dialog_cancel")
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
                                if (validationMessage != null) return@Button
                                val cleanQty = StockTransferEngine.roundQty(validEnteredQty)
                                onConfirm(
                                    activeUnit,
                                    baseUnit,
                                    activeMultiplier,
                                    cleanQty,
                                    unitCostPrice,
                                    sameAsEditedInitialUnit
                                )
                            },
                            enabled = validationMessage == null,
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp)
                                .testTag("add_to_transfer_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (isEditing) Icons.Default.Check else Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isEditing) {
                                    if (isBn) "ট্রান্সফার আপডেট করুন" else "Update Transfer"
                                } else {
                                    if (isBn) "ট্রান্সফারে যোগ করুন" else "Add to Transfer"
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
}
