package com.example.ui.screens.pnl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.BuildConfig
import com.example.util.readLocalAppCheckDebugToken
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.AiAdvisorErrorKind
import com.example.data.ai.AiAdvisorUiState
import com.example.data.model.LedgerEntry
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class AdvisorNode {
    data class Heading(val text: String) : AdvisorNode()
    data class Bullet(val titlePart: String, val bodyPart: String) : AdvisorNode()
    data class Paragraph(val text: String) : AdvisorNode()
}

fun parseAdvisorMarkdown(raw: String): List<AdvisorNode> {
    val lines = raw.lines()
    val nodes = mutableListOf<AdvisorNode>()
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.isBlank()) continue
        when {
            trimmed.startsWith("###") -> {
                val headingText = trimmed.removePrefix("###").trim().replace(Regex("[#*]+"), "").trim()
                if (headingText.isNotBlank()) {
                    nodes.add(AdvisorNode.Heading(headingText))
                }
            }
            trimmed.startsWith("*") || trimmed.startsWith("-") -> {
                val bulletText = trimmed.removePrefix("*").removePrefix("-").trim().replace("**", "").replace("*", "")
                val colonIdx = bulletText.indexOf(':')
                if (colonIdx > 0 && colonIdx < 50) {
                    val title = bulletText.substring(0, colonIdx + 1).trim()
                    val body = bulletText.substring(colonIdx + 1).trim()
                    nodes.add(AdvisorNode.Bullet(title, body))
                } else {
                    nodes.add(AdvisorNode.Bullet("", bulletText))
                }
            }
            else -> {
                val cleaned = trimmed.replace("**", "").replace("*", "").replace("#", "")
                if (cleaned.isNotBlank()) {
                    nodes.add(AdvisorNode.Paragraph(cleaned))
                }
            }
        }
    }
    return nodes
}

@Composable
fun AiAdvisorMarkdownContent(text: String) {
    val nodes = remember(text) { parseAdvisorMarkdown(text) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        nodes.forEach { node ->
            when (node) {
                is AdvisorNode.Heading -> {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = node.text,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF6D28D9)
                    )
                }
                is AdvisorNode.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(text = "•", fontWeight = FontWeight.Bold, color = Color(0xFF6D28D9))
                        Text(
                            text = androidx.compose.ui.text.buildAnnotatedString {
                                if (node.titlePart.isNotEmpty()) {
                                    withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = PnlDarkInk)) {
                                        append(node.titlePart)
                                        append(" ")
                                    }
                                }
                                val outOfStockToken = "OUT OF STOCK"
                                val oosIdx = node.bodyPart.indexOf(outOfStockToken)
                                if (oosIdx >= 0) {
                                    append(node.bodyPart.substring(0, oosIdx))
                                    withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = PnlBrightRed)) {
                                        append(outOfStockToken)
                                    }
                                    append(node.bodyPart.substring(oosIdx + outOfStockToken.length))
                                } else {
                                    append(node.bodyPart)
                                }
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = PnlDarkInk,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is AdvisorNode.Paragraph -> {
                    Text(
                        text = node.text,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = PnlDarkInk
                    )
                }
            }
        }
    }
}

fun hasRevenueDivergedOver5Percent(
    saved: com.example.ui.screens.SavedAiAnalysis,
    currentRevenue: Double
): Boolean {
    if (!saved.hasSnapshot) return true
    val diff = kotlin.math.abs(currentRevenue - saved.snapshotRevenue)
    if (diff < 0.01) return false
    val base = maxOf(kotlin.math.abs(currentRevenue), kotlin.math.abs(saved.snapshotRevenue))
    if (base <= 0.0) return false
    return (diff / base) > 0.05
}

@Composable
fun AiBusinessAdvisorDialog(
    state: AiAdvisorUiState,
    savedAnalysis: com.example.ui.screens.SavedAiAnalysis? = null,
    offlineSummaryText: String = "",
    snapshot: PnlSnapshot,
    isBn: Boolean,
    isStatsLoading: Boolean = false,
    cooldownUntilMs: Long = 0L,
    onRetry: () -> Unit,
    onLowStockClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val showOfflineSummary = state is AiAdvisorUiState.Error &&
        offlineSummaryText.isNotBlank() &&
        com.example.data.ai.LocalBusinessAdvisorGenerator.shouldUseOfflineSmartSummary(state)

    val currentText = when {
        showOfflineSummary -> offlineSummaryText
        state is AiAdvisorUiState.Streaming -> state.partialText
        state is AiAdvisorUiState.Success -> state.adviceText
        state is AiAdvisorUiState.Idle || state is AiAdvisorUiState.Error -> savedAnalysis?.adviceText.orEmpty()
        else -> ""
    }

    val cleanShareText = remember(currentText) {
        parseAdvisorMarkdown(currentText).joinToString("\n\n") { node ->
            when (node) {
                is AdvisorNode.Heading -> node.text
                is AdvisorNode.Bullet -> if (node.titlePart.isNotEmpty()) "${node.titlePart} ${node.bodyPart}" else node.bodyPart
                is AdvisorNode.Paragraph -> node.text
            }
        }
    }

    val shortSavedDate = remember(savedAnalysis?.generatedAtMillis) {
        savedAnalysis?.generatedAtMillis?.let { StorePreferences.formatShortTimestamp(it) }.orEmpty()
    }

    val isStaleSnapshot = savedAnalysis != null && (
        !savedAnalysis.hasSnapshot ||
            kotlin.math.abs(snapshot.totalRevenue - savedAnalysis.snapshotRevenue) >= 0.01 ||
            kotlin.math.abs(snapshot.netProfit - savedAnalysis.snapshotProfit) >= 0.01 ||
            snapshot.completedSalesCount != savedAnalysis.snapshotBillCount
        )

    val isRevenueDivergedOver5Pct = savedAnalysis != null &&
        hasRevenueDivergedOver5Percent(savedAnalysis, snapshot.totalRevenue)

    var showOldAdviceAnyway by remember(savedAnalysis?.generatedAtMillis, snapshot.period) {
        mutableStateOf(false)
    }

    var autoTriggeredForPeriod by remember(snapshot.period) {
        mutableStateOf(false)
    }

    LaunchedEffect(isStatsLoading, snapshot.period, savedAnalysis, state) {
        if (!isStatsLoading && savedAnalysis == null && state is AiAdvisorUiState.Idle && !autoTriggeredForPeriod) {
            autoTriggeredForPeriod = true
            onRetry()
        }
    }

    val isAutoStarting = !isStatsLoading && savedAnalysis == null && state is AiAdvisorUiState.Idle && !autoTriggeredForPeriod

    val headerSubtitle = when {
        showOfflineSummary -> if (isBn) {
            "স্মার্ট সারাংশ (অফলাইন) • ${snapshot.period.bnLabel}"
        } else {
            "Smart summary (offline) • ${snapshot.period.enLabel}"
        }
        savedAnalysis != null && (state is AiAdvisorUiState.Idle || state is AiAdvisorUiState.Error) -> {
            if (shortSavedDate.isNotBlank()) {
                if (isBn) "সংরক্ষিত পরামর্শ • $shortSavedDate" else "Saved advice • $shortSavedDate"
            } else {
                if (isBn) "সংরক্ষিত পরামর্শ" else "Saved advice"
            }
        }
        else -> {
            val modelLabel = com.example.data.ai.AiServiceConfig.PRIMARY_MODEL_DISPLAY_NAME
            if (isBn) "$modelLabel • ${snapshot.period.bnLabel}" else "$modelLabel • ${snapshot.period.enLabel}"
        }
    }

    fun computeRemainingSeconds(): Int {
        val remMs = cooldownUntilMs - System.currentTimeMillis()
        if (remMs <= 0L) return 0
        return kotlin.math.ceil(remMs / 1000.0).toInt().coerceAtLeast(0)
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

    val isBusy = isStatsLoading || isAutoStarting || state is AiAdvisorUiState.Loading || state is AiAdvisorUiState.Streaming
    val canRetryNow = !isBusy && remainingCooldownSec <= 0

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val isTablet = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .then(if (isTablet) Modifier.heightIn(max = 720.dp) else Modifier.fillMaxHeight(0.86f))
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
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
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
                                    fontSize = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = headerSubtitle,
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("ai_advisor_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                }

                // Live Telemetry Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PnlPurpleBg)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MiniTelemetryStat("Revenue", PnlCalculations.formatCompactInr(snapshot.totalRevenue), PnlDarkInk)
                    MiniTelemetryStat(
                        "Net Profit",
                        PnlCalculations.formatCompactInr(snapshot.netProfit),
                        if (snapshot.netProfit >= 0) PnlGreen else PnlBrightRed
                    )
                    MiniTelemetryStat("Margin", "${String.format(Locale.US, "%.1f", snapshot.netMarginPct)}%", PnlPurpleInk)
                    MiniTelemetryStat(
                        label = "Low Stock",
                        value = "${snapshot.lowStockTotalCount}",
                        valueColor = PnlBrightRed,
                        onClick = onLowStockClick,
                        modifier = Modifier.testTag("ai_advisor_low_stock_stat")
                    )
                }

                // Content Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    when {
                        isStatsLoading -> {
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
                        }

                        state is AiAdvisorUiState.Loading || isAutoStarting -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(color = PnlPurpleInk)
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = if (isBn) "আপনার দোকানের তথ্য বিশ্লেষণ করা হচ্ছে..."
                                    else "Analysing your store data...",
                                    color = PnlSlate,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        state is AiAdvisorUiState.Idle -> {
                            if (savedAnalysis != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (isStaleSnapshot) {
                                        AdvisorMergedWarningBanner(
                                            text = if (shortSavedDate.isNotBlank()) {
                                                if (isBn) {
                                                    "$shortSavedDate-এর পুরোনো পরামর্শ দেখানো হচ্ছে। আজকের সংখ্যার সাথে নাও মিলতে পারে।"
                                                } else {
                                                    "Showing old advice from $shortSavedDate. Numbers may not match today."
                                                }
                                            } else {
                                                if (isBn) {
                                                    "পুরোনো পরামর্শ দেখানো হচ্ছে। আজকের সংখ্যার সাথে নাও মিলতে পারে।"
                                                } else {
                                                    "Showing old advice. Numbers may not match today."
                                                }
                                            }
                                        )
                                    }

                                    if (isRevenueDivergedOver5Pct && !showOldAdviceAnyway) {
                                        CollapsedOldAdviceCard(
                                            isBn = isBn,
                                            onExpand = { showOldAdviceAnyway = true }
                                        )
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = PnlSubtleSurface,
                                            border = BorderStroke(1.dp, PnlPurpleBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
                                                AiAdvisorMarkdownContent(currentText)
                                            }
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(horizontal = 16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = PnlPurpleInk,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = if (isBn) {
                                            "নতুন AI ব্যবসা পরামর্শ পেতে নিচের রিফ্রেশ বাটনে ট্যাপ করুন।"
                                        } else {
                                            "Tap Refresh below to generate AI business advice for this period."
                                        },
                                        color = PnlSlate,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        state is AiAdvisorUiState.Error -> {
                            val hasSaved = savedAnalysis != null && savedAnalysis.adviceText.isNotBlank()
                            val bannerBg = MaterialTheme.appColors.lightGoldTint
                            val bannerAccent = MaterialTheme.appColors.warningAccent
                            val displayErrorMessage = if (state.kind == AiAdvisorErrorKind.RATE_LIMIT) {
                                if (remainingCooldownSec > 0) {
                                    if (isBn) {
                                        "অনেক বেশি অনুরোধ পাঠানো হয়েছে। ${remainingCooldownSec} সেকেন্ড পর আবার চেষ্টা করুন।"
                                    } else {
                                        "Too many requests. Try again in ${remainingCooldownSec}s."
                                    }
                                } else {
                                    if (isBn) {
                                        "অনেক বেশি অনুরোধ পাঠানো হয়েছিল। আবার চেষ্টা করতে নিচের রিফ্রেশে ট্যাপ করুন।"
                                    } else {
                                        "Too many requests. Tap Refresh below to try again."
                                    }
                                }
                            } else {
                                state.message
                            }

                            if (showOfflineSummary) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = PnlSubtleSurface,
                                        border = BorderStroke(1.dp, PnlPurpleBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ai_advisor_offline_summary_card")
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            AiAdvisorMarkdownContent(currentText)
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (BuildConfig.DEBUG && state.kind == AiAdvisorErrorKind.APP_CHECK) {
                                            val localDebugToken = remember { readLocalAppCheckDebugToken(context) }
                                            if (!localDebugToken.isNullOrBlank()) {
                                                TextButton(
                                                    onClick = {
                                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        clipboard.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", localDebugToken))
                                                        Toast.makeText(
                                                            context,
                                                            if (isBn) "App Check ডিবাগ টোকেন কপি করা হয়েছে" else "App Check debug token copied",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                    modifier = Modifier.testTag("ai_advisor_copy_debug_token_button")
                                                ) {
                                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(13.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = if (isBn) "ডিবাগ টোকেন" else "Copy Debug Token",
                                                        fontSize = 11.5.sp
                                                    )
                                                }
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                        TextButton(
                                            onClick = onRetry,
                                            enabled = canRetryNow,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("ai_advisor_try_ai_again_button")
                                        ) {
                                            Text(
                                                text = if (remainingCooldownSec > 0) {
                                                    if (isBn) "আবার AI চেষ্টা (${remainingCooldownSec}s)" else "Try AI again (${remainingCooldownSec}s)"
                                                } else {
                                                    if (isBn) "আবার AI চেষ্টা করুন" else "Try AI again"
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (canRetryNow) Color(0xFF6D28D9) else PnlSlate
                                            )
                                        }
                                    }
                                }
                            } else if (hasSaved && savedAnalysis != null) {
                                val mergedBannerText = if (isStaleSnapshot) {
                                    if (shortSavedDate.isNotBlank()) {
                                        if (isBn) {
                                            "$displayErrorMessage $shortSavedDate-এর পুরোনো পরামর্শ দেখানো হচ্ছে।"
                                        } else {
                                            "$displayErrorMessage Showing old advice from $shortSavedDate."
                                        }
                                    } else {
                                        if (isBn) {
                                            "$displayErrorMessage পুরোনো পরামর্শ দেখানো হচ্ছে।"
                                        } else {
                                            "$displayErrorMessage Showing old advice."
                                        }
                                    }
                                } else {
                                    if (isBn) {
                                        "$displayErrorMessage আগের সংরক্ষিত পরামর্শ দেখানো হচ্ছে।"
                                    } else {
                                        "$displayErrorMessage Showing last saved advice."
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdvisorMergedWarningBanner(text = mergedBannerText)

                                    if (BuildConfig.DEBUG && state.kind == AiAdvisorErrorKind.APP_CHECK) {
                                        val localDebugToken = remember { readLocalAppCheckDebugToken(context) }
                                        if (!localDebugToken.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", localDebugToken))
                                                    Toast.makeText(
                                                        context,
                                                        if (isBn) "App Check ডিবাগ টোকেন কপি করা হয়েছে" else "App Check debug token copied",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 36.dp)
                                                    .testTag("ai_advisor_copy_debug_token_button")
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBn) "ডিবাগ টোকেন কপি করুন" else "Copy Debug Token",
                                                    fontSize = 11.5.sp
                                                )
                                            }
                                        }
                                    }

                                    if (isRevenueDivergedOver5Pct && !showOldAdviceAnyway) {
                                        CollapsedOldAdviceCard(
                                            isBn = isBn,
                                            onExpand = { showOldAdviceAnyway = true }
                                        )
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = PnlSubtleSurface,
                                            border = BorderStroke(1.dp, PnlPurpleBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
                                                AiAdvisorMarkdownContent(currentText)
                                            }
                                        }
                                    }
                                }
                            } else {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.Center)
                                        .testTag("ai_advisor_error_banner"),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = bannerBg),
                                    border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.5f))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            tint = bannerAccent,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = displayErrorMessage,
                                            color = PnlDarkInk,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            textAlign = TextAlign.Center
                                        )
                                        if (BuildConfig.DEBUG && state.kind == AiAdvisorErrorKind.APP_CHECK) {
                                            val localDebugToken = remember { readLocalAppCheckDebugToken(context) }
                                            if (!localDebugToken.isNullOrBlank()) {
                                                Spacer(modifier = Modifier.height(10.dp))
                                                OutlinedButton(
                                                    onClick = {
                                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        clipboard.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", localDebugToken))
                                                        Toast.makeText(
                                                            context,
                                                            if (isBn) "App Check ডিবাগ টোকেন কপি করা হয়েছে" else "App Check debug token copied",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    },
                                                    modifier = Modifier.testTag("ai_advisor_copy_debug_token_button")
                                                ) {
                                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = if (isBn) "ডিবাগ টোকেন কপি করুন" else "Copy Debug Token",
                                                        fontSize = 12.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        state is AiAdvisorUiState.Streaming ||
                        state is AiAdvisorUiState.Success -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                            ) {
                                if (state is AiAdvisorUiState.Streaming) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(bottom = 10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = PnlPurpleInk
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isBn) "পরামর্শ তৈরি হচ্ছে..." else "Generating live insights...",
                                            fontSize = 12.sp,
                                            color = PnlPurpleInk,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = PnlSubtleSurface,
                                    border = BorderStroke(1.dp, PnlPurpleBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        AiAdvisorMarkdownContent(currentText)
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer Actions
                HorizontalDivider(color = PnlBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val footerRefreshLabel = if (remainingCooldownSec > 0) {
                        if (isBn) "পুনরায় (${remainingCooldownSec}s)" else "Refresh (${remainingCooldownSec}s)"
                    } else {
                        if (isBn) "পুনরায় বিশ্লেষণ" else "Refresh"
                    }
                    OutlinedButton(
                        onClick = onRetry,
                        enabled = canRetryNow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ai_advisor_footer_refresh_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(footerRefreshLabel, fontWeight = FontWeight.SemiBold)
                    }

                    if (currentText.isNotBlank()) {
                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, cleanShareText)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share AI Advice"))
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6D28D9), contentColor = Color.White),
                            modifier = Modifier
                                .weight(1.2f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "শেয়ার" else "Share Advice", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.primaryButtonBg, contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(if (isBn) "বন্ধ করুন" else "Close")
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun AdvisorMergedWarningBanner(text: String) {
    val bannerBg = MaterialTheme.appColors.lightGoldTint
    val bannerAccent = MaterialTheme.appColors.warningAccent
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_advisor_error_banner"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = bannerBg),
        border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = bannerAccent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                color = PnlDarkInk,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CollapsedOldAdviceCard(
    isBn: Boolean,
    onExpand: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = PnlSubtleSurface,
        border = BorderStroke(1.dp, PnlPurpleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            TextButton(
                onClick = onExpand,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ai_advisor_show_old_advice_button")
            ) {
                Text(
                    text = if (isBn) "তবুও পুরোনো পরামর্শ দেখুন" else "Show old advice anyway",
                    color = Color(0xFF6D28D9),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp
                )
            }
        }
    }
}

@Composable
private fun MiniTelemetryStat(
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
                        .padding(horizontal = 4.dp)
                } else {
                    Modifier
                }
            )
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = PnlSlate,
            maxLines = 1,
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
fun BusinessIntelligenceDialog(
    snapshot: PnlSnapshot,
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }

    val allStats = snapshot.biSummary.productAnalytics
    val filteredStats = remember(allStats, searchQuery, selectedFilter) {
        allStats.filter { stat ->
            val matchesQuery = searchQuery.isBlank() ||
                stat.name.contains(searchQuery, ignoreCase = true) ||
                stat.category.contains(searchQuery, ignoreCase = true)
            val matchesTab = when (selectedFilter) {
                "HIGH_MARGIN" -> stat.netProfit > 0.0 && stat.marginPct >= 10.0
                "LOSS" -> stat.stockOutLoss > 0.0 || stat.netProfit < 0.0
                "FAST" -> stat.velocityTag == "Fast Moving"
                "SLOW" -> stat.velocityTag == "Slow / Idle" && stat.currentStock > 0.0
                else -> true
            }
            matchesQuery && matchesTab
        }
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
                    .then(if (isTablet) Modifier.heightIn(max = 740.dp) else Modifier.fillMaxHeight(0.88f))
                    .testTag("bi_explorer_dialog"),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background,
                tonalElevation = 8.dp
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.appColors.lightGoldTint,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.TrendingUp, contentDescription = null, tint = MaterialTheme.appColors.warningAccent)
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (isBn) "বিজনেস ইন্টেলিজেন্স ও বিশ্লেষণ" else "Business Intelligence Explorer",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = PnlDarkInk
                            )
                            Text(
                                text = "${snapshot.period.enLabel} • ${allStats.size} products analyzed",
                                fontSize = 11.5.sp,
                                color = PnlSlate
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = PnlSlate)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(if (isBn) "পণ্য বা ক্যাটাগরি খুঁজুন..." else "Search product or category...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                val filters = listOf(
                    "ALL" to "All (${allStats.size})",
                    "FAST" to "Fast (${snapshot.biSummary.fastMovingCount})",
                    "SLOW" to "Slow/Idle (${snapshot.biSummary.slowMovingCount})",
                    "HIGH_MARGIN" to "High Margin",
                    "LOSS" to "Loss/Wastage"
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filters) { (key, label) ->
                        FilterChip(
                            selected = selectedFilter == key,
                            onClick = { selectedFilter = key },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (filteredStats.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isBn) "কোনো পণ্য পাওয়া যায়নি" else "No matching product insights found",
                            color = PnlSlate
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredStats, key = { it.productId }) { item ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = PnlCardSurface),
                                border = BorderStroke(1.dp, PnlBorder)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = PnlDarkInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = when (item.velocityTag) {
                                                "Fast Moving" -> MaterialTheme.appColors.lightGreenTint
                                                "Steady" -> MaterialTheme.appColors.infoTint
                                                else -> MaterialTheme.appColors.lightGoldTint
                                            }
                                        ) {
                                            Text(
                                                text = item.velocityTag,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = when (item.velocityTag) {
                                                    "Fast Moving" -> PnlGreen
                                                    "Steady" -> MaterialTheme.appColors.infoAccent
                                                    else -> MaterialTheme.appColors.warningAccent
                                                },
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Sold: ${"%.1f".format(item.qtySold)} ${item.unitType} • Stock: ${"%.1f".format(item.currentStock)}",
                                            fontSize = 11.5.sp,
                                            color = PnlSlate
                                        )
                                        Text(
                                            text = "Net: ${PnlCalculations.formatInr(item.netProfit, 0)}",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (item.netProfit >= 0) PnlGreen else PnlBrightRed
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Rev ${PnlCalculations.formatCompactInr(item.revenue)} | COGS ${PnlCalculations.formatCompactInr(item.cogs)}",
                                            fontSize = 11.sp,
                                            color = PnlSlate
                                        )
                                        if (item.stockOutLoss > 0.0) {
                                            Text(
                                                text = "Outflow Loss: ${PnlCalculations.formatCompactInr(item.stockOutLoss)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PnlBrightRed
                                            )
                                        } else {
                                            Text(
                                                text = "${String.format(Locale.US, "%.1f", item.marginPct)}% margin",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.appColors.infoAccent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
                }
            }
        }
        }
    }
}

@Composable
fun RepaymentDetailsDialog(
    entries: List<LedgerEntry>,
    title: String,
    isBn: Boolean,
    onDismiss: () -> Unit
) {
    val total = remember(entries) { entries.sumOf { it.amount } }
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.94f)
                    .heightIn(max = 560.dp)
                    .testTag("repayment_details_dialog"),
                shape = RoundedCornerShape(22.dp),
                color = PnlCardSurface,
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.appColors.lightGreenTint,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Payments, contentDescription = null, tint = PnlGreen)
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PnlDarkInk)
                            Text(
                                text = "${entries.size} ${if (isBn) "টি আদায়" else "payments"} • Total ${PnlCalculations.formatInr(total)}",
                                fontSize = 12.sp,
                                color = PnlGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = PnlSlate)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = PnlBorder)
                Spacer(modifier = Modifier.height(10.dp))

                if (entries.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isBn) "আজ কোনো বাকি আদায় রেকর্ড নেই" else "No Khata debt repayments recorded today",
                            color = PnlSlate,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(entries, key = { it.id }) { entry ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = PnlSubtleSurface),
                                border = BorderStroke(1.dp, PnlBorder)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.partyName.ifBlank { "Customer" },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = PnlDarkInk
                                        )
                                        Text(
                                            text = fmt.format(Date(entry.datetime)),
                                            fontSize = 11.sp,
                                            color = PnlSlate
                                        )
                                        if (entry.note.isNotBlank()) {
                                            Text(
                                                text = entry.note,
                                                fontSize = 11.5.sp,
                                                color = PnlSlate,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Text(
                                        text = "+${PnlCalculations.formatInr(entry.amount)}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = PnlGreen
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    Text(if (isBn) "বন্ধ করুন" else "Close", fontWeight = FontWeight.Bold)
                }
            }
        }
        }
    }
}
