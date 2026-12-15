package com.example.ui.screens.pnl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiAdvisorUiState
import com.example.data.sync.SyncStatus
import com.example.ui.screens.SavedAiAnalysis
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.example.util.ProductBiStat
import kotlinx.coroutines.delay
import java.util.Locale

internal val PnlMaroon: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.accentMaroon
internal val PnlFilledMaroon: Color
    @Composable @ReadOnlyComposable get() = if (MaterialTheme.appColors.isDark) Color(0xFF881B38) else MaterialTheme.appColors.accentMaroon
internal val PnlBrightRed: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.dangerAccent
internal val PnlFilledRed: Color
    @Composable @ReadOnlyComposable get() = Color(0xFFDC2626)
internal val PnlGreen: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.successGreen
internal val PnlFilledGreen: Color
    @Composable @ReadOnlyComposable get() = Color(0xFF15803D)
internal val PnlSlate: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.textSecondary
internal val PnlDarkInk: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.textPrimary
internal val PnlBorder: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.cardBorder
internal val PnlCardSurface: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.cardSurface
internal val PnlSubtleSurface: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.appColors.subtleSurface
internal val PnlPurpleInk: Color
    @Composable @ReadOnlyComposable get() = if (MaterialTheme.appColors.isDark) Color(0xFFC4B5FD) else Color(0xFF6D28D9)
internal val PnlPurpleBg: Color
    @Composable @ReadOnlyComposable get() = if (MaterialTheme.appColors.isDark) Color(0xFF231C35) else Color(0xFFF5F3FF)
internal val PnlPurpleChipBg: Color
    @Composable @ReadOnlyComposable get() = if (MaterialTheme.appColors.isDark) Color(0xFF312452) else Color(0xFFEDE9FE)
internal val PnlPurpleBorder: Color
    @Composable @ReadOnlyComposable get() = if (MaterialTheme.appColors.isDark) Color(0xFF4C3575) else Color(0xFFDDD6FE)

@Composable
fun PnlTopStatusRow(
    roleLabel: String,
    syncStatus: SyncStatus,
    pendingCount: Int,
    onOpenSyncDialog: () -> Unit,
    onSyncNow: () -> Unit
) {
    val isTablet = isTabletWidth()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.appColors.lightGoldTint,
                border = BorderStroke(1.dp, MaterialTheme.appColors.accentGold.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.appColors.accentGold,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "RBAC: $roleLabel",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.warningAccent
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.appColors.lightGreenTint,
                border = BorderStroke(1.dp, MaterialTheme.appColors.successGreen.copy(alpha = 0.45f)),
                modifier = Modifier
                    .then(if (isTablet) Modifier.defaultMinSize(minHeight = 48.dp) else Modifier)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenSyncDialog() }
                    .testTag("pnl_sync_dot_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(
                                when (syncStatus) {
                                    SyncStatus.LIVE_ACTIVE -> MaterialTheme.appColors.successGreen
                                    SyncStatus.SYNCING -> MaterialTheme.appColors.warningAccent
                                    else -> MaterialTheme.appColors.dangerAccent
                                },
                                CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = when (syncStatus) {
                            SyncStatus.SYNCING -> Icons.Default.CloudSync
                            SyncStatus.LIVE_ACTIVE -> Icons.Default.CloudDone
                            else -> Icons.Default.Cloud
                        },
                        contentDescription = "Cloud status",
                        tint = MaterialTheme.appColors.successGreen,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = PnlCardSurface,
                border = BorderStroke(1.dp, PnlBorder),
                modifier = Modifier
                    .defaultMinSize(minHeight = if (isTablet) 48.dp else 36.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onOpenSyncDialog() }
                    .testTag("pnl_cloud_syncs_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        tint = PnlSlate,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (pendingCount > 0) "Cloud ($pendingCount)" else "Cloud Syncs",
                        fontSize = adaptiveBodySize(11.sp, 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = PnlDarkInk
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .defaultMinSize(minHeight = if (isTablet) 48.dp else 36.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSyncNow() }
                    .testTag("pnl_sync_cloud_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Sync Cloud",
                        fontSize = adaptiveBodySize(11.sp, 14.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun PnlPeriodSelector(
    selectedRange: PnlTimeRange,
    isBn: Boolean,
    onSelect: (PnlTimeRange) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (isBn) "রিপোর্টের সময়কাল নির্বাচন করুন" else "Select Report Period",
            fontSize = 11.5.sp,
            color = PnlSlate,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PnlTimeRange.entries.forEach { range ->
                val isSelected = selectedRange == range
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else PnlCardSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else PnlBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(range) }
                        .testTag("pnl_range_${range.key}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                    ) {
                        Text(
                            text = if (isBn) range.bnLabel else range.enLabel,
                            fontSize = adaptiveBodySize(12.sp, 14.sp),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else PnlDarkInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AiBusinessAdvisorCard(
    period: PnlTimeRange,
    savedAnalysis: SavedAiAnalysis?,
    advisorState: AiAdvisorUiState,
    activeAdvisorPeriod: PnlTimeRange?,
    liveTeaser: String = "",
    cooldownUntilMs: Long = 0L,
    isBn: Boolean,
    onRefreshClick: () -> Unit,
    onGenerateNewClick: () -> Unit,
    onOpenSavedDialog: () -> Unit
) {
    val isThisPeriodActive = activeAdvisorPeriod == period
    val isLoading = isThisPeriodActive && (advisorState is AiAdvisorUiState.Loading || advisorState is AiAdvisorUiState.Streaming)
    val streamingText = if (isThisPeriodActive && advisorState is AiAdvisorUiState.Streaming) advisorState.partialText else ""
    val periodLabel = if (isBn) period.bnLabel else period.enLabel

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_ai_advisor_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = PnlPurpleBg),
        border = BorderStroke(1.dp, PnlPurpleBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PnlPurpleChipBg,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = PnlPurpleInk,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isBn) "AI বিজনেস অ্যাডভাইজার" else "AI Business Advisor",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = if (MaterialTheme.appColors.isDark) Color(0xFFEDE9FE) else Color(0xFF3B0764)
                        )
                        Text(
                            text = when {
                                isLoading -> if (isBn) "$periodLabel বিশ্লেষণ চলছে..." else "Analyzing $periodLabel..."
                                savedAnalysis != null && savedAnalysis.generatedAtMillis > 0L -> {
                                    val hhmm = StorePreferences.formatTimeHHmm(savedAnalysis.generatedAtMillis)
                                    if (isBn) "তাৎক্ষণিক স্টোর বিশ্লেষণ • তৈরি হয়েছে $hhmm"
                                    else "Instant store insights • Generated at $hhmm"
                                }
                                else -> if (isBn) "তাৎক্ষণিক স্টোর বিশ্লেষণ" else "Instant store insights"
                            },
                            fontSize = 11.sp,
                            color = PnlPurpleInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onRefreshClick,
                    enabled = !isLoading,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ai_advisor_refresh_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = PnlPurpleInk
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = if (isBn) "অফলাইন বিশ্লেষণ রিফ্রেশ করুন" else "Refresh Offline Insights",
                            tint = PnlPurpleInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (liveTeaser.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PnlCardSurface,
                    border = BorderStroke(1.dp, PnlPurpleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onGenerateNewClick() }
                        .testTag("ai_advisor_live_teaser")
                ) {
                    Text(
                        text = liveTeaser,
                        fontSize = adaptiveBodySize(12.sp, 13.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = PnlDarkInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when {
                streamingText.isNotBlank() -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PnlCardSurface,
                        border = BorderStroke(1.dp, PnlPurpleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = streamingText.replace("**", ""),
                                fontSize = adaptiveBodySize(12.sp, 13.5.sp),
                                lineHeight = 18.sp,
                                color = PnlDarkInk
                            )
                        }
                    }
                }

                savedAnalysis != null -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PnlCardSurface,
                        border = BorderStroke(1.dp, PnlPurpleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenSavedDialog() }
                            .testTag("ai_advisor_saved_inline_box")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = PnlPurpleChipBg
                                ) {
                                    val savedHhmm = StorePreferences.formatTimeHHmm(savedAnalysis.generatedAtMillis)
                                    Text(
                                        text = if (savedHhmm.isNotBlank()) {
                                            if (isBn) "তৈরি হয়েছে $savedHhmm ($periodLabel)"
                                            else "Generated at $savedHhmm ($periodLabel)"
                                        } else {
                                            if (isBn) "সর্বশেষ সংরক্ষিত ($periodLabel)" else "Last Saved ($periodLabel)"
                                        },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PnlPurpleInk,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = if (isBn) "পূর্ণ দেখুন →" else "Expand →",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PnlPurpleInk
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = savedAnalysis.adviceText.replace("**", ""),
                                fontSize = adaptiveBodySize(12.sp, 13.5.sp),
                                lineHeight = 18.sp,
                                color = PnlDarkInk
                            )
                        }
                    }
                }

                isLoading -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PnlCardSurface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, PnlPurpleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = PnlPurpleInk
                            )
                            Text(
                                text = if (isBn) "$periodLabel সময়ের জন্য AI পরামর্শ তৈরি হচ্ছে..." else "Generating AI business insights for $periodLabel...",
                                fontSize = 12.sp,
                                color = PnlPurpleInk
                            )
                        }
                    }
                }

                liveTeaser.isBlank() -> {
                    Text(
                        text = if (isBn) {
                            "আপনার বিক্রয় আয়, খরচ কাঠামো এবং পণ্যের চাহিদা বিশ্লেষণ করে স্টক রি-অর্ডার ও লাভ বাড়ানোর কার্যকরী উপায় পান।"
                        } else {
                            "Analyze your sales revenue, cost structures, and item velocities to unlock strategic stock reorder plans and actionable profit growth hacks."
                        },
                        fontSize = adaptiveBodySize(12.sp, 14.sp),
                        lineHeight = 19.sp,
                        color = PnlPurpleInk
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF7C3AED), Color(0xFF4F46E5))
                        )
                    )
                    .clickable { onGenerateNewClick() }
                    .testTag("analyze_ai_advisor_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (isBn) "AI অ্যাডভাইজার খুলুন" else "Open AI Advisor",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                }
            }
        }
    }
}

@Composable
fun BusinessIntelligenceCard(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onExploreClick: () -> Unit
) {
    val bi = snapshot.biSummary
    val topProfit = bi.topProfitProduct

    val topExpenseCat = snapshot.shopOperatingExpenses
        .groupBy { it.category.ifBlank { if (isBn) "সাধারণ" else "General" } }
        .mapValues { (_, list) -> list.sumOf { it.amount } }
        .maxByOrNull { it.value }

    val topSpendingName = when {
        topExpenseCat != null -> topExpenseCat.key
        snapshot.stockLossTotal > 0.0 -> if (isBn) "স্টক ক্ষতি" else "Stock Loss"
        else -> if (isBn) "খরচ নেই" else "None"
    }
    val topSpendingValue = when {
        topExpenseCat != null -> PnlCalculations.formatCompactInr(topExpenseCat.value)
        snapshot.stockLossTotal > 0.0 -> PnlCalculations.formatCompactInr(snapshot.stockLossTotal)
        else -> "₹0"
    }

    val slowestProduct = bi.productAnalytics
        .filter { it.currentStock > 0.0 || it.qtySold > 0.0 }
        .minWithOrNull(compareBy<ProductBiStat> { it.qtySold }.thenByDescending { it.currentStock })
        ?: bi.productAnalytics.minByOrNull { it.qtySold }

    val slowestQtyText = if (slowestProduct != null) {
        val qtyStr = if (slowestProduct.qtySold % 1.0 == 0.0) {
            slowestProduct.qtySold.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", slowestProduct.qtySold)
        }
        if (isBn) "$qtyStr বিক্রি" else "$qtyStr sold"
    } else {
        if (isBn) "০ বিক্রি" else "0 sold"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_bi_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PnlSubtleSurface,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ShowChart,
                                contentDescription = null,
                                tint = PnlSlate,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isBn) "বিজনেস ইন্টেলিজেন্স ও অ্যানালিটিক্স" else "Business Intelligence & Analytics",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = PnlDarkInk
                        )
                        Text(
                            text = if (isBn) "পণ্যের লাভ/ক্ষতি, আউটফ্লো ও গতি" else "Product Profit/Loss, Outflow & Velocity",
                            fontSize = 11.sp,
                            color = PnlSlate
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.appColors.lightGoldTint,
                    border = BorderStroke(1.dp, MaterialTheme.appColors.accentGold.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onExploreClick() }
                        .testTag("bi_explore_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "দেখুন" else "Explore",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.warningAccent
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.appColors.warningAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BiMiniTile(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bi_tile_top_profit"),
                    title = if (isBn) "সর্বোচ্চ লাভ" else "Top Profit",
                    itemName = topProfit?.name ?: if (isBn) "বিক্রি নেই" else "No sales",
                    metricValue = if (topProfit != null) "+${PnlCalculations.formatCompactInr(topProfit.netProfit)}" else "₹0",
                    icon = Icons.Default.TrendingUp,
                    containerColor = MaterialTheme.appColors.lightGreenTint,
                    borderColor = MaterialTheme.appColors.successGreen.copy(alpha = 0.4f),
                    titleColor = PnlGreen,
                    valueColor = PnlGreen
                )

                BiMiniTile(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bi_tile_top_spending"),
                    title = if (isBn) "সর্বোচ্চ খরচ" else "Top Spending",
                    itemName = topSpendingName,
                    metricValue = topSpendingValue,
                    icon = Icons.Default.ReceiptLong,
                    containerColor = MaterialTheme.appColors.lightRedTint,
                    borderColor = MaterialTheme.appColors.dangerAccent.copy(alpha = 0.4f),
                    titleColor = PnlBrightRed,
                    valueColor = PnlBrightRed
                )

                BiMiniTile(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bi_tile_slowest_seller"),
                    title = if (isBn) "সবচেয়ে কম" else "Slowest Seller",
                    itemName = slowestProduct?.name ?: if (isBn) "পণ্য নেই" else "No items",
                    metricValue = slowestQtyText,
                    icon = Icons.Default.TrendingDown,
                    containerColor = MaterialTheme.appColors.lightGoldTint,
                    borderColor = MaterialTheme.appColors.accentGold.copy(alpha = 0.45f),
                    titleColor = MaterialTheme.appColors.warningAccent,
                    valueColor = MaterialTheme.appColors.warningAccent
                )
            }
        }
    }
}

@Composable
private fun BiMiniTile(
    modifier: Modifier = Modifier,
    title: String,
    itemName: String,
    metricValue: String,
    icon: ImageVector,
    containerColor: Color,
    borderColor: Color,
    titleColor: Color,
    valueColor: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = titleColor,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = title,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = itemName,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = PnlDarkInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metricValue,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun NetProfitHeroCard(snapshot: PnlSnapshot, isBn: Boolean) {
    val isPositive = snapshot.netProfit >= 0.0
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_hero_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPositive) PnlFilledGreen else PnlFilledRed
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "নিট লাভ / ক্ষতি (NET PROFIT / LOSS)" else "NET PROFIT / LOSS",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp,
                    color = Color.White.copy(alpha = 0.88f)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.White.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = "${String.format(Locale.US, "%.1f", snapshot.netMarginPct)}% Margin",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = PnlCalculations.formatInr(snapshot.netProfit),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isBn) "পণ্যের ক্রয়মূল্য, দোকান খরচ ও স্টক ক্ষতি বাদ দিয়ে আসল লাভ" else "Real profit after product cost & expenses",
                fontSize = 11.5.sp,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
fun PnlBreakdownCard(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onExpenseDetailsClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_breakdown_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (isBn) "লাভ ও ক্ষতির বিবরণ" else "Profit & Loss Breakdown",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = PnlDarkInk
            )

            PnlMetricRow(
                label = if (isBn) "মোট বিক্রয় আয়" else "Total Sales Revenue",
                value = PnlCalculations.formatInr(snapshot.totalRevenue),
                valueColor = PnlGreen
            )
            PnlMetricRow(
                label = if (isBn) "বিক্রীত পণ্যের ক্রয়মূল্য (COGS)" else "Cost of Goods Sold (COGS)",
                value = "-${PnlCalculations.formatInr(snapshot.cogs)}",
                valueColor = PnlBrightRed
            )

            HorizontalDivider(color = MaterialTheme.appColors.divider, thickness = 1.dp)

            PnlMetricRow(
                label = if (isBn) "মোট মুনাফা (Gross Profit)" else "Gross Profit",
                value = PnlCalculations.formatInr(snapshot.grossProfit),
                valueColor = if (snapshot.grossProfit >= 0) PnlDarkInk else PnlBrightRed,
                isBold = true
            )

            val roundAdj = snapshot.roundOffAdjustment
            val hasRoundAdj = kotlin.math.abs(roundAdj) >= 0.005
            val roundAdjColor = when {
                roundAdj > 0.005 -> PnlGreen
                roundAdj < -0.005 -> PnlBrightRed
                else -> PnlSlate
            }
            val roundAdjSignPrefix = if (roundAdj > 0.005) "+" else ""
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pnl_round_off_adjustment_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "রাউন্ড-অফ সমন্বয় (Round-Off Adjustment)" else "Round-Off Adjustment",
                        fontSize = adaptiveBodySize(12.5.sp, 13.5.sp),
                        fontWeight = FontWeight.Medium,
                        color = if (hasRoundAdj) roundAdjColor else PnlSlate
                    )
                    val unroundedMarginStr = String.format(Locale.US, "%.1f", snapshot.productMarginBeforeRoundOffPct)
                    Text(
                        text = if (isBn) {
                            "পণ্যের প্রকৃত মুনাফা (রাউন্ড-অফ বাদে): ${PnlCalculations.formatInr(snapshot.productGrossProfitBeforeRoundOff)} ($unroundedMarginStr%)"
                        } else {
                            "Product profit excl. round-off: ${PnlCalculations.formatInr(snapshot.productGrossProfitBeforeRoundOff)} ($unroundedMarginStr% margin)"
                        },
                        fontSize = 10.5.sp,
                        color = PnlSlate
                    )
                }
                Text(
                    text = "$roundAdjSignPrefix${PnlCalculations.formatInr(roundAdj)}",
                    fontSize = adaptiveBodySize(12.5.sp, 13.5.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasRoundAdj) roundAdjColor else PnlSlate
                )
            }

            if (snapshot.deliveryIncome > 0.005) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pnl_delivery_income_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "ডেলিভারি আয় (Delivery Income)" else "Delivery Income",
                            fontSize = adaptiveBodySize(13.sp, 14.sp),
                            fontWeight = FontWeight.Medium,
                            color = PnlGreen
                        )
                        Text(
                            text = if (isBn) "পণ্যের মার্জিন থেকে আলাদা" else "Separate income • excluded from product margin",
                            fontSize = 10.5.sp,
                            color = PnlSlate
                        )
                    }
                    Text(
                        text = "+${PnlCalculations.formatInr(snapshot.deliveryIncome)}",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = PnlGreen
                    )
                }
            }

            val isTablet = isTabletWidth()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isBn) "দোকানের খরচ" else "Shop Expenses",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        color = PnlSlate
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PnlSubtleSurface,
                        border = BorderStroke(1.dp, PnlBorder),
                        modifier = Modifier
                            .then(if (isTablet) Modifier.defaultMinSize(minHeight = 48.dp) else Modifier)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onExpenseDetailsClick() }
                            .testTag("pnl_shop_expenses_details_chip")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (isBn) "বিস্তারিত →" else "Details →",
                                fontSize = adaptiveBodySize(10.sp, 14.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = PnlDarkInk,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "-${PnlCalculations.formatInr(snapshot.shopExpensesTotal)}",
                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = PnlBrightRed
                )
            }

            PnlMetricRow(
                label = if (isBn) "স্টক ক্ষতি (Stock Loss)" else "Stock Loss",
                value = "-${PnlCalculations.formatInr(snapshot.stockLossTotal)}",
                valueColor = PnlBrightRed
            )

            HorizontalDivider(color = MaterialTheme.appColors.divider, thickness = 1.dp)

            PnlMetricRow(
                label = if (isBn) "নিট লাভ (NET PROFIT)" else "NET PROFIT",
                value = PnlCalculations.formatInr(snapshot.netProfit),
                valueColor = if (snapshot.netProfit >= 0) PnlGreen else PnlBrightRed,
                isBold = true
            )

            HorizontalDivider(color = PnlBorder, thickness = 1.dp)

            // Owner's Drawing shown separately outside net profit (not a business expense)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pnl_owners_drawing_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBn) "মালিকের উত্তোলন (Owner's Drawing)" else "Owner's Drawing",
                        fontSize = adaptiveBodySize(13.sp, 14.sp),
                        fontWeight = FontWeight.Medium,
                        color = PnlPurpleInk
                    )
                    Text(
                        text = if (isBn) "ব্যবসায়িক খরচ নয় • নিট লাভের বাইরে" else "Not a business expense • outside net profit",
                        fontSize = 10.5.sp,
                        color = PnlSlate
                    )
                }
                Text(
                    text = PnlCalculations.formatInr(snapshot.ownersDrawingTotal),
                    fontSize = adaptiveBodySize(13.sp, 14.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = PnlPurpleInk
                )
            }
        }
    }
}

@Composable
fun ChannelBreakdownCard(snapshot: PnlSnapshot, isBn: Boolean) {
    val onlineWeight = (snapshot.onlineSharePct / 100f).toFloat().coerceIn(0f, 1f)
    val walkInWeight = (1f - onlineWeight).coerceIn(0f, 1f)
    val walkInPct = if (snapshot.totalRevenue > 0) 100.0 - snapshot.onlineSharePct else 0.0

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_channel_breakdown_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.appColors.infoTint,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Storefront,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.infoAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isBn) "চ্যানেল বিভাজন" else "Channel Breakdown",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            color = PnlDarkInk
                        )
                        Text(
                            text = if (isBn) "অনলাইন স্টোর বনাম কাউন্টার বিক্রি" else "Online Store vs. Walk-in / Counter",
                            fontSize = 11.sp,
                            color = PnlSlate
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.appColors.infoTint,
                    border = BorderStroke(1.dp, MaterialTheme.appColors.infoAccent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "Online: ${String.format(Locale.US, "%.1f", snapshot.onlineSharePct)}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.infoAccent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(PnlFilledGreen)
            ) {
                if (onlineWeight > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(onlineWeight.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(MaterialTheme.appColors.infoAccent)
                    )
                }
                if (walkInWeight > 0f || onlineWeight == 0f) {
                    Box(
                        modifier = Modifier
                            .weight(walkInWeight.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(PnlFilledGreen)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "● Online: ${String.format(Locale.US, "%.1f", snapshot.onlineSharePct)}%",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.appColors.infoAccent,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "● Walk-in / Counter: ${String.format(Locale.US, "%.1f", walkInPct)}%",
                    fontSize = 10.5.sp,
                    color = PnlGreen,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.appColors.infoTint,
                    border = BorderStroke(1.dp, MaterialTheme.appColors.infoAccent.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = null,
                                tint = MaterialTheme.appColors.infoAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Online Store", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.appColors.infoAccent)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Orders", fontSize = 10.sp, color = PnlSlate)
                        Text("${snapshot.onlineOrdersCount} Orders", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PnlDarkInk)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Revenue", fontSize = 10.sp, color = PnlSlate)
                        Text(PnlCalculations.formatInr(snapshot.onlineRevenue), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.appColors.infoAccent)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Gross Profit", fontSize = 10.sp, color = PnlSlate)
                        Text(PnlCalculations.formatInr(snapshot.onlineGrossProfit), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.appColors.infoAccent)
                    }
                }

                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.appColors.lightGreenTint,
                    border = BorderStroke(1.dp, MaterialTheme.appColors.successGreen.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Storefront,
                                contentDescription = null,
                                tint = PnlGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Walk-in / POS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PnlGreen)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Orders", fontSize = 10.sp, color = PnlSlate)
                        Text("${snapshot.walkInOrdersCount} Orders", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PnlDarkInk)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Revenue", fontSize = 10.sp, color = PnlSlate)
                        Text(PnlCalculations.formatInr(snapshot.walkInRevenue), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PnlGreen)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Gross Profit", fontSize = 10.sp, color = PnlSlate)
                        Text(PnlCalculations.formatInr(snapshot.walkInGrossProfit), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = PnlGreen)
                    }
                }
            }
        }
    }
}

@Composable
fun ShopOperatingExpenseCard(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onViewDetailedReport: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_shop_expense_report_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.appColors.restockAlertTint,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = PnlMaroon, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (isBn) "দোকান পরিচালন খরচ রিপোর্ট" else "Shop Operating Expense Report",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = PnlDarkInk
                    )
                    Text(
                        text = if (isBn) "এই সময়ের দোকান খরচের পূর্ণ বিবরণ" else "Detailed breakdown of shop expenses for this period",
                        fontSize = 11.sp,
                        color = PnlSlate
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            PnlMetricRow(
                label = if (isBn) "মোট দোকান খরচ" else "Total Shop Expenses",
                value = PnlCalculations.formatInr(snapshot.shopExpensesTotal),
                valueColor = PnlBrightRed
            )
            Spacer(modifier = Modifier.height(6.dp))
            PnlMetricRow(
                label = if (isBn) "মোট খরচের রেকর্ড" else "Total Expense Records",
                value = "${snapshot.shopExpenseRecordsCount} records",
                valueColor = PnlDarkInk,
                isBold = true
            )

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onViewDetailedReport,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("view_detailed_expense_report_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PnlFilledMaroon, contentColor = Color.White)
            ) {
                Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "বিস্তারিত খরচ রিপোর্ট দেখুন" else "View Detailed Expense Report",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun StockOutWastageCard(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onViewStockOutReport: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_stock_out_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.appColors.lightRedTint,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = PnlBrightRed, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (isBn) "স্টক-আউট ও অপচয় রিপোর্ট" else "Stock-Out / Wastage Cost Report",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = PnlDarkInk
                    )
                    Text(
                        text = if (isBn) "নষ্ট বা উত্তোলিত পণ্যের ক্রয়মূল্য" else "Cost value of stock removed & wasted",
                        fontSize = 11.sp,
                        color = PnlSlate
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            PnlMetricRow(
                label = if (isBn) "প্রকৃত ব্যবসায়িক ক্ষতি (Stock Loss)" else "Genuine Business Loss (Stock Loss)",
                value = PnlCalculations.formatInr(snapshot.stockLossTotal),
                valueColor = PnlBrightRed
            )
            Spacer(modifier = Modifier.height(6.dp))
            PnlMetricRow(
                label = if (isBn) "দোকান খরচ (Shop Expense Use)" else "Shop Expense Use",
                value = PnlCalculations.formatInr(snapshot.shopExpenseStockOutTotal),
                valueColor = if (MaterialTheme.appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
            )
            Spacer(modifier = Modifier.height(6.dp))
            PnlMetricRow(
                label = if (isBn) "মালিকের উত্তোলন / ব্যক্তিগত ব্যবহার (ক্ষতি নয়)" else "Owner's Drawing (Not a Loss)",
                value = PnlCalculations.formatInr(snapshot.personalUseStockOutTotal),
                valueColor = PnlPurpleInk
            )
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = PnlBorder)
            Spacer(modifier = Modifier.height(8.dp))
            PnlMetricRow(
                label = if (isBn) "সর্বমোট স্টক তোলা/বাদ" else "Combined Total Stock Removed",
                value = PnlCalculations.formatInr(snapshot.combinedStockRemovedTotal),
                valueColor = PnlDarkInk,
                isBold = true
            )

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onViewStockOutReport,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("view_detailed_stockout_report_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PnlFilledRed, contentColor = Color.White)
            ) {
                Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "বিস্তারিত স্টক-আউট রিপোর্ট দেখুন" else "View Detailed Stock-Out Report (PDF/CSV/WhatsApp)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SalesPaymentBreakdownCard(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onViewDailyTransactions: () -> Unit,
    onOpenSalesHistory: () -> Unit = {}
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_sales_payment_breakdown_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (isBn) "বিক্রয় পেমেন্ট বিভাজন" else "Sales Payment Breakdown",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = PnlDarkInk
            )
            Spacer(modifier = Modifier.height(2.dp))

            val summary = snapshot.paymentModeSummary
            val activeCashEntries = summary.cashLikeEntries.filter { kotlin.math.abs(it.amount) > 0.005 }
            val activeUpiEntries = summary.upiLikeEntries.filter { kotlin.math.abs(it.amount) > 0.005 }
            val showCashSubRows = activeCashEntries.any { !it.isBuiltIn }
            val showUpiSubRows = activeUpiEntries.any { !it.isBuiltIn }

            PnlMetricRow(
                label = if (showCashSubRows) {
                    if (isBn) "নগদ ও নগদ-ধরনের বিক্রি" else "Cash & Cash-like Sales"
                } else {
                    if (isBn) "নগদ বিক্রি" else "Cash Sales"
                },
                value = PnlCalculations.formatInr(snapshot.cashSales),
                valueColor = PnlDarkInk,
                isBold = showCashSubRows
            )
            if (showCashSubRows) {
                activeCashEntries.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "↳ ${entry.displayLabel(isBn)}",
                            fontSize = 12.sp,
                            color = PnlSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = PnlCalculations.formatInr(entry.amount),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PnlSlate
                        )
                    }
                }
            }

            PnlMetricRow(
                label = if (showUpiSubRows) {
                    if (isBn) "ব্যাংক / UPI ও ডিজিটাল বিক্রি" else "Bank / UPI & Digital Sales"
                } else {
                    if (isBn) "UPI ডিজিটাল বিক্রি" else "UPI Digital Sales"
                },
                value = PnlCalculations.formatInr(snapshot.upiSales),
                valueColor = PnlDarkInk,
                isBold = showUpiSubRows
            )
            if (showUpiSubRows) {
                activeUpiEntries.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "↳ ${entry.displayLabel(isBn)}",
                            fontSize = 12.sp,
                            color = PnlSlate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = PnlCalculations.formatInr(entry.amount),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PnlSlate
                        )
                    }
                }
            }

            PnlMetricRow(
                label = if (isBn) "বাকি (খাতা) বিক্রি" else "Credit (Khata) Sales",
                value = PnlCalculations.formatInr(snapshot.creditSales),
                valueColor = PnlBrightRed
            )

            HorizontalDivider(color = PnlBorder.copy(alpha = 0.7f))
            PnlMetricRow(
                label = if (isBn) "মোট পেমেন্ট (সব মাধ্যম)" else "Total (All Payment Modes)",
                value = PnlCalculations.formatInr(summary.grandTotal),
                valueColor = PnlDarkInk,
                isBold = true
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Customer Debt Repaid (Khata Inflow)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PnlGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PnlSubtleSurface
                    ) {
                        Text(
                            text = "${snapshot.khataRepaidCountInPeriod} payments",
                            fontSize = 10.sp,
                            color = PnlSlate,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "+${PnlCalculations.formatInr(snapshot.khataRepaidInPeriod)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = PnlGreen
                )
            }

            PnlMetricRow(
                label = if (isBn) "মোট সম্পূর্ণ বিল" else "Total Completed Sales",
                value = "${snapshot.completedSalesCount} Bills",
                valueColor = PnlDarkInk,
                isBold = true
            )

            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = onViewDailyTransactions,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("view_daily_transactions_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, PnlBorder)
            ) {
                Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null, modifier = Modifier.size(16.dp), tint = PnlDarkInk)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "বিস্তারিত দৈনিক লেনদেন দেখুন" else "View Detailed Daily Transactions List",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PnlDarkInk
                )
            }

            OutlinedButton(
                onClick = onOpenSalesHistory,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("open_full_sales_history_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.appColors.infoAccent.copy(alpha = 0.5f))
            ) {
                Text(
                    text = if (isBn) "বিক্রির পূর্ণ ইতিহাস (আইটেম ও দাম)" else "Full Sales History (Items & Prices)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PnlDarkInk
                )
            }
        }
    }
}

@Composable
fun CustomerDebtRepaidCard(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onViewRepaymentDetails: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_khata_repaid_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.appColors.lightGreenTint,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = PnlGreen, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (isBn) "গ্রাহকের বকেয়া আদায় (খাতা)" else "Customer Debt Repaid (Khata)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = PnlDarkInk
                    )
                    Text(
                        text = if (isBn) "ক্যাশফ্লোতে আসা গ্রাহক বকেয়া" else "Debt repaid by customers into cashflow",
                        fontSize = 11.sp,
                        color = PnlSlate
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KhataStatMiniBox(
                    title = "Today Repaid",
                    amount = "+${PnlCalculations.formatInr(snapshot.todayRepaidAmount)}",
                    sub = "${snapshot.todayRepaidCount} rcv'd",
                    bgColor = MaterialTheme.appColors.lightGreenTint,
                    borderColor = MaterialTheme.appColors.successGreen.copy(alpha = 0.4f),
                    titleColor = PnlGreen,
                    amountColor = PnlGreen,
                    modifier = Modifier.weight(1f)
                )
                KhataStatMiniBox(
                    title = "This Week",
                    amount = "+${PnlCalculations.formatInr(snapshot.weekRepaidAmount)}",
                    sub = "${snapshot.weekRepaidCount} rcv'd",
                    bgColor = PnlSubtleSurface,
                    borderColor = PnlBorder,
                    titleColor = PnlSlate,
                    amountColor = PnlDarkInk,
                    modifier = Modifier.weight(1f)
                )
                KhataStatMiniBox(
                    title = "This Month",
                    amount = "+${PnlCalculations.formatInr(snapshot.monthRepaidAmount)}",
                    sub = "${snapshot.monthRepaidCount} rcv'd",
                    bgColor = MaterialTheme.appColors.lightGoldTint,
                    borderColor = MaterialTheme.appColors.accentGold.copy(alpha = 0.5f),
                    titleColor = MaterialTheme.appColors.warningAccent,
                    amountColor = MaterialTheme.appColors.accentGold,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Today's Debt Repaid (Cash In)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PnlDarkInk
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(shape = RoundedCornerShape(6.dp), color = PnlSubtleSurface) {
                        Text(
                            text = "${snapshot.todayRepaidCount} entries",
                            fontSize = 10.sp,
                            color = PnlSlate,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "+${PnlCalculations.formatInr(snapshot.todayRepaidAmount)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = PnlGreen
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            PnlMetricRow(
                label = "Today's New Credit Given",
                value = "-${PnlCalculations.formatInr(snapshot.todayCreditGiven)}",
                valueColor = PnlBrightRed
            )
            Spacer(modifier = Modifier.height(6.dp))
            PnlMetricRow(
                label = "Net Khata Inflow (Repaid - Given)",
                value = (if (snapshot.netKhataInflowToday >= 0) "+" else "") + PnlCalculations.formatInr(snapshot.netKhataInflowToday),
                valueColor = if (snapshot.netKhataInflowToday >= 0) PnlGreen else PnlBrightRed,
                isBold = true
            )
            Spacer(modifier = Modifier.height(6.dp))
            PnlMetricRow(
                label = "Total Outstanding Dues Remaining",
                value = PnlCalculations.formatInr(snapshot.totalOutstandingCustomerDues),
                valueColor = PnlDarkInk
            )

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onViewRepaymentDetails,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("view_repayment_details_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, PnlBorder)
            ) {
                Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp), tint = PnlDarkInk)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBn) "আজকের আদায়ের বিবরণ (${snapshot.todayRepaidCount})" else "View Today's Repayment Details (${snapshot.todayRepaidCount})",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PnlDarkInk
                )
            }
        }
    }
}

@Composable
private fun KhataStatMiniBox(
    title: String,
    amount: String,
    sub: String,
    bgColor: Color,
    borderColor: Color,
    titleColor: Color,
    amountColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = title, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = titleColor, maxLines = 1)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = amount, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = amountColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = sub, fontSize = 10.sp, color = PnlSlate)
        }
    }
}

@Composable
fun ValuationAndDuesCard(snapshot: PnlSnapshot, isBn: Boolean) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_valuation_dues_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (isBn) "মূল্যায়ন ও দেনা-পাওনা সারাংশ" else "Valuation & Dues Summary",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = PnlDarkInk
            )
            Spacer(modifier = Modifier.height(2.dp))
            PnlMetricRow(
                label = "Inventory Valuation (Cost)",
                value = PnlCalculations.formatInr(snapshot.inventoryCostValuation),
                valueColor = MaterialTheme.appColors.warningAccent
            )
            PnlMetricRow(
                label = "Customer Dues (Receivables)",
                value = PnlCalculations.formatInr(snapshot.customerReceivables),
                valueColor = PnlGreen
            )
            PnlMetricRow(
                label = "Customer Debt Repaid This Period",
                value = "+${PnlCalculations.formatInr(snapshot.khataRepaidInPeriod)}",
                valueColor = PnlGreen,
                isBold = true
            )
            PnlMetricRow(
                label = "Supplier Dues (Payables)",
                value = PnlCalculations.formatInr(snapshot.supplierPayables),
                valueColor = PnlBrightRed
            )
        }
    }
}

@Composable
fun StaffPayrollCard(snapshot: PnlSnapshot, isBn: Boolean) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pnl_staff_payroll_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
        border = BorderStroke(1.dp, PnlBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (isBn) "কর্মী বেতন ও অগ্রিম সারাংশ" else "Staff Payroll & Salary Summary",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = PnlDarkInk
            )
            Spacer(modifier = Modifier.height(2.dp))
            PnlMetricRow(
                label = "Committed Monthly Payroll",
                value = "${PnlCalculations.formatInr(snapshot.committedMonthlyPayroll)} / mo",
                valueColor = PnlDarkInk
            )
            PnlMetricRow(
                label = "Total Salary Dues Accrued",
                value = PnlCalculations.formatInr(snapshot.totalSalaryDuesAccrued),
                valueColor = PnlDarkInk
            )
            PnlMetricRow(
                label = "Total Salary Disbursed (Paid)",
                value = PnlCalculations.formatInr(snapshot.totalSalaryDisbursed),
                valueColor = PnlDarkInk
            )
            PnlMetricRow(
                label = "Outstanding Salary Owed",
                value = PnlCalculations.formatInr(snapshot.outstandingSalaryOwed),
                valueColor = PnlGreen,
                isBold = true
            )
            PnlMetricRow(
                label = "Outstanding Staff Advances",
                value = PnlCalculations.formatInr(snapshot.outstandingStaffAdvances),
                valueColor = PnlBrightRed
            )
        }
    }
}

@Composable
internal fun PnlMetricRow(
    label: String,
    value: String,
    valueColor: Color,
    isBold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = adaptiveBodySize(13.sp, 14.sp),
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = if (isBold) PnlDarkInk else PnlSlate,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = adaptiveBodySize(13.5.sp, 14.5.sp),
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}
