package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PosSuccessGreen
import com.example.ui.theme.appColors
import com.example.util.PosProductUiModel

private val CompactCardShape = RoundedCornerShape(10.dp)
private val CompactThumbShape = RoundedCornerShape(8.dp)
private val CompactBadgeShape = RoundedCornerShape(5.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosCompactProductCard(
    model: PosProductUiModel,
    cartQtyText: String?,
    isBn: Boolean,
    isPinned: Boolean,
    onCardTapAdd: (PosProductUiModel) -> Unit,
    onIncrement: (PosProductUiModel) -> Unit,
    onDecrement: (PosProductUiModel) -> Unit,
    onLongPressQty: (PosProductUiModel) -> Unit,
    onTogglePin: (PosProductUiModel) -> Unit,
    onEditProduct: (PosProductUiModel) -> Unit,
    onViewStock: (PosProductUiModel) -> Unit,
    modifier: Modifier = Modifier
) {
    val product = model.product
    val appColors = MaterialTheme.appColors
    val haptics = LocalHapticFeedback.current
    val isInCart = cartQtyText != null
    val isOutOfStock = model.isOutOfStock
    val isLowStock = model.isLowStock
    val showOutOfStockAlert = isOutOfStock && !product.lowStockDismissed
    val hasPhoto = product.imageUri.isNotBlank()
    val hasVariants = model.variants.isNotEmpty()
    var showLongPressMenu by remember(product.id) { mutableStateOf(false) }

    val stockDotColor = when {
        showOutOfStockAlert -> appColors.dangerAccent
        isLowStock -> appColors.warningAccent
        isOutOfStock -> appColors.textMuted
        else -> appColors.successGreen
    }
    val stockBadgeBg = when {
        showOutOfStockAlert -> appColors.lightRedTint
        isLowStock -> appColors.lightGoldTint
        isOutOfStock -> appColors.elevatedSurface
        else -> appColors.lightGreenTint
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Card(
            shape = CompactCardShape,
            colors = CardDefaults.cardColors(
                containerColor = if (isInCart) {
                    appColors.lightGreenTint.copy(alpha = 0.28f)
                } else {
                    appColors.cardSurface
                }
            ),
            border = if (isInCart) {
                BorderStroke(1.75.dp, MaterialTheme.colorScheme.primary)
            } else {
                BorderStroke(1.dp, appColors.cardBorder)
            },
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .clip(CompactCardShape)
                .combinedClickable(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCardTapAdd(model)
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showLongPressMenu = true
                    }
                )
                .testTag("pos_product_${product.id}")
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 7.dp, vertical = 6.dp)
            ) {
                val cardMaxWidth = maxWidth
                val isWideRowCard = cardMaxWidth >= 235.dp
                val contentAlpha = if (showOutOfStockAlert) 0.70f else 1f

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left 56dp thumbnail or initial letter placeholder
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .graphicsLayer { alpha = contentAlpha }
                            .clip(CompactThumbShape)
                            .background(
                                if (hasPhoto) appColors.elevatedSurface
                                else MaterialTheme.colorScheme.primaryContainer
                            )
                            .testTag("pos_product_thumb_${product.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasPhoto) {
                            SafeBase64OrAsyncImage(
                                imageData = product.imageUri,
                                contentDescription = model.primaryName,
                                contentScale = ContentScale.Crop,
                                maxDimensionPx = 128,
                                preferRgb565 = true,
                                modifier = Modifier.fillMaxSize(),
                                fallbackContent = {
                                    InitialLetterAvatar(
                                        letter = model.initialAvatarChar,
                                        textColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            )
                        } else {
                            InitialLetterAvatar(
                                letter = model.initialAvatarChar,
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Middle + Right structured content
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // Top Row: Bengali Name (1-2 lines) + Pin icon + Stock badge (dot + number)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = model.primaryName,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isWideRowCard) 13.sp else 12.sp,
                                lineHeight = 14.sp,
                                color = appColors.textPrimary.copy(alpha = contentAlpha),
                                maxLines = if (isInCart && !isWideRowCard) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (isPinned) {
                                    Icon(
                                        imageVector = Icons.Default.PushPin,
                                        contentDescription = if (isBn) "পিন করা" else "Pinned",
                                        tint = appColors.warningAccent,
                                        modifier = Modifier
                                            .size(11.dp)
                                            .testTag("pos_pin_badge_${product.id}")
                                    )
                                }

                                StockCountBadge(
                                    countText = model.stockBadgeCountText,
                                    dotColor = stockDotColor,
                                    bgColor = stockBadgeBg,
                                    modifier = Modifier.testTag("pos_stock_badge_${product.id}")
                                )
                            }
                        }

                        // English name (small grey)
                        if (model.secondaryName.isNotBlank() && model.secondaryName != model.primaryName) {
                            Text(
                                text = model.secondaryName,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = appColors.textSecondary.copy(alpha = contentAlpha),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Price + Var chip + WS/strip meta line + Stepper
                        if (isInCart && cartQtyText != null && cardMaxWidth < 250.dp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = contentAlpha },
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = model.compactRetailPriceText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (hasVariants) {
                                        Surface(
                                            shape = CompactBadgeShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            border = BorderStroke(
                                                0.75.dp,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                            ),
                                            modifier = Modifier.testTag("pos_var_badge_${product.id}")
                                        ) {
                                            Text(
                                                text = "Var",
                                                fontSize = 9.sp,
                                                lineHeight = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                                if (model.compactMetaLine != null) {
                                    Text(
                                        text = model.compactMetaLine,
                                        fontSize = 9.5.sp,
                                        lineHeight = 11.sp,
                                        color = appColors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompactInlineStepper(
                                    productId = product.id,
                                    qtyText = cartQtyText,
                                    onDecrement = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDecrement(model)
                                    },
                                    onIncrement = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onIncrement(model)
                                    },
                                    onLongPressQty = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onLongPressQty(model)
                                    }
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .graphicsLayer { alpha = contentAlpha },
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = model.compactRetailPriceText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            lineHeight = 14.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (hasVariants) {
                                            Surface(
                                                shape = CompactBadgeShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                border = BorderStroke(
                                                    0.75.dp,
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                                ),
                                                modifier = Modifier.testTag("pos_var_badge_${product.id}")
                                            ) {
                                                Text(
                                                    text = "Var",
                                                    fontSize = 9.sp,
                                                    lineHeight = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (model.compactMetaLine != null) {
                                        Text(
                                            text = model.compactMetaLine,
                                            fontSize = 9.5.sp,
                                            lineHeight = 11.sp,
                                            color = appColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (isInCart && cartQtyText != null) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    CompactInlineStepper(
                                        productId = product.id,
                                        qtyText = cartQtyText,
                                        onDecrement = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onDecrement(model)
                                        },
                                        onIncrement = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onIncrement(model)
                                        },
                                        onLongPressQty = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onLongPressQty(model)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        DropdownMenu(
            expanded = showLongPressMenu,
            onDismissRequest = { showLongPressMenu = false },
            modifier = Modifier.testTag("pos_card_menu_${product.id}")
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isPinned) {
                            if (isBn) "পিন সরান" else "Unpin"
                        } else {
                            if (isBn) "পিন করুন" else "Pin"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (isPinned) Icons.Outlined.PushPin else Icons.Default.PushPin,
                        contentDescription = null,
                        tint = appColors.warningAccent,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    showLongPressMenu = false
                    onTogglePin(model)
                },
                modifier = Modifier.testTag("pos_menu_pin_${product.id}")
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isBn) "সম্পাদনা (Edit)" else "Edit",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    showLongPressMenu = false
                    onEditProduct(model)
                },
                modifier = Modifier.testTag("pos_menu_edit_${product.id}")
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isBn) "স্টক দেখুন" else "View stock",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Inventory2,
                        contentDescription = null,
                        tint = appColors.infoAccent,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    showLongPressMenu = false
                    onViewStock(model)
                },
                modifier = Modifier.testTag("pos_menu_view_stock_${product.id}")
            )
        }
    }
}

@Composable
private fun InitialLetterAvatar(
    letter: String,
    textColor: Color
) {
    Text(
        text = letter,
        fontSize = 20.sp,
        fontWeight = FontWeight.ExtraBold,
        color = textColor,
        maxLines = 1
    )
}

@Composable
private fun StockCountBadge(
    countText: String,
    dotColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        border = BorderStroke(0.75.dp, dotColor.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(dotColor, CircleShape)
            )
            Text(
                text = countText,
                fontSize = 9.5.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Bold,
                color = dotColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactInlineStepper(
    productId: String,
    qtyText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onLongPressQty: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = appColors.lightRedTint,
            border = BorderStroke(0.75.dp, appColors.dangerAccent.copy(alpha = 0.35f)),
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .clickable { onDecrement() }
                .testTag("pos_dec_$productId")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Decrease quantity",
                    tint = appColors.dangerAccent,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(6.dp),
            color = appColors.lightGreenTint,
            border = BorderStroke(1.dp, appColors.selectedQuickCashBg),
            modifier = Modifier
                .heightIn(min = 24.dp)
                .clip(RoundedCornerShape(6.dp))
                .combinedClickable(
                    onClick = { onLongPressQty() },
                    onLongClick = { onLongPressQty() }
                )
                .testTag("pos_qty_pill_$productId")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = qtyText,
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = appColors.successGreen,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Surface(
            shape = CircleShape,
            color = PosSuccessGreen,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .clickable { onIncrement() }
                .testTag("pos_inc_$productId")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Increase quantity",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}
