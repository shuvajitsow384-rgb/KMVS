package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.appColors
import com.example.util.MoreDetailsFieldErrors
import com.example.util.ProductFormErrorField
import com.example.util.ProductFormValidator
import com.example.util.ProductVariantParser
import com.example.util.TierRates
import com.example.util.VariantPackSizeHelper
import java.util.Locale
import kotlin.math.abs

/**
 * Compact Material 3 outlined input (~40.dp height) with an ALWAYS-VISIBLE floating
 * label notched on the top border (identical whether empty or filled) and a dedicated
 * helper / warning / inline red error line directly below.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompactOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    placeholder: String? = null,
    helperText: String? = null,
    helperColor: Color? = null,
    warningText: String? = null,
    errorText: String? = null,
    isError: Boolean = errorText != null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    onFieldClick: (() -> Unit)? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    val appColors = MaterialTheme.appColors
    val interactionSource = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = appColors.elevatedSurface,
        unfocusedContainerColor = appColors.elevatedSurface,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f),
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        errorBorderColor = MaterialTheme.colorScheme.error,
        errorLabelColor = MaterialTheme.colorScheme.error
    )
    val shape = RoundedCornerShape(10.dp)
    val textColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val mergedTextStyle = LocalTextStyle.current.copy(
        color = textColor,
        fontSize = 14.sp,
        lineHeight = 19.sp
    )

    if (onFieldClick != null) {
        LaunchedEffect(interactionSource, onFieldClick) {
            interactionSource.interactions.collect { interaction ->
                if (interaction is PressInteraction.Release) {
                    onFieldClick()
                }
            }
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // Reserve 10.dp top space for M3's notched floating label so it never clips at scroll edges
        // or larger font scales.
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .defaultMinSize(minHeight = 44.dp)
                .then(if (onFieldClick != null && readOnly) Modifier.clickable(onClick = onFieldClick) else Modifier),
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            textStyle = mergedTextStyle,
            keyboardOptions = keyboardOptions,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
            decorationBox = { innerTextField ->
                // Pass a non-empty sentinel to DecorationBox so M3 ALWAYS keeps the floating
                // label notched on the top border even when the input is empty and unfocused.
                OutlinedTextFieldDefaults.DecorationBox(
                    value = value.ifEmpty { "\u200B" },
                    innerTextField = {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                                Text(
                                    text = placeholder,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    },
                    enabled = enabled,
                    singleLine = singleLine,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interactionSource,
                    isError = isError,
                    label = {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = trailingIcon,
                    colors = colors,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    container = {
                        OutlinedTextFieldDefaults.Container(
                            enabled = enabled,
                            isError = isError,
                            interactionSource = interactionSource,
                            colors = colors,
                            shape = shape
                        )
                    }
                )
            }
        )

        when {
            !errorText.isNullOrBlank() -> {
                Text(
                    text = errorText,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            !warningText.isNullOrBlank() -> {
                Text(
                    text = warningText,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = appColors.warningAccent,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            !helperText.isNullOrBlank() -> {
                Text(
                    text = helperText,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = helperColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    hasValues: Boolean,
    hasError: Boolean,
    headerTestTag: String,
    modifier: Modifier = Modifier,
    hintText: String? = null,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val borderColor = when {
        hasError -> MaterialTheme.colorScheme.error
        expanded || hasValues -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.appColors.cardSurface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.5.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleExpand)
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag(headerTestTag),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hasError) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    if (!expanded) {
                        Text(
                            text = summary,
                            fontSize = 11.5.sp,
                            color = if (hasError) {
                                MaterialTheme.colorScheme.error
                            } else if (hasValues) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = if (hasValues) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (headerAction != null && expanded) {
                    headerAction()
                    Spacer(modifier = Modifier.width(4.dp))
                }

                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!hintText.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = hintText,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MoreDetailsAccordionContent(
    isBn: Boolean,
    unitType: String,
    sellingPrice: Double,
    costPrice: Double,
    currentStock: Double,
    mrp: Double = 0.0,
    secondaryUnitType: String,
    onSecondaryUnitTypeChange: (String) -> Unit,
    secondaryUnitRatio: String,
    onSecondaryUnitRatioChange: (String) -> Unit,
    secondaryPackPrice: String,
    onSecondaryPackPriceChange: (String) -> Unit,
    secondaryBarcode: String = "",
    onSecondaryBarcodeChange: (String) -> Unit = {},
    onGenerateSecondaryBarcode: () -> Unit = {},
    onScanSecondaryBarcode: () -> Unit = {},
    wholesaleMinQty: String,
    onWholesaleMinQtyChange: (String) -> Unit,
    wholesalePrice: String,
    onWholesalePriceChange: (String) -> Unit,
    piecesPerBox: String,
    onPiecesPerBoxChange: (String) -> Unit,
    boxPrice: String,
    onBoxPriceChange: (String) -> Unit,
    boxMrp: String,
    onBoxMrpChange: (String) -> Unit,
    bulkUnitType: String,
    onBulkUnitTypeChange: (String) -> Unit,
    bulkQuantity: String,
    onBulkQuantityChange: (String) -> Unit,
    bulkPrice: String,
    onBulkPriceChange: (String) -> Unit,
    bulkMrp: String = "",
    onBulkMrpChange: (String) -> Unit = {},
    bulkBarcode: String = "",
    onBulkBarcodeChange: (String) -> Unit = {},
    onGenerateBulkBarcode: () -> Unit = {},
    onScanBulkBarcode: () -> Unit = {},
    extraBulkTiers: MutableList<EditableBulkTier> = mutableListOf(),
    onGenerateExtraBulkBarcode: (Int) -> Unit = {},
    onScanExtraBulkBarcode: (Int) -> Unit = {},
    isOnlineVisible: Boolean,
    onOnlineVisibleChange: (Boolean) -> Unit,
    onlineMinOrderQty: String,
    onOnlineMinOrderQtyChange: (String) -> Unit,
    onlineMaxOrderQty: String,
    onOnlineMaxOrderQtyChange: (String) -> Unit,
    isMaxOrderClampedByStock: Boolean,
    isMaxOrderAutoSynced: Boolean = true,
    onMatchStockMaxOrder: () -> Unit = {},
    variants: MutableList<EditableBarcodeVariant>,
    fieldErrors: MoreDetailsFieldErrors,
    expandErrorSignal: Int,
    tierRates: TierRates,
    onGenerateVariantBarcode: (Int) -> Unit,
    onGenerateNewVariantBarcode: (() -> String)? = null,
    onScanVariantBarcode: (Int) -> Unit,
    resetKey: Int = 0,
    sectionRequesters: Map<ProductFormErrorField, BringIntoViewRequester> = emptyMap()
) {
    val cleanBaseUnit = unitType.trim().ifBlank { "piece" }
    val baseUnitPlural = ProductFormValidator.pluralizeUnit(cleanBaseUnit)
    val stockDisplay = if (currentStock <= 0.0) "0" else ProductFormValidator.formatCleanNumber(currentStock)
    val variantPresets = remember(cleanBaseUnit) { VariantPackSizeHelper.variantPresetsForBaseUnit(cleanBaseUnit) }
    val bulkPresets = remember(cleanBaseUnit) { VariantPackSizeHelper.bulkPresetsForBaseUnit(cleanBaseUnit) }

    val hasSecondaryValues = secondaryUnitType.isNotBlank() ||
        ProductFormValidator.hasMeaningfulNumericInput(secondaryUnitRatio) ||
        ProductFormValidator.hasMeaningfulNumericInput(secondaryPackPrice) ||
        secondaryBarcode.isNotBlank()
    val hasWholesaleValues = ProductFormValidator.hasMeaningfulNumericInput(wholesalePrice)
    val hasBoxValues = ProductFormValidator.hasMeaningfulNumericInput(piecesPerBox) ||
        ProductFormValidator.hasMeaningfulNumericInput(boxPrice) ||
        ProductFormValidator.hasMeaningfulNumericInput(boxMrp)
    val hasBulkValues = bulkUnitType.isNotBlank() ||
        ProductFormValidator.hasMeaningfulNumericInput(bulkQuantity) ||
        ProductFormValidator.hasMeaningfulNumericInput(bulkPrice) ||
        ProductFormValidator.hasMeaningfulNumericInput(bulkMrp) ||
        bulkBarcode.isNotBlank() ||
        extraBulkTiers.isNotEmpty()
    val hasOnlineValues = isOnlineVisible
    val hasVariantValues = variants.isNotEmpty()

    // Collapsed by default; auto-expand any section that already has values
    var secondaryExpanded by remember(resetKey) { mutableStateOf(hasSecondaryValues) }
    var wholesaleExpanded by remember(resetKey) { mutableStateOf(hasWholesaleValues) }
    var boxExpanded by remember(resetKey) { mutableStateOf(hasBoxValues) }
    var bulkExpanded by remember(resetKey) { mutableStateOf(hasBulkValues) }
    var onlineExpanded by remember(resetKey) { mutableStateOf(hasOnlineValues) }
    var variantsExpanded by remember(resetKey) { mutableStateOf(hasVariantValues) }

    // Auto-expand any section with errors when Save is attempted
    LaunchedEffect(expandErrorSignal) {
        if (expandErrorSignal > 0) {
            if (fieldErrors.hasSecondaryError) secondaryExpanded = true
            if (fieldErrors.hasWholesaleError) wholesaleExpanded = true
            if (fieldErrors.hasBoxError) boxExpanded = true
            if (fieldErrors.hasBulkError) bulkExpanded = true
            if (fieldErrors.hasOnlineError) onlineExpanded = true
            if (fieldErrors.hasVariantsError) variantsExpanded = true
        }
    }

    val primaryNorm = cleanBaseUnit.lowercase(Locale.ROOT)
    val secondaryNorm = secondaryUnitType.trim().lowercase(Locale.ROOT)
    val bulkNorm = bulkUnitType.trim().lowercase(Locale.ROOT)

    val secondaryDisabledUnits = buildSet {
        if (primaryNorm.isNotEmpty()) add(primaryNorm)
        if (bulkNorm.isNotEmpty()) add(bulkNorm)
        if (hasBoxValues) add("box")
    }
    val bulkDisabledUnits = buildSet {
        if (primaryNorm.isNotEmpty()) add(primaryNorm)
        if (secondaryNorm.isNotEmpty()) add(secondaryNorm)
        if (hasBoxValues) add("box")
    }

    fun sectionModifier(field: ProductFormErrorField): Modifier {
        val requester = sectionRequesters[field]
        return if (requester != null) Modifier.bringIntoViewRequester(requester) else Modifier
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 1. Secondary Packaging
        CollapsibleSectionCard(
            title = if (isBn) "সেকেন্ডারি প্যাকেজিং" else "Secondary Packaging",
            summary = ProductFormValidator.formatSecondarySummary(
                secondaryUnitType = secondaryUnitType,
                secondaryUnitRatio = secondaryUnitRatio,
                secondaryPackPrice = secondaryPackPrice,
                baseUnit = cleanBaseUnit,
                isBn = isBn
            ),
            expanded = secondaryExpanded,
            onToggleExpand = { secondaryExpanded = !secondaryExpanded },
            hasValues = hasSecondaryValues,
            hasError = fieldErrors.hasSecondaryError,
            headerTestTag = "section_header_secondary",
            modifier = sectionModifier(ProductFormErrorField.MORE_SECONDARY),
            hintText = if (isBn) {
                "মূল এককের ছোট প্যাকের জন্য ব্যবহার করুন (যেমন ১০ পিসের প্যাকেট)।"
            } else {
                "Small pack of the base unit (e.g. packet of 10 pieces)."
            },
            headerAction = if (hasSecondaryValues || fieldErrors.hasSecondaryError) {
                {
                    TextButton(
                        onClick = {
                            onSecondaryUnitTypeChange("")
                            onSecondaryUnitRatioChange("")
                            onSecondaryPackPriceChange("")
                            onSecondaryBarcodeChange("")
                            secondaryExpanded = false
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(
                            text = if (isBn) "মুছুন" else "Clear",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            } else null
        ) {
            UnitQuickChipRow(
                options = ProductFormValidator.SECONDARY_UNIT_OPTIONS,
                selectedUnit = secondaryUnitType,
                disabledUnits = secondaryDisabledUnits,
                onSelectUnit = onSecondaryUnitTypeChange
            )
            val secLabel = secondaryUnitType.trim().ifBlank { if (isBn) "প্যাক" else "pack" }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactOutlinedTextField(
                    value = secondaryUnitType,
                    onValueChange = onSecondaryUnitTypeChange,
                    label = if (isBn) "প্যাক একক" else "Pack Unit",
                    placeholder = "packet / strip",
                    helperText = if (isBn) "ছোট প্যাকের একক নাম" else "Pack unit name",
                    errorText = fieldErrors.secondaryUnitError,
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("secondary_unit_input")
                )
                CompactOutlinedTextField(
                    value = secondaryUnitRatio,
                    onValueChange = onSecondaryUnitRatioChange,
                    label = if (isBn) "প্যাক প্রতি পরিমাণ" else "Qty per Pack",
                    placeholder = "10",
                    helperText = if (isBn) "প্রতি $secLabel-এ $cleanBaseUnit সংখ্যা" else "Qty in $baseUnitPlural per $secLabel",
                    errorText = fieldErrors.secondaryRatioError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("secondary_ratio_input")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                CompactOutlinedTextField(
                    value = secondaryPackPrice,
                    onValueChange = onSecondaryPackPriceChange,
                    label = if (isBn) "প্যাক দাম ₹" else "Pack Price ₹",
                    placeholder = "95",
                    helperText = if (isBn) "প্রতি $secLabel-এর দাম ₹" else "Pack price ₹ per $secLabel",
                    errorText = fieldErrors.secondaryPackPriceError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("secondary_pack_price_input")
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val perUnit = tierRates.secondaryPerUnitRate
                    val parsedRatio = secondaryUnitRatio.trim().toDoubleOrNull() ?: 0.0
                    val parsedSecPrice = secondaryPackPrice.trim().toDoubleOrNull() ?: 0.0
                    val secMetrics = ProductFormValidator.calculatePackProfitMetrics(
                        packPrice = parsedSecPrice,
                        packQuantity = parsedRatio,
                        baseCostPrice = costPrice,
                        retailSellingPrice = sellingPrice
                    )
                    if (perUnit != null) {
                        val rateStr = String.format(Locale.US, "%.2f", perUnit)
                        val isHigher = tierRates.isSecondaryPackRateHigherThanRetail
                        val pillText = if (isHigher) {
                            val retailStr = String.format(Locale.US, "%.2f", sellingPrice)
                            if (isBn) {
                                "₹$rateStr প্রতি $cleanBaseUnit • একক দামের (₹$retailStr) চেয়ে বেশি!"
                            } else {
                                "₹$rateStr per $cleanBaseUnit • Higher than single rate (₹$retailStr)"
                            }
                        } else {
                            val discSuffix = tierRates.secondaryDiscountVsRetailPercent?.let {
                                " (${String.format(Locale.US, "%.1f", it)}% off)"
                            } ?: ""
                            if (isBn) "₹$rateStr প্রতি $cleanBaseUnit$discSuffix" else "₹$rateStr per $cleanBaseUnit$discSuffix"
                        }
                        RateHintPill(
                            text = pillText,
                            isWarning = isHigher,
                            modifier = Modifier.testTag("secondary_per_unit_preview")
                        )
                        if (secMetrics != null) {
                            RateHintPill(
                                text = ProductFormValidator.formatPackProfitBadgeText(
                                    metrics = secMetrics,
                                    packUnitLabel = secLabel,
                                    baseUnitLabel = cleanBaseUnit,
                                    isBn = isBn
                                ),
                                isWarning = secMetrics.isSellingBelowCost,
                                modifier = Modifier.testTag("secondary_profit_preview")
                            )
                        }
                    } else if (secondaryUnitType.isNotBlank() && parsedRatio >= 2.0) {
                        val cleanRatio = ProductFormValidator.formatCleanNumber(parsedRatio)
                        RateHintPill(
                            text = "1 ${secondaryUnitType.trim()} = $cleanRatio $baseUnitPlural"
                        )
                    } else {
                        Text(
                            text = if (isBn) "প্যাক দাম দিলে প্রতি $cleanBaseUnit দর ও লাভ দেখাবে" else "Auto per-$cleanBaseUnit rate & profit appear here",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            CompactOutlinedTextField(
                value = secondaryBarcode,
                onValueChange = onSecondaryBarcodeChange,
                label = if (isBn) "প্যাক বারকোড" else "Pack Barcode",
                placeholder = if (isBn) "ঐচ্ছিক" else "Optional",
                helperText = if (isBn) "স্ক্যান বা তৈরি করুন (POS-এ ১ প্যাক যোগ হবে)" else "Optional pack barcode (adds 1 pack in POS)",
                errorText = fieldErrors.secondaryBarcodeError,
                modifier = Modifier.fillMaxWidth(),
                fieldModifier = Modifier.testTag("secondary_barcode_input"),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onGenerateSecondaryBarcode,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("generate_secondary_barcode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = if (isBn) "প্যাক বারকোড তৈরি করুন" else "Generate secondary pack barcode",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onScanSecondaryBarcode,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("scan_secondary_barcode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = if (isBn) "প্যাক বারকোড স্ক্যান করুন" else "Scan secondary pack barcode",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            )
        }

        // 2. Wholesale Pricing Tier (No Min Qty field — only Wholesale ₹)
        CollapsibleSectionCard(
            title = if (isBn) "পাইকারি মূল্য স্তর" else "Wholesale Pricing Tier",
            summary = ProductFormValidator.formatWholesaleSummary(
                wholesaleMinQty = wholesaleMinQty,
                wholesalePrice = wholesalePrice,
                baseUnit = cleanBaseUnit,
                isBn = isBn
            ),
            expanded = wholesaleExpanded,
            onToggleExpand = { wholesaleExpanded = !wholesaleExpanded },
            hasValues = hasWholesaleValues,
            hasError = fieldErrors.hasWholesaleError,
            headerTestTag = "section_header_wholesale",
            modifier = sectionModifier(ProductFormErrorField.MORE_WHOLESALE),
            headerAction = if (hasWholesaleValues || fieldErrors.hasWholesaleError) {
                {
                    TextButton(
                        onClick = {
                            onWholesaleMinQtyChange("")
                            onWholesalePriceChange("")
                            wholesaleExpanded = false
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(
                            text = if (isBn) "মুছুন" else "Clear",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            } else null
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                CompactOutlinedTextField(
                    value = wholesalePrice,
                    onValueChange = onWholesalePriceChange,
                    label = if (isBn) "পাইকারি দাম ₹" else "Wholesale ₹",
                    placeholder = "0.00",
                    helperText = if (isBn) "পাইকারি ₹ প্রতি $cleanBaseUnit" else "Wholesale ₹ per $cleanBaseUnit",
                    errorText = fieldErrors.wholesalePriceError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("wholesale_price_input")
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val parsedWholesalePrice = wholesalePrice.trim().toDoubleOrNull() ?: 0.0
                    val wholesaleMetrics = ProductFormValidator.calculatePackProfitMetrics(
                        packPrice = parsedWholesalePrice,
                        packQuantity = 1.0,
                        baseCostPrice = costPrice,
                        retailSellingPrice = sellingPrice
                    )
                    if (wholesaleMetrics != null) {
                        tierRates.wholesaleDiscountVsRetailPercent?.let { disc ->
                            RateHintPill(
                                text = if (isBn) "খুচরা থেকে ${String.format(Locale.US, "%.1f", disc)}% কম"
                                else "${String.format(Locale.US, "%.1f", disc)}% off retail"
                            )
                        }
                        RateHintPill(
                            text = ProductFormValidator.formatPackProfitBadgeText(
                                metrics = wholesaleMetrics,
                                packUnitLabel = cleanBaseUnit,
                                baseUnitLabel = cleanBaseUnit,
                                isBn = isBn,
                                isSingleBaseUnit = true
                            ),
                            isWarning = wholesaleMetrics.isSellingBelowCost,
                            modifier = Modifier.testTag("wholesale_profit_preview")
                        )
                    } else {
                        Text(
                            text = if (isBn) {
                                "পাইকারি দাম দিলে ছাড় ও লাভ দেখাবে"
                            } else {
                                "Auto discount & profit per $cleanBaseUnit appear here"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 3. Box Packaging Tier
        CollapsibleSectionCard(
            title = if (isBn) "বক্স প্যাকেজিং স্তর" else "Box Packaging Tier",
            summary = ProductFormValidator.formatBoxSummary(
                piecesPerBox = piecesPerBox,
                boxPrice = boxPrice,
                boxMrp = boxMrp,
                baseUnit = cleanBaseUnit,
                isBn = isBn
            ),
            expanded = boxExpanded,
            onToggleExpand = { boxExpanded = !boxExpanded },
            hasValues = hasBoxValues,
            hasError = fieldErrors.hasBoxError,
            headerTestTag = "section_header_box",
            modifier = sectionModifier(ProductFormErrorField.MORE_BOX),
            hintText = if (isBn) {
                "নিজস্ব দামে বিক্রি হওয়া বক্স/কেসের জন্য — প্রতি পিসের দর স্বয়ংক্রিয়ভাবে দেখাবে।"
            } else {
                "A case sold at its own price — auto per-$cleanBaseUnit rate shown."
            },
            headerAction = if (hasBoxValues || fieldErrors.hasBoxError) {
                {
                    TextButton(
                        onClick = {
                            onPiecesPerBoxChange("")
                            onBoxPriceChange("")
                            onBoxMrpChange("")
                            boxExpanded = false
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(
                            text = if (isBn) "মুছুন" else "Clear",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            } else null
        ) {
            if (fieldErrors.boxUnitConflictError != null) {
                Text(
                    text = fieldErrors.boxUnitConflictError,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactOutlinedTextField(
                    value = piecesPerBox,
                    onValueChange = onPiecesPerBoxChange,
                    label = if (isBn) "পিস / বক্স" else "Pieces / Box",
                    placeholder = "12",
                    helperText = if (isBn) "প্রতি বক্সে $baseUnitPlural সংখ্যা" else "Qty in $baseUnitPlural per box",
                    errorText = fieldErrors.piecesPerBoxError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("box_pieces_input")
                )
                CompactOutlinedTextField(
                    value = boxPrice,
                    onValueChange = onBoxPriceChange,
                    label = if (isBn) "বক্স দাম ₹" else "Box Price ₹",
                    placeholder = "0.00",
                    helperText = if (isBn) "প্রতি বক্সের বিক্রি দাম ₹" else "Box price ₹ per box",
                    errorText = fieldErrors.boxPriceError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("box_price_input")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                CompactOutlinedTextField(
                    value = boxMrp,
                    onValueChange = onBoxMrpChange,
                    label = if (isBn) "বক্স MRP ₹" else "Box MRP ₹",
                    placeholder = "0.00",
                    helperText = if (isBn) "প্রতি বক্সের MRP ₹ (ঐচ্ছিক)" else "MRP ₹ per box (optional)",
                    errorText = fieldErrors.boxMrpError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("box_mrp_input")
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val rate = tierRates.boxPerPieceRate
                    val parsedBoxPieces = piecesPerBox.trim().toIntOrNull() ?: 0
                    val parsedBoxPrice = boxPrice.trim().toDoubleOrNull() ?: 0.0
                    val boxMetrics = ProductFormValidator.calculatePackProfitMetrics(
                        packPrice = parsedBoxPrice,
                        packQuantity = parsedBoxPieces.toDouble(),
                        baseCostPrice = costPrice,
                        retailSellingPrice = sellingPrice
                    )
                    if (rate != null) {
                        val rateStr = String.format(Locale.US, "%.2f", rate)
                        val isHigher = tierRates.isBoxRateHigherThanRetail
                        val pillText = if (isHigher) {
                            val retailStr = String.format(Locale.US, "%.2f", sellingPrice)
                            if (isBn) {
                                "₹$rateStr প্রতি $cleanBaseUnit • একক দামের (₹$retailStr) চেয়ে বেশি!"
                            } else {
                                "₹$rateStr per $cleanBaseUnit • Higher than single rate (₹$retailStr)"
                            }
                        } else {
                            val discSuffix = tierRates.boxDiscountVsRetailPercent?.let {
                                " (${String.format(Locale.US, "%.0f", it)}% off)"
                            } ?: ""
                            if (isBn) "₹$rateStr প্রতি $cleanBaseUnit$discSuffix" else "₹$rateStr per $cleanBaseUnit$discSuffix"
                        }
                        RateHintPill(
                            text = pillText,
                            isWarning = isHigher,
                            modifier = Modifier.testTag("box_per_unit_preview")
                        )
                        if (boxMetrics != null) {
                            RateHintPill(
                                text = ProductFormValidator.formatPackProfitBadgeText(
                                    metrics = boxMetrics,
                                    packUnitLabel = if (isBn) "বক্স" else "box",
                                    baseUnitLabel = cleanBaseUnit,
                                    isBn = isBn
                                ),
                                isWarning = boxMetrics.isSellingBelowCost,
                                modifier = Modifier.testTag("box_profit_preview")
                            )
                        }
                    } else {
                        Text(
                            text = if (isBn) "পিস ও দাম দিলে প্রতি $cleanBaseUnit দর ও লাভ দেখাবে" else "Auto per-$cleanBaseUnit rate & profit appear here",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4. Bulk / Pack Packaging Tiers (supports fractional qty like 0.5 kg packet + multiple tiers + optional MRP & Barcode)
        CollapsibleSectionCard(
            title = if (isBn) "বাল্ক ও প্যাক স্তর" else "Bulk & Pack Tiers",
            summary = ProductFormValidator.formatBulkSummary(
                bulkUnitType = bulkUnitType,
                bulkQuantity = bulkQuantity,
                bulkPrice = bulkPrice,
                baseUnit = cleanBaseUnit,
                isBn = isBn,
                extraTierCount = extraBulkTiers.size
            ),
            expanded = bulkExpanded,
            onToggleExpand = { bulkExpanded = !bulkExpanded },
            hasValues = hasBulkValues,
            hasError = fieldErrors.hasBulkError,
            headerTestTag = "section_header_bulk",
            modifier = sectionModifier(ProductFormErrorField.MORE_BULK),
            hintText = if (isBn) {
                "যেকোনো প্যাক বা বাল্ক স্তর দিন — যেমন 0.5 kg packet, 5 kg bag, 25 kg sack।"
            } else {
                "Add fractional packs or wholesale tiers (e.g. 0.5 kg packet, 5 kg bag, 25 kg sack)."
            },
            headerAction = if (hasBulkValues || fieldErrors.hasBulkError) {
                {
                    TextButton(
                        onClick = {
                            onBulkUnitTypeChange("")
                            onBulkQuantityChange("")
                            onBulkPriceChange("")
                            onBulkMrpChange("")
                            onBulkBarcodeChange("")
                            extraBulkTiers.clear()
                            bulkExpanded = false
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(
                            text = if (isBn) "মুছুন" else "Clear",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            } else null
        ) {
            Text(
                text = if (isBn) "প্রাথমিক প্যাক / বাল্ক স্তর (#১)" else "Primary Pack / Bulk Tier (#1)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            PackPresetChipRow(
                presets = bulkPresets,
                activeBasePackQty = bulkQuantity.trim().toDoubleOrNull(),
                activeUnitLabel = bulkUnitType,
                isBn = isBn,
                onSelectPreset = { preset ->
                    val currentQty = bulkQuantity.trim().toDoubleOrNull() ?: 0.0
                    val currentPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0
                    val currentMrpVal = bulkMrp.trim().toDoubleOrNull() ?: 0.0
                    val shouldScalePrice = bulkPrice.isBlank() ||
                        (currentQty > 0.0 && VariantPackSizeHelper.matchesScaledPrice(currentPrice, sellingPrice, currentQty))
                    val shouldScaleMrp = bulkMrp.isBlank() ||
                        (currentQty > 0.0 && VariantPackSizeHelper.matchesScaledPrice(currentMrpVal, mrp, currentQty))
                    onBulkUnitTypeChange(preset.unitLabel)
                    onBulkQuantityChange(ProductFormValidator.formatCleanNumber(preset.basePackQty))
                    if (shouldScalePrice && sellingPrice > 0.0) {
                        onBulkPriceChange(VariantPackSizeHelper.formatScaledPrice(sellingPrice, preset.basePackQty))
                    }
                    if (shouldScaleMrp && mrp > 0.0) {
                        onBulkMrpChange(VariantPackSizeHelper.formatScaledPrice(mrp, preset.basePackQty))
                    }
                },
                tagPrefix = "form_primary_bulk_preset"
            )
            UnitQuickChipRow(
                options = ProductFormValidator.BULK_UNIT_OPTIONS,
                selectedUnit = bulkUnitType,
                disabledUnits = bulkDisabledUnits,
                onSelectUnit = onBulkUnitTypeChange
            )
            val bulkLabel = bulkUnitType.trim().ifBlank { if (isBn) "প্যাক" else "packet" }
            CompactOutlinedTextField(
                value = bulkUnitType,
                onValueChange = onBulkUnitTypeChange,
                label = if (isBn) "প্যাক / বাল্ক একক" else "Pack / Bulk Unit",
                placeholder = "packet / pouch / bag / carton",
                helperText = if (isBn) "প্যাক বা বাল্ক এককের নাম" else "Pack or bulk unit (e.g. packet, pouch, bag, carton)",
                errorText = fieldErrors.bulkUnitError,
                modifier = Modifier.fillMaxWidth(),
                fieldModifier = Modifier.testTag("bulk_unit_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactOutlinedTextField(
                    value = bulkQuantity,
                    onValueChange = { qtyText ->
                        val prevQty = bulkQuantity.trim().toDoubleOrNull() ?: 0.0
                        val prevPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0
                        val prevMrpVal = bulkMrp.trim().toDoubleOrNull() ?: 0.0
                        val shouldScalePrice = bulkPrice.isBlank() ||
                            (prevQty > 0.0 && VariantPackSizeHelper.matchesScaledPrice(prevPrice, sellingPrice, prevQty))
                        val shouldScaleMrp = bulkMrp.isBlank() ||
                            (prevQty > 0.0 && VariantPackSizeHelper.matchesScaledPrice(prevMrpVal, mrp, prevQty))
                        onBulkQuantityChange(qtyText)
                        val parsed = qtyText.trim().toDoubleOrNull()
                        if (parsed != null && parsed > 0.0) {
                            if (shouldScalePrice && sellingPrice > 0.0) {
                                onBulkPriceChange(VariantPackSizeHelper.formatScaledPrice(sellingPrice, parsed))
                            }
                            if (shouldScaleMrp && mrp > 0.0) {
                                onBulkMrpChange(VariantPackSizeHelper.formatScaledPrice(mrp, parsed))
                            }
                        }
                    },
                    label = if (isBn) "প্যাক / বাল্ক পরিমাণ" else "Bulk Qty",
                    placeholder = "0.5 or 24",
                    helperText = if (isBn) "প্রতি $bulkLabel-এ $cleanBaseUnit (যেমন 0.5 বা 24)" else "Qty in $cleanBaseUnit per $bulkLabel (e.g. 0.5, 5, 24)",
                    errorText = fieldErrors.bulkQtyError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("bulk_qty_input")
                )
                CompactOutlinedTextField(
                    value = bulkPrice,
                    onValueChange = onBulkPriceChange,
                    label = if (isBn) "প্যাক / বাল্ক দাম ₹" else "Bulk Price ₹",
                    placeholder = "0.00",
                    helperText = if (isBn) "প্রতি $bulkLabel-এর মোট দাম ₹" else "Price ₹ per $bulkLabel",
                    errorText = fieldErrors.bulkPriceError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("bulk_price_input")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactOutlinedTextField(
                    value = bulkMrp,
                    onValueChange = onBulkMrpChange,
                    label = if (isBn) "প্যাক MRP ₹" else "Pack MRP ₹",
                    placeholder = "Optional",
                    helperText = if (isBn) "ঐচ্ছিক MRP ₹" else "Optional MRP ₹",
                    errorText = fieldErrors.bulkMrpError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(0.85f),
                    fieldModifier = Modifier.testTag("bulk_mrp_input")
                )
                CompactOutlinedTextField(
                    value = bulkBarcode,
                    onValueChange = onBulkBarcodeChange,
                    label = if (isBn) "প্যাক বারকোড" else "Pack Barcode",
                    placeholder = "Optional",
                    helperText = if (isBn) "স্ক্যান বা তৈরি করুন" else "Optional pack barcode",
                    errorText = fieldErrors.bulkBarcodeError,
                    modifier = Modifier.weight(1.35f),
                    fieldModifier = Modifier.testTag("bulk_barcode_input"),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onGenerateBulkBarcode,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = if (isBn) "প্যাক বারকোড তৈরি করুন" else "Generate pack barcode",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onScanBulkBarcode,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCodeScanner,
                                    contentDescription = if (isBn) "প্যাক বারকোড স্ক্যান করুন" else "Scan pack barcode",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                )
            }
            tierRates.bulkPerUnitRate?.let { rate ->
                val rateStr = String.format(Locale.US, "%.2f", rate)
                val isHigher = tierRates.isBulkRateHigherThanRetail
                val pillText = if (isHigher) {
                    val retailStr = String.format(Locale.US, "%.2f", sellingPrice)
                    if (isBn) {
                        "₹$rateStr প্রতি $cleanBaseUnit • একক দামের (₹$retailStr) চেয়ে বেশি!"
                    } else {
                        "₹$rateStr per $cleanBaseUnit • Higher than single rate (₹$retailStr)"
                    }
                } else {
                    val discSuffix = tierRates.bulkDiscountVsRetailPercent?.let {
                        " (${String.format(Locale.US, "%.1f", it)}% off retail)"
                    } ?: ""
                    if (isBn) "₹$rateStr প্রতি $cleanBaseUnit$discSuffix" else "₹$rateStr per $cleanBaseUnit$discSuffix"
                }
                RateHintPill(
                    text = pillText,
                    isWarning = isHigher,
                    modifier = Modifier.testTag("bulk_per_unit_preview")
                )
                val parsedBulkQty = bulkQuantity.trim().toDoubleOrNull() ?: 0.0
                val parsedBulkPrice = bulkPrice.trim().toDoubleOrNull() ?: 0.0
                val bulkMetrics = ProductFormValidator.calculatePackProfitMetrics(
                    packPrice = parsedBulkPrice,
                    packQuantity = parsedBulkQty,
                    baseCostPrice = costPrice,
                    retailSellingPrice = sellingPrice
                )
                if (bulkMetrics != null) {
                    RateHintPill(
                        text = ProductFormValidator.formatPackProfitBadgeText(
                            metrics = bulkMetrics,
                            packUnitLabel = bulkLabel,
                            baseUnitLabel = cleanBaseUnit,
                            isBn = isBn,
                            isSingleBaseUnit = abs(parsedBulkQty - 1.0) <= 1e-4,
                            packQuantity = parsedBulkQty
                        ),
                        isWarning = bulkMetrics.isSellingBelowCost,
                        modifier = Modifier.testTag("bulk_profit_preview")
                    )
                }
            }

            // Additional Bulk / Pack Tiers (#2, #3...)
            extraBulkTiers.forEachIndexed { tierIdx, tier ->
                val tUnitErr = fieldErrors.extraBulkUnitErrors[tierIdx]
                val tQtyErr = fieldErrors.extraBulkQtyErrors[tierIdx]
                val tPriceErr = fieldErrors.extraBulkPriceErrors[tierIdx]
                val tMrpErr = fieldErrors.extraBulkMrpErrors[tierIdx]
                val tBarcodeErr = fieldErrors.extraBulkBarcodeErrors[tierIdx]
                val tierHasError = tUnitErr != null || tQtyErr != null || tPriceErr != null || tMrpErr != null || tBarcodeErr != null
                val tierLabel = tier.unitType.trim().ifBlank { if (isBn) "প্যাক" else "pack" }
                val parsedTierQty = tier.quantityText.trim().toDoubleOrNull() ?: 0.0
                val parsedTierPrice = tier.priceText.trim().toDoubleOrNull() ?: 0.0

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (tierHasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBn) "অতিরিক্ত প্যাক / বাল্ক স্তর #${tierIdx + 2}" else "Additional Pack / Bulk Tier #${tierIdx + 2}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = { extraBulkTiers.removeAt(tierIdx) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = if (isBn) "স্তর মুছুন" else "Delete bulk tier",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        PackPresetChipRow(
                            presets = bulkPresets,
                            activeBasePackQty = tier.quantityText.trim().toDoubleOrNull(),
                            activeUnitLabel = tier.unitType,
                            isBn = isBn,
                            onSelectPreset = { preset ->
                                extraBulkTiers[tierIdx] = tier.applyPreset(
                                    preset = preset,
                                    baseSell = sellingPrice,
                                    baseMrp = mrp
                                )
                            },
                            tagPrefix = "form_extra_bulk_${tierIdx}_preset"
                        )

                        UnitQuickChipRow(
                            options = ProductFormValidator.BULK_UNIT_OPTIONS,
                            selectedUnit = tier.unitType,
                            disabledUnits = setOf(primaryNorm),
                            onSelectUnit = { u -> extraBulkTiers[tierIdx] = tier.copy(unitType = u) }
                        )

                        CompactOutlinedTextField(
                            value = tier.unitType,
                            onValueChange = { extraBulkTiers[tierIdx] = tier.copy(unitType = it) },
                            label = if (isBn) "প্যাক / বাল্ক একক *" else "Pack / Bulk Unit *",
                            placeholder = "bag / sack / jar / packet",
                            errorText = tUnitErr,
                            modifier = Modifier.fillMaxWidth(),
                            fieldModifier = Modifier.testTag("extra_bulk_unit_input_$tierIdx")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactOutlinedTextField(
                                value = tier.quantityText,
                                onValueChange = { qtyText ->
                                    extraBulkTiers[tierIdx] = tier.onQuantityChanged(
                                        newQtyText = qtyText,
                                        baseSell = sellingPrice,
                                        baseMrp = mrp
                                    )
                                },
                                label = if (isBn) "পরিমাণ ($cleanBaseUnit) *" else "Qty ($cleanBaseUnit) *",
                                placeholder = "0.5 or 5",
                                helperText = if (isBn) "প্রতি $tierLabel-এ $cleanBaseUnit" else "$cleanBaseUnit per $tierLabel",
                                errorText = tQtyErr,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                fieldModifier = Modifier.testTag("extra_bulk_qty_input_$tierIdx")
                            )
                            CompactOutlinedTextField(
                                value = tier.priceText,
                                onValueChange = { priceText ->
                                    extraBulkTiers[tierIdx] = tier.onPriceChanged(priceText, sellingPrice)
                                },
                                label = if (isBn) "দাম ₹ *" else "Price ₹ *",
                                placeholder = "0.00",
                                helperText = if (isBn) "প্রতি $tierLabel দাম ₹" else "Price ₹ per $tierLabel",
                                errorText = tPriceErr,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                fieldModifier = Modifier.testTag("extra_bulk_price_input_$tierIdx")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactOutlinedTextField(
                                value = tier.mrpText,
                                onValueChange = { mrpText ->
                                    extraBulkTiers[tierIdx] = tier.onMrpChanged(mrpText, mrp)
                                },
                                label = if (isBn) "প্যাক MRP ₹" else "Pack MRP ₹",
                                placeholder = "Optional",
                                errorText = tMrpErr,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(0.85f)
                            )
                            CompactOutlinedTextField(
                                value = tier.barcode,
                                onValueChange = { extraBulkTiers[tierIdx] = tier.copy(barcode = it) },
                                label = if (isBn) "প্যাক বারকোড" else "Pack Barcode",
                                placeholder = "Optional",
                                errorText = tBarcodeErr,
                                modifier = Modifier.weight(1.35f),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onGenerateExtraBulkBarcode(tierIdx) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = if (isBn) "বারকোড তৈরি করুন" else "Generate tier barcode",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onScanExtraBulkBarcode(tierIdx) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.QrCodeScanner,
                                                contentDescription = if (isBn) "বারকোড স্ক্যান করুন" else "Scan tier barcode",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            )
                        }

                        if (parsedTierQty > 0.0 && parsedTierPrice > 0.0) {
                            val perUnit = parsedTierPrice / parsedTierQty
                            val rateStr = String.format(Locale.US, "%.2f", perUnit)
                            val isHigher = sellingPrice > 0.0 && perUnit > sellingPrice + 1e-4
                            val discSuffix = if (!isHigher && sellingPrice > 0.0 && perUnit < sellingPrice) {
                                val pct = ((sellingPrice - perUnit) / sellingPrice) * 100.0
                                " (${String.format(Locale.US, "%.1f", pct)}% off)"
                            } else ""
                            RateHintPill(
                                text = if (isBn) "₹$rateStr প্রতি $cleanBaseUnit$discSuffix" else "₹$rateStr per $cleanBaseUnit$discSuffix",
                                isWarning = isHigher
                            )
                            val extraMetrics = ProductFormValidator.calculatePackProfitMetrics(
                                packPrice = parsedTierPrice,
                                packQuantity = parsedTierQty,
                                baseCostPrice = costPrice,
                                retailSellingPrice = sellingPrice
                            )
                            if (extraMetrics != null) {
                                RateHintPill(
                                    text = ProductFormValidator.formatPackProfitBadgeText(
                                        metrics = extraMetrics,
                                        packUnitLabel = tierLabel,
                                        baseUnitLabel = cleanBaseUnit,
                                        isBn = isBn,
                                        isSingleBaseUnit = abs(parsedTierQty - 1.0) <= 1e-4,
                                        packQuantity = parsedTierQty
                                    ),
                                    isWarning = extraMetrics.isSellingBelowCost,
                                    modifier = Modifier.testTag("extra_bulk_profit_preview_$tierIdx")
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    bulkExpanded = true
                    extraBulkTiers.add(EditableBulkTier())
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("add_extra_bulk_tier_button"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "+ আরেকটি প্যাক / বাল্ক স্তর যোগ করুন" else "+ Add Another Pack / Bulk Tier",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 5. Online Storefront
        CollapsibleSectionCard(
            title = if (isBn) "অনলাইন স্টোরফ্রন্ট" else "Online Storefront",
            summary = ProductFormValidator.formatOnlineSummary(
                isOnlineVisible = isOnlineVisible,
                minOrderQty = onlineMinOrderQty,
                maxOrderQty = onlineMaxOrderQty,
                baseUnit = cleanBaseUnit,
                isBn = isBn
            ),
            expanded = onlineExpanded,
            onToggleExpand = { onlineExpanded = !onlineExpanded },
            hasValues = hasOnlineValues,
            hasError = fieldErrors.hasOnlineError,
            headerTestTag = "section_header_online",
            modifier = sectionModifier(ProductFormErrorField.MORE_ONLINE)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isBn) "অনলাইনে দেখান" else "Show in Online Store",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        val appColors = MaterialTheme.appColors
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isOnlineVisible) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                appColors.subtleSurface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isOnlineVisible) MaterialTheme.colorScheme.primary else appColors.cardBorder
                            )
                        ) {
                            Text(
                                text = if (isOnlineVisible) {
                                    if (isBn) "চালু" else "ON"
                                } else {
                                    if (isBn) "বন্ধ" else "OFF"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isOnlineVisible) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    appColors.textSecondary
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isBn) "গ্রাহক ক্যাটালগে অর্ডার করতে পারবে" else "Allow customers to order online",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val switchColors = MaterialTheme.appColors
                Switch(
                    checked = isOnlineVisible,
                    onCheckedChange = onOnlineVisibleChange,
                    modifier = Modifier.testTag("online_store_visible_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        checkedBorderColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = switchColors.textSecondary,
                        uncheckedTrackColor = switchColors.subtleSurface,
                        uncheckedBorderColor = switchColors.cardBorder
                    )
                )
            }
            if (isOnlineVisible) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactOutlinedTextField(
                        value = onlineMinOrderQty,
                        onValueChange = onOnlineMinOrderQtyChange,
                        label = if (isBn) "সর্বনিম্ন অর্ডার" else "Min Order Qty",
                        helperText = if (isBn) "সর্বনিম্ন অর্ডার ($baseUnitPlural)" else "Min order in $baseUnitPlural",
                        errorText = fieldErrors.onlineMinOrderError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        fieldModifier = Modifier.testTag("online_min_order_input")
                    )
                    CompactOutlinedTextField(
                        value = onlineMaxOrderQty,
                        onValueChange = onOnlineMaxOrderQtyChange,
                        label = if (isBn) "সর্বোচ্চ অর্ডার" else "Max Order Qty",
                        helperText = if (isMaxOrderAutoSynced) {
                            if (isBn) "স্টকের সাথে স্বয়ংক্রিয় মিল ($stockDisplay $baseUnitPlural)"
                            else "Auto-matches stock ($stockDisplay $baseUnitPlural)"
                        } else {
                            if (isBn) "কাস্টম সীমা (স্টক: $stockDisplay $baseUnitPlural)"
                            else "Custom limit (stock: $stockDisplay $baseUnitPlural)"
                        },
                        warningText = if (isMaxOrderClampedByStock) {
                            if (isBn) "স্টক দ্বারা সীমাবদ্ধ ($stockDisplay $baseUnitPlural)" else "Limited by stock ($stockDisplay $baseUnitPlural)"
                        } else null,
                        errorText = fieldErrors.onlineMaxOrderError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        fieldModifier = Modifier.testTag("online_max_order_input")
                    )
                }
                if (!isMaxOrderAutoSynced) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onMatchStockMaxOrder,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("match_stock_max_order_button")
                        ) {
                            Text(
                                text = if (isBn) "স্টকের সমান করুন ($stockDisplay)" else "Match Stock ($stockDisplay)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // 6. Barcode Variants
        CollapsibleSectionCard(
            title = if (isBn) "বারকোড ভেরিয়েন্ট (${variants.size})" else "Barcode Variants (${variants.size})",
            summary = ProductFormValidator.formatVariantsSummary(
                variantNames = variants.map { it.name },
                isBn = isBn
            ),
            expanded = variantsExpanded,
            onToggleExpand = { variantsExpanded = !variantsExpanded },
            hasValues = hasVariantValues,
            hasError = fieldErrors.hasVariantsError,
            headerTestTag = "section_header_variants",
            modifier = sectionModifier(ProductFormErrorField.MORE_VARIANTS),
            headerAction = {
                OutlinedButton(
                    onClick = {
                        variantsExpanded = true
                        val autoBarcode = onGenerateNewVariantBarcode?.invoke().orEmpty()
                        variants.add(
                            EditableBarcodeVariant.createNew(
                                barcode = autoBarcode,
                                baseUnit = cleanBaseUnit,
                                baseSell = sellingPrice,
                                baseCost = costPrice,
                                baseMrp = mrp
                            )
                        )
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("add_variant_button"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isBn) "ভেরিয়েন্ট" else "Add Variant", fontSize = 12.sp)
                }
            }
        ) {
            if (variants.isEmpty()) {
                Text(
                    text = if (isBn) "একই পণ্যের ভিন্ন স্বাদ বা প্যাকের জন্য ভেরিয়েন্ট যোগ করুন।" else "Add variants for different flavors, weights, or pack barcodes.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                variants.forEachIndexed { index, variant ->
                    val conflictMsg = fieldErrors.variantBarcodeErrors[index]
                    val nameErr = fieldErrors.variantNameErrors[index]
                    val priceErr = fieldErrors.variantPriceErrors[index]
                    val costMrpErr = fieldErrors.variantCostMrpErrors[index]
                    val packQtyErr = fieldErrors.variantPackQtyErrors[index]
                    val cardHasError = conflictMsg != null || nameErr != null || priceErr != null || costMrpErr != null || packQtyErr != null
                    val parsedPackQty = variant.packQtyText.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
                    val variantUnitDisplay = variant.unitLabel.trim().ifBlank { cleanBaseUnit }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (cardHasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${index + 1} ${variant.name.ifBlank { if (isBn) "নতুন ভেরিয়েন্ট" else "New Variant" }}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { variants.removeAt(index) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = if (isBn) "ভেরিয়েন্ট মুছুন" else "Delete variant",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            CompactOutlinedTextField(
                                value = variant.name,
                                onValueChange = { variants[index] = variant.copy(name = it) },
                                label = if (isBn) "ভেরিয়েন্টের নাম *" else "Variant Name *",
                                placeholder = "e.g. 500g Pouch / Masala 50g",
                                helperText = if (isBn) "স্বাদ, ওজন বা প্যাকের নাম" else "Flavor, weight, or pack label",
                                errorText = nameErr,
                                modifier = Modifier.fillMaxWidth()
                            )

                            CompactOutlinedTextField(
                                value = variant.barcode,
                                onValueChange = { variants[index] = variant.copy(barcode = it) },
                                label = if (isBn) "ভেরিয়েন্ট বারকোড" else "Variant Barcode",
                                helperText = if (isBn) "ভেরিয়েন্টের নিজস্ব বারকোড" else "Unique variant barcode",
                                errorText = conflictMsg,
                                modifier = Modifier.fillMaxWidth(),
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onGenerateVariantBarcode(index) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = if (isBn) "বারকোড তৈরি করুন" else "Generate variant barcode",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onScanVariantBarcode(index) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.QrCodeScanner,
                                                contentDescription = if (isBn) "বারকোড স্ক্যান করুন" else "Scan variant barcode",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            )

                            PackPresetChipRow(
                                presets = variantPresets,
                                activeBasePackQty = variant.packQtyText.trim().toDoubleOrNull(),
                                activeUnitLabel = variant.unitLabel,
                                isBn = isBn,
                                onSelectPreset = { preset ->
                                    variants[index] = variant.applyPreset(
                                        preset = preset,
                                        baseUnit = cleanBaseUnit,
                                        baseSell = sellingPrice,
                                        baseCost = costPrice,
                                        baseMrp = mrp
                                    )
                                },
                                tagPrefix = "form_variant_${index}_preset"
                            )

                            UnitQuickChipRow(
                                options = ProductFormValidator.VARIANT_UNIT_OPTIONS,
                                selectedUnit = variant.unitLabel,
                                onSelectUnit = { u ->
                                    variants[index] = variant.onUnitChanged(u, cleanBaseUnit)
                                }
                            )

                            val isSubUnit = VariantPackSizeHelper.isSubUnitConverted(variant.unitLabel, cleanBaseUnit)
                            val qtyFieldUnit = if (isSubUnit) variant.unitLabel.trim() else cleanBaseUnit
                            val packDescriptor = VariantPackSizeHelper.formatPackUnitDescriptor(
                                basePackQty = parsedPackQty,
                                unitLabel = variant.unitLabel,
                                baseUnit = cleanBaseUnit,
                                isBn = isBn
                            )
                            val packPriceHelper = VariantPackSizeHelper.formatPackPriceHelper(
                                basePackQty = parsedPackQty,
                                unitLabel = variant.unitLabel,
                                baseUnit = cleanBaseUnit,
                                isBn = isBn
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CompactOutlinedTextField(
                                    value = variant.unitLabel,
                                    onValueChange = { u -> variants[index] = variant.onUnitChanged(u, cleanBaseUnit) },
                                    label = if (isBn) "ভেরিয়েন্ট একক" else "Variant Unit",
                                    placeholder = cleanBaseUnit,
                                    helperText = if (isSubUnit) {
                                        if (isBn) "স্বয়ংক্রিয় $cleanBaseUnit রূপান্তর" else "Auto-converts to $cleanBaseUnit"
                                    } else {
                                        if (isBn) "ঐচ্ছিক (যেমন packet, pouch)" else "Optional (e.g. packet, pouch)"
                                    },
                                    modifier = Modifier.weight(1f),
                                    fieldModifier = Modifier.testTag("variant_unit_input_$index")
                                )
                                CompactOutlinedTextField(
                                    value = variant.displayQtyText,
                                    onValueChange = { qtyText ->
                                        variants[index] = variant.onDisplayQtyChanged(
                                            newDisplayText = qtyText,
                                            baseUnit = cleanBaseUnit,
                                            baseSell = sellingPrice,
                                            baseCost = costPrice,
                                            baseMrp = mrp
                                        )
                                    },
                                    label = if (isBn) "প্যাক পরিমাণ ($qtyFieldUnit)" else "Pack Qty ($qtyFieldUnit)",
                                    placeholder = if (isSubUnit) "250 or 500" else "1 or 0.5",
                                    helperText = ProductVariantParser.formatStockMultiplierLabel(parsedPackQty, cleanBaseUnit, isBn),
                                    errorText = packQtyErr,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f),
                                    fieldModifier = Modifier.testTag("variant_pack_qty_input_$index")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CompactOutlinedTextField(
                                    value = variant.sellingPriceText,
                                    onValueChange = { variants[index] = variant.onSellingPriceChanged(it, sellingPrice) },
                                    label = if (isBn) "বিক্রি ₹ *" else "Sell ₹ *",
                                    helperText = packPriceHelper,
                                    errorText = priceErr,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                CompactOutlinedTextField(
                                    value = variant.costPriceText,
                                    onValueChange = { variants[index] = variant.onCostPriceChanged(it, costPrice) },
                                    label = if (isBn) "কেনা ₹" else "Cost ₹",
                                    helperText = packPriceHelper,
                                    errorText = costMrpErr,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            VariantPricingResetChip(
                                variant = variant,
                                baseSell = sellingPrice,
                                baseCost = costPrice,
                                baseMrp = mrp,
                                isBn = isBn,
                                onFixUnscaledCost = {
                                    variants[index] = variant.fixCostToScaled(costPrice)
                                },
                                onResetAllToScaled = {
                                    variants[index] = variant.resetPricesToScaled(
                                        baseSell = sellingPrice,
                                        baseCost = costPrice,
                                        baseMrp = mrp
                                    )
                                }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                CompactOutlinedTextField(
                                    value = variant.mrpText,
                                    onValueChange = { variants[index] = variant.onMrpChanged(it, mrp) },
                                    label = "MRP ₹",
                                    helperText = packPriceHelper,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                val vSell = variant.sellingPriceText.toDoubleOrNull() ?: 0.0
                                val vCost = variant.costPriceText.toDoubleOrNull() ?: 0.0
                                val effectiveBaseCost = when {
                                    vCost > 0.0 -> vCost / parsedPackQty
                                    costPrice > 0.0 -> costPrice
                                    else -> 0.0
                                }
                                val variantProfitMetrics = ProductFormValidator.calculatePackProfitMetrics(
                                    packPrice = vSell,
                                    packQuantity = parsedPackQty,
                                    baseCostPrice = effectiveBaseCost,
                                    retailSellingPrice = sellingPrice
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (variantProfitMetrics != null) {
                                        val isSingle = abs(parsedPackQty - 1.0) <= 1e-4
                                        RateHintPill(
                                            text = ProductFormValidator.formatPackProfitBadgeText(
                                                metrics = variantProfitMetrics,
                                                packUnitLabel = packDescriptor,
                                                baseUnitLabel = cleanBaseUnit,
                                                isBn = isBn,
                                                isSingleBaseUnit = isSingle,
                                                packQuantity = parsedPackQty
                                            ),
                                            isWarning = variantProfitMetrics.isSellingBelowCost,
                                            modifier = Modifier.testTag("variant_profit_preview_$index")
                                        )
                                    }
                                    val perBase = ProductVariantParser.formatRatePerBaseUnit(vSell, parsedPackQty, cleanBaseUnit)
                                    if (perBase != null && abs(parsedPackQty - 1.0) > 1e-4) {
                                        RateHintPill(
                                            text = "${ProductVariantParser.formatStockMultiplierLabel(parsedPackQty, cleanBaseUnit, isBn)} • $perBase"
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

@Composable
internal fun RateHintPill(
    text: String,
    isWarning: Boolean = false,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = if (isWarning) appColors.lightRedTint else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isWarning) Icons.Default.WarningAmber else Icons.Default.Info,
                contentDescription = null,
                tint = if (isWarning) appColors.dangerAccent else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isWarning) appColors.dangerAccent else MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
