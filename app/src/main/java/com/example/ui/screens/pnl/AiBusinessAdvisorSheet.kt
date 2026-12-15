package com.example.ui.screens.pnl

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.AdvisorCacheThrottleState
import com.example.data.ai.AdvisorChatMessage
import com.example.data.ai.AdvisorIntelligenceReport
import com.example.data.ai.AiAdvisorUiState
import com.example.data.ai.AiBusinessAdvisorService
import com.example.data.ai.AiServiceConfig
import com.example.data.model.Product
import com.example.ui.screens.SavedAiAnalysis
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.ProductMarginCalculator
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class AdvisorTab {
    OVERVIEW,
    RESTOCK,
    ASK_AI
}

@Composable
fun UpgradedAiBusinessAdvisorDialog(
    report: AdvisorIntelligenceReport,
    snapshot: PnlSnapshot,
    aiState: AiAdvisorUiState,
    savedAnalysis: SavedAiAnalysis?,
    chatMessages: List<AdvisorChatMessage>,
    isChatBusy: Boolean,
    isBn: Boolean,
    canEditPrice: Boolean,
    isStatsLoading: Boolean,
    cooldownUntilMs: Long,
    onRunAiBoost: (Boolean) -> Unit,
    onSendChatMessage: (String) -> Unit,
    onClearChat: () -> Unit,
    onRestockProduct: (Product) -> Unit,
    onUpdateProductPrice: (Product) -> Unit,
    onOpenReorderHub: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(AdvisorTab.OVERVIEW) }
    var editingPriceProduct by remember { mutableStateOf<Product?>(null) }

    fun computeRemainingSeconds(): Int {
        val remMs = cooldownUntilMs - System.currentTimeMillis()
        if (remMs <= 0L) return 0
        return ceil(remMs / 1000.0).toInt().coerceAtLeast(0)
    }

    var remainingCooldownSec by remember(cooldownUntilMs) {
        mutableIntStateOf(computeRemainingSeconds())
    }
    LaunchedEffect(cooldownUntilMs) {
        while (true) {
            val rem = computeRemainingSeconds()
            remainingCooldownSec = rem
            if (rem <= 0) break
            delay(1_000L)
        }
    }

    var clockTickMillis by remember(savedAnalysis?.generatedAtMillis, snapshot.period) {
        mutableStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(savedAnalysis?.generatedAtMillis, snapshot.period) {
        while (true) {
            val now = System.currentTimeMillis()
            clockTickMillis = now
            val status = AiBusinessAdvisorService.checkCacheThrottle(
                generatedAtMillis = savedAnalysis?.generatedAtMillis ?: 0L,
                adviceText = savedAnalysis?.adviceText.orEmpty(),
                nowMillis = now
            )
            if (!status.hasFreshCache) break
            delay(15_000L)
        }
    }
    val cacheThrottle = remember(savedAnalysis, clockTickMillis) {
        AiBusinessAdvisorService.checkCacheThrottle(
            generatedAtMillis = savedAnalysis?.generatedAtMillis ?: 0L,
            adviceText = savedAnalysis?.adviceText.orEmpty(),
            nowMillis = clockTickMillis
        )
    }

    val isAiBusy = isStatsLoading || aiState is AiAdvisorUiState.Loading || aiState is AiAdvisorUiState.Streaming
    val canRunAiNow = !isAiBusy

    val periodLabel = if (isBn) snapshot.period.bnLabel else snapshot.period.enLabel
    val headerSubtitle = when (aiState) {
        is AiAdvisorUiState.Streaming, is AiAdvisorUiState.Success -> {
            "${AiServiceConfig.PRIMARY_MODEL_DISPLAY_NAME} • $periodLabel"
        }
        else -> {
            if (isBn) "স্মার্ট সারসংক্ষেপ (অফলাইন) • $periodLabel"
            else "Smart summary (offline) • $periodLabel"
        }
    }

    val activeShareSource = remember(aiState, report.offlineBriefingMarkdown) {
        when (aiState) {
            is AiAdvisorUiState.Success -> aiState.adviceText
            is AiAdvisorUiState.Streaming -> aiState.partialText.ifBlank { report.offlineBriefingMarkdown }
            else -> report.offlineBriefingMarkdown
        }
    }

    val cleanShareText = remember(activeShareSource, report.offlineBriefingMarkdown, isBn) {
        buildCleanShareableAdvice(
            rawMarkdown = activeShareSource,
            offlineBriefingMarkdown = report.offlineBriefingMarkdown,
            isBn = isBn
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val isTablet = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .then(if (isTablet) Modifier.heightIn(max = 760.dp) else Modifier.fillMaxHeight(0.90f))
                    .testTag("ai_advisor_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.cardSurface,
                tonalElevation = 8.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF6D28D9), Color(0xFF4F46E5))
                                )
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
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
                                    color = Color.White.copy(alpha = 0.2f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = if (isBn) "AI বিজনেস অ্যাডভাইজার" else "AI Business Advisor",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = headerSubtitle,
                                        color = Color.White.copy(alpha = 0.88f),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("ai_advisor_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    // Live Telemetry Strip (weighted for 360dp + large font sizes)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PnlPurpleBg)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AdvisorTelemetryStat(
                            label = if (isBn) "বিক্রি" else "Revenue",
                            value = PnlCalculations.formatCompactInr(snapshot.totalRevenue),
                            valueColor = PnlDarkInk,
                            modifier = Modifier.weight(1f)
                        )
                        AdvisorTelemetryStat(
                            label = if (isBn) "নিট লাভ" else "Net Profit",
                            value = PnlCalculations.formatCompactInr(snapshot.netProfit),
                            valueColor = if (snapshot.netProfit >= 0) PnlGreen else PnlBrightRed,
                            modifier = Modifier.weight(1f)
                        )
                        AdvisorTelemetryStat(
                            label = if (isBn) "মার্জিন" else "Margin",
                            value = "${String.format(Locale.US, "%.1f", snapshot.netMarginPct)}%",
                            valueColor = PnlPurpleInk,
                            modifier = Modifier.weight(1f)
                        )
                        AdvisorTelemetryStat(
                            label = if (isBn) "কম স্টক" else "Low Stock",
                            value = "${report.totalLowStockCount}",
                            valueColor = if (report.totalLowStockCount > 0) PnlBrightRed else PnlGreen,
                            onClick = { selectedTab = AdvisorTab.RESTOCK },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ai_advisor_low_stock_stat")
                        )
                    }

                    // Tab Bar
                    val restockCount = report.restockItems.size
                    val tabs = listOf(
                        Triple(
                            AdvisorTab.OVERVIEW,
                            if (isBn) "সারসংক্ষেপ" else "Overview",
                            "advisor_tab_overview"
                        ),
                        Triple(
                            AdvisorTab.RESTOCK,
                            if (restockCount > 0) {
                                if (isBn) "রিঅর্ডার ($restockCount)" else "Restock ($restockCount)"
                            } else {
                                if (isBn) "রিঅর্ডার" else "Restock"
                            },
                            "advisor_tab_restock"
                        ),
                        Triple(
                            AdvisorTab.ASK_AI,
                            if (isBn) "AI-কে প্রশ্ন" else "Ask AI",
                            "advisor_tab_ask_ai"
                        )
                    )
                    val selectedIndex = tabs.indexOfFirst { it.first == selectedTab }.coerceAtLeast(0)

                    TabRow(
                        selectedTabIndex = selectedIndex,
                        containerColor = MaterialTheme.appColors.cardSurface,
                        contentColor = Color(0xFF6D28D9),
                        indicator = { tabPositions ->
                            if (selectedIndex < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedIndex]),
                                    height = 3.dp,
                                    color = Color(0xFF6D28D9)
                                )
                            }
                        },
                        divider = { HorizontalDivider(color = PnlBorder) }
                    ) {
                        tabs.forEach { (tab, label, tag) ->
                            val isSelected = selectedTab == tab
                            Tab(
                                selected = isSelected,
                                onClick = { selectedTab = tab },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag(tag),
                                text = {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) Color(0xFF6D28D9) else PnlSlate,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }

                    // Body Content
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (isStatsLoading) {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = PnlPurpleInk)
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = if (isBn) "দোকানের হিসাব লোড হচ্ছে..." else "Loading store stats...",
                                    color = PnlSlate,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            when (selectedTab) {
                                AdvisorTab.OVERVIEW -> {
                                    AdvisorOverviewTab(
                                        report = report,
                                        snapshot = snapshot,
                                        aiState = aiState,
                                        savedAnalysis = savedAnalysis,
                                        cacheThrottle = cacheThrottle,
                                        isBn = isBn,
                                        canEditPrice = canEditPrice,
                                        canRunAiNow = canRunAiNow,
                                        onRunAiBoost = onRunAiBoost,
                                        onRestockProduct = onRestockProduct,
                                        onQuickPriceEdit = { if (canEditPrice) editingPriceProduct = it },
                                        onViewRestockTab = { selectedTab = AdvisorTab.RESTOCK }
                                    )
                                }

                                AdvisorTab.RESTOCK -> {
                                    AdvisorRestockTab(
                                        report = report,
                                        isBn = isBn,
                                        canEditPrice = canEditPrice,
                                        onRestockProduct = onRestockProduct,
                                        onQuickPriceEdit = { if (canEditPrice) editingPriceProduct = it },
                                        onOpenReorderHub = onOpenReorderHub
                                    )
                                }

                                AdvisorTab.ASK_AI -> {
                                    AdvisorAskAiTab(
                                        messages = chatMessages,
                                        suggestedQuestions = report.suggestedQuestions,
                                        isBusy = isChatBusy,
                                        isBn = isBn,
                                        onSendQuestion = onSendChatMessage,
                                        onClearChat = onClearChat
                                    )
                                }
                            }
                        }
                    }

                    // Footer Bar
                    HorizontalDivider(color = PnlBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val aiBoostLabel = when {
                            isAiBusy -> if (isBn) "বিশ্লেষণ হচ্ছে..." else "Analysing..."
                            cacheThrottle.hasFreshCache -> if (isBn) "তবুও রিফ্রেশ" else "Refresh anyway"
                            else -> if (isBn) "AI বুস্ট" else "AI Boost"
                        }
                        OutlinedButton(
                            onClick = {
                                selectedTab = AdvisorTab.OVERVIEW
                                onRunAiBoost(cacheThrottle.hasFreshCache)
                            },
                            enabled = canRunAiNow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (canRunAiNow) Color(0xFF6D28D9) else PnlBorder
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ai_advisor_footer_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = if (canRunAiNow) Color(0xFF6D28D9) else PnlSlate,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = aiBoostLabel,
                                fontWeight = FontWeight.SemiBold,
                                color = if (canRunAiNow) Color(0xFF6D28D9) else PnlSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, cleanShareText)
                                }
                                context.startActivity(
                                    Intent.createChooser(
                                        intent,
                                        if (isBn) "পরামর্শ শেয়ার করুন" else "Share Advice"
                                    )
                                )
                            },
                            enabled = cleanShareText.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF6D28D9),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ai_advisor_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBn) "শেয়ার" else "Share Advice",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    // Inline Quick Price Edit Dialog (Admin role only)
    val targetProduct = editingPriceProduct
    if (canEditPrice && targetProduct != null) {
        QuickPriceEditDialog(
            product = targetProduct,
            isBn = isBn,
            onConfirmPrice = { newSellingPrice ->
                onUpdateProductPrice(targetProduct.copy(sellingPrice = newSellingPrice))
                editingPriceProduct = null
            },
            onDismiss = { editingPriceProduct = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickPriceEditDialog(
    product: Product,
    isBn: Boolean,
    onConfirmPrice: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    var priceText by remember(product.id) {
        mutableStateOf(formatPriceCompact(product.sellingPrice))
    }
    // Reset 2-tap below-cost confirmation whenever the entered price changes
    var confirmedBelowCost by remember(priceText) { mutableStateOf(false) }

    val parsedPrice = priceText.trim().toDoubleOrNull()
    val costPrice = product.costPrice.coerceAtLeast(0.0)
    val shortUnit = com.example.data.ai.LocalBusinessAdvisorGenerator.normalizeShortUnit(product.unitType)
    val marginResult = if (parsedPrice != null && parsedPrice > 0.0) {
        ProductMarginCalculator.calculateProductMargin(
            product = product,
            sellingPriceOverride = parsedPrice
        )
    } else {
        null
    }
    val isBelowCost = marginResult != null &&
        marginResult.normalizedPricePerBaseUnit < marginResult.normalizedCostPerBaseUnit
    val projectedMarginPct = marginResult?.marginPercent
    val marginColor = when {
        projectedMarginPct == null -> PnlSlate
        isBelowCost || projectedMarginPct < 5.0 -> PnlBrightRed
        projectedMarginPct < 8.0 -> Color(0xFFD97706)
        else -> PnlGreen
    }
    val canSave = parsedPrice != null && parsedPrice > 0.0

    // Suggested quick targets
    val plus5Price = if (product.sellingPrice > 0.0) ceil(product.sellingPrice * 1.05) else 0.0
    val target10MarginPrice = if (costPrice > 0.0) ceil(costPrice / 0.90) else 0.0
    val minus5ClearancePrice = if (product.sellingPrice > 0.0) {
        (product.sellingPrice * 0.95).roundToInt().toDouble().coerceAtLeast(costPrice)
    } else 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isBelowCost) Icons.Default.WarningAmber else Icons.Default.LocalOffer,
                contentDescription = null,
                tint = if (isBelowCost) PnlBrightRed else Color(0xFF6D28D9)
            )
        },
        title = {
            Text(
                text = if (isBn) "দাম আপডেট করুন" else "Quick Price Update",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            val productTitle = if (isBn && product.nameBn.isNotBlank()) product.nameBn else product.nameEn
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = productTitle,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = PnlDarkInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PnlSubtleSurface,
                    border = BorderStroke(1.dp, PnlBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "কেনা দাম" else "Cost Price",
                                fontSize = 11.sp,
                                color = PnlSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (costPrice > 0.0) "₹${formatPriceCompact(costPrice)}" else (if (isBn) "নেই" else "Not set"),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PnlDarkInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (isBn) "বর্তমান বিক্রি" else "Current Sell",
                                fontSize = 11.sp,
                                color = PnlSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "₹${formatPriceCompact(product.sellingPrice)}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PnlPurpleInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = priceText,
                    onValueChange = { next ->
                        if (next.isEmpty() || next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            priceText = next
                        }
                    },
                    label = { Text(if (isBn) "নতুন বিক্রির দাম (₹)" else "New Selling Price (₹)") },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    isError = isBelowCost,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("advisor_quick_price_input")
                )

                // Prominent below-cost warning requiring 2nd tap confirmation
                if (isBelowCost && parsedPrice != null) {
                    val lossPerUnit = costPrice - parsedPrice
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PnlBrightRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, PnlBrightRed.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("advisor_quick_price_below_cost_warning")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isBn) {
                                    "সতর্কতা: কেনা দামের (₹${formatPriceCompact(costPrice)}) চেয়ে কম দাম! প্রতি $shortUnit-এ ₹${formatPriceCompact(lossPerUnit)} লোকসান হবে।"
                                } else {
                                    "Warning: Below cost price (₹${formatPriceCompact(costPrice)}). You will lose ₹${formatPriceCompact(lossPerUnit)}/$shortUnit."
                                },
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = PnlBrightRed
                            )
                            Text(
                                text = if (confirmedBelowCost) {
                                    if (isBn) "নিশ্চিত করতে নিচের লাল বোতামে আবার ট্যাপ করুন।"
                                    else "Tap the red button again to confirm selling below cost."
                                } else {
                                    if (isBn) "লোকসানে দাম সেভ করতে দুইবার ট্যাপ করতে হবে।"
                                    else "Requires a second tap to confirm selling at a loss."
                                },
                                fontSize = 11.sp,
                                color = PnlDarkInk
                            )
                        }
                    }
                }

                // Quick preset buttons (FlowRow wraps gracefully at 360dp + large font)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (target10MarginPrice > 0.0) {
                        OutlinedButton(
                            onClick = { priceText = formatPriceCompact(target10MarginPrice) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                        ) {
                            Text(
                                text = if (isBn) "১০% মার্জিন" else "10% Margin",
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                    if (plus5Price > 0.0) {
                        OutlinedButton(
                            onClick = { priceText = formatPriceCompact(plus5Price) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                        ) {
                            Text(
                                text = "+5% (₹${formatPriceCompact(plus5Price)})",
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                    if (minus5ClearancePrice > 0.0 && minus5ClearancePrice < product.sellingPrice) {
                        OutlinedButton(
                            onClick = { priceText = formatPriceCompact(minus5ClearancePrice) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                        ) {
                            Text(
                                text = "-5%",
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Live margin preview
                if (parsedPrice != null && parsedPrice > 0.0) {
                    if (projectedMarginPct != null && marginResult != null) {
                        val profitPerUnit = marginResult.profitPerBaseUnit
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = marginColor.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, marginColor.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isBn) "নতুন মার্জিন" else "Projected Margin",
                                    fontSize = 12.sp,
                                    color = PnlDarkInk,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", projectedMarginPct)}% (₹${formatPriceCompact(profitPerUnit)}/$shortUnit)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = marginColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (isBn) "মার্জিন হিসাবের জন্য কেনা দাম সেট করা নেই" else "No cost price set to compute margin",
                            fontSize = 11.5.sp,
                            color = PnlSlate
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val valid = parsedPrice ?: return@Button
                    if (valid <= 0.0) return@Button
                    if (isBelowCost && !confirmedBelowCost) {
                        confirmedBelowCost = true
                    } else {
                        onConfirmPrice(valid)
                    }
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isBelowCost && confirmedBelowCost) PnlBrightRed else Color(0xFF6D28D9),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("advisor_quick_price_save_button")
            ) {
                val btnText = when {
                    isBelowCost && confirmedBelowCost -> if (isBn) "লোকসানে নিশ্চিত করুন" else "Confirm Below Cost"
                    else -> if (isBn) "দাম সংরক্ষণ করুন" else "Save Price"
                }
                Text(btnText, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        }
    )
}

@Composable
private fun AdvisorTelemetryStat(
    label: String,
    value: String,
    valueColor: Color,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClick)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                } else {
                    Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                }
            )
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = PnlSlate,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatPriceCompact(value: Double): String {
    val rounded = value.roundToInt().toDouble()
    return if (kotlin.math.abs(value - rounded) < 0.005) {
        rounded.toInt().toString()
    } else {
        String.format(Locale.US, "%.2f", value)
    }
}

private val MARKDOWN_STRIP_REGEX = Regex("""[#*`_~]+""")

internal fun buildCleanShareableAdvice(
    rawMarkdown: String,
    offlineBriefingMarkdown: String = "",
    isBn: Boolean = false
): String {
    if (rawMarkdown.isBlank()) return ""

    fun renderPlain(markdown: String): String {
        val nodes = parseAdvisorMarkdown(markdown)
        val sb = StringBuilder()
        nodes.forEach { node ->
            when (node) {
                is AdvisorNode.Heading -> {
                    val clean = node.text.replace(MARKDOWN_STRIP_REGEX, "").trim()
                    if (clean.isNotEmpty()) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(clean).append("\n")
                    }
                }
                is AdvisorNode.Bullet -> {
                    val title = node.titlePart.replace(MARKDOWN_STRIP_REGEX, "").trim()
                    val body = node.bodyPart.replace(MARKDOWN_STRIP_REGEX, "").trim()
                    if (title.isNotEmpty() || body.isNotEmpty()) {
                        sb.append("- ")
                        if (title.isNotEmpty()) {
                            sb.append(title).append(" ")
                        }
                        sb.append(body).append("\n")
                    }
                }
                is AdvisorNode.Paragraph -> {
                    val clean = node.text.replace(MARKDOWN_STRIP_REGEX, "").trim()
                    if (clean.isNotEmpty()) {
                        sb.append(clean).append("\n")
                    }
                }
            }
        }
        return sb.toString().trim()
    }

    val renderedMain = renderPlain(rawMarkdown)
    val expectedPrefix = if (isBn) "(১) আজ করণীয়" else "(1) Do this today"
    if (renderedMain.startsWith(expectedPrefix, ignoreCase = true) ||
        renderedMain.startsWith("(1) Do this today", ignoreCase = true)
    ) {
        return renderedMain
    }

    // If sharing Gemini AI Boost output that doesn't open with "(1) Do this today",
    // prepend the clean "(1) Do this today" action section from the live offline briefing.
    if (offlineBriefingMarkdown.isNotBlank()) {
        val offlinePlain = renderPlain(offlineBriefingMarkdown)
        val nextSectionIdx = offlinePlain.indexOf(if (isBn) "\n(২)" else "\n(2)")
        val doTodayBlock = if (nextSectionIdx > 0) {
            offlinePlain.substring(0, nextSectionIdx).trim()
        } else {
            offlinePlain
        }
        if (doTodayBlock.startsWith(expectedPrefix, ignoreCase = true) ||
            doTodayBlock.startsWith("(1) Do this today", ignoreCase = true)
        ) {
            return "$doTodayBlock\n\n$renderedMain".trim()
        }
    }

    return "$expectedPrefix\n$renderedMain".trim()
}
