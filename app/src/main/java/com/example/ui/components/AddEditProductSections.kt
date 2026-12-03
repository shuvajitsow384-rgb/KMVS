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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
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
import com.example.util.PhotoCompressor
import com.example.util.PricingMetrics
import com.example.util.ProductFormValidator
import java.util.Locale

data class EditableBarcodeVariant(
    val barcode: String = "",
    val name: String = "",
    val sellingPriceText: String = "",
    val costPriceText: String = "",
    val mrpText: String = "",
    val packQtyText: String = "1",
    val unitLabel: String = ""
)

data class EditableBulkTier(
    val unitType: String = "",
    val quantityText: String = "",
    val priceText: String = "",
    val mrpText: String = "",
    val barcode: String = ""
)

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
