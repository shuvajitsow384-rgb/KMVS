package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.appColors
import com.example.util.ExpiryUrgency
import com.example.util.ExpiryUtils
import com.example.util.PackSizePreset
import com.example.util.PhotoCompressor
import com.example.util.PricingMetrics
import com.example.util.ProductFormValidator
import com.example.util.ProductVariantRecord
import com.example.util.VariantPackSizeHelper
import java.util.Locale
import kotlin.math.abs

data class EditableBarcodeVariant(
    val barcode: String = "",
    val name: String = "",
    val sellingPriceText: String = "",
    val costPriceText: String = "",
    val mrpText: String = "",
    val packQtyText: String = "1",
    val unitLabel: String = "",
    val displayQtyText: String = packQtyText,
    val isSellAutoScaled: Boolean = true,
    val isCostAutoScaled: Boolean = true,
    val isMrpAutoScaled: Boolean = true
) {
    fun effectiveBasePackQty(): Double {
        return packQtyText.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
    }

    fun applyPreset(
        preset: PackSizePreset,
        baseUnit: String,
        baseSell: Double,
        baseCost: Double,
        baseMrp: Double
    ): EditableBarcodeVariant {
        val nextName = if (VariantPackSizeHelper.isPresetDerivedName(name, baseUnit)) {
            preset.suggestedName
        } else {
            name
        }
        val nextBaseQty = preset.basePackQty
        return copy(
            name = nextName,
            unitLabel = preset.unitLabel,
            displayQtyText = ProductFormValidator.formatCleanNumber(preset.displayQty),
            packQtyText = ProductFormValidator.formatCleanNumber(nextBaseQty),
            sellingPriceText = if (isSellAutoScaled && baseSell > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseSell, nextBaseQty)
            } else sellingPriceText,
            costPriceText = if (isCostAutoScaled && baseCost > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseCost, nextBaseQty)
            } else costPriceText,
            mrpText = if (isMrpAutoScaled && baseMrp > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseMrp, nextBaseQty)
            } else mrpText
        )
    }

    fun onUnitChanged(
        newUnit: String,
        baseUnit: String
    ): EditableBarcodeVariant {
        val currentBaseQty = packQtyText.trim().toDoubleOrNull()?.takeIf { it > 0.0 }
        val nextDisplayText = if (currentBaseQty != null) {
            VariantPackSizeHelper.formatDisplayQtyForUnit(currentBaseQty, newUnit, baseUnit)
                .ifBlank { displayQtyText }
        } else {
            displayQtyText
        }
        return copy(
            unitLabel = newUnit,
            displayQtyText = nextDisplayText
        )
    }

    fun onDisplayQtyChanged(
        newDisplayText: String,
        baseUnit: String,
        baseSell: Double,
        baseCost: Double,
        baseMrp: Double
    ): EditableBarcodeVariant {
        val typed = newDisplayText.trim().toDoubleOrNull()
        if (typed == null || typed <= 0.0) {
            val fallbackPackQty = when {
                newDisplayText.isBlank() -> ""
                !VariantPackSizeHelper.isSubUnitConverted(unitLabel, baseUnit) -> newDisplayText
                else -> ""
            }
            return copy(
                displayQtyText = newDisplayText,
                packQtyText = fallbackPackQty
            )
        }
        val nextBaseQty = VariantPackSizeHelper.displayQtyToBasePackQty(typed, unitLabel, baseUnit)
        val nextPackText = ProductFormValidator.formatCleanNumber(nextBaseQty)
        return copy(
            displayQtyText = newDisplayText,
            packQtyText = nextPackText,
            sellingPriceText = if (isSellAutoScaled && baseSell > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseSell, nextBaseQty)
            } else sellingPriceText,
            costPriceText = if (isCostAutoScaled && baseCost > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseCost, nextBaseQty)
            } else costPriceText,
            mrpText = if (isMrpAutoScaled && baseMrp > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseMrp, nextBaseQty)
            } else mrpText
        )
    }

    fun onSellingPriceChanged(newText: String, baseSell: Double): EditableBarcodeVariant {
        val qty = effectiveBasePackQty()
        val parsed = newText.trim().toDoubleOrNull()
        val matchesAuto = newText.isBlank() || (parsed != null && VariantPackSizeHelper.matchesScaledPrice(parsed, baseSell, qty))
        return copy(sellingPriceText = newText, isSellAutoScaled = matchesAuto)
    }

    fun onCostPriceChanged(newText: String, baseCost: Double): EditableBarcodeVariant {
        val qty = effectiveBasePackQty()
        val parsed = newText.trim().toDoubleOrNull()
        val matchesAuto = newText.isBlank() || (parsed != null && VariantPackSizeHelper.matchesScaledPrice(parsed, baseCost, qty))
        return copy(costPriceText = newText, isCostAutoScaled = matchesAuto)
    }

    fun onMrpChanged(newText: String, baseMrp: Double): EditableBarcodeVariant {
        val qty = effectiveBasePackQty()
        val parsed = newText.trim().toDoubleOrNull()
        val matchesAuto = newText.isBlank() || (parsed != null && VariantPackSizeHelper.matchesScaledPrice(parsed, baseMrp, qty))
        return copy(mrpText = newText, isMrpAutoScaled = matchesAuto)
    }

    fun resetPricesToScaled(
        baseSell: Double,
        baseCost: Double,
        baseMrp: Double
    ): EditableBarcodeVariant {
        val qty = effectiveBasePackQty()
        return copy(
            sellingPriceText = if (baseSell > 0.0) VariantPackSizeHelper.formatScaledPrice(baseSell, qty) else sellingPriceText,
            costPriceText = if (baseCost > 0.0) VariantPackSizeHelper.formatScaledPrice(baseCost, qty) else costPriceText,
            mrpText = if (baseMrp > 0.0) VariantPackSizeHelper.formatScaledPrice(baseMrp, qty) else mrpText,
            isSellAutoScaled = true,
            isCostAutoScaled = true,
            isMrpAutoScaled = true
        )
    }

    fun fixCostToScaled(baseCost: Double): EditableBarcodeVariant {
        val qty = effectiveBasePackQty()
        return copy(
            costPriceText = if (baseCost > 0.0) VariantPackSizeHelper.formatScaledPrice(baseCost, qty) else costPriceText,
            isCostAutoScaled = true
        )
    }

    companion object {
        fun fromRecord(
            rec: ProductVariantRecord,
            baseUnit: String,
            baseSell: Double,
            baseCost: Double,
            baseMrp: Double
        ): EditableBarcodeVariant {
            val baseQty = rec.effectivePackQty()
            val packQtyStr = ProductFormValidator.formatCleanNumber(baseQty).ifBlank { "1" }
            val displayQtyStr = VariantPackSizeHelper.formatDisplayQtyForUnit(baseQty, rec.unitLabel, baseUnit)
                .ifBlank { packQtyStr }
            val isSellAuto = rec.unitPrice <= 0.0 || VariantPackSizeHelper.matchesScaledPrice(rec.unitPrice, baseSell, baseQty)
            val isCostAuto = rec.costPrice <= 0.0 || VariantPackSizeHelper.matchesScaledPrice(rec.costPrice, baseCost, baseQty)
            val isMrpAuto = rec.mrp <= 0.0 || VariantPackSizeHelper.matchesScaledPrice(rec.mrp, baseMrp, baseQty)
            return EditableBarcodeVariant(
                barcode = rec.barcode,
                name = rec.name,
                sellingPriceText = ProductFormValidator.formatCleanNumber(rec.unitPrice),
                costPriceText = ProductFormValidator.formatCostCleanNumber(rec.costPrice),
                mrpText = ProductFormValidator.formatCleanNumber(rec.mrp),
                packQtyText = packQtyStr,
                unitLabel = rec.unitLabel,
                displayQtyText = displayQtyStr,
                isSellAutoScaled = isSellAuto,
                isCostAutoScaled = isCostAuto,
                isMrpAutoScaled = isMrpAuto
            )
        }

        fun createNew(
            barcode: String,
            baseUnit: String,
            baseSell: Double,
            baseCost: Double,
            baseMrp: Double
        ): EditableBarcodeVariant {
            val cleanBase = baseUnit.trim().ifBlank { "piece" }
            return EditableBarcodeVariant(
                barcode = barcode,
                name = "",
                sellingPriceText = VariantPackSizeHelper.formatScaledPrice(baseSell, 1.0),
                costPriceText = VariantPackSizeHelper.formatScaledPrice(baseCost, 1.0),
                mrpText = VariantPackSizeHelper.formatScaledPrice(baseMrp, 1.0),
                packQtyText = "1",
                unitLabel = cleanBase,
                displayQtyText = "1",
                isSellAutoScaled = true,
                isCostAutoScaled = true,
                isMrpAutoScaled = true
            )
        }
    }
}

data class EditableBulkTier(
    val unitType: String = "",
    val quantityText: String = "",
    val priceText: String = "",
    val mrpText: String = "",
    val barcode: String = "",
    val isPriceAutoScaled: Boolean = true,
    val isMrpAutoScaled: Boolean = true
) {
    fun applyPreset(
        preset: PackSizePreset,
        baseSell: Double,
        baseMrp: Double
    ): EditableBulkTier {
        val nextQty = preset.basePackQty
        return copy(
            unitType = preset.unitLabel,
            quantityText = ProductFormValidator.formatCleanNumber(nextQty),
            priceText = if ((isPriceAutoScaled || priceText.isBlank()) && baseSell > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseSell, nextQty)
            } else priceText,
            mrpText = if ((isMrpAutoScaled || mrpText.isBlank()) && baseMrp > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseMrp, nextQty)
            } else mrpText
        )
    }

    fun onQuantityChanged(
        newQtyText: String,
        baseSell: Double,
        baseMrp: Double
    ): EditableBulkTier {
        val parsed = newQtyText.trim().toDoubleOrNull()
        if (parsed == null || parsed <= 0.0) {
            return copy(quantityText = newQtyText)
        }
        return copy(
            quantityText = newQtyText,
            priceText = if (isPriceAutoScaled && baseSell > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseSell, parsed)
            } else priceText,
            mrpText = if (isMrpAutoScaled && baseMrp > 0.0) {
                VariantPackSizeHelper.formatScaledPrice(baseMrp, parsed)
            } else mrpText
        )
    }

    fun onPriceChanged(newPriceText: String, baseSell: Double): EditableBulkTier {
        val qty = quantityText.trim().toDoubleOrNull() ?: 0.0
        val parsed = newPriceText.trim().toDoubleOrNull()
        val matchesAuto = newPriceText.isBlank() ||
            (qty > 0.0 && parsed != null && VariantPackSizeHelper.matchesScaledPrice(parsed, baseSell, qty))
        return copy(priceText = newPriceText, isPriceAutoScaled = matchesAuto)
    }

    fun onMrpChanged(newMrpText: String, baseMrp: Double): EditableBulkTier {
        val qty = quantityText.trim().toDoubleOrNull() ?: 0.0
        val parsed = newMrpText.trim().toDoubleOrNull()
        val matchesAuto = newMrpText.isBlank() ||
            (qty > 0.0 && parsed != null && VariantPackSizeHelper.matchesScaledPrice(parsed, baseMrp, qty))
        return copy(mrpText = newMrpText, isMrpAutoScaled = matchesAuto)
    }
}

/**
 * Crisp white grouped card used across the Add/Edit Product form to visually separate
 * logical input sections on a soft neutral backdrop.
 */
@Composable
internal fun ProductFormSectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.appColors.cardSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        shadowElevation = 0.5.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailingBadge != null) {
                    trailingBadge()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                content()
            }
        }
    }
}

/**
 * Compact live profit margin pill displayed in the Pricing section header as soon as
 * Selling and Cost/MRP values are entered.
 */
@Composable
internal fun PricingMarginHeaderPill(
    metrics: PricingMetrics,
    sellingPrice: Double,
    isBn: Boolean
) {
    if (sellingPrice <= 0.0 || (!metrics.hasCost && !metrics.hasMrp)) return
    val appColors = MaterialTheme.appColors
    val isAlert = metrics.isSellingBelowCost || metrics.isSellingAboveMrp
    val bgColor = if (isAlert) appColors.lightRedTint else appColors.lightGreenTint
    val fgColor = if (isAlert) appColors.dangerAccent else appColors.successGreen
    val labelText = when {
        metrics.isSellingBelowCost -> if (isBn) "কেনা দামের কম" else "Below Cost"
        metrics.isSellingAboveMrp -> if (isBn) "MRP-এর বেশি" else "Above MRP"
        metrics.hasCost -> {
            val profitStr = String.format(Locale.US, "%.0f", metrics.profitAmount)
            val marginStr = String.format(Locale.US, "%.1f", metrics.marginPercent)
            "+₹$profitStr ($marginStr%)"
        }
        metrics.hasMrp && metrics.customerSavingsAmount > 0.0 -> {
            val discStr = String.format(Locale.US, "%.0f", metrics.discountFromMrpPercent)
            if (isBn) "$discStr% ছাড়" else "$discStr% off MRP"
        }
        else -> return
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(1.dp, fgColor.copy(alpha = 0.25f)),
        modifier = Modifier.testTag("pricing_header_margin_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = when {
                    isAlert -> Icons.Default.WarningAmber
                    metrics.profitAmount >= 0 -> Icons.Default.TrendingUp
                    else -> Icons.Default.TrendingDown
                },
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = labelText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun ProductPhotoSection(
    imageUri: String,
    isBn: Boolean,
    cameraPermissionNotice: String?,
    onCaptureFromCamera: () -> Unit,
    onPickFromGallery: () -> Unit,
    onClearPhoto: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (imageUri.isNotBlank()) MaterialTheme.appColors.elevatedSurface
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (imageUri.isNotBlank()) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable(onClick = onPickFromGallery),
                contentAlignment = Alignment.Center
            ) {
                if (imageUri.isNotBlank()) {
                    SafeBase64OrAsyncImage(
                        imageData = imageUri,
                        contentDescription = if (isBn) "পণ্যের ছবি" else "Product image",
                        modifier = Modifier.size(68.dp),
                        contentScale = ContentScale.Crop,
                        maxDimensionPx = 256,
                        preferRgb565 = true,
                        fallbackContent = {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = if (isBn) "ছবি যোগ করুন" else "Add product photo",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = if (isBn) "ছবি যোগ করুন" else "Add product photo",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (imageUri.isNotBlank()) {
                        if (isBn) "পণ্যের ছবি সংযুক্ত আছে" else "Product photo attached"
                    } else {
                        if (isBn) "POS ও অনলাইন স্টোরের জন্য ছবি যোগ করুন" else "Add a clear photo for POS & Online Store"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onCaptureFromCamera,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .testTag("product_photo_camera_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "ক্যামেরা" else "Camera",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onPickFromGallery,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .testTag("product_photo_gallery_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBn) "গ্যালারি" else "Gallery",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (imageUri.isNotBlank()) {
                        IconButton(
                            onClick = onClearPhoto,
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("product_photo_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = if (isBn) "ছবি মুছুন" else "Remove photo",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        if (cameraPermissionNotice != null) {
            Text(
                text = cameraPermissionNotice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
internal fun OnlineVisibilityQuickToggleRow(
    isOnlineVisible: Boolean,
    isBn: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isOnlineVisible) appColors.lightGreenTint.copy(alpha = 0.65f) else appColors.subtleSurface,
        border = BorderStroke(
            1.dp,
            if (isOnlineVisible) appColors.successGreen.copy(alpha = 0.35f) else appColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onToggle(!isOnlineVisible) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isOnlineVisible) appColors.successGreen.copy(alpha = 0.14f) else appColors.elevatedSurface,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Storefront,
                        contentDescription = null,
                        tint = if (isOnlineVisible) appColors.successGreen else appColors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isBn) "অনলাইন স্টোরে দেখান" else "Show in Online Store",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isOnlineVisible) appColors.successGreen.copy(alpha = 0.15f) else appColors.lightGoldTint
                    ) {
                        Text(
                            text = if (isOnlineVisible) {
                                if (isBn) "চালু" else "LIVE ON WEB"
                            } else {
                                if (isBn) "লুকানো" else "HIDDEN"
                            },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isOnlineVisible) appColors.successGreen else appColors.warningAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = if (isOnlineVisible) {
                        if (isBn) "গ্রাহক ওয়েব শপ থেকে অর্ডার করতে পারবেন" else "Customers can browse & order on web shop"
                    } else {
                        if (isBn) "ওয়েব শপে লুকানো — শুধুমাত্র POS-এ বিক্রয়ের জন্য" else "Hidden on web shop — POS only"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = isOnlineVisible,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("quick_online_visible_switch"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = appColors.successGreen,
                    checkedBorderColor = appColors.successGreen,
                    uncheckedThumbColor = appColors.textSecondary,
                    uncheckedTrackColor = appColors.subtleSurface,
                    uncheckedBorderColor = appColors.cardBorder
                )
            )
        }
    }
}

/**
 * Wrapping unit chip group (never scrolls sideways) where every chip starts fully visible,
 * the active chip shows a solid filled primary color + leading check icon, and units
 * already used in another packaging section are visibly disabled.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnitQuickChipRow(
    options: List<String>,
    selectedUnit: String,
    onSelectUnit: (String) -> Unit,
    modifier: Modifier = Modifier,
    disabledUnits: Set<String> = emptySet(),
    tagPrefix: String = "unit_chip"
) {
    val normalizedDisabled = remember(disabledUnits) {
        disabledUnits.map { it.trim().lowercase(Locale.ROOT) }.toSet()
    }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { option ->
            val optNorm = option.trim().lowercase(Locale.ROOT)
            val selected = selectedUnit.trim().equals(option, ignoreCase = true)
            val isDisabled = !selected && optNorm in normalizedDisabled
            val containerColor = when {
                selected -> MaterialTheme.colorScheme.primary
                isDisabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.surface
            }
            val contentColor = when {
                selected -> MaterialTheme.colorScheme.onPrimary
                isDisabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                else -> MaterialTheme.colorScheme.onSurface
            }
            val borderColor = when {
                selected -> MaterialTheme.colorScheme.primary
                isDisabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
            }

            Surface(
                shape = RoundedCornerShape(9.dp),
                color = containerColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(enabled = !isDisabled) { onSelectUnit(option) }
                    .testTag("${tagPrefix}_$optNorm")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = option,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * One-tap pack size preset chips (e.g. `250 ml`, `500 ml`, `1 L` or `250 gm`, `500 gm`, `1 kg`)
 * tailored to the product's base unit. Tapping a preset atomically sets unit, pack qty,
 * stock deduction, and proportionally scaled prices.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackPresetChipRow(
    presets: List<PackSizePreset>,
    activeBasePackQty: Double?,
    activeUnitLabel: String,
    isBn: Boolean,
    onSelectPreset: (PackSizePreset) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "pack_preset"
) {
    if (presets.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = if (isBn) "দ্রুত প্যাক সাইজ" else "Quick Pack Sizes",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEach { preset ->
                val isSelected = activeBasePackQty != null &&
                    abs(activeBasePackQty - preset.basePackQty) <= 1e-4 &&
                    (activeUnitLabel.isBlank() || activeUnitLabel.trim().equals(preset.unitLabel, ignoreCase = true))
                val containerColor = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.appColors.elevatedSurface
                }
                val contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                val borderColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
                val safeTag = preset.label.lowercase(Locale.ROOT).replace(" ", "_")

                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = containerColor,
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelectPreset(preset) }
                        .testTag("${tagPrefix}_$safeTag")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = preset.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact one-tap action chip shown beneath a variant's price row when:
 *  - An existing/typed cost looks unscaled at 1x base cost (amber warning fix chip), OR
 *  - The user manually overrode Sell/Cost/MRP and may want to snap back to proportional pricing.
 */
@Composable
internal fun VariantPricingResetChip(
    variant: EditableBarcodeVariant,
    baseSell: Double,
    baseCost: Double,
    baseMrp: Double,
    isBn: Boolean,
    onFixUnscaledCost: () -> Unit,
    onResetAllToScaled: () -> Unit,
    modifier: Modifier = Modifier
) {
    val parsedQty = variant.effectiveBasePackQty()
    val enteredSell = variant.sellingPriceText.trim().toDoubleOrNull() ?: 0.0
    val enteredCost = variant.costPriceText.trim().toDoubleOrNull() ?: 0.0
    val unscaledCostDetected = VariantPackSizeHelper.isLikelyUnscaledCost(
        enteredCost = enteredCost,
        enteredSell = enteredSell,
        basePackQty = parsedQty,
        baseCostPrice = baseCost,
        baseSellingPrice = baseSell
    )
    val expectedSell = VariantPackSizeHelper.formatScaledPrice(baseSell, parsedQty)
    val expectedCost = VariantPackSizeHelper.formatScaledPrice(baseCost, parsedQty)
    val isManuallyOverridden = (baseSell > 0.0 && !variant.isSellAutoScaled) ||
        (baseCost > 0.0 && !variant.isCostAutoScaled) ||
        (baseMrp > 0.0 && !variant.isMrpAutoScaled)

    if (unscaledCostDetected && expectedCost.isNotBlank()) {
        val appColors = MaterialTheme.appColors
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = appColors.warningAccent.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.55f)),
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(9.dp))
                .clickable(onClick = onFixUnscaledCost)
                .testTag("fix_unscaled_variant_cost_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = appColors.warningAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isBn) {
                        "কেনা দাম পুরো এককের মতো লাগছে • ₹$expectedCost করুন"
                    } else {
                        "Cost looks unscaled • Tap to auto-fix to ₹$expectedCost"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    } else if (isManuallyOverridden && (expectedSell.isNotBlank() || expectedCost.isNotBlank())) {
        val summaryParts = buildList {
            if (expectedSell.isNotBlank()) add(if (isBn) "বিক্রি ₹$expectedSell" else "Sell ₹$expectedSell")
            if (expectedCost.isNotBlank()) add(if (isBn) "কেনা ₹$expectedCost" else "Cost ₹$expectedCost")
        }.joinToString(" • ")
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = MaterialTheme.appColors.elevatedSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable(onClick = onResetAllToScaled)
                .testTag("reset_variant_scaled_prices_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (isBn) "অনুপাতে রিসেট ($summaryParts)" else "Auto-scale ($summaryParts)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
internal fun LivePricingInsightsCard(
    metrics: PricingMetrics,
    sellingPrice: Double,
    isBn: Boolean
) {
    val showCard = sellingPrice > 0.0 && (metrics.hasCost || metrics.hasMrp)
    AnimatedVisibility(visible = showCard) {
        val appColors = MaterialTheme.appColors
        val hasRedAlert = metrics.isSellingBelowCost || metrics.isSellingAboveMrp
        val bgColor = if (hasRedAlert) {
            appColors.lightRedTint
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        }
        val contentColor = if (hasRedAlert) {
            appColors.dangerAccent
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_pricing_preview_card"),
            shape = RoundedCornerShape(12.dp),
            color = bgColor,
            border = BorderStroke(
                1.dp,
                if (hasRedAlert) appColors.dangerAccent else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (metrics.hasCost) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.testTag("pricing_margin_text")
                    ) {
                        Icon(
                            imageVector = if (metrics.profitAmount >= 0) Icons.Default.TrendingUp else Icons.Default.TrendingDown,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(15.dp)
                        )
                        val profitStr = String.format(Locale.US, "%.2f", metrics.profitAmount)
                        val marginStr = String.format(Locale.US, "%.1f", metrics.marginPercent)
                        Text(
                            text = if (isBn) {
                                "মার্জিন: ₹$profitStr ($marginStr%)"
                            } else {
                                "Margin: ₹$profitStr ($marginStr%)"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )
                    }
                }

                if (metrics.hasMrp && metrics.customerSavingsAmount > 0.0) {
                    val saveStr = String.format(Locale.US, "%.2f", metrics.customerSavingsAmount)
                    val discStr = String.format(Locale.US, "%.1f", metrics.discountFromMrpPercent)
                    Text(
                        text = if (isBn) {
                            "গ্রাহকের সাশ্রয় ₹$saveStr (MRP থেকে $discStr% ছাড়)"
                        } else {
                            "Customer saves ₹$saveStr ($discStr% off MRP)"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasRedAlert) contentColor else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("pricing_savings_text")
                    )
                }

                if (metrics.isSellingBelowCost) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("pricing_below_cost_warning")
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = appColors.dangerAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isBn) {
                                "বিক্রি দাম কেনা দামের চেয়ে কম"
                            } else {
                                "Selling is below cost"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent
                        )
                    }
                }

                if (metrics.isSellingAboveMrp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("pricing_above_mrp_warning")
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = appColors.dangerAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isBn) {
                                "বিক্রি দাম MRP-এর চেয়ে বেশি"
                            } else {
                                "Selling price exceeds MRP"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.dangerAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExpiryDateFieldWithPresets(
    expiryDate: String,
    onExpiryChange: (String) -> Unit,
    onOpenDatePicker: () -> Unit,
    isBn: Boolean,
    errorText: String? = null,
    modifier: Modifier = Modifier
) {
    ProductExpiryDetailCard(
        expiryDate = expiryDate,
        onExpiryChange = onExpiryChange,
        isBn = isBn,
        showBatchField = false,
        errorText = errorText,
        accentColor = MaterialTheme.colorScheme.primary,
        externalDatePickerTrigger = onOpenDatePicker,
        testTags = ExpiryDetailTestTags(
            expiryField = "product_expiry_input",
            calendarButton = "product_expiry_calendar_button",
            clearIcon = "product_expiry_clear_icon",
            clearChip = "expiry_clear_button",
            presetPrefix = "expiry_preset_",
            warningBanner = "product_expiry_warning_banner"
        ),
        modifier = modifier
    )
}
