package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AssignmentReturn
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Product
import com.example.data.sync.SyncStatus
import com.example.ui.theme.appColors
import com.example.util.PnlCalculations
import com.example.util.PosCartLogic
import com.example.util.PosSearchHelper

data class PosHeaderActionCallbacks(
    val onToggleWholesale: () -> Unit,
    val onOpenGalla: () -> Unit,
    val onOpenReturns: () -> Unit,
    val onOpenOffers: () -> Unit,
    val onOpenOrders: () -> Unit,
    val onHeldClick: () -> Unit,
    val onOpenHistory: () -> Unit,
    val onOpenSync: () -> Unit,
    val onOpenDailySummary: () -> Unit
)

data class PosHeaderMetricsState(
    val isGlobalWholesaleMode: Boolean,
    val gallaExpectedCash: Double,
    val isGallaClosedToday: Boolean,
    val pendingOnlineOrdersCount: Int,
    val heldCount: Int,
    val syncStatus: SyncStatus,
    val todaySalesTotal: Double,
    val todayProfit: Double,
    val todayBillCount: Int
)

@Composable
fun PosMergedTopActionRow(
    state: PosHeaderMetricsState,
    isBn: Boolean,
    isTablet: Boolean,
    includeCompactTodayChip: Boolean,
    callbacks: PosHeaderActionCallbacks,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val chipVerticalPad = if (isTablet) 5.dp else 4.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag("pos_top_action_row"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Retail / Wholesale
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = if (state.isGlobalWholesaleMode) MaterialTheme.colorScheme.primary else appColors.lightGreenTint,
            border = BorderStroke(
                1.dp,
                if (state.isGlobalWholesaleMode) MaterialTheme.colorScheme.primary else appColors.selectedQuickCashBg
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onToggleWholesale() }
                .testTag("pos_wholesale_mode_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ShoppingBag,
                    contentDescription = null,
                    tint = if (state.isGlobalWholesaleMode) MaterialTheme.colorScheme.onPrimary else appColors.successGreen,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (state.isGlobalWholesaleMode) "✓ Wholesale" else (if (isBn) "খুচরা" else "Retail"),
                    color = if (state.isGlobalWholesaleMode) MaterialTheme.colorScheme.onPrimary else appColors.successGreen,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // 2. Galla
        val gallaBadgeBg = if (state.isGallaClosedToday) appColors.lightGreenTint else appColors.lightGoldTint
        val gallaBadgeAccent = if (state.isGallaClosedToday) appColors.successGreen else appColors.warningAccent
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = gallaBadgeBg,
            border = BorderStroke(1.dp, gallaBadgeAccent.copy(alpha = 0.55f)),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onOpenGalla() }
                .testTag("pos_live_galla_badge")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(gallaBadgeAccent, CircleShape)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.PointOfSale,
                    contentDescription = if (isBn) "দৈনিক গাল্লা খুলুন" else "Open Daily Galla",
                    tint = gallaBadgeAccent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${if (isBn) "গাল্লা" else "Galla"} ${PnlCalculations.formatInr(state.gallaExpectedCash)}${if (state.isGallaClosedToday) " ✓" else ""}",
                    color = gallaBadgeAccent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // 3. Return
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = appColors.returnTint,
            border = BorderStroke(1.dp, appColors.returnBorder),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onOpenReturns() }
                .testTag("pos_return_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.AssignmentReturn,
                    contentDescription = null,
                    tint = appColors.returnBorder,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isBn) "ফেরত" else "Return",
                    color = appColors.returnBorder,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // 4. Offers
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = appColors.cardSurface,
            border = BorderStroke(1.dp, appColors.cardBorder),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onOpenOffers() }
                .testTag("pos_offers_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.LocalOffer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isBn) "অফার" else "Offers",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // 5. Orders
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = if (state.pendingOnlineOrdersCount > 0) appColors.lightRedTint else appColors.cardSurface,
            border = BorderStroke(
                1.dp,
                if (state.pendingOnlineOrdersCount > 0) appColors.dangerAccent.copy(alpha = 0.55f) else appColors.cardBorder
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onOpenOrders() }
                .testTag("pos_orders_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Storefront,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isBn) "অর্ডার" else "Orders",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                if (state.pendingOnlineOrdersCount > 0) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFDC2626),
                        modifier = Modifier.testTag("pos_orders_badge")
                    ) {
                        Text(
                            text = if (state.pendingOnlineOrdersCount > 99) "99+" else state.pendingOnlineOrdersCount.toString(),
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        // 6. Held
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = appColors.lightGoldTint,
            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onHeldClick() }
                .testTag("pos_held_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Pause,
                    contentDescription = null,
                    tint = appColors.warningAccent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "${if (isBn) "হোল্ড" else "Held"} (${state.heldCount})",
                    color = appColors.warningAccent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // 7. History
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = appColors.infoTint,
            border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.4f)),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onOpenHistory() }
                .testTag("pos_history_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ReceiptLong,
                    contentDescription = null,
                    tint = appColors.infoAccent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isBn) "ইতিহাস" else "History",
                    color = appColors.infoAccent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Optional Compact Today's Sales Chip (Tablet single-row header)
        if (includeCompactTodayChip) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = appColors.lightGreenTint,
                border = BorderStroke(1.dp, appColors.selectedQuickCashBg),
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .clickable { callbacks.onOpenDailySummary() }
                    .testTag("pos_tablet_today_sales_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = chipVerticalPad),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Leaderboard,
                        contentDescription = null,
                        tint = appColors.successGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "আজ ${PnlCalculations.formatInr(state.todaySalesTotal)} • লাভ ${PnlCalculations.formatInr(state.todayProfit)} • ${state.todayBillCount} বিল"
                        } else {
                            "Today's Sales ${PnlCalculations.formatInr(state.todaySalesTotal)} • Profit ${PnlCalculations.formatInr(state.todayProfit)} • ${state.todayBillCount} Bills"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.successGreen,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 8. Sync status
        val isSyncOk = state.syncStatus == SyncStatus.LIVE_ACTIVE
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = if (isSyncOk) appColors.lightGreenTint else appColors.lightGoldTint,
            border = BorderStroke(
                1.dp,
                if (isSyncOk) appColors.selectedQuickCashBg else appColors.warningAccent.copy(alpha = 0.45f)
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable { callbacks.onOpenSync() }
                .testTag("pos_sync_status_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(
                            if (isSyncOk) appColors.successGreen else appColors.warningAccent,
                            CircleShape
                        )
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (isSyncOk) Icons.Default.CloudDone else Icons.Default.CloudOff,
                    contentDescription = "Sync Status",
                    tint = if (isSyncOk) appColors.successGreen else appColors.warningAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun PosTodaySalesSlimStrip(
    todaySalesTotal: Double,
    todayProfit: Double,
    todayBillCount: Int,
    isBn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = appColors.lightGreenTint,
        border = BorderStroke(1.dp, appColors.selectedQuickCashBg),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .testTag("pos_today_sales_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Leaderboard,
                    contentDescription = null,
                    tint = appColors.successGreen,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (isBn) {
                        "আজ: ${PnlCalculations.formatInr(todaySalesTotal)} • লাভ: ${PnlCalculations.formatInr(todayProfit)}"
                    } else {
                        "Today's Sales ${PnlCalculations.formatInr(todaySalesTotal)} • Profit ${PnlCalculations.formatInr(todayProfit)}"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = appColors.successGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = appColors.selectedQuickCashBg
            ) {
                Text(
                    text = "$todayBillCount ${if (isBn) "বিল" else "Bills"} >",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.successGreen,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                )
            }
        }
    }
}

@Composable
fun PosQuickAddStrip(
    quickAddProducts: List<Product>,
    pinnedProductIds: List<String>,
    isBn: Boolean,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp),
    onQuickAddTap: (Product) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    if (quickAddProducts.isEmpty()) return

    LazyRow(
        modifier = modifier.testTag("pos_quick_pin_strip"),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(quickAddProducts, key = { "qpin_${it.id}" }) { quickProd ->
            val isPinned = quickProd.id in pinnedProductIds
            val quickLabel = if (isBn && quickProd.nameBn.isNotBlank()) {
                quickProd.nameBn
            } else {
                quickProd.nameEn.ifBlank { quickProd.nameBn }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isPinned) appColors.lightGoldTint else appColors.elevatedSurface,
                border = BorderStroke(
                    1.dp,
                    if (isPinned) appColors.warningAccent.copy(alpha = 0.55f) else appColors.cardBorder
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onQuickAddTap(quickProd) }
                    .testTag("pos_quick_pin_${quickProd.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isPinned) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = null,
                            tint = appColors.warningAccent,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    Text(
                        text = "$quickLabel • ₹${PosCartLogic.formatCleanNumber(quickProd.sellingPrice)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun PosSearchAndActionControls(
    searchQuery: String,
    isBn: Boolean,
    isTablet: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onOpenVoiceSearch: () -> Unit,
    onOpenBarcodeScanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    val searchFocusRequester = remember { FocusRequester() }
    val searchBarInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = appColors.elevatedSurface,
            border = BorderStroke(
                1.dp,
                if (searchQuery.isNotBlank()) MaterialTheme.colorScheme.primary else appColors.cardBorder
            ),
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clickable(
                    interactionSource = searchBarInteraction,
                    indication = null
                ) {
                    searchFocusRequester.requestFocus()
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = if (searchQuery.isNotBlank()) MaterialTheme.colorScheme.primary else appColors.textSecondary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = if (isBn) "নাম, বারকোড বা দাম খুঁজুন..." else "Search name, barcode or ₹ price...",
                            fontSize = if (isTablet) 13.sp else 12.5.sp,
                            color = appColors.textMuted,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        maxLines = 1,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { onSearchSubmit(searchQuery) }
                        ),
                        textStyle = TextStyle(
                            color = appColors.textPrimary,
                            fontSize = if (isTablet) 13.sp else 12.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyUp &&
                                    (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) &&
                                    searchQuery.isNotBlank()
                                ) {
                                    onSearchSubmit(searchQuery)
                                    true
                                } else {
                                    false
                                }
                            }
                            .testTag("pos_search_input")
                    )
                }
                if (searchQuery.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable { onSearchQueryChange("") }
                            .testTag("pos_search_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear",
                            tint = appColors.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = appColors.infoTint,
            border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenVoiceSearch() }
                .testTag("pos_voice_search_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = if (isBn) "ভয়েস সার্চ" else "Voice item search",
                    tint = appColors.infoAccent,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Button(
            onClick = onOpenBarcodeScanner,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .height(38.dp)
                .testTag("pos_scan_barcode_button")
        ) {
            Icon(
                imageVector = Icons.Default.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isBn) "স্ক্যান" else "Scan",
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp
            )
        }
    }
}

@Composable
fun PosStickyCategoryAndLayoutRow(
    categories: List<String>,
    selectedCategory: String,
    isGridView: Boolean,
    isBn: Boolean,
    onSelectCategory: (String) -> Unit,
    onToggleGridView: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(appColors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                modifier = Modifier
                    .weight(1f)
                    .testTag("pos_category_chips_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(categories, key = { it }) { cat ->
                    val isSelected = selectedCategory == cat
                    val displayCat = when (cat) {
                        PosSearchHelper.CATEGORY_FREQUENT -> if (isBn) "বেশি বিক্রি" else "Frequent"
                        PosSearchHelper.CATEGORY_PINNED -> if (isBn) "পিন করা" else "Pinned"
                        PosSearchHelper.CATEGORY_ALL -> if (isBn) "সব পণ্য" else "All Items"
                        else -> cat
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else appColors.cardSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else appColors.cardBorder
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectCategory(cat) }
                            .testTag("pos_category_chip_$cat")
                    ) {
                        Text(
                            text = displayCat,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // List / Grid view toggle persisted per device type
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = appColors.elevatedSurface,
                border = BorderStroke(1.dp, appColors.cardBorder),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onToggleGridView(!isGridView) }
                    .testTag("pos_view_mode_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = if (isGridView) Icons.Default.ViewList else Icons.Default.GridView,
                        contentDescription = if (isGridView) {
                            if (isBn) "লিস্ট ভিউ" else "Switch to list view"
                        } else {
                            if (isBn) "গ্রিড ভিউ" else "Switch to grid view"
                        },
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isGridView) {
                            if (isBn) "লিস্ট" else "List"
                        } else {
                            if (isBn) "গ্রিড" else "Grid"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.65f))
    }
}

@Composable
fun PosTabletLandscapeHeader(
    state: PosHeaderMetricsState,
    quickAddProducts: List<Product>,
    pinnedProductIds: List<String>,
    searchQuery: String,
    categories: List<String>,
    selectedCategory: String,
    isGridView: Boolean,
    isBn: Boolean,
    callbacks: PosHeaderActionCallbacks,
    onQuickAddTap: (Product) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onOpenVoiceSearch: () -> Unit,
    onOpenBarcodeScanner: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onToggleGridView: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(appColors.background)
            .testTag("pos_tablet_header")
    ) {
        // Row 1: Action buttons + compact Today's Sales chip + Sync status in ONE top row
        PosMergedTopActionRow(
            state = state,
            isBn = isBn,
            isTablet = true,
            includeCompactTodayChip = true,
            callbacks = callbacks
        )

        Spacer(modifier = Modifier.height(3.dp))

        // Row 2: Quick-add strip + Search (takes remaining width) + Mic + Scan
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (quickAddProducts.isNotEmpty() && searchQuery.isBlank()) {
                PosQuickAddStrip(
                    quickAddProducts = quickAddProducts,
                    pinnedProductIds = pinnedProductIds,
                    isBn = isBn,
                    contentPadding = PaddingValues(0.dp),
                    onQuickAddTap = onQuickAddTap,
                    modifier = Modifier.widthIn(max = 420.dp)
                )
            }

            PosSearchAndActionControls(
                searchQuery = searchQuery,
                isBn = isBn,
                isTablet = true,
                onSearchQueryChange = onSearchQueryChange,
                onSearchSubmit = onSearchSubmit,
                onOpenVoiceSearch = onOpenVoiceSearch,
                onOpenBarcodeScanner = onOpenBarcodeScanner,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(3.dp))

        // Row 3: Sticky Category chips + List/Grid toggle
        PosStickyCategoryAndLayoutRow(
            categories = categories,
            selectedCategory = selectedCategory,
            isGridView = isGridView,
            isBn = isBn,
            onSelectCategory = onSelectCategory,
            onToggleGridView = onToggleGridView
        )
    }
}
