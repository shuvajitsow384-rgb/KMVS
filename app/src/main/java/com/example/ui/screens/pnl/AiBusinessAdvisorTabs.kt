package com.example.ui.screens.pnl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.ai.AdvisorActionItem
import com.example.data.ai.AdvisorActionType
import com.example.data.ai.AdvisorAnomaly
import com.example.data.ai.AdvisorCacheThrottleState
import com.example.data.ai.AdvisorChatMessage
import com.example.data.ai.AdvisorIntelligenceReport
import com.example.data.ai.AiAdvisorErrorKind
import com.example.data.ai.AiAdvisorUiState
import com.example.data.ai.AiBusinessAdvisorService
import com.example.data.ai.AiServiceConfig
import com.example.data.ai.AnomalySeverity
import com.example.data.ai.LocalBusinessAdvisorGenerator
import com.example.data.ai.PeriodComparisonDelta
import com.example.data.ai.RestockRecommendation
import com.example.data.ai.SlowMoverInsight
import com.example.data.model.Product
import com.example.ui.screens.SavedAiAnalysis
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.appColors
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.readLocalAppCheckDebugToken
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun AdvisorOverviewTab(
    report: AdvisorIntelligenceReport,
    snapshot: PnlSnapshot,
    aiState: AiAdvisorUiState,
    savedAnalysis: SavedAiAnalysis?,
    cacheThrottle: AdvisorCacheThrottleState,
    isBn: Boolean,
    canEditPrice: Boolean,
    canRunAiNow: Boolean,
    onRunAiBoost: (Boolean) -> Unit,
    onRestockProduct: (Product) -> Unit,
    onQuickPriceEdit: (Product) -> Unit,
    onViewRestockTab: () -> Unit
) {
    val context = LocalContext.current
    val generatedHHmm = remember(savedAnalysis?.generatedAtMillis) {
        savedAnalysis?.generatedAtMillis?.let { StorePreferences.formatTimeHHmm(it) }.orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Period Comparison Strip
        report.periodComparison?.takeIf { it.hasPreviousData }?.let { comp ->
            PeriodComparisonCard(comp = comp, isBn = isBn)
        }

        // 2. Anomaly Alert Pills
        if (report.anomalies.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                report.anomalies.forEach { anomaly ->
                    AnomalyAlertPill(anomaly = anomaly)
                }
            }
        }

        // 3. Interactive "Do This Today" Action Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isBn) "আজ করণীয়" else "Do this today",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF6D28D9)
            )
            if (report.restockItems.isNotEmpty()) {
                TextButton(
                    onClick = onViewRestockTab,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("advisor_overview_view_restock_button")
                ) {
                    Text(
                        text = if (isBn) "সব স্টক দেখুন (${report.restockItems.size})" else "Restock plan (${report.restockItems.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF6D28D9)
                    )
                }
            }
        }

        if (report.actionCards.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = PnlSubtleSurface,
                border = BorderStroke(1.dp, PnlPurpleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isBn) "দোকান ভালো চলছে — আজ কোনো জরুরি স্টক বা মার্জিন সতর্কতা নেই।"
                    else "Store looks healthy — no urgent stock, margin, or dead-stock alerts today.",
                    fontSize = 13.sp,
                    color = PnlDarkInk,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                report.actionCards.forEach { card ->
                    val showActionButton = card.product != null && (
                        card.type == AdvisorActionType.RESTOCK || canEditPrice
                    )
                    InteractiveActionCard(
                        item = card,
                        showActionButton = showActionButton,
                        onActionClick = {
                            val prod = card.product ?: return@InteractiveActionCard
                            when (card.type) {
                                AdvisorActionType.RESTOCK -> onRestockProduct(prod)
                                AdvisorActionType.PRICE_CHECK,
                                AdvisorActionType.CLEAR_SLOW_MOVER -> {
                                    if (canEditPrice) onQuickPriceEdit(prod)
                                }
                            }
                        }
                    )
                }
            }
        }

        // 4. Category Margin Highlights
        if (report.bestCategory != null || report.worstCategory != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                report.bestCategory?.let { best ->
                    CategoryMiniCard(
                        label = if (isBn) "সেরা মার্জিন" else "Best Category",
                        categoryName = best.name,
                        marginPct = best.marginPct,
                        accent = PnlGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
                report.worstCategory?.let { worst ->
                    val baseline = report.last7DayAvgMarginPct
                    val isBelowBaseline = baseline != null && (baseline - worst.marginPct) > 1.5
                    CategoryMiniCard(
                        label = if (isBn) "সবচেয়ে কম মার্জিন" else "Lowest Category",
                        categoryName = worst.name,
                        marginPct = worst.marginPct,
                        accent = if (isBelowBaseline) PnlBrightRed else MaterialTheme.appColors.warningAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5. Optional Gemini AI Boost Strategy Card
        AiBoostStrategySection(
            aiState = aiState,
            offlineBriefingMarkdown = report.offlineBriefingMarkdown,
            savedAnalysis = savedAnalysis,
            generatedHHmm = generatedHHmm,
            cacheThrottle = cacheThrottle,
            isBn = isBn,
            canRunAiNow = canRunAiNow,
            onRunAiBoost = onRunAiBoost,
            context = context
        )
    }
}

@Composable
private fun PeriodComparisonCard(
    comp: PeriodComparisonDelta,
    isBn: Boolean
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = PnlSubtleSurface,
        border = BorderStroke(1.dp, PnlPurpleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("advisor_period_comparison_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = comp.comparisonLabel,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = PnlPurpleInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val revText = comp.revenueDeltaPct?.let { pct ->
                    val sign = if (pct >= 0.0) "+" else ""
                    "$sign${String.format(Locale.US, "%.1f", pct)}%"
                } ?: "—"
                val revColor = when {
                    comp.revenueDeltaPct == null -> PnlSlate
                    comp.revenueDeltaPct >= 0.0 -> PnlGreen
                    comp.isMorningPartialDay -> PnlSlate
                    else -> PnlBrightRed
                }

                val isProfitDeltaTooLarge = abs(comp.profitDelta) > abs(comp.currentComparableProfit) &&
                    (comp.currentComparableProfit != 0.0 || comp.profitDelta != 0.0)
                val profitLabel = when {
                    isProfitDeltaTooLarge && comp.previousNetProfit > 0.0 ->
                        if (comp.isGrossProfitComparison) {
                            if (isBn) "আগের মোট লাভ" else "Prev Gross"
                        } else {
                            if (isBn) "আগের লাভ" else "Prev Profit"
                        }
                    comp.isGrossProfitComparison ->
                        if (isBn) "মোট লাভ" else "Gross Profit"
                    else ->
                        if (isBn) "লাভ" else "Profit"
                }
                val profitText = when {
                    isProfitDeltaTooLarge && comp.previousNetProfit > 0.0 ->
                        "vs ${PnlCalculations.formatCompactInr(comp.previousNetProfit)}"
                    isProfitDeltaTooLarge -> "—"
                    else -> {
                        val profitSign = if (comp.profitDelta >= 0.0) "+" else "-"
                        "$profitSign${PnlCalculations.formatCompactInr(abs(comp.profitDelta))}"
                    }
                }
                val profitColor = when {
                    isProfitDeltaTooLarge -> PnlSlate
                    comp.profitDelta >= 0.0 -> PnlGreen
                    comp.isMorningPartialDay -> PnlSlate
                    else -> PnlBrightRed
                }

                val marginText = if (comp.hasMarginDelta) {
                    val marginSign = if (comp.marginDeltaPts >= 0.0) "+" else ""
                    "$marginSign${String.format(Locale.US, "%.1f", comp.marginDeltaPts)} pts"
                } else {
                    "—"
                }
                val marginColor = when {
                    !comp.hasMarginDelta -> PnlSlate
                    comp.marginDeltaPts >= 0.0 -> PnlGreen
                    comp.isMorningPartialDay -> PnlSlate
                    else -> PnlBrightRed
                }

                DeltaStatColumn(if (isBn) "বিক্রি" else "Revenue", revText, revColor, Modifier.weight(1f))
                DeltaStatColumn(profitLabel, profitText, profitColor, Modifier.weight(1f))
                DeltaStatColumn(if (isBn) "মার্জিন" else "Margin", marginText, marginColor, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DeltaStatColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(horizontalAlignment = Alignment.Start, modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = PnlSlate,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AnomalyAlertPill(anomaly: AdvisorAnomaly) {
    val bgColor = when (anomaly.severity) {
        AnomalySeverity.CRITICAL -> PnlBrightRed.copy(alpha = 0.10f)
        AnomalySeverity.WARNING -> MaterialTheme.appColors.lightGoldTint
        AnomalySeverity.INFO -> PnlGreen.copy(alpha = 0.10f)
    }
    val accent = when (anomaly.severity) {
        AnomalySeverity.CRITICAL -> PnlBrightRed
        AnomalySeverity.WARNING -> MaterialTheme.appColors.warningAccent
        AnomalySeverity.INFO -> PnlGreen
    }
    val icon = when (anomaly.severity) {
        AnomalySeverity.CRITICAL -> Icons.Default.WarningAmber
        AnomalySeverity.WARNING -> Icons.Default.TrendingDown
        AnomalySeverity.INFO -> Icons.Default.TrendingUp
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("advisor_anomaly_${anomaly.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = anomaly.title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PnlDarkInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = anomaly.detail,
                    fontSize = 11.5.sp,
                    color = PnlSlate,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun InteractiveActionCard(
    item: AdvisorActionItem,
    showActionButton: Boolean,
    onActionClick: () -> Unit
) {
    val badgeBg = when (item.type) {
        AdvisorActionType.RESTOCK -> if (item.isUrgent) PnlBrightRed.copy(alpha = 0.14f) else MaterialTheme.appColors.lightGoldTint
        AdvisorActionType.PRICE_CHECK -> MaterialTheme.appColors.lightGoldTint
        AdvisorActionType.CLEAR_SLOW_MOVER -> PnlPurpleBg
    }
    val badgeTint = when (item.type) {
        AdvisorActionType.RESTOCK -> if (item.isUrgent) PnlBrightRed else MaterialTheme.appColors.warningAccent
        AdvisorActionType.PRICE_CHECK -> MaterialTheme.appColors.warningAccent
        AdvisorActionType.CLEAR_SLOW_MOVER -> PnlPurpleInk
    }
    val actionIcon = when (item.type) {
        AdvisorActionType.RESTOCK -> Icons.Default.AddShoppingCart
        AdvisorActionType.PRICE_CHECK -> Icons.Default.Edit
        AdvisorActionType.CLEAR_SLOW_MOVER -> Icons.Default.LocalOffer
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        border = BorderStroke(1.dp, PnlPurpleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("advisor_action_card_${item.type.name.lowercase(Locale.ROOT)}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f, fill = true)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = item.badgeText,
                            color = badgeTint,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                if (showActionButton) {
                    Button(
                        onClick = onActionClick,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF6D28D9),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .testTag("advisor_action_btn_${item.type.name.lowercase(Locale.ROOT)}")
                    ) {
                        Icon(actionIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = item.actionLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Text(
                text = item.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = PnlDarkInk
            )
            Text(
                text = item.detail,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = PnlSlate
            )
        }
    }
}

@Composable
private fun CategoryMiniCard(
    label: String,
    categoryName: String,
    marginPct: Double,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PnlSubtleSurface,
        border = BorderStroke(1.dp, PnlPurpleBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = label, fontSize = 10.5.sp, color = PnlSlate)
            Text(
                text = categoryName,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = PnlDarkInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${String.format(Locale.US, "%.1f", marginPct)}%",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
    }
}

@Composable
private fun AiBoostStrategySection(
    aiState: AiAdvisorUiState,
    offlineBriefingMarkdown: String,
    savedAnalysis: SavedAiAnalysis?,
    generatedHHmm: String,
    cacheThrottle: AdvisorCacheThrottleState,
    isBn: Boolean,
    canRunAiNow: Boolean,
    onRunAiBoost: (Boolean) -> Unit,
    context: Context
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = PnlSubtleSurface,
        border = BorderStroke(1.dp, PnlPurpleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("advisor_ai_boost_section")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF6D28D9),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isBn) "Gemini AI গভীর বিশ্লেষণ" else "Gemini AI Deep Strategy",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF6D28D9),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val boostLabel = when {
                    aiState is AiAdvisorUiState.Loading || aiState is AiAdvisorUiState.Streaming ->
                        if (isBn) "চলছে..." else "Running..."
                    cacheThrottle.hasFreshCache ->
                        if (isBn) "তবুও রিফ্রেশ" else "Refresh anyway"
                    else ->
                        if (isBn) "AI বুস্ট" else "AI Boost"
                }
                TextButton(
                    onClick = { onRunAiBoost(cacheThrottle.hasFreshCache) },
                    enabled = canRunAiNow,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("advisor_ai_boost_button")
                ) {
                    Text(
                        text = boostLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (canRunAiNow) Color(0xFF6D28D9) else PnlSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            when (aiState) {
                is AiAdvisorUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = PnlPurpleInk
                        )
                        Text(
                            text = if (isBn) "আপনার দোকানের তথ্য বিশ্লেষণ করা হচ্ছে..." else "Analysing your store data...",
                            fontSize = 12.5.sp,
                            color = PnlSlate
                        )
                    }
                }
                is AiAdvisorUiState.Streaming -> {
                    AiAdvisorMarkdownContent(aiState.partialText)
                }
                is AiAdvisorUiState.Success -> {
                    val freshHHmm = StorePreferences.formatTimeHHmm(aiState.generatedAtMillis)
                    if (freshHHmm.isNotBlank()) {
                        Text(
                            text = if (isBn) "তৈরি হয়েছে $freshHHmm" else "Generated at $freshHHmm",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PnlPurpleInk,
                            modifier = Modifier.testTag("advisor_generated_at_label")
                        )
                    }
                    AiAdvisorMarkdownContent(aiState.adviceText)
                }
                is AiAdvisorUiState.Error -> {
                    // Show a short, friendly bilingual note inside the sheet (no raw API error text,
                    // no automatic retry, and no cooldown) followed by the offline smart summary.
                    val amberAccent = MaterialTheme.appColors.warningAccent
                    val friendlyNote = aiState.message.ifBlank {
                        AiBusinessAdvisorService.restingSummaryMessage(isBn)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.appColors.lightGoldTint,
                        border = BorderStroke(1.dp, amberAccent.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("advisor_ai_boost_amber_note")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = amberAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = friendlyNote,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = PnlDarkInk,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (aiState.technicalDetails.isNotBlank()) {
                        TechnicalDetailsExpander(
                            technicalDetails = aiState.technicalDetails,
                            isBn = isBn,
                            testTagPrefix = "advisor_boost",
                            isAppCheckError = aiState.kind == AiAdvisorErrorKind.APP_CHECK
                        )
                    }
                    AiAdvisorMarkdownContent(offlineBriefingMarkdown)
                }
                is AiAdvisorUiState.Idle -> {
                    if (savedAnalysis != null && savedAnalysis.adviceText.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (generatedHHmm.isNotBlank()) {
                                Text(
                                    text = if (isBn) "তৈরি হয়েছে $generatedHHmm" else "Generated at $generatedHHmm",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PnlPurpleInk,
                                    modifier = Modifier.testTag("advisor_generated_at_label")
                                )
                            }
                            if (cacheThrottle.hasFreshCache) {
                                Text(
                                    text = if (isBn) {
                                        "পরবর্তী সীমা ${cacheThrottle.remainingMinutes} মি."
                                    } else {
                                        "Next call in ${cacheThrottle.remainingMinutes}m"
                                    },
                                    fontSize = 10.5.sp,
                                    color = PnlSlate
                                )
                            }
                        }
                        AiAdvisorMarkdownContent(savedAnalysis.adviceText)
                    } else {
                        Text(
                            text = if (isBn) {
                                "উপরের অফলাইন সারাংশ তৎক্ষণাৎ তৈরি। আরও গভীর বৃদ্ধি ও কৌশলগত পরামর্শের জন্য AI বুস্ট ট্যাপ করুন।"
                            } else {
                                "Offline insights above are live right now. Tap AI Boost anytime for deeper growth strategy from Gemini."
                            },
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = PnlSlate
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdvisorRestockTab(
    report: AdvisorIntelligenceReport,
    isBn: Boolean,
    canEditPrice: Boolean,
    onRestockProduct: (Product) -> Unit,
    onQuickPriceEdit: (Product) -> Unit,
    onOpenReorderHub: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Restock Budget Hero Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = PnlPurpleBg,
            border = BorderStroke(1.dp, PnlPurpleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("advisor_restock_budget_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "১৪ দিনের আনুমানিক রিঅর্ডার বাজেট" else "14-Day Estimated Restock Budget",
                            fontSize = 11.5.sp,
                            color = PnlPurpleInk,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = PnlCalculations.formatCompactInr(report.totalRestockBudget),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PnlDarkInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenReorderHub,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .testTag("advisor_open_reorder_hub_button")
                    ) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isBn) "রিঅর্ডার হাব" else "Reorder Hub",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (report.missingCostPriceCount > 0) {
                    Text(
                        text = if (isBn) {
                            "* ${report.missingCostPriceCount}টি পণ্যের কেনা দাম নেই (বাজেট থেকে বাদ দেওয়া হয়েছে)"
                        } else {
                            "* ${report.missingCostPriceCount} item(s) have no cost price (excluded from budget)"
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.appColors.warningAccent,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isBn) "দ্রুত শেষ: ${report.outOfStockFastCount}টি" else "Urgent OOS: ${report.outOfStockFastCount}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (report.outOfStockFastCount > 0) PnlBrightRed else PnlGreen,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (isBn) "ধীর পণ্যে আটকে: ${PnlCalculations.formatCompactInr(report.totalSlowMoverCapital)}"
                        else "Slow stock tied: ${PnlCalculations.formatCompactInr(report.totalSlowMoverCapital)}",
                        fontSize = 11.5.sp,
                        color = PnlSlate,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Priority Low Stock Items
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (isBn) "অগ্রাধিকার রিঅর্ডার তালিকা (${report.restockItems.size})" else "Priority Restock List (${report.restockItems.size})",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF6D28D9)
            )
            if (report.lowStockNeverSoldCount > 0) {
                Text(
                    text = if (isBn) {
                        "মোট কম স্টক ${report.totalLowStockCount}টি • এর মধ্যে ${report.lowStockNeverSoldCount}টি পণ্য গত ৩০ দিনে কখনোই বিক্রি হয়নি (বাদ দেওয়া হয়েছে)"
                    } else {
                        "${report.totalLowStockCount} low stock total • ${report.lowStockNeverSoldCount} ${if (report.lowStockNeverSoldCount == 1) "item has" else "items have"} never sold in 30 days"
                    },
                    fontSize = 11.5.sp,
                    color = PnlSlate,
                    modifier = Modifier.testTag("advisor_restock_count_note")
                )
            }
        }

        if (report.restockItems.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PnlSubtleSurface,
                border = BorderStroke(1.dp, PnlPurpleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isBn) "সব পণ্যের পর্যাপ্ত স্টক আছে।" else "All items are currently above their low-stock threshold.",
                    fontSize = 13.sp,
                    color = PnlSlate,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            val topItems = report.restockItems.take(10)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                topItems.forEach { rec ->
                    RestockItemRow(
                        rec = rec,
                        isBn = isBn,
                        onRestock = { onRestockProduct(rec.product) }
                    )
                }
                val extra = report.restockItems.size - topItems.size
                if (extra > 0) {
                    Text(
                        text = if (isBn) "+$extra আরও কম স্টক পণ্য (রিঅর্ডার হাব দেখুন)" else "+$extra more low-stock items in Reorder Hub",
                        fontSize = 12.sp,
                        color = PnlSlate,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        // Slow Movers (30 days zero sales)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (isBn) "ধীরগতির পণ্য — ৩০ দিনে বিক্রি নেই (${report.slowMovers.size})" else "Slow Movers — No Sales in 30 Days (${report.slowMovers.size})",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF6D28D9)
        )

        if (report.slowMovers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PnlSubtleSurface,
                border = BorderStroke(1.dp, PnlPurpleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isBn) "গত ৩০ দিনে স্টকে থাকা সব পণ্য বিক্রি হয়েছে।" else "Every stocked item had sales in the last 30 days.",
                    fontSize = 13.sp,
                    color = PnlSlate,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            val topSlow = report.slowMovers.take(8)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                topSlow.forEach { slow ->
                    SlowMoverRow(
                        slow = slow,
                        isBn = isBn,
                        canEditPrice = canEditPrice,
                        onAdjustPrice = { onQuickPriceEdit(slow.product) }
                    )
                }
                val extraSlow = report.slowMovers.size - topSlow.size
                if (extraSlow > 0) {
                    Text(
                        text = if (isBn) "+$extraSlow আরও" else "+$extraSlow more",
                        fontSize = 12.sp,
                        color = PnlSlate,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RestockItemRow(
    rec: RestockRecommendation,
    isBn: Boolean,
    onRestock: () -> Unit
) {
    val soldStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(rec.soldLast7Days, rec.shortUnit)} ${rec.shortUnit}"
    val buyStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(rec.suggestedBuyQty, rec.shortUnit)} ${rec.shortUnit}"
    val leftStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(rec.currentStock, rec.shortUnit)} ${rec.shortUnit}"
    val statusColor = if (rec.isOutOfStock) PnlBrightRed else MaterialTheme.appColors.warningAccent
    val statusLabel = if (rec.isOutOfStock) "OUT OF STOCK" else (if (isBn) "$leftStr বাকি" else "$leftStr left")
    val velocityLabel = if (isBn) " • ৭ দিনে $soldStr" else " • sold $soldStr in 7d"
    val costTag = rec.estimatedCost?.let { "~${PnlCalculations.formatCompactInr(it)}" }
        ?: if (isBn) "কেনা দাম নেই" else "no cost price"

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        border = BorderStroke(1.dp, if (rec.isOutOfStock) PnlBrightRed.copy(alpha = 0.35f) else PnlPurpleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = rec.displayName,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PnlDarkInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = statusColor))
                        append(statusLabel)
                        pop()
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = PnlSlate))
                        append(velocityLabel)
                        pop()
                    },
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Text(
                    text = if (isBn) "সাজেস্টেড অর্ডার: +$buyStr ($costTag)"
                    else "Suggested buy: +$buyStr ($costTag)",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (rec.hasCostPrice) PnlPurpleInk else MaterialTheme.appColors.warningAccent
                )
            }
            OutlinedButton(
                onClick = onRestock,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .testTag("advisor_restock_item_${rec.product.id}")
            ) {
                Text(
                    text = if (isBn) "স্টক" else "Restock",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SlowMoverRow(
    slow: SlowMoverInsight,
    isBn: Boolean,
    canEditPrice: Boolean,
    onAdjustPrice: () -> Unit
) {
    val qtyStr = "${LocalBusinessAdvisorGenerator.formatQtyForUnit(slow.currentStock, slow.shortUnit)} ${slow.shortUnit}"

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        border = BorderStroke(1.dp, PnlPurpleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = slow.displayName,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PnlDarkInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isBn) "$qtyStr স্টকে • ${PnlCalculations.formatCompactInr(slow.tiedCapital)} আটকে আছে"
                    else "$qtyStr in stock • ${PnlCalculations.formatCompactInr(slow.tiedCapital)} tied up",
                    fontSize = 11.5.sp,
                    color = PnlSlate
                )
            }
            if (canEditPrice) {
                TextButton(
                    onClick = onAdjustPrice,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("advisor_slow_price_${slow.product.id}")
                ) {
                    Text(
                        text = if (isBn) "দাম বদলান" else "Adjust Price",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF6D28D9),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdvisorAskAiTab(
    messages: List<AdvisorChatMessage>,
    suggestedQuestions: List<String>,
    isBusy: Boolean,
    isBn: Boolean,
    onSendQuestion: (String) -> Unit,
    onClearChat: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    fun submitQuestion(q: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty() || isBusy) return
        onSendQuestion(trimmed)
        inputText = ""
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (messages.isEmpty()) {
            // Empty state: greeting line + suggestion chips only (no pre-inserted answer bubble)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("advisor_chat_empty_greeting")
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = PnlPurpleInk,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "হ্যালো! আপনার দোকানের লাভ, মার্জিন, স্টক বা খাতা সম্পর্কে প্রশ্ন করুন।"
                        } else {
                            "Hi! Ask a question about today's profit, margins, stock, or Khata."
                        },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 19.sp,
                        color = PnlDarkInk
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestedQuestions.forEach { suggestion ->
                        SuggestionChip(
                            onClick = { submitQuestion(suggestion) },
                            enabled = !isBusy,
                            label = {
                                Text(
                                    text = suggestion,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = SuggestionChipDefaults.suggestionChipColors(
                                containerColor = PnlPurpleBg,
                                labelColor = PnlPurpleInk
                            ),
                            border = BorderStroke(1.dp, PnlPurpleBorder),
                            modifier = Modifier.testTag("advisor_chat_chip")
                        )
                    }
                }
            }
        } else {
            // Quick Suggestion Chips row + Clear button once conversation starts
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(suggestedQuestions) { suggestion ->
                        SuggestionChip(
                            onClick = { submitQuestion(suggestion) },
                            enabled = !isBusy,
                            label = {
                                Text(
                                    text = suggestion,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = SuggestionChipDefaults.suggestionChipColors(
                                containerColor = PnlPurpleBg,
                                labelColor = PnlPurpleInk
                            ),
                            border = BorderStroke(1.dp, PnlPurpleBorder),
                            modifier = Modifier.testTag("advisor_chat_chip")
                        )
                    }
                }
                IconButton(
                    onClick = onClearChat,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("advisor_chat_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = if (isBn) "চ্যাট মুছুন" else "Clear chat",
                        tint = PnlSlate,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(message = msg, isBn = isBn)
                }
            }
        }

        // Input Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = if (isBn) "প্রশ্ন লিখুন (বাংলা বা ইংরেজি)..." else "Ask in English or Bengali...",
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitQuestion(inputText) }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("advisor_chat_input")
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (!isBusy && inputText.isNotBlank()) Color(0xFF6D28D9) else PnlPurpleBg
            ) {
                IconButton(
                    onClick = { submitQuestion(inputText) },
                    enabled = !isBusy && inputText.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("advisor_chat_send_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = PnlPurpleInk
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (isBn) "পাঠান" else "Send",
                            tint = if (inputText.isNotBlank()) Color.White else PnlSlate,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: AdvisorChatMessage,
    isBn: Boolean
) {
    if (message.isUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp),
                color = Color(0xFF6D28D9),
                modifier = Modifier.padding(start = 36.dp)
            ) {
                Text(
                    text = message.text,
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp),
            color = PnlSubtleSurface,
            border = BorderStroke(1.dp, PnlPurpleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 12.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (message.isOfflineFallback) {
                    val amberAccent = MaterialTheme.appColors.warningAccent
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.appColors.lightGoldTint
                        ) {
                            Text(
                                text = if (isBn) "অফলাইন উত্তর" else "Offline answer",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = amberAccent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (!message.fallbackNote.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.appColors.lightGoldTint,
                            border = BorderStroke(1.dp, amberAccent.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("advisor_chat_amber_note")
                        ) {
                            Text(
                                text = message.fallbackNote,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = PnlDarkInk,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                    if (!message.technicalDetails.isNullOrBlank()) {
                        TechnicalDetailsExpander(
                            technicalDetails = message.technicalDetails,
                            isBn = isBn,
                            testTagPrefix = "advisor_chat",
                            isAppCheckError = message.technicalDetails.contains("App Check", ignoreCase = true)
                        )
                    }
                }
                if (message.isStreaming && message.text.isBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = PnlPurpleInk
                        )
                        Text(
                            text = if (isBn) "উত্তর তৈরি হচ্ছে..." else "Thinking...",
                            fontSize = 12.sp,
                            color = PnlSlate
                        )
                    }
                } else {
                    AiAdvisorMarkdownContent(message.text)
                }
            }
        }
    }
}

@Composable
private fun TechnicalDetailsExpander(
    technicalDetails: String,
    isBn: Boolean,
    testTagPrefix: String,
    isAppCheckError: Boolean = false
) {
    val context = LocalContext.current
    val safeDetails = remember(technicalDetails) {
        AiServiceConfig.redactForLog(technicalDetails).trim()
    }
    if (safeDetails.isEmpty()) return

    var expanded by remember(safeDetails) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .testTag("${testTagPrefix}_technical_details_toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (isBn) "প্রযুক্তিগত বিবরণ (Technical details)" else "Technical details",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = PnlSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) {
                    if (isBn) "সংকুচিত করুন" else "Collapse technical details"
                } else {
                    if (isBn) "বিস্তারিত দেখুন" else "Expand technical details"
                },
                tint = PnlSlate,
                modifier = Modifier.size(15.dp)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.appColors.cardSurface,
                border = BorderStroke(1.dp, PnlBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_technical_details_body")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = safeDetails,
                        fontSize = 10.5.sp,
                        lineHeight = 14.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = PnlSlate
                    )
                    if (isAppCheckError && BuildConfig.DEBUG) {
                        val debugToken = remember(context) { readLocalAppCheckDebugToken(context) }
                        if (!debugToken.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", debugToken))
                                    Toast.makeText(
                                        context,
                                        if (isBn) "App Check ডিবাগ টোকেন কপি হয়েছে" else "App Check debug token copied",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("${testTagPrefix}_copy_appcheck_token_button")
                            ) {
                                Text(
                                    text = if (isBn) "ডিবাগ টোকেন কপি করুন" else "Copy App Check Debug Token",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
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
}
