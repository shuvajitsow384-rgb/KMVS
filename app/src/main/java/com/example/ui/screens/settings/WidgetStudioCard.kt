package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.ui.screens.NavTab
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveMaxControlWidth
import com.example.ui.theme.isTabletWidth
import com.example.widget.AmarDukanWidgetProvider
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class WidgetThemePreset(
    val id: String,
    val labelEn: String,
    val labelBn: String,
    val dotColor: Color,
    val gradientStart: Color,
    val gradientEnd: Color
) {
    ROYAL_CRIMSON(
        id = "ROYAL_CRIMSON",
        labelEn = "Royal Crimson",
        labelBn = "রয়্যাল ক্রিমসন",
        dotColor = Color(0xFF991B1B),
        gradientStart = Color(0xFFA31B24),
        gradientEnd = Color(0xFF650D15)
    ),
    MIDNIGHT_DARK(
        id = "MIDNIGHT_DARK",
        labelEn = "Midnight Dark",
        labelBn = "মিডনাইট ডার্ক",
        dotColor = Color(0xFF111827),
        gradientStart = Color(0xFF1E293B),
        gradientEnd = Color(0xFF0F172A)
    ),
    SAPPHIRE_BLUE(
        id = "SAPPHIRE_BLUE",
        labelEn = "Sapphire Blue",
        labelBn = "স্যাফায়ার ব্লু",
        dotColor = Color(0xFF1E3A8A),
        gradientStart = Color(0xFF1E40AF),
        gradientEnd = Color(0xFF172554)
    );

    companion object {
        fun fromId(id: String?): WidgetThemePreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ROYAL_CRIMSON
    }
}

data class WidgetTodaySnapshot(
    val todaySalesTotal: Double,
    val yesterdaySalesTotal: Double,
    val deltaAmount: Double,
    val deltaPct: Int,
    val billCount: Int,
    val cashTotal: Double,
    val upiTotal: Double,
    val creditTotal: Double = 0.0,
    val customModeSummary: String = "",
    val hasCustomModesToday: Boolean = false,
    val profitAmount: Double,
    val profitMarginPct: Int,
    val lowStockCount: Int,
    val goalAmount: Int,
    val goalPct: Int,
    val goalFraction: Float
)

fun computeTodayWidgetSnapshot(
    sales: List<Sale>,
    saleItems: List<SaleItem>,
    products: List<Product>,
    lowStockProducts: List<Product>,
    dailyGoal: Int,
    nowMillis: Long = System.currentTimeMillis(),
    configuredModes: List<com.example.data.model.PaymentModeOption> = com.example.data.store.StoreInfoManager.currentPaymentModes,
    behaviorHistory: Map<String, String> = com.example.data.store.StoreInfoManager.currentPaymentModeBehaviorHistory,
    saleReturns: List<SaleReturn> = emptyList(),
    allReturnItems: List<ReturnItem> = emptyList()
): WidgetTodaySnapshot {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val todayStart = cal.timeInMillis

    cal.add(Calendar.DAY_OF_YEAR, 1)
    val tomorrowStart = cal.timeInMillis

    val yesterdayStart = todayStart - 24L * 60L * 60L * 1000L

    val completedSales = sales.filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
    val completedSalesById = completedSales.associateBy { it.id }
    val todaySales = completedSales.filter { it.datetime in todayStart until tomorrowStart }
    val yesterdaySales = completedSales.filter { it.datetime in yesterdayStart until todayStart }
    val todayReturns = saleReturns.filter { it.datetime in todayStart until tomorrowStart }
    val yesterdayReturns = saleReturns.filter { it.datetime in yesterdayStart until todayStart }

    val productMap = products.associateBy { it.id }
    val todaySummary = com.example.util.PnlCalculations.calculateSummaryFromFiltered(
        filteredSales = todaySales,
        filteredReturns = todayReturns,
        allSaleItems = saleItems,
        allReturnItems = allReturnItems,
        products = products,
        filteredExpenses = emptyList(),
        filteredStockOutEntries = emptyList(),
        allCompletedSalesById = completedSalesById
    )
    val yesterdayReturnAdj = com.example.util.ReturnExchangeCalculator.computePeriodPnlAdjustment(
        periodReturns = yesterdayReturns,
        allReturnItems = allReturnItems,
        productMap = productMap,
        allSaleItems = saleItems,
        salesById = completedSalesById
    )

    val paymentSummary = com.example.data.model.PaymentModeRegistry.summarizeSales(
        sales = todaySales,
        configuredModes = configuredModes,
        behaviorHistory = behaviorHistory,
        saleRevenueResolver = { com.example.util.PnlCalculations.resolveSaleRevenue(it) },
        returnModeAdjustments = todaySummary.returnAdjustment.modeAdjustments
    )
    val todayTotal = todaySummary.totalBilledRevenue
    val yesterdayTotal = yesterdaySales.sumOf { com.example.util.PnlCalculations.resolveSaleRevenue(it) } +
        yesterdayReturnAdj.revenueAdjustment
    val deltaAmount = todayTotal - yesterdayTotal
    val deltaPct = when {
        yesterdayTotal > 0.0 -> ((deltaAmount / yesterdayTotal) * 100.0).roundToInt()
        todayTotal > 0.0 -> 100
        else -> 0
    }

    val cashTotal = paymentSummary.cashLikeTotal
    val upiTotal = paymentSummary.upiLikeTotal
    val creditTotal = paymentSummary.creditTotal
    val customEntriesToday = paymentSummary.entries.filter { !it.isBuiltIn && kotlin.math.abs(it.amount) > 0.005 }
    val customModeSummary = if (customEntriesToday.isNotEmpty()) {
        customEntriesToday.joinToString(" • ") { entry ->
            "${entry.displayNameEn} ${formatRupee(entry.amount)}"
        }
    } else {
        ""
    }

    val profitAmount = if (saleItems.isEmpty() && saleReturns.isEmpty()) {
        0.0
    } else {
        todaySummary.grossBilledProfit
    }

    val profitMarginPct = if (todayTotal > 0.005) {
        ((profitAmount / todayTotal) * 100.0).roundToInt()
    } else {
        0
    }

    val effectiveLowStockCount = if (lowStockProducts.isNotEmpty()) {
        lowStockProducts.size
    } else {
        products.count { com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(it) }
    }

    val safeGoal = dailyGoal.coerceAtLeast(1)
    val goalPct = ((todayTotal / safeGoal.toDouble()) * 100.0).roundToInt().coerceAtLeast(0)
    val goalFraction = (todayTotal / safeGoal.toDouble()).toFloat().coerceIn(0f, 1f)

    return WidgetTodaySnapshot(
        todaySalesTotal = todayTotal,
        yesterdaySalesTotal = yesterdayTotal,
        deltaAmount = deltaAmount,
        deltaPct = deltaPct,
        billCount = todaySales.size,
        cashTotal = cashTotal,
        upiTotal = upiTotal,
        creditTotal = creditTotal,
        customModeSummary = customModeSummary,
        hasCustomModesToday = customEntriesToday.isNotEmpty(),
        profitAmount = profitAmount,
        profitMarginPct = profitMarginPct,
        lowStockCount = effectiveLowStockCount,
        goalAmount = safeGoal,
        goalPct = goalPct,
        goalFraction = goalFraction
    )
}

private fun formatRupee(amount: Double): String {
    val rounded = amount.roundToInt()
    return if (abs(amount - rounded) < 0.05) {
        "₹$rounded"
    } else {
        "₹" + String.format(Locale.ENGLISH, "%.2f", amount)
    }
}

@Composable
fun WidgetStudioCard(
    isBn: Boolean,
    storeName: String,
    sales: List<Sale>,
    saleItems: List<SaleItem>,
    products: List<Product>,
    lowStockProducts: List<Product>,
    onQuickNavigate: (NavTab) -> Unit,
    saleReturns: List<SaleReturn> = emptyList(),
    allReturnItems: List<ReturnItem> = emptyList()
) {
    val context = LocalContext.current

    var selectedWidgetTheme by remember {
        mutableStateOf(WidgetThemePreset.fromId(StorePreferences.getWidgetThemeId(context)))
    }
    var dailyGoal by remember {
        mutableStateOf(StorePreferences.getWidgetDailyGoal(context))
    }
    var goalInputText by remember {
        mutableStateOf(dailyGoal.toString())
    }
    var showProfit by remember {
        mutableStateOf(StorePreferences.isWidgetShowProfitEnabled(context))
    }
    var showLowStock by remember {
        mutableStateOf(StorePreferences.isWidgetShowLowStockEnabled(context))
    }
    var showGoalBar by remember {
        mutableStateOf(StorePreferences.isWidgetShowGoalBarEnabled(context))
    }
    var privacyHidden by remember {
        mutableStateOf(StorePreferences.isWidgetPrivacyHidden(context))
    }

    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    val snapshot = remember(
        sales,
        saleItems,
        products,
        lowStockProducts,
        dailyGoal,
        storeInfoState.paymentModes,
        storeInfoState.paymentModeBehaviorHistory,
        saleReturns,
        allReturnItems
    ) {
        computeTodayWidgetSnapshot(
            sales = sales,
            saleItems = saleItems,
            products = products,
            lowStockProducts = lowStockProducts,
            dailyGoal = dailyGoal,
            configuredModes = storeInfoState.paymentModes,
            behaviorHistory = storeInfoState.paymentModeBehaviorHistory,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems
        )
    }

    LaunchedEffect(snapshot, selectedWidgetTheme, showProfit, showLowStock, showGoalBar, privacyHidden) {
        AmarDukanWidgetProvider.persistSnapshot(
            context = context,
            todaySales = snapshot.todaySalesTotal,
            deltaAmount = snapshot.deltaAmount,
            deltaPct = snapshot.deltaPct,
            billCount = snapshot.billCount,
            cashTotal = snapshot.cashTotal,
            upiTotal = snapshot.upiTotal,
            profitAmount = snapshot.profitAmount,
            profitMarginPct = snapshot.profitMarginPct,
            lowStockCount = snapshot.lowStockCount,
            creditTotal = snapshot.creditTotal,
            customModeSummary = snapshot.customModeSummary
        )
        AmarDukanWidgetProvider.updateAllWidgets(context)
    }

    SettingsCardContainer(modifier = Modifier.testTag("widget_studio_card")) {
        // Card Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsLeadingBadge(
                icon = Icons.Default.DashboardCustomize,
                bgColor = SettingsPalette.AmberBg,
                iconTint = Color(0xFFB45309)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "হোম স্ক্রিন উইজেট স্টুডিও" else "Home Screen Widget Studio",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = SettingsPalette.TextPrimary
                )
                Text(
                    text = if (isBn) "থিম, লক্ষ্য ও দ্রুত শর্টকাট কাস্টমাইজ করুন" else "Customize themes, targets & quick shortcuts",
                    fontSize = 12.sp,
                    color = SettingsPalette.TextSecondary
                )
            }
            IconButton(
                onClick = {
                    AmarDukanWidgetProvider.persistSnapshot(
                        context = context,
                        todaySales = snapshot.todaySalesTotal,
                        deltaAmount = snapshot.deltaAmount,
                        deltaPct = snapshot.deltaPct,
                        billCount = snapshot.billCount,
                        cashTotal = snapshot.cashTotal,
                        upiTotal = snapshot.upiTotal,
                        profitAmount = snapshot.profitAmount,
                        profitMarginPct = snapshot.profitMarginPct,
                        lowStockCount = snapshot.lowStockCount,
                        creditTotal = snapshot.creditTotal,
                        customModeSummary = snapshot.customModeSummary
                    )
                    AmarDukanWidgetProvider.updateAllWidgets(context)
                    Toast.makeText(
                        context,
                        if (isBn) "উইজেট প্রিভিউ ও হোম উইজেট রিফ্রেশ হয়েছে" else "Widget preview & home widgets refreshed",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                modifier = Modifier.testTag("refresh_widget_studio_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Widget",
                    tint = SettingsPalette.TextPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = if (isBn) "লাইভ হোম স্ক্রিন প্রিভিউ:" else "LIVE HOME SCREEN PREVIEW:",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = SettingsPalette.TextSecondary,
            letterSpacing = 0.5.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Live Home Screen Preview Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(selectedWidgetTheme.gradientStart, selectedWidgetTheme.gradientEnd)
                    )
                )
                .padding(14.dp)
                .testTag("widget_live_preview_card")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Storefront,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = storeName,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                val next = !privacyHidden
                                privacyHidden = next
                                StorePreferences.setWidgetPrivacyHidden(context, next)
                            }
                            .testTag("widget_preview_privacy_eye")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (privacyHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Toggle Privacy",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "আজকের বিক্রি" else "TODAY'S SALES",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.78f),
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = if (isBn) "আপডেট: এইমাত্র" else "Updated: Just now",
                        fontSize = 9.5.sp,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Amount + Delta Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (privacyHidden) "₹••••" else formatRupee(snapshot.todaySalesTotal),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    val isPositive = snapshot.deltaAmount >= 0.0
                    val arrow = if (isPositive) "▲ +" else "▼ -"
                    val pctPrefix = if (snapshot.deltaPct >= 0) "+" else ""
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isPositive) Color(0xFF16A34A) else Color(0xFFDC2626)
                    ) {
                        Text(
                            text = if (privacyHidden) {
                                "••%"
                            } else {
                                "$arrow${formatRupee(abs(snapshot.deltaAmount))} ($pctPrefix${snapshot.deltaPct}%)"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Pills Row 1: Bills + Cash/UPI Split
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFFACC15)
                    ) {
                        Text(
                            text = if (isBn) "${snapshot.billCount}টি বিল" else "${snapshot.billCount} Bills",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111827),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.28f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Payments,
                                contentDescription = null,
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = if (privacyHidden) "₹••" else "₹${snapshot.cashTotal.roundToInt()}",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "|",
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.45f)
                            )
                            Icon(
                                imageVector = Icons.Default.Smartphone,
                                contentDescription = null,
                                tint = Color(0xFFE5E7EB),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = if (privacyHidden) "₹••" else "₹${snapshot.upiTotal.roundToInt()}",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.28f)
                    ) {
                        Text(
                            text = if (privacyHidden) "Credit ₹••" else "Credit ₹${snapshot.creditTotal.roundToInt()}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFDE68A),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                if (snapshot.customModeSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.24f)
                    ) {
                        Text(
                            text = if (privacyHidden) "Custom: •••" else snapshot.customModeSummary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFE0F2FE),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                // Pills Row 2: Profit & Low Stock
                if (showProfit || showLowStock) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (showProfit) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF15803D)
                            ) {
                                Text(
                                    text = if (privacyHidden) {
                                        "Profit: ₹•• (${snapshot.profitMarginPct}%)"
                                    } else {
                                        "Profit: ₹${snapshot.profitAmount.roundToInt()} (${snapshot.profitMarginPct}%)"
                                    },
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (showLowStock) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = Color(0xFFFACC15),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "${snapshot.lowStockCount} Low Stock",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                // Goal Progress Section
                if (showGoalBar) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TrackChanges,
                            contentDescription = null,
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (privacyHidden) {
                                "Goal: ₹•• / ₹${snapshot.goalAmount} (${snapshot.goalPct}%)"
                            } else {
                                "Goal: ₹${snapshot.todaySalesTotal.roundToInt()} / ₹${snapshot.goalAmount} (${snapshot.goalPct}%)"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.92f)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { snapshot.goalFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = Color(0xFF22C55E),
                        trackColor = Color.Black.copy(alpha = 0.32f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4 Quick Shortcut Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WidgetShortcutButton(
                        label = "+ Sale",
                        icon = Icons.Default.ShoppingCart,
                        isPrimary = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("widget_shortcut_pos"),
                        onClick = { onQuickNavigate(NavTab.POS_BILL) }
                    )
                    WidgetShortcutButton(
                        label = "Khata",
                        icon = Icons.Default.MenuBook,
                        isPrimary = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("widget_shortcut_khata"),
                        onClick = { onQuickNavigate(NavTab.KHATA) }
                    )
                    WidgetShortcutButton(
                        label = "Stock",
                        icon = Icons.Default.Inventory2,
                        isPrimary = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("widget_shortcut_stock"),
                        onClick = { onQuickNavigate(NavTab.STOCK) }
                    )
                    WidgetShortcutButton(
                        label = "P&L",
                        icon = Icons.Default.BarChart,
                        isPrimary = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("widget_shortcut_pnl"),
                        onClick = { onQuickNavigate(NavTab.PNL) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Select Widget Theme
        Text(
            text = if (isBn) "উইজেট থিম বেছে নিন:" else "Select Widget Theme:",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = SettingsPalette.TextPrimary
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WidgetThemePreset.entries.forEach { preset ->
                val isSelected = selectedWidgetTheme == preset
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) SettingsPalette.MaroonSoftBg else SettingsPalette.ElevatedSurface,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) SettingsPalette.Maroon else SettingsPalette.CardBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            selectedWidgetTheme = preset
                            StorePreferences.setWidgetThemeId(context, preset.id)
                        }
                        .testTag("widget_theme_${preset.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(preset.dotColor)
                                .border(1.5.dp, Color(0xFFD1D5DB), CircleShape)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (isBn) preset.labelBn else preset.labelEn,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) SettingsPalette.Maroon else SettingsPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Daily Sales Target Goal
        Text(
            text = if (isBn) "দৈনিক বিক্রির লক্ষ্য:" else "Daily Sales Target Goal:",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = SettingsPalette.TextPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = goalInputText,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(7)
                goalInputText = digits
                val parsed = digits.toIntOrNull()
                if (parsed != null && parsed >= 100) {
                    dailyGoal = parsed
                    StorePreferences.setWidgetDailyGoal(context, parsed)
                }
            },
            label = { Text(if (isBn) "দৈনিক লক্ষ্য (₹)" else "Daily Goal (₹)", fontSize = adaptiveBodySize(12.sp, 14.sp)) },
            leadingIcon = {
                Text(
                    text = "₹",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SettingsPalette.Maroon
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SettingsPalette.Maroon,
                unfocusedBorderColor = SettingsPalette.CardBorder,
                focusedContainerColor = SettingsPalette.ElevatedSurface,
                unfocusedContainerColor = SettingsPalette.ElevatedSurface,
                focusedTextColor = SettingsPalette.TextPrimary,
                unfocusedTextColor = SettingsPalette.TextPrimary
            ),
            modifier = Modifier
                .adaptiveMaxControlWidth()
                .fillMaxWidth()
                .testTag("widget_daily_goal_input")
        )

        Spacer(modifier = Modifier.height(8.dp))

        val isTablet = isTabletWidth()
        val goalPresets = listOf(2000 to "₹2k", 5000 to "₹5k", 10000 to "₹10k", 25000 to "₹25k", 50000 to "₹50k")
        Row(
            modifier = Modifier
                .adaptiveMaxControlWidth()
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            goalPresets.forEach { (amount, label) ->
                val isSelected = dailyGoal == amount
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) SettingsPalette.Maroon else SettingsPalette.SubtleSurface,
                    modifier = Modifier
                        .weight(1f)
                        .height(if (isTablet) 48.dp else 34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            dailyGoal = amount
                            goalInputText = amount.toString()
                            StorePreferences.setWidgetDailyGoal(context, amount)
                        }
                        .testTag("widget_goal_preset_$amount")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            fontSize = adaptiveBodySize(11.5.sp, 14.sp),
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) Color.White else SettingsPalette.TextPrimary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Widget Feature & Privacy Toggles
        Text(
            text = if (isBn) "উইজেট ফিচার ও প্রাইভেসি টগল:" else "Widget Feature & Privacy Toggles:",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = SettingsPalette.TextPrimary
        )

        Spacer(modifier = Modifier.height(8.dp))

        WidgetToggleRow(
            title = if (isBn) "লাভ ও মার্জিন দেখান" else "Show Profit & Margin",
            subtitle = if (isBn) "আজকের নেট লাভ ও মার্জিন পিল দেখান" else "Display today's profit pill on widget",
            checked = showProfit,
            testTag = "widget_toggle_profit",
            onCheckedChange = {
                showProfit = it
                StorePreferences.setWidgetShowProfitEnabled(context, it)
            }
        )
        HorizontalDivider(color = SettingsPalette.CardBorder, thickness = 0.75.dp)

        WidgetToggleRow(
            title = if (isBn) "কম স্টক ব্যাজ দেখান" else "Show Low Stock Badge",
            subtitle = if (isBn) "কম স্টকের পণ্যের সংখ্যা সতর্কতা দেখান" else "Alert low inventory item count",
            checked = showLowStock,
            testTag = "widget_toggle_low_stock",
            onCheckedChange = {
                showLowStock = it
                StorePreferences.setWidgetShowLowStockEnabled(context, it)
            }
        )
        HorizontalDivider(color = SettingsPalette.CardBorder, thickness = 0.75.dp)

        WidgetToggleRow(
            title = if (isBn) "দৈনিক লক্ষ্য অগ্রগতি বার" else "Show Daily Goal Progress",
            subtitle = if (isBn) "লক্ষ্য অনুযায়ী প্রোগ্রেস বার দেখান" else "Show target progress bar on widget",
            checked = showGoalBar,
            testTag = "widget_toggle_goal_bar",
            onCheckedChange = {
                showGoalBar = it
                StorePreferences.setWidgetShowGoalBarEnabled(context, it)
            }
        )
        HorizontalDivider(color = SettingsPalette.CardBorder, thickness = 0.75.dp)

        WidgetToggleRow(
            title = if (isBn) "প্রাইভেসি মোড (অঙ্ক লুকান)" else "Privacy Mode (Mask Amounts)",
            subtitle = if (isBn) "বিক্রি ও লাভের সংখ্যা •••• দিয়ে ঢেকে রাখুন" else "Hide sales and profit figures behind ••••",
            checked = privacyHidden,
            testTag = "widget_toggle_privacy",
            onCheckedChange = {
                privacyHidden = it
                StorePreferences.setWidgetPrivacyHidden(context, it)
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = { AmarDukanWidgetProvider.requestPinWidget(context) },
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, SettingsPalette.CardBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = SettingsPalette.TextPrimary),
            contentPadding = PaddingValues(vertical = 11.dp, horizontal = 14.dp),
            modifier = Modifier
                .adaptiveMaxControlWidth()
                .fillMaxWidth()
                .then(if (isTablet) Modifier.height(48.dp) else Modifier)
                .testTag("pin_home_widget_button")
        ) {
            Icon(
                imageVector = Icons.Default.AddToHomeScreen,
                contentDescription = null,
                tint = SettingsPalette.Maroon,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isBn) "হোম স্ক্রিনে উইজেট পিন করুন" else "Add Widget to Home Screen",
                fontSize = adaptiveBodySize(13.sp, 14.sp),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun WidgetShortcutButton(
    label: String,
    icon: ImageVector,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isPrimary) Color(0xFFFACC15) else Color.White.copy(alpha = 0.12f),
        border = if (isPrimary) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isPrimary) Color(0xFF111827) else Color.White,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isPrimary) Color(0xFF111827) else Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WidgetToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SettingsPalette.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = SettingsPalette.TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SettingsPalette.Maroon,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFFD1D5DB)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
