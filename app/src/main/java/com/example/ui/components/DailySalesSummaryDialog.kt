package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.TABLET_MIN_TOUCH_TARGET
import com.example.ui.theme.ThemeAccentGold
import com.example.ui.theme.ThemeCardBorder
import com.example.ui.theme.ThemeLightGoldTint
import com.example.ui.theme.ThemeLightGreenTint
import com.example.ui.theme.ThemeLightRedTint
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillDiscountCalculator
import com.example.util.BillReturnStatus
import com.example.util.CategoryMarginStat
import com.example.util.ExpenseDateUtils
import com.example.util.PnlCalculations
import com.example.util.ReturnExchangeCalculator
import com.example.util.SalesHistoryHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class CategorySortOption(val enLabel: String, val bnLabel: String) {
    PROFIT("Profit", "লাভ"),
    MARGIN("Margin %", "মার্জিন %"),
    SALES("Sales", "বিক্রয়")
}

@Composable
fun DailySalesSummaryDialog(
    sales: List<Sale>,
    allSaleItems: List<SaleItem>,
    returns: List<SaleReturn>,
    allReturnItems: List<ReturnItem> = emptyList(),
    products: List<Product> = emptyList(),
    ledgerEntries: List<LedgerEntry> = emptyList(),
    expenses: List<Expense> = emptyList(),
    stockOutEntries: List<StockOutEntry> = emptyList(),
    customers: List<Customer> = emptyList(),
    staffId: String = "",
    staffName: String = "",
    canDeleteSales: Boolean = true,
    canDeleteReturns: Boolean = canDeleteSales,
    onDeleteSale: (String) -> Unit = {},
    onDismissDuplicate: (String) -> Unit = {},
    onDeleteReturn: ((String) -> Unit)? = null,
    onProcessReturn: ((SaleReturn, List<ReturnItem>) -> Unit)? = null,
    onEnsureShareToken: ((String, (String?) -> Unit) -> Unit)? = null,
    isLoadingOlderHistory: Boolean = false,
    onLoadOlderHistory: (() -> Unit)? = null,
    onOpenGallaRegister: (() -> Unit)? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali

    // 0 = Today, 1 = Yesterday, 2 = All Time
    var selectedTimeTab by remember { mutableIntStateOf(0) }
    // 0 = Sales Bills, 1 = Returns & Exchanges
    var selectedSubTab by remember { mutableIntStateOf(0) }
    var selectedCategorySort by remember { mutableStateOf(CategorySortOption.PROFIT) }
    var expandedSaleId by remember { mutableStateOf<String?>(null) }
    var receiptSaleToReprint by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }
    var selectedReturnVoucher by remember { mutableStateOf<SaleReturn?>(null) }
    var showSalesHistoryModal by remember { mutableStateOf(false) }
    var salesHistoryInitialSaleId by remember { mutableStateOf<String?>(null) }
    val customerMap = remember(customers) { customers.associateBy { it.id } }

    val todayStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val yesterdayStart = remember {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val yesterdayEnd = todayStart - 1

    val dayFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val todayDateStr = remember(todayStart) { dayFormat.format(Date(todayStart)) }
    val yesterdayDateStr = remember(yesterdayStart) { dayFormat.format(Date(yesterdayStart)) }

    val filteredSales = remember(sales, selectedTimeTab, todayStart, yesterdayStart) {
        val completedSales = sales.filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
        when (selectedTimeTab) {
            0 -> completedSales.filter { it.datetime >= todayStart }
            1 -> completedSales.filter { it.datetime in yesterdayStart..yesterdayEnd }
            else -> completedSales
        }
    }

    val filteredReturns = remember(returns, selectedTimeTab, todayStart, yesterdayStart) {
        when (selectedTimeTab) {
            0 -> returns.filter { it.datetime >= todayStart }
            1 -> returns.filter { it.datetime in yesterdayStart..yesterdayEnd }
            else -> returns
        }
    }

    val productMap = remember(products) { products.associateBy { it.id } }
    val itemsBySaleId = remember(allSaleItems) { allSaleItems.groupBy { it.saleId } }
    val allCompletedSalesById = remember(sales) {
        sales.filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) }
            .associateBy { it.id }
    }
    val suspectedDuplicateIds = remember(sales, itemsBySaleId) {
        SalesHistoryHelper.findSuspectedDuplicateSaleIds(sales, itemsBySaleId)
    }

    fun calculateProfitForSale(sale: Sale): Double {
        return PnlCalculations.calculateBillProfit(sale, itemsBySaleId[sale.id].orEmpty(), productMap)
    }

    val periodFilteredExpenses = remember(expenses, selectedTimeTab, todayDateStr, yesterdayDateStr) {
        expenses.filter { exp ->
            when (selectedTimeTab) {
                0 -> exp.date.startsWith(todayDateStr)
                1 -> exp.date.startsWith(yesterdayDateStr)
                else -> true
            }
        }
    }

    val periodStockOuts = remember(stockOutEntries, selectedTimeTab, todayStart, yesterdayStart) {
        stockOutEntries.filter { entry ->
            when (selectedTimeTab) {
                0 -> entry.datetime >= todayStart
                1 -> entry.datetime in yesterdayStart..yesterdayEnd
                else -> true
            }
        }
    }

    val periodSummary = remember(
        filteredSales,
        filteredReturns,
        allSaleItems,
        allReturnItems,
        products,
        periodFilteredExpenses,
        periodStockOuts,
        allCompletedSalesById
    ) {
        PnlCalculations.calculateSummaryFromFiltered(
            filteredSales = filteredSales,
            filteredReturns = filteredReturns,
            allSaleItems = allSaleItems,
            allReturnItems = allReturnItems,
            products = products,
            filteredExpenses = periodFilteredExpenses,
            filteredStockOutEntries = periodStockOuts,
            allCompletedSalesById = allCompletedSalesById
        )
    }
    val returnPnlAdj = periodSummary.returnAdjustment
    val totalRevenue = periodSummary.totalBilledRevenue
    val totalProfit = periodSummary.grossBilledProfit
    val totalRoundOffAdjustment = periodSummary.roundOffAdjustment
    val productProfitBeforeRoundOff = periodSummary.productProfitBeforeRoundOff
    val periodShopExpenses = periodSummary.shopOperatingExpensesTotal
    val periodStockLoss = periodSummary.stockLossTotal
    val netProfit = periodSummary.netBilledProfit

    // Payment Mode Aggregations grouped by behavior type (Cash-like, Bank/UPI-like, Credit)
    // Guarantees cashTotal + upiTotal + creditTotal == totalRevenue across built-in, custom, and split bills.
    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    val paymentSummary = remember(
        filteredSales,
        returnPnlAdj.modeAdjustments,
        storeInfoState.paymentModes,
        storeInfoState.paymentModeBehaviorHistory
    ) {
        com.example.data.model.PaymentModeRegistry.summarizeSales(
            sales = filteredSales,
            configuredModes = storeInfoState.paymentModes,
            behaviorHistory = storeInfoState.paymentModeBehaviorHistory,
            saleRevenueResolver = { PnlCalculations.resolveSaleRevenue(it) },
            returnModeAdjustments = returnPnlAdj.modeAdjustments
        )
    }
    val cashTotal = paymentSummary.cashLikeTotal
    val upiTotal = paymentSummary.upiLikeTotal
    val creditTotal = paymentSummary.creditTotal

    val filteredRepayments = remember(ledgerEntries, selectedTimeTab, todayStart, yesterdayStart) {
        ledgerEntries.filter { entry ->
            if (!PnlCalculations.isCustomerRepayment(entry)) return@filter false
            when (selectedTimeTab) {
                0 -> entry.datetime >= todayStart
                1 -> entry.datetime in yesterdayStart..yesterdayEnd
                else -> true
            }
        }
    }
    val debtRepaidCount = filteredRepayments.size
    val debtRepaidAmount = filteredRepayments.sumOf { it.amount }

    val totalItemsSold = remember(filteredSales, allSaleItems, filteredReturns, allReturnItems) {
        val saleIds = filteredSales.map { it.id }.toSet()
        val sold = allSaleItems.filter { it.saleId in saleIds }.sumOf { it.quantity }
        val retIds = filteredReturns.map { it.id }.toSet()
        val periodRetItems = allReturnItems.filter { it.returnId in retIds }
        val returned = periodRetItems.filterNot { ReturnExchangeCalculator.isReplacementItem(it) }.sumOf { it.quantity }
        val replaced = periodRetItems.filter { ReturnExchangeCalculator.isReplacementItem(it) }.sumOf { it.quantity }
        ReturnExchangeCalculator.roundQty((sold - returned + replaced).coerceAtLeast(0.0))
    }

    val avgOrderValue = if (filteredSales.isNotEmpty()) {
        totalRevenue / filteredSales.size
    } else 0.0

    // Category Profit Margins (net of bill discounts, proportional round-off, returns & exchanges)
    val categoryStats = remember(
        filteredSales,
        allSaleItems,
        filteredReturns,
        allReturnItems,
        products,
        isBn,
        allCompletedSalesById
    ) {
        PnlCalculations.computeCategoryMarginStats(
            filteredSales = filteredSales,
            allSaleItems = allSaleItems,
            filteredReturns = filteredReturns,
            allReturnItems = allReturnItems,
            products = products,
            isBn = isBn,
            allSalesById = allCompletedSalesById
        )
    }

    val billAdjBySaleId = remember(filteredSales, allSaleItems, returns, allReturnItems, productMap) {
        ReturnExchangeCalculator.computeBillReturnAdjustments(
            sales = filteredSales,
            allSaleItems = allSaleItems,
            allReturns = returns,
            allReturnItems = allReturnItems,
            productMap = productMap
        )
    }

    val avgCategoryMarginPct = remember(categoryStats) {
        val totalSalesCat = categoryStats.sumOf { it.sales }
        val totalProfitCat = categoryStats.sumOf { it.profit }
        if (totalSalesCat > 0.005) (totalProfitCat / totalSalesCat) * 100.0 else 0.0
    }

    val topCategory = remember(categoryStats) {
        categoryStats.maxByOrNull { it.profit }
    }

    val sortedCategories = remember(categoryStats, selectedCategorySort) {
        when (selectedCategorySort) {
            CategorySortOption.PROFIT -> categoryStats.sortedByDescending { it.profit }
            CategorySortOption.MARGIN -> categoryStats.sortedByDescending { it.marginPct }
            CategorySortOption.SALES -> categoryStats.sortedByDescending { it.sales }
        }
    }

    val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.95f)
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.appColors.background,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    val appColors = MaterialTheme.appColors
                    // Header
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Row 1: [bar-chart icon box (44.dp, fixed)] + [Column with weight(1f): title and subtitle] + [Close IconButton]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.lightGreenTint,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Leaderboard,
                                        contentDescription = null,
                                        tint = appColors.successGreen,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isBn) "দৈনিক বিক্রয় সারাংশ" else "Daily Sales Summary",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) "মোট বিলিং ও লাভের বিশ্লেষণ" else "Aggregated billing & profit insights",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = appColors.textSecondary
                                )
                            }

                            IconButton(
                                onClick = onDismissRequest,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "বন্ধ করুন" else "Close",
                                    tint = appColors.textSecondary
                                )
                            }
                        }

                        // Row 2: "Galla" and "Full History" as two OutlinedButtons, each weight(1f), maxLines = 1, small horizontal content padding, spacedBy 8.dp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onOpenGallaRegister != null) {
                                OutlinedButton(
                                    onClick = { onOpenGallaRegister() },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = appColors.lightGoldTint,
                                        contentColor = appColors.warningAccent
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                        .testTag("daily_summary_galla_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PointOfSale,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = appColors.warningAccent
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isBn) "গাল্লা" else "Galla",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = appColors.warningAccent
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    salesHistoryInitialSaleId = null
                                    showSalesHistoryModal = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = appColors.infoTint,
                                    contentColor = appColors.infoAccent
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 40.dp)
                                    .testTag("daily_summary_open_history_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = appColors.infoAccent
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isBn) "সব ইতিহাস" else "Full History",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = appColors.infoAccent
                                )
                            }
                        }

                        // Row 3: "Today", "Yesterday", "All Time" selector buttons, each weight(1f), maxLines = 1. Selected = gold (0xFFC9981A) with white text, unselected = light lavender (0xFFEDE9FE)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                if (isBn) "আজ" else "Today",
                                if (isBn) "গতকাল" else "Yesterday",
                                if (isBn) "সব সময়" else "All Time"
                            ).forEachIndexed { index, label ->
                                val isSelected = selectedTimeTab == index
                                val unselectedBg = if (appColors.isDark) Color(0xFF2B2340) else Color(0xFFEDE9FE)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) Color(0xFFC9981A) else unselectedBg,
                                    border = if (isSelected) null else BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { selectedTimeTab = index }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (isSelected) Color.White else appColors.textPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val periodUnsyncedSales = remember(filteredSales) {
                        filteredSales.filter { it.needsSync }
                    }
                    if (periodUnsyncedSales.isNotEmpty()) {
                        val unsyncedTotal = remember(periodUnsyncedSales) {
                            periodUnsyncedSales.sumOf { it.finalAmount }
                        }
                        val isPhonePending = remember(context) {
                            !com.example.util.DeviceRoleHelper.isTabletDevice(context) &&
                                com.example.ui.screens.StorePreferences.isDefaultDbMigrationPending(context)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.lightGoldTint,
                            border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_summary_unsynced_banner")
                        ) {
                            Text(
                                text = if (isPhonePending) {
                                    if (isBn) {
                                        "${periodUnsyncedSales.size}টি বিল (${PnlCalculations.formatInr(unsyncedTotal)}) এই ফোনে নিরাপদে সেভ আছে — ট্যাবলেটের মাইগ্রেশন শেষ হলে আপলোড হবে।"
                                    } else {
                                        "${periodUnsyncedSales.size} bill(s) (${PnlCalculations.formatInr(unsyncedTotal)}) are saved safely on this phone — waiting for tablet migration to finish."
                                    }
                                } else {
                                    if (isBn) {
                                        "${periodUnsyncedSales.size}টি বিল (${PnlCalculations.formatInr(unsyncedTotal)}) এখনও ক্লাউডে আপলোড হয়নি।"
                                    } else {
                                        "${periodUnsyncedSales.size} bill(s) (${PnlCalculations.formatInr(unsyncedTotal)}) are waiting to sync to cloud."
                                    }
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Two Cards: TOTAL REVENUE (green) & GROSS PROFIT (with Net: ₹x)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = appColors.lightGreenTint,
                            border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = if (isBn) "মোট আয়" else "TOTAL REVENUE",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.successGreen,
                                    letterSpacing = 0.5.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = PnlCalculations.formatInr(totalRevenue),
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = appColors.successGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (isBn) "${filteredSales.size} টি বিল সম্পন্ন" else "${filteredSales.size} Bills completed",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.textSecondary
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = appColors.cardSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = if (isBn) "মোট লাভ" else "GROSS PROFIT",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textSecondary,
                                    letterSpacing = 0.5.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = PnlCalculations.formatInr(totalProfit),
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (totalProfit < -0.005) appColors.dangerAccent else appColors.navyPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${if (isBn) "নিট" else "Net"}: ${PnlCalculations.formatInr(netProfit)}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (netProfit < -0.005) appColors.dangerAccent else appColors.successGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Round-Off Profit Adjustment banner inside Daily Sales Summary
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = appColors.elevatedSurface,
                        border = BorderStroke(1.dp, appColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("daily_summary_round_off_row")
                    ) {
                        val roundSign = if (totalRoundOffAdjustment > 0.005) "+" else ""
                        val roundColor = when {
                            totalRoundOffAdjustment > 0.005 -> appColors.successGreen
                            totalRoundOffAdjustment < -0.005 -> appColors.dangerAccent
                            else -> appColors.textSecondary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isBn) "রাউন্ড-অফ সমন্বয় (Round-Off Adjustment)" else "Round-Off Adjustment",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "রাউন্ড-অফ বাদে পণ্যের লাভ: ${PnlCalculations.formatInr(productProfitBeforeRoundOff)}"
                                    } else {
                                        "Product profit excl. round-off: ${PnlCalculations.formatInr(productProfitBeforeRoundOff)}"
                                    },
                                    fontSize = 10.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                            Text(
                                text = "$roundSign${PnlCalculations.formatInr(totalRoundOffAdjustment)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = roundColor
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Category Profit Margins Card
                    CategoryProfitMarginsCard(
                        categories = sortedCategories,
                        topCategory = topCategory,
                        avgMarginPct = avgCategoryMarginPct,
                        selectedSort = selectedCategorySort,
                        onSelectSort = { selectedCategorySort = it },
                        isBn = isBn
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Payment Mode Aggregations Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                        border = BorderStroke(1.dp, appColors.cardBorder)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = if (isBn) "পেমেন্ট মাধ্যম বিশ্লেষণ" else "Payment Mode Aggregations",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            val hasCustomSales = paymentSummary.hasCustomModesWithSales
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = if (hasCustomSales) {
                                            if (isBn) "💵 নগদ/নগদ-ধরনের" else "💵 Cash / Cash-like"
                                        } else {
                                            if (isBn) "💵 নগদ" else "💵 Cash"
                                        },
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text("₹${"%.2f".format(cashTotal)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = appColors.successGreen)
                                }
                                Column {
                                    Text(
                                        text = if (hasCustomSales) {
                                            if (isBn) "📱 ব্যাংক / UPI" else "📱 Bank / UPI"
                                        } else {
                                            if (isBn) "📱 UPI ডিজিটাল" else "📱 UPI Digital"
                                        },
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text("₹${"%.2f".format(upiTotal)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = appColors.infoAccent)
                                }
                                Column {
                                    Text(
                                        text = if (isBn) "📖 বাকি (খাতা)" else "📖 Credit (Khata)",
                                        fontSize = 11.sp,
                                        color = appColors.textSecondary
                                    )
                                    Text("₹${"%.2f".format(creditTotal)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = appColors.dangerAccent)
                                }
                            }

                            if (hasCustomSales) {
                                Spacer(modifier = Modifier.height(8.dp))
                                val activeEntries = paymentSummary.entries.filter { kotlin.math.abs(it.amount) > 0.005 }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = appColors.elevatedSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) "মাধ্যম অনুযায়ী বিবরণ (ধরন অনুযায়ী)" else "Breakdown by Payment Mode",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = appColors.textSecondary
                                        )
                                        activeEntries.forEach { entry ->
                                            val groupTag = when (entry.behavior) {
                                                com.example.data.model.PaymentModeBehavior.CASH_LIKE -> if (isBn) "নগদ" else "Cash-like"
                                                com.example.data.model.PaymentModeBehavior.UPI_LIKE -> if (isBn) "ব্যাংক/UPI" else "Bank/UPI"
                                                com.example.data.model.PaymentModeBehavior.CREDIT -> if (isBn) "বাকি" else "Credit"
                                            }
                                            val amtColor = when (entry.behavior) {
                                                com.example.data.model.PaymentModeBehavior.CASH_LIKE -> appColors.successGreen
                                                com.example.data.model.PaymentModeBehavior.UPI_LIKE -> appColors.infoAccent
                                                com.example.data.model.PaymentModeBehavior.CREDIT -> appColors.dangerAccent
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${entry.displayLabel(isBn)} ($groupTag)",
                                                    fontSize = 11.5.sp,
                                                    color = appColors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = "₹${"%.2f".format(entry.amount)}",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = amtColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = appColors.divider)
                            Spacer(modifier = Modifier.height(10.dp))

                            // Debt Repaid (Khata Collection) row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (isBn) "বকেয়া আদায় (খাতা সংগ্রহ)" else "Debt Repaid (Khata Collection)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = appColors.lightGreenTint
                                    ) {
                                        Text(
                                            text = "$debtRepaidCount rcv'd",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.successGreen,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = PnlCalculations.formatInr(debtRepaidAmount),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (debtRepaidAmount > 0.0) appColors.successGreen else appColors.textPrimary
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = appColors.divider)
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isBn) "গড় বিল মূল্য:" else "Avg Order Value:",
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )
                                Text(
                                    text = "₹${"%.2f".format(avgOrderValue)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isBn) "মোট বিক্রি ইউনিট:" else "Total Items Sold:",
                                    fontSize = 12.sp,
                                    color = appColors.textSecondary
                                )
                                val unitStr = if (totalItemsSold % 1.0 == 0.0) "${totalItemsSold.toInt()}" else "%.2f".format(totalItemsSold)
                                Text(
                                    text = "$unitStr units",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.textPrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Sub-tabs: Sales Bills (n) | Returns & Exchanges (n)
                    TabRow(
                        selectedTabIndex = selectedSubTab,
                        containerColor = Color.Transparent,
                        contentColor = appColors.navyPrimary,
                        divider = {}
                    ) {
                        Tab(
                            selected = selectedSubTab == 0,
                            onClick = { selectedSubTab = 0 },
                            text = {
                                Text(
                                    text = "${if (isBn) "বিক্রয় বিল" else "Sales Bills"} (${filteredSales.size})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        )
                        Tab(
                            selected = selectedSubTab == 1,
                            onClick = { selectedSubTab = 1 },
                            text = {
                                Text(
                                    text = "${if (isBn) "ফেরত ও বদল" else "Returns & Exchanges"} (${filteredReturns.size})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Itemized List
                    if (selectedSubTab == 0) {
                        if (filteredSales.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(100.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBn) "কোনো বিল পাওয়া যায়নি" else "No sales bills found",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredSales, key = { it.id }) { sale ->
                                    val profit = calculateProfitForSale(sale)
                                    val billAdj = billAdjBySaleId[sale.id]
                                    val hasReturnAdj = billAdj != null && billAdj.status != BillReturnStatus.NONE
                                    val displayRevenue = billAdj?.effectiveRevenue ?: PnlCalculations.resolveSaleRevenue(sale)
                                    val displayProfit = billAdj?.effectiveProfit ?: profit
                                    val itemsInSale = itemsBySaleId[sale.id].orEmpty()
                                    val count = itemsInSale.size
                                    val isDuplicate = sale.id in suspectedDuplicateIds
                                    val isRowExpanded = expandedSaleId == sale.id
                                    val billNo = BengaliReceiptTranslator.formatBillNumber(sale.id)

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                expandedSaleId = if (isRowExpanded) null else sale.id
                                            }
                                            .testTag("daily_summary_bill_${sale.id}"),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isDuplicate) appColors.lightGoldTint else appColors.cardSurface
                                        ),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isDuplicate) appColors.warningAccent else appColors.cardBorder
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp)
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
                                                        val badgeBehavior = com.example.data.model.PaymentModeRegistry.resolveBehavior(
                                                            rawMode = sale.paymentMode,
                                                            configuredModes = storeInfoState.paymentModes,
                                                            behaviorHistory = storeInfoState.paymentModeBehaviorHistory
                                                        )
                                                        val badgeText = com.example.data.model.PaymentModeRegistry.resolveDisplayLabel(
                                                            rawMode = sale.paymentMode,
                                                            isBn = isBn,
                                                            configuredModes = storeInfoState.paymentModes
                                                        )
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = when (badgeBehavior) {
                                                                com.example.data.model.PaymentModeBehavior.CASH_LIKE -> appColors.lightGreenTint
                                                                com.example.data.model.PaymentModeBehavior.UPI_LIKE -> appColors.infoTint
                                                                com.example.data.model.PaymentModeBehavior.CREDIT -> appColors.lightRedTint
                                                            }
                                                        ) {
                                                            Text(
                                                                text = badgeText,
                                                                color = when (badgeBehavior) {
                                                                    com.example.data.model.PaymentModeBehavior.CASH_LIKE -> appColors.successGreen
                                                                    com.example.data.model.PaymentModeBehavior.UPI_LIKE -> appColors.infoAccent
                                                                    com.example.data.model.PaymentModeBehavior.CREDIT -> appColors.dangerAccent
                                                                },
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                        if (hasReturnAdj && billAdj != null) {
                                                            val (badgeLabel, badgeBg, badgeFg) = when (billAdj.status) {
                                                                BillReturnStatus.RETURNED -> Triple(
                                                                    if (isBn) "ফেরত" else "RETURNED",
                                                                    appColors.lightRedTint,
                                                                    appColors.dangerAccent
                                                                )
                                                                BillReturnStatus.PARTIAL -> Triple(
                                                                    if (isBn) "আংশিক ফেরত" else "PARTIAL",
                                                                    appColors.lightGoldTint,
                                                                    appColors.accentGold
                                                                )
                                                                BillReturnStatus.EXCHANGED -> Triple(
                                                                    if (isBn) "বদল" else "EXCHANGED",
                                                                    appColors.infoTint,
                                                                    appColors.infoAccent
                                                                )
                                                                BillReturnStatus.NONE -> Triple("", Color.Transparent, Color.Transparent)
                                                            }
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = badgeBg
                                                            ) {
                                                                Text(
                                                                    text = badgeLabel,
                                                                    color = badgeFg,
                                                                    fontSize = 9.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                        val cName = if (sale.customerName.isNotBlank()) sale.customerName else (if (isBn) "খুচরা ক্রেতা" else "Walk-in Customer")
                                                        Text(
                                                            text = cName,
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 13.sp,
                                                            color = appColors.textPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = "$billNo • ${timeFormat.format(Date(sale.datetime))} • $count ${if (count == 1) "Item" else "Items"}",
                                                            fontSize = 11.sp,
                                                            color = appColors.textSecondary
                                                        )
                                                        if (isDuplicate) {
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = appColors.lightGoldTint,
                                                                border = BorderStroke(0.8.dp, appColors.warningAccent)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.WarningAmber,
                                                                        contentDescription = null,
                                                                        tint = appColors.warningAccent,
                                                                        modifier = Modifier.size(11.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.width(2.dp))
                                                                    Text(
                                                                        text = if (isBn) "ডুপ্লিকেট?" else "Duplicate?",
                                                                        fontSize = 9.5.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = appColors.warningAccent
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }

                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Column(horizontalAlignment = Alignment.End) {
                                                        Text(
                                                            text = PnlCalculations.formatInr(displayRevenue),
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 15.sp,
                                                            color = if (billAdj?.status == BillReturnStatus.RETURNED) appColors.textSecondary else appColors.textPrimary
                                                        )
                                                        if (hasReturnAdj) {
                                                            Text(
                                                                text = "${if (isBn) "মূল" else "Orig"}: ${PnlCalculations.formatInr(PnlCalculations.resolveSaleRevenue(sale))}",
                                                                fontSize = 10.sp,
                                                                color = appColors.textMuted
                                                            )
                                                        }
                                                        Text(
                                                            text = "${if (isBn) "লাভ" else "Profit"}: ${PnlCalculations.formatInr(displayProfit)}",
                                                            fontSize = 11.sp,
                                                            color = if (displayProfit < -0.005) appColors.dangerAccent else appColors.successGreen,
                                                            fontWeight = FontWeight.Medium
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Icon(
                                                        imageVector = if (isRowExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                        contentDescription = if (isRowExpanded) "Collapse" else "Expand",
                                                        tint = appColors.textSecondary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }

                                            AnimatedVisibility(visible = isRowExpanded) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(top = 10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    if (hasReturnAdj && billAdj != null) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = appColors.lightRedTint.copy(alpha = 0.6f),
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            val adjParts = buildList {
                                                                if (billAdj.returnedValue > 0.005) {
                                                                    add("${if (isBn) "ফেরত" else "Returned"} -${PnlCalculations.formatInr(billAdj.returnedValue)}")
                                                                }
                                                                if (billAdj.replacementValue > 0.005) {
                                                                    add("${if (isBn) "বদল" else "Exchange"} +${PnlCalculations.formatInr(billAdj.replacementValue)}")
                                                                }
                                                                add("${if (isBn) "নিট বিল" else "Net"} ${PnlCalculations.formatInr(billAdj.effectiveRevenue)}")
                                                            }
                                                            Text(
                                                                text = adjParts.joinToString(" • "),
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = appColors.textPrimary,
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                            )
                                                        }
                                                    }
                                                    HorizontalDivider(color = appColors.divider)
                                                    if (itemsInSale.isEmpty()) {
                                                        Text(
                                                            text = if (isBn) "এই বিলে কোনো পণ্য নেই" else "No items recorded for this bill",
                                                            fontSize = 11.5.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    } else {
                                                        itemsInSale.forEach { item ->
                                                            val itemName = BengaliReceiptTranslator.getItemName(item, isBn)
                                                            val qtyWithUnit = BengaliReceiptTranslator.formatQuantityWithUnit(item.quantity, item.unitType, isBn)
                                                            val rateStr = BengaliReceiptTranslator.formatCurrency(item.unitPrice, isBn)
                                                            val totalStr = BengaliReceiptTranslator.formatCurrency(item.subtotal, isBn)
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Column(modifier = Modifier.weight(1f)) {
                                                                    Text(
                                                                        text = itemName,
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.Medium,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                    Text(
                                                                        text = "$qtyWithUnit x $rateStr",
                                                                        fontSize = 10.5.sp,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                    )
                                                                }
                                                                Text(
                                                                    text = totalStr,
                                                                    fontSize = 12.sp,
                                                                    fontWeight = FontWeight.SemiBold
                                                                )
                                                            }
                                                        }
                                                    }

                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Button(
                                                            onClick = {
                                                                if (itemsInSale.isNotEmpty()) {
                                                                    receiptSaleToReprint = sale to itemsInSale
                                                                }
                                                            },
                                                            enabled = itemsInSale.isNotEmpty(),
                                                            shape = RoundedCornerShape(10.dp),
                                                            colors = ButtonDefaults.buttonColors(
                                                                containerColor = appColors.primaryButtonBg,
                                                                contentColor = Color.White
                                                            ),
                                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .testTag("daily_summary_reprint_${sale.id}")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Print,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Text(
                                                                text = if (isBn) "পুনরায় প্রিন্ট" else "Reprint",
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }

                                                        OutlinedButton(
                                                            onClick = {
                                                                salesHistoryInitialSaleId = sale.id
                                                                showSalesHistoryModal = true
                                                            },
                                                            shape = RoundedCornerShape(10.dp),
                                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .testTag("daily_summary_details_${sale.id}")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.History,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Text(
                                                                text = if (isBn) "বিস্তারিত" else "Details",
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.SemiBold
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
                    } else {
                        if (filteredReturns.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(100.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isBn) "কোনো ফেরত বা পরিবর্তন নেই" else "No returns recorded",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 240.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredReturns, key = { it.id }) { ret ->
                                    val isRefund = ret.totalRefundAmount > 0.005
                                    val isCollect = ret.totalRefundAmount < -0.005
                                    val amountText = when {
                                        isRefund -> "-₹${"%.2f".format(abs(ret.totalRefundAmount))}"
                                        isCollect -> "+₹${"%.2f".format(abs(ret.totalRefundAmount))}"
                                        else -> "₹0.00"
                                    }
                                    val amountColor = when {
                                        isRefund -> appColors.dangerAccent
                                        isCollect -> appColors.successGreen
                                        else -> appColors.navyPrimary
                                    }
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedReturnVoucher = ret }
                                            .testTag("daily_summary_return_${ret.id}"),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = ret.voucherNumber.ifBlank { "Voucher #${ret.id.takeLast(6)}" },
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${ret.customerName.ifBlank { if (isBn) "সাধারণ গ্রাহক" else "Walk-in" }} • ${timeFormat.format(Date(ret.datetime))} • ${ret.type} • ${ret.paymentMode}",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(
                                                    text = amountText,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp,
                                                    color = amountColor
                                                )
                                                Text(
                                                    text = when {
                                                        isRefund -> if (isBn) "ফেরত" else "Refunded"
                                                        isCollect -> if (isBn) "আদায়" else "Collected"
                                                        else -> if (isBn) "সমান" else "Even"
                                                    },
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Bottom Action Buttons: Share Summary & Navy Close button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val timeLabel = when (selectedTimeTab) {
                                    0 -> if (isBn) "আজকের বিক্রয়" else "Today's Sales"
                                    1 -> if (isBn) "গতকালের বিক্রয়" else "Yesterday's Sales"
                                    else -> if (isBn) "সর্বমোট বিক্রয়" else "All Time Sales"
                                }
                                val unitStr = if (totalItemsSold % 1.0 == 0.0) "${totalItemsSold.toInt()}" else "%.2f".format(totalItemsSold)
                                val summary = buildString {
                                    appendLine("📊 *Kali Mata Variety Store - $timeLabel*")
                                    appendLine("Total Sales: ₹${"%.2f".format(totalRevenue)}")
                                    appendLine("Total Bills: ${filteredSales.size}")
                                    appendLine("Profit: ${PnlCalculations.formatInr(totalProfit)}")
                                    appendLine("Cash: ₹${"%.2f".format(cashTotal)} | UPI: ₹${"%.2f".format(upiTotal)} | Credit: ₹${"%.2f".format(creditTotal)}")
                                    appendLine("Debt Repaid: ${PnlCalculations.formatInr(debtRepaidAmount)} ($debtRepaidCount rcv'd)")
                                    appendLine("Items Sold: $unitStr units")
                                }
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, summary)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share Sales Summary"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBn) "সারাংশ শেয়ার" else "Share Summary", fontSize = adaptiveBodySize(14.sp))
                        }

                        Button(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .weight(1f)
                                .then(if (tabletWidth) Modifier.heightIn(min = TABLET_MIN_TOUCH_TARGET) else Modifier)
                                .testTag("daily_summary_close_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = appColors.primaryButtonBg,
                                contentColor = Color.White
                            )
                        ) {
                            Text(
                                text = if (isBn) "বন্ধ করুন" else "Close",
                                fontSize = adaptiveBodySize(14.sp),
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val reprintTarget = receiptSaleToReprint
            if (reprintTarget != null && reprintTarget.second.isNotEmpty()) {
                val (sale, items) = reprintTarget
                val customer = customerMap[sale.customerId]
                ReceiptModal(
                    sale = sale,
                    items = items,
                    customerPhone = customer?.phone ?: "",
                    customerBalance = com.example.util.BengaliReceiptTranslator.resolveBillSnapshotBalance(sale),
                    customer = customer,
                    onEnsureShareToken = onEnsureShareToken,
                    onDismissRequest = { receiptSaleToReprint = null }
                )
            }

            val voucherTarget = selectedReturnVoucher
            if (voucherTarget != null) {
                val voucherItems = remember(voucherTarget.id, allReturnItems) {
                    allReturnItems.filter { it.returnId == voucherTarget.id }
                }
                val phone = customerMap[voucherTarget.customerId]?.phone.orEmpty()
                ReturnVoucherDetailDialog(
                    saleReturn = voucherTarget,
                    returnItems = voucherItems,
                    customerPhone = phone,
                    justCreated = false,
                    canDeleteReturn = canDeleteReturns,
                    onDeleteReturn = onDeleteReturn,
                    onDismissRequest = { selectedReturnVoucher = null }
                )
            }

            if (showSalesHistoryModal) {
                SalesHistoryDialog(
                    sales = sales,
                    allSaleItems = allSaleItems,
                    products = products,
                    customers = customers,
                    saleReturns = returns,
                    allReturnItems = allReturnItems,
                    staffId = staffId,
                    staffName = staffName,
                    initialSaleId = salesHistoryInitialSaleId,
                    canDeleteSales = canDeleteSales,
                    canDeleteReturns = canDeleteReturns,
                    onDeleteSale = onDeleteSale,
                    onDismissDuplicate = onDismissDuplicate,
                    onDeleteReturn = onDeleteReturn,
                    onProcessReturn = onProcessReturn,
                    onEnsureShareToken = onEnsureShareToken,
                    isLoadingOlderHistory = isLoadingOlderHistory,
                    onLoadOlderHistory = onLoadOlderHistory,
                    onDismissRequest = {
                        showSalesHistoryModal = false
                        salesHistoryInitialSaleId = null
                    }
                )
            }
        }
    }
}

@Composable
private fun CategoryProfitMarginsCard(
    categories: List<CategoryMarginStat>,
    topCategory: CategoryMarginStat?,
    avgMarginPct: Double,
    selectedSort: CategorySortOption,
    onSelectSort: (CategorySortOption) -> Unit,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.dp, appColors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isBn) "ক্যাটাগরি লাভের মার্জিন" else "Category Profit Margins",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = appColors.lightGoldTint,
                    border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "${if (isBn) "গড় মার্জিন" else "Avg Margin"}: ${String.format(Locale.US, "%.1f", avgMarginPct)}%",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.warningAccent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (topCategory != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightGoldTint
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = appColors.accentGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${if (isBn) "শীর্ষ ক্যাটাগরি" else "Top High-Performing Category"}: ${topCategory.name}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = PnlCalculations.formatInr(topCategory.profit),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (topCategory.profit < -0.005) appColors.dangerAccent else appColors.successGreen
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Sort by chips (Profit, Margin %, Sales)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isBn) "সাজান:" else "Sort by:",
                    fontSize = 11.sp,
                    color = appColors.textSecondary,
                    fontWeight = FontWeight.Medium
                )
                CategorySortOption.entries.forEach { option ->
                    val isSelected = selectedSort == option
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) appColors.primaryButtonBg else appColors.elevatedSurface,
                        modifier = Modifier.clickable { onSelectSort(option) }
                    ) {
                        Text(
                            text = if (isBn) option.bnLabel else option.enLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) Color.White else appColors.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (categories.isEmpty()) {
                Text(
                    text = if (isBn) "এই সময়ে কোনো ক্যাটাগরি বিক্রয় নেই" else "No category sales in this period",
                    fontSize = 12.sp,
                    color = appColors.textSecondary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    categories.forEachIndexed { index, cat ->
                        if (index > 0) {
                            HorizontalDivider(color = appColors.divider)
                        }
                        CategoryMarginRow(cat = cat)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryMarginRow(cat: CategoryMarginStat) {
    val appColors = MaterialTheme.appColors
    val isNegative = cat.marginPct < 0.0
    val marginChipBg = if (isNegative) appColors.lightRedTint else appColors.lightGreenTint
    val marginChipFg = if (isNegative) appColors.dangerAccent else appColors.successGreen
    val shareFraction = (cat.salesSharePct / 100.0).toFloat().coerceIn(0f, 1f)
    val pcsText = if (cat.qty % 1.0 == 0.0) "${cat.qty.toInt()} pcs" else "${"%.2f".format(cat.qty)} pcs"

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = cat.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = marginChipBg
            ) {
                Text(
                    text = "${String.format(Locale.US, "%.1f", cat.marginPct)}%",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = marginChipFg,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Bar with sales share
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(appColors.subtleSurface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(shareFraction)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isNegative) appColors.dangerAccent else appColors.successGreen)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${String.format(Locale.US, "%.1f", cat.salesSharePct)}% share",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = appColors.textSecondary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Sales, Profit, Cost and pieces
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Sales ${PnlCalculations.formatInr(cat.sales)}",
                fontSize = 11.sp,
                color = appColors.textPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Profit ${PnlCalculations.formatInr(cat.profit)}",
                fontSize = 11.sp,
                color = if (cat.profit < -0.005) appColors.dangerAccent else appColors.successGreen,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Cost ${PnlCalculations.formatInr(cat.cost)}",
                fontSize = 11.sp,
                color = appColors.textSecondary
            )
            Text(
                text = pcsText,
                fontSize = 11.sp,
                color = appColors.textSecondary,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
