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
import com.example.util.TierRates
import java.util.Locale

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
    secondaryUnitType: String,
    onSecondaryUnitTypeChange: (String) -> Unit,
    secondaryUnitRatio: String,
    onSecondaryUnitRatioChange: (String) -> Unit,
    secondaryPackPrice: String,
    onSecondaryPackPriceChange: (String) -> Unit,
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
    isOnlineVisible: Boolean,
    onOnlineVisibleChange: (Boolean) -> Unit,
    onlineMinOrderQty: String,
    onOnlineMinOrderQtyChange: (String) -> Unit,
    onlineMaxOrderQty: String,
    onOnlineMaxOrderQtyChange: (String) -> Unit,
    isMaxOrderClampedByStock: Boolean,
    variants: MutableList<EditableBarcodeVariant>,
    fieldErrors: MoreDetailsFieldErrors,
    expandErrorSignal: Int,
    tierRates: TierRates,
    onGenerateVariantBarcode: (Int) -> Unit,
    onScanVariantBarcode: (Int) -> Unit,
    resetKey: Int = 0,
    sectionRequesters: Map<ProductFormErrorField, BringIntoViewRequester> = emptyMap()
) {
    val cleanBaseUnit = unitType.trim().ifBlank { "piece" }
    val baseUnitPlural = ProductFormValidator.pluralizeUnit(cleanBaseUnit)
    val stockDisplay = if (currentStock <= 0.0) "0" else ProductFormValidator.formatCleanNumber(currentStock)

    val hasSecondaryValues = secondaryUnitType.isNotBlank() ||
        secondaryUnitRatio.isNotBlank() ||
        secondaryPackPrice.isNotBlank()
    val hasWholesaleValues = wholesaleMinQty.isNotBlank() || wholesalePrice.isNotBlank()
    val hasBoxValues = piecesPerBox.isNotBlank() || boxPrice.isNotBlank() || boxMrp.isNotBlank()
    val hasBulkValues = bulkUnitType.isNotBlank() || bulkQuantity.isNotBlank() || bulkPrice.isNotBlank()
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
            }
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
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp)
                ) {
                    val perUnit = tierRates.secondaryPerUnitRate
                    val parsedRatio = secondaryUnitRatio.trim().toDoubleOrNull() ?: 0.0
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
                            if (isBn) "₹$rateStr প্রতি $cleanBaseUnit" else "₹$rateStr per $cleanBaseUnit"
                        }
                        RateHintPill(
                            text = pillText,
                            isWarning = isHigher,
                            modifier = Modifier.testTag("secondary_per_unit_preview")
                        )
                    } else if (secondaryUnitType.isNotBlank() && parsedRatio >= 2.0) {
                        val cleanRatio = ProductFormValidator.formatCleanNumber(parsedRatio)
                        RateHintPill(
                            text = "1 ${secondaryUnitType.trim()} = $cleanRatio $baseUnitPlural"
                        )
                    } else {
                        Text(
                            text = if (isBn) "প্যাক দাম দিলে প্রতি $cleanBaseUnit দর দেখাবে" else "Auto per-$cleanBaseUnit rate appears here",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 2. Wholesale Pricing Tier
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
            modifier = sectionModifier(ProductFormErrorField.MORE_WHOLESALE)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactOutlinedTextField(
                    value = wholesaleMinQty,
                    onValueChange = onWholesaleMinQtyChange,
                    label = if (isBn) "ন্যূনতম পরিমাণ" else "Min Qty",
                    placeholder = "10",
                    helperText = if (isBn) "ন্যূনতম পরিমাণ ($baseUnitPlural)" else "Min Qty in $baseUnitPlural",
                    errorText = fieldErrors.wholesaleMinQtyError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("wholesale_min_qty_input")
                )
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
            }
            if (tierRates.wholesaleDiscountVsRetailPercent != null || tierRates.wholesaleProfitPerUnit != null) {
                val parts = buildList {
                    tierRates.wholesaleDiscountVsRetailPercent?.let {
                        add(
                            if (isBn) "খুচরা থেকে ${String.format(Locale.US, "%.1f", it)}% কম"
                            else "${String.format(Locale.US, "%.1f", it)}% off retail"
                        )
                    }
                    tierRates.wholesaleProfitPerUnit?.let {
                        val pStr = String.format(Locale.US, "%.2f", it)
                        add(if (isBn) "লাভ ₹$pStr/$cleanBaseUnit" else "Profit ₹$pStr/$cleanBaseUnit")
                    }
                }
                if (parts.isNotEmpty()) {
                    RateHintPill(
                        text = parts.joinToString(" • "),
                        isWarning = (tierRates.wholesaleProfitPerUnit ?: 0.0) < 0.0
                    )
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
            }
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
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp)
                ) {
                    val rate = tierRates.boxPerPieceRate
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
                    } else {
                        Text(
                            text = if (isBn) "পিস ও দাম দিলে প্রতি $cleanBaseUnit হিসাব দেখাবে" else "Auto per-$cleanBaseUnit rate appears here",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4. Bulk Packaging Tier
        CollapsibleSectionCard(
            title = if (isBn) "বাল্ক প্যাকেজিং স্তর" else "Bulk Packaging Tier",
            summary = ProductFormValidator.formatBulkSummary(
                bulkUnitType = bulkUnitType,
                bulkQuantity = bulkQuantity,
                bulkPrice = bulkPrice,
                baseUnit = cleanBaseUnit,
                isBn = isBn
            ),
            expanded = bulkExpanded,
            onToggleExpand = { bulkExpanded = !bulkExpanded },
            hasValues = hasBulkValues,
            hasError = fieldErrors.hasBulkError,
            headerTestTag = "section_header_bulk",
            modifier = sectionModifier(ProductFormErrorField.MORE_BULK),
            hintText = if (isBn) {
                "পাইকারি কার্টন, বস্তা বা বড় বান্ডিলের জন্য ব্যবহার করুন।"
            } else {
                "Wholesale cartons, sacks, or large trade packs."
            }
        ) {
            UnitQuickChipRow(
                options = ProductFormValidator.BULK_UNIT_OPTIONS,
                selectedUnit = bulkUnitType,
                disabledUnits = bulkDisabledUnits,
                onSelectUnit = onBulkUnitTypeChange
            )
            val bulkLabel = bulkUnitType.trim().ifBlank { if (isBn) "বাল্ক" else "carton" }
            CompactOutlinedTextField(
                value = bulkUnitType,
                onValueChange = onBulkUnitTypeChange,
                label = if (isBn) "বাল্ক একক" else "Bulk Unit",
                placeholder = "carton / sack / bundle",
                helperText = if (isBn) "পাইকারি প্যাকের একক নাম" else "Wholesale unit name (e.g. carton, sack)",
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
                    onValueChange = onBulkQuantityChange,
                    label = if (isBn) "বাল্ক পরিমাণ" else "Bulk Qty",
                    placeholder = "24",
                    helperText = if (isBn) "প্রতি $bulkLabel-এ $baseUnitPlural সংখ্যা" else "Qty in $baseUnitPlural per $bulkLabel",
                    errorText = fieldErrors.bulkQtyError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("bulk_qty_input")
                )
                CompactOutlinedTextField(
                    value = bulkPrice,
                    onValueChange = onBulkPriceChange,
                    label = if (isBn) "বাল্ক দাম ₹" else "Bulk Price ₹",
                    placeholder = "0.00",
                    helperText = if (isBn) "প্রতি $bulkLabel-এর মোট দাম ₹" else "Bulk price ₹ per $bulkLabel",
                    errorText = fieldErrors.bulkPriceError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    fieldModifier = Modifier.testTag("bulk_price_input")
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
                        helperText = if (isBn) "সর্বোচ্চ অর্ডার ($baseUnitPlural, স্টক: $stockDisplay)" else "Max order in $baseUnitPlural (stock: $stockDisplay)",
                        warningText = if (isMaxOrderClampedByStock) {
                            if (isBn) "স্টক দ্বারা সীমাবদ্ধ ($stockDisplay $baseUnitPlural)" else "Limited by stock ($stockDisplay $baseUnitPlural)"
                        } else null,
                        errorText = fieldErrors.onlineMaxOrderError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        fieldModifier = Modifier.testTag("online_max_order_input")
                    )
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
                        variants.add(
                            EditableBarcodeVariant(
                                name = "",
                                barcode = "",
                                sellingPriceText = if (sellingPrice > 0) ProductFormValidator.formatCleanNumber(sellingPrice) else "",
                                costPriceText = if (costPrice > 0) ProductFormValidator.formatCleanNumber(costPrice) else ""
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
                    val cardHasError = conflictMsg != null || nameErr != null || priceErr != null || costMrpErr != null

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
                                placeholder = "e.g. Masala 50g",
                                helperText = if (isBn) "স্বাদ, ওজন বা প্যাকের নাম" else "Flavor, weight or pack label",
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

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CompactOutlinedTextField(
                                    value = variant.sellingPriceText,
                                    onValueChange = { variants[index] = variant.copy(sellingPriceText = it) },
                                    label = if (isBn) "বিক্রি ₹ *" else "Sell ₹ *",
                                    helperText = if (isBn) "বিক্রি ₹ প্রতি $cleanBaseUnit" else "Selling ₹ per $cleanBaseUnit",
                                    errorText = priceErr,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                CompactOutlinedTextField(
                                    value = variant.costPriceText,
                                    onValueChange = { variants[index] = variant.copy(costPriceText = it) },
                                    label = if (isBn) "কেনা ₹" else "Cost ₹",
                                    helperText = if (isBn) "কেনা ₹ প্রতি $cleanBaseUnit" else "Cost ₹ per $cleanBaseUnit",
                                    errorText = costMrpErr,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                CompactOutlinedTextField(
                                    value = variant.mrpText,
                                    onValueChange = { variants[index] = variant.copy(mrpText = it) },
                                    label = "MRP ₹",
                                    helperText = if (isBn) "MRP ₹ প্রতি $cleanBaseUnit" else "MRP ₹ per $cleanBaseUnit",
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                val vSell = variant.sellingPriceText.toDoubleOrNull() ?: 0.0
                                val vCost = variant.costPriceText.toDoubleOrNull() ?: 0.0
                                val vMrp = variant.mrpText.toDoubleOrNull() ?: 0.0
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 4.dp)
                                ) {
                                    if (vSell > 0.0 && vCost > 0.0) {
                                        val vMetrics = ProductFormValidator.calculatePricingMetrics(vSell, vCost, vMrp)
                                        val pStr = String.format(Locale.US, "%.2f", vMetrics.profitAmount)
                                        val mStr = String.format(Locale.US, "%.0f", vMetrics.marginPercent)
                                        RateHintPill(
                                            text = if (isBn) "লাভ: ₹$pStr ($mStr%)" else "Profit: ₹$pStr ($mStr%)",
                                            isWarning = vMetrics.isSellingBelowCost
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
