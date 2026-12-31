package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AdaptiveTwoCardRow
import com.example.ui.theme.adaptiveCenteredPage
import com.example.ui.theme.appColors
import com.example.data.ai.AiAdvisorUiState
import com.example.data.auth.AuthUser
import com.example.data.model.Product
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.ui.components.DailySalesSummaryDialog
import com.example.ui.components.GallaRegisterDialog
import com.example.ui.components.OfflineLocalModeDialog
import com.example.ui.components.ReorderHubDialog
import com.example.ui.components.SalesHistoryDialog
import com.example.ui.components.StockInDialog
import com.example.ui.components.StockOutReportDialog
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LanguageState
import com.example.ui.screens.expense.FullExpenseReportDialog
import com.example.data.ai.AdvisorIntelligenceEngine
import com.example.ui.screens.pnl.AiBusinessAdvisorCard
import com.example.ui.screens.pnl.UpgradedAiBusinessAdvisorDialog
import com.example.ui.screens.pnl.BusinessIntelligenceCard
import com.example.ui.screens.pnl.BusinessIntelligenceDialog
import com.example.ui.screens.pnl.ChannelBreakdownCard
import com.example.ui.screens.pnl.CustomerDebtRepaidCard
import com.example.ui.screens.pnl.MonthlyProfitTrendCard
import com.example.ui.screens.pnl.NetProfitHeroCard
import com.example.ui.screens.pnl.PnlBreakdownCard
import com.example.ui.screens.pnl.PnlLowStockBanner
import com.example.ui.screens.pnl.PnlPeriodSelector
import com.example.ui.screens.pnl.PnlTopStatusRow
import com.example.ui.screens.pnl.RepaymentDetailsDialog
import com.example.ui.screens.pnl.SalesPaymentBreakdownCard
import com.example.ui.screens.pnl.ShareFullBusinessReportButton
import com.example.ui.screens.pnl.ShopOperatingExpenseCard
import com.example.ui.screens.pnl.StaffPayrollCard
import com.example.ui.screens.pnl.StockOutWastageCard
import com.example.ui.screens.pnl.ValuationAndDuesCard
import com.example.ui.screens.pnl.WeeklySalesTrendCard
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.ChartStyleMode
import com.example.util.MonthlyTrendSpan
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.example.util.SalesTrendSpan
import java.util.Locale

@Composable
fun PnlScreen(
    viewModel: StoreViewModel,
    currentUser: AuthUser? = null,
    onRequestOwnerPinUnlock: ((reason: String, onUnlocked: () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val isBn = LanguageState.currentLanguage == AppLanguage.BN

    val sales by viewModel.sales.collectAsState()
    val allSaleItems by viewModel.allSaleItems.collectAsState()
    val saleReturns by viewModel.saleReturns.collectAsState()
    val allReturnItems by viewModel.allReturnItems.collectAsState()
    val activeStaffId by viewModel.activeStaffId.collectAsState()
    val activeStaffName by viewModel.activeStaffName.collectAsState()
    val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
    val isOwnerActive = activeStaffId == com.example.util.StaffAccessEngine.OWNER_PROFILE_ID
    val isAdminAuth = currentUser == null ||
        currentUser.role == com.example.data.auth.UserRole.ADMIN ||
        currentUser.isPermanentAdmin
    val isOwnerOrAdmin = (isOwnerActive && isAdminAuth) || ownerTempUnlocked
    val canOpenDailyDiscountReport = com.example.util.DailyDiscountReportEngine.canAccessDailyDiscountReport(isOwnerOrAdmin)
    val pnlStaffId = if (isOwnerActive) (currentUser?.email ?: "") else activeStaffId
    val pnlStaffName = if (isOwnerActive) (currentUser?.displayName?.ifBlank { activeStaffName } ?: activeStaffName) else activeStaffName
    val products by viewModel.products.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val stockOutEntries by viewModel.stockOutEntries.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val ledgerEntries by viewModel.ledgerEntries.collectAsState()
    val employees by viewModel.employees.collectAsState()
    val salaryDues by viewModel.salaryDues.collectAsState()
    val salaryPayments by viewModel.salaryPayments.collectAsState()
    val employeeAdvances by viewModel.employeeAdvances.collectAsState()

    val syncStatus by viewModel.syncStatus.collectAsState()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsState()
    val lastSyncTimestamp by viewModel.lastSyncTimestamp.collectAsState()
    val lastSyncError by viewModel.lastError.collectAsState()
    val isLoadingOlderSales by viewModel.isLoadingOlderSales.collectAsState()
    val isPnlStatsLoaded by viewModel.isPnlStatsLoaded.collectAsState()
    val aiAdvisorState by viewModel.aiAdvisorState.collectAsState()
    val aiAdvisorPeriod by viewModel.aiAdvisorPeriod.collectAsState()
    val advisorCooldownUntilMs by viewModel.advisorCooldownUntilMs.collectAsState()
    val savedAiAnalyses by viewModel.savedAiAnalyses.collectAsState()
    val advisorChatMessages by viewModel.advisorChatMessages.collectAsState()
    val isAdvisorChatBusy by viewModel.isAdvisorChatBusy.collectAsState()

    var selectedRangeKey by rememberSaveable { mutableStateOf(PnlTimeRange.TODAY.name) }
    val selectedRange = remember(selectedRangeKey) {
        runCatching { PnlTimeRange.valueOf(selectedRangeKey) }.getOrDefault(PnlTimeRange.TODAY)
    }
    var monthlySpanKey by rememberSaveable { mutableStateOf(MonthlyTrendSpan.SIX_MONTHS.name) }
    val monthlySpan = remember(monthlySpanKey) {
        runCatching { MonthlyTrendSpan.valueOf(monthlySpanKey) }.getOrDefault(MonthlyTrendSpan.SIX_MONTHS)
    }
    var monthlyChartModeKey by rememberSaveable { mutableStateOf(ChartStyleMode.LINE.name) }
    val monthlyChartMode = remember(monthlyChartModeKey) {
        runCatching { ChartStyleMode.valueOf(monthlyChartModeKey) }.getOrDefault(ChartStyleMode.LINE)
    }
    var salesTrendSpanKey by rememberSaveable { mutableStateOf(SalesTrendSpan.SEVEN_DAYS.name) }
    val salesTrendSpan = remember(salesTrendSpanKey) {
        runCatching { SalesTrendSpan.valueOf(salesTrendSpanKey) }.getOrDefault(SalesTrendSpan.SEVEN_DAYS)
    }
    var salesChartModeKey by rememberSaveable { mutableStateOf(ChartStyleMode.LINE.name) }
    val salesChartMode = remember(salesChartModeKey) {
        runCatching { ChartStyleMode.valueOf(salesChartModeKey) }.getOrDefault(ChartStyleMode.LINE)
    }

    // Dialog states
    var showSyncDialog by remember { mutableStateOf(false) }
    var showAiDialog by remember { mutableStateOf(false) }
    var showBiDialog by remember { mutableStateOf(false) }
    var showFullExpenseDialog by remember { mutableStateOf(false) }
    var showStockOutDialog by remember { mutableStateOf(false) }
    var showDailySalesDialog by remember { mutableStateOf(false) }
    var showSalesHistoryDialog by remember { mutableStateOf(false) }
    var showRepaymentDetailsDialog by remember { mutableStateOf(false) }
    var showReorderHubDialog by remember { mutableStateOf(false) }
    var showDailyDiscountReportDialog by remember { mutableStateOf(false) }
    var showGallaDialog by remember { mutableStateOf(false) }
    var stockInProduct by remember { mutableStateOf<Product?>(null) }

    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()

    val snapshot = remember(
        selectedRange,
        sales,
        allSaleItems,
        saleReturns,
        allReturnItems,
        products,
        expenses,
        stockOutEntries,
        customers,
        suppliers,
        ledgerEntries,
        employees,
        salaryDues,
        salaryPayments,
        employeeAdvances,
        storeInfoState.paymentModes,
        storeInfoState.paymentModeBehaviorHistory,
        isBn
    ) {
        PnlCalculations.buildSnapshot(
            period = selectedRange,
            sales = sales,
            allSaleItems = allSaleItems,
            products = products,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            customers = customers,
            suppliers = suppliers,
            ledgerEntries = ledgerEntries,
            employees = employees,
            salaryDues = salaryDues,
            salaryPayments = salaryPayments,
            employeeAdvances = employeeAdvances,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            isBn = isBn
        )
    }

    val monthlyTrend = remember(
        monthlySpan,
        sales,
        allSaleItems,
        saleReturns,
        allReturnItems,
        products,
        expenses,
        stockOutEntries
    ) {
        PnlCalculations.calculateMonthlyTrend(
            span = monthlySpan,
            sales = sales,
            allSaleItems = allSaleItems,
            products = products,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems
        )
    }

    val salesTrendSummary = remember(
        salesTrendSpan,
        sales,
        allSaleItems,
        saleReturns,
        allReturnItems,
        products
    ) {
        PnlCalculations.calculateSalesTrend(
            span = salesTrendSpan,
            sales = sales,
            allSaleItems = allSaleItems,
            products = products,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems
        )
    }

    // Dialogs
    if (showSyncDialog) {
        val cloudDiagnosticsState by viewModel.cloudDiagnosticsState.collectAsState()
        val isDirectionalSyncBusy by viewModel.isDirectionalCloudSyncRunning.collectAsState()
        val defaultDbMigrationProgress by viewModel.defaultDbMigrationProgress.collectAsState()
        val isExportingFullLocalDb by viewModel.isExportingFullLocalDb.collectAsState()
        OfflineLocalModeDialog(
            syncStatus = syncStatus,
            currentUser = currentUser,
            lastSyncTimestamp = lastSyncTimestamp ?: 0L,
            onSyncNow = {
                viewModel.triggerManualSync()
                Toast.makeText(
                    context,
                    if (isBn) "ক্লাউড সিঙ্ক শুরু হয়েছে..." else "Syncing with cloud...",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismissRequest = { showSyncDialog = false },
            diagnosticsState = cloudDiagnosticsState,
            onVerifyCloud = { viewModel.verifyCloudServerCounts(force = true, bypassQuotaPause = true) },
            onResumeFromQuotaPause = { viewModel.resumeFromQuotaPauseAndSync() },
            onForceUploadToCloud = {
                viewModel.forceUploadLocalDataToCloud { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onPullFromCloud = {
                viewModel.pullAllDataFromCloud { res ->
                    val msg = res.fold(
                        onSuccess = { s ->
                            if (isBn) {
                                "ক্লাউড থেকে আনা হয়েছে: ${s.products} পণ্য, ${s.batches} ব্যাচ, ${s.customers} গ্রাহক, ${s.suppliers} মহাজন, ${s.sales} বিল, ${s.ledgers} খাতা এন্ট্রি"
                            } else {
                                "Pulled from cloud: ${s.products} products, ${s.batches} batches, ${s.customers} customers, ${s.suppliers} suppliers, ${s.sales} bills, ${s.ledgers} ledgers"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "ডাউনলোড ব্যর্থ হয়েছে" else "Pull from cloud failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isDirectionalSyncBusy = isDirectionalSyncBusy,
            defaultDbMigrationProgress = defaultDbMigrationProgress,
            onResumeDefaultDbMigration = {
                viewModel.startOrResumeDefaultDbMigrationUpload { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onTestDefaultDbWriteRead = {
                viewModel.testDefaultDbWriteAndRead { res ->
                    val msg = res.fold(
                        onSuccess = { probe ->
                            if (isBn) {
                                "${probe.databaseId} এ ১টি রাইট ও ১টি রিড সফল হয়েছে"
                            } else {
                                "1 write & 1 read succeeded on ${probe.databaseId}"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "পরীক্ষা ব্যর্থ হয়েছে" else "Preflight test failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onExportFullLocalDatabaseToUri = { uri ->
                viewModel.exportFullLocalDatabaseToUri(uri = uri) { res ->
                    val msg = res.fold(
                        onSuccess = { summary ->
                            if (isBn) {
                                "সম্পূর্ণ লোকাল ডাটাবেজ সেভ হয়েছে: ${summary.tableCount}টি টেবিল, ${summary.totalRecords}টি রেকর্ড"
                            } else {
                                "Full local database saved: ${summary.totalRecords} records across ${summary.tableCount} tables"
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "এক্সপোর্ট ব্যর্থ হয়েছে" else "Full local DB export failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onCheckTabletStatus = {
                viewModel.checkTabletMigrationStatus { res ->
                    val msg = res.fold(
                        onSuccess = { unlocked ->
                            if (unlocked) {
                                if (isBn) "ট্যাবলেট মাইগ্রেশন নিশ্চিত হয়েছে! ফোন আনলক হয়েছে।" else "Tablet migration confirmed! Phone unlocked safely."
                            } else {
                                if (isBn) "ট্যাবলেট ফ্ল্যাগ এখনো পাওয়া যায়নি। ট্যাবলেটে Sync Now চাপুন অথবা ফোন আনলক করুন।" else "Tablet completion flag not found yet. Tap Sync Now on tablet or Unlock Phone."
                            }
                        },
                        onFailure = { it.message ?: if (isBn) "স্ট্যাটাস যাচাই ব্যর্থ হয়েছে" else "Status check failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            onUnlockPhoneAfterTabletMigration = {
                viewModel.unlockPhoneAfterTabletMigration { res ->
                    val msg = res.fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: if (isBn) "ফোন আনলক ব্যর্থ হয়েছে" else "Unlock failed" }
                    )
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            isExportingLocalDb = isExportingFullLocalDb
        )
    }

    val currentSavedAiAnalysis = savedAiAnalyses[selectedRange]
    val isStatsLoading = !isPnlStatsLoaded ||
        (syncStatus == com.example.data.sync.SyncStatus.SYNCING && sales.isEmpty() && products.isEmpty())

    var advisorRefreshTick by remember { mutableStateOf(0) }
    val advisorReport = remember(
        advisorRefreshTick,
        snapshot,
        products,
        sales,
        allSaleItems,
        saleReturns,
        allReturnItems,
        expenses,
        stockOutEntries,
        customers,
        isBn
    ) {
        AdvisorIntelligenceEngine.buildReport(
            snapshot = snapshot,
            products = products,
            sales = sales,
            allSaleItems = allSaleItems,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            customers = customers,
            isBn = isBn
        )
    }

    if (showAiDialog) {
        UpgradedAiBusinessAdvisorDialog(
            report = advisorReport,
            snapshot = snapshot,
            aiState = if (aiAdvisorPeriod == null || aiAdvisorPeriod == selectedRange) aiAdvisorState else AiAdvisorUiState.Idle,
            savedAnalysis = currentSavedAiAnalysis,
            chatMessages = advisorChatMessages,
            isChatBusy = isAdvisorChatBusy,
            isBn = isBn,
            canEditPrice = isOwnerOrAdmin,
            isStatsLoading = isStatsLoading,
            cooldownUntilMs = advisorCooldownUntilMs,
            onRunAiBoost = { forceRefresh ->
                viewModel.analyzeBusinessWithAi(
                    snapshot = snapshot,
                    period = selectedRange,
                    isBn = isBn,
                    report = advisorReport,
                    forceRefresh = forceRefresh
                )
            },
            onSendChatMessage = { question ->
                viewModel.sendAdvisorChatMessage(
                    question = question,
                    snapshot = snapshot,
                    report = advisorReport,
                    period = selectedRange,
                    isBn = isBn
                )
            },
            onClearChat = { viewModel.clearAdvisorChat() },
            onRestockProduct = { prod ->
                showAiDialog = false
                stockInProduct = prod
            },
            onUpdateProductPrice = { updatedProd ->
                if (isOwnerOrAdmin) {
                    val label = if (isBn && updatedProd.nameBn.isNotBlank()) updatedProd.nameBn else updatedProd.nameEn
                    viewModel.saveProduct(updatedProd) { res ->
                        if (res.isSuccess) {
                            advisorRefreshTick++
                            val priceStr = if (updatedProd.sellingPrice % 1.0 == 0.0) {
                                updatedProd.sellingPrice.toInt().toString()
                            } else {
                                String.format(java.util.Locale.US, "%.2f", updatedProd.sellingPrice)
                            }
                            Toast.makeText(
                                context,
                                if (isBn) "${label}-এর দাম ₹${priceStr} আপডেট হয়েছে"
                                else "Updated $label to ₹$priceStr",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                res.exceptionOrNull()?.message
                                    ?: if (isBn) "দাম আপডেট ব্যর্থ হয়েছে" else "Failed to update price",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onOpenReorderHub = {
                showAiDialog = false
                showReorderHubDialog = true
            },
            onDismiss = { showAiDialog = false }
        )
    }

    if (showBiDialog) {
        BusinessIntelligenceDialog(
            snapshot = snapshot,
            isBn = isBn,
            onDismiss = { showBiDialog = false }
        )
    }

    if (showFullExpenseDialog) {
        FullExpenseReportDialog(
            expenses = snapshot.shopOperatingExpenses,
            dateRangeLabel = if (isBn) selectedRange.bnLabel else selectedRange.enLabel,
            isBn = isBn,
            onDismiss = { showFullExpenseDialog = false }
        )
    }

    if (showStockOutDialog) {
        StockOutReportDialog(
            entries = stockOutEntries,
            onDismissRequest = { showStockOutDialog = false }
        )
    }

    if (showDailySalesDialog) {
        DailySalesSummaryDialog(
            sales = sales,
            allSaleItems = allSaleItems,
            returns = saleReturns,
            allReturnItems = allReturnItems,
            products = products,
            ledgerEntries = ledgerEntries,
            expenses = expenses,
            stockOutEntries = stockOutEntries,
            customers = customers,
            staffId = pnlStaffId,
            staffName = pnlStaffName,
            canDeleteSales = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            canDeleteReturns = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            onDeleteSale = { saleId ->
                if (currentUser?.canDeleteSales != false) {
                    viewModel.deleteSale(saleId)
                    viewModel.logStaffActivity("Deleted sale #$saleId from P&L Daily Summary", "OPERATIONS")
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "বিল মুছুন" else "Delete Sale") {
                        viewModel.deleteSale(saleId)
                        viewModel.logStaffActivity("Deleted sale #$saleId (Owner PIN override)", "OPERATIONS")
                    }
                }
            },
            onDismissDuplicate = { saleId ->
                viewModel.dismissDuplicateWarning(saleId)
                Toast.makeText(
                    context,
                    if (isBn) "ডুপ্লিকেট নয় হিসেবে চিহ্নিত হয়েছে" else "Marked as not a duplicate",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDeleteReturn = { returnId ->
                val doUndo = {
                    viewModel.deleteSaleReturn(returnId) {
                        Toast.makeText(
                            context,
                            if (isBn) "ভাউচার বাতিল হয়েছে এবং স্টক ও হিসাব পুনরুদ্ধার হয়েছে" else "Return voucher reversed & deleted",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                if (currentUser?.canDeleteSales != false) {
                    doUndo()
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "ফেরত ভাউচার বাতিল" else "Undo Return Voucher") {
                        doUndo()
                    }
                }
            },
            onProcessReturn = { saleReturn, returnItems ->
                viewModel.recordSaleReturn(saleReturn, returnItems)
            },
            onEnsureShareToken = { customerId, callback ->
                viewModel.ensureCustomerShareLink(customerId, regenerate = false) { res ->
                    callback(res.getOrNull()?.shareToken?.trim()?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) })
                }
            },
            isLoadingOlderHistory = isLoadingOlderSales,
            onLoadOlderHistory = {
                viewModel.loadOlderSalesHistory { res ->
                    res.onSuccess { loaded ->
                        val msg = if (isBn) {
                            if (loaded > 0) "$loaded টি পুরনো বিল লোড হয়েছে" else "আর কোনো পুরনো বিল নেই"
                        } else {
                            if (loaded > 0) "Loaded $loaded older bills" else "No more older bills found"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to load older bills", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onOpenGallaRegister = {
                showDailySalesDialog = false
                showGallaDialog = true
            },
            onDismissRequest = { showDailySalesDialog = false }
        )
    }

    if (showGallaDialog) {
        GallaRegisterDialog(
            viewModel = viewModel,
            staffId = pnlStaffId,
            staffName = pnlStaffName,
            isOwnerOrAdminOverride = isOwnerOrAdmin,
            onDismissRequest = { showGallaDialog = false }
        )
    }

    if (showSalesHistoryDialog) {
        SalesHistoryDialog(
            sales = sales,
            allSaleItems = allSaleItems,
            products = products,
            customers = customers,
            saleReturns = saleReturns,
            allReturnItems = allReturnItems,
            staffId = pnlStaffId,
            staffName = pnlStaffName,
            initialSaleId = null,
            canDeleteSales = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            canDeleteReturns = (currentUser?.canDeleteSales != false) || onRequestOwnerPinUnlock != null,
            onDeleteSale = { saleId ->
                if (currentUser?.canDeleteSales != false) {
                    viewModel.deleteSale(saleId)
                    viewModel.logStaffActivity("Deleted sale #$saleId from P&L Sales History", "OPERATIONS")
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "বিল মুছুন" else "Delete Sale") {
                        viewModel.deleteSale(saleId)
                        viewModel.logStaffActivity("Deleted sale #$saleId (Owner PIN override)", "OPERATIONS")
                    }
                }
            },
            onDismissDuplicate = { saleId ->
                viewModel.dismissDuplicateWarning(saleId)
                Toast.makeText(
                    context,
                    if (isBn) "ডুপ্লিকেট নয় হিসেবে চিহ্নিত হয়েছে" else "Marked as not a duplicate",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDeleteReturn = { returnId ->
                val doUndo = {
                    viewModel.deleteSaleReturn(returnId) {
                        Toast.makeText(
                            context,
                            if (isBn) "ভাউচার বাতিল হয়েছে এবং স্টক ও হিসাব পুনরুদ্ধার হয়েছে" else "Return voucher reversed & deleted",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                if (currentUser?.canDeleteSales != false) {
                    doUndo()
                } else {
                    onRequestOwnerPinUnlock?.invoke(if (isBn) "ফেরত ভাউচার বাতিল" else "Undo Return Voucher") {
                        doUndo()
                    }
                }
            },
            onProcessReturn = { saleReturn, returnItems ->
                viewModel.recordSaleReturn(saleReturn, returnItems)
            },
            onEnsureShareToken = { customerId, callback ->
                viewModel.ensureCustomerShareLink(customerId, regenerate = false) { res ->
                    callback(res.getOrNull()?.shareToken?.trim()?.takeIf { com.example.util.KhataLinkHelper.isValidShareToken(it) })
                }
            },
            isLoadingOlderHistory = isLoadingOlderSales,
            onLoadOlderHistory = {
                viewModel.loadOlderSalesHistory { res ->
                    res.onSuccess { loaded ->
                        val msg = if (isBn) {
                            if (loaded > 0) "$loaded টি পুরনো বিল লোড হয়েছে" else "আর কোনো পুরনো বিল নেই"
                        } else {
                            if (loaded > 0) "Loaded $loaded older bills" else "No more older bills found"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to load older bills", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismissRequest = { showSalesHistoryDialog = false }
        )
    }

    if (showRepaymentDetailsDialog) {
        RepaymentDetailsDialog(
            entries = snapshot.todayRepaymentEntries,
            title = if (isBn) "আজকের বাকি আদায়ের বিবরণ" else "Today's Khata Repayments",
            isBn = isBn,
            onDismiss = { showRepaymentDetailsDialog = false }
        )
    }

    if (showReorderHubDialog) {
        ReorderHubDialog(
            products = products,
            onRestockProduct = { targetProduct, addedQty ->
                viewModel.saveProduct(targetProduct.copy(currentStock = targetProduct.currentStock + addedQty)) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync restock",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onCustomRestock = { targetProduct, _ ->
                stockInProduct = targetProduct
            },
            onDismissAlertsWithFeedback = { ids, onOutcome ->
                viewModel.setLowStockDismissed(ids, dismissed = true) { res ->
                    val outcome = res.getOrNull()
                    if (outcome != null) {
                        onOutcome(outcome.syncedToCloud, outcome.statusMessage)
                    } else {
                        onOutcome(false, res.exceptionOrNull()?.message)
                    }
                }
            },
            onRestoreAlertsWithFeedback = { ids, onOutcome ->
                viewModel.setLowStockDismissed(ids, dismissed = false) { res ->
                    val outcome = res.getOrNull()
                    if (outcome != null) {
                        onOutcome(outcome.syncedToCloud, outcome.statusMessage)
                    } else {
                        onOutcome(false, res.exceptionOrNull()?.message)
                    }
                }
            },
            syncStatus = syncStatus,
            pendingSyncCount = pendingSyncCount,
            lastSyncTimestamp = lastSyncTimestamp,
            lastSyncError = lastSyncError,
            onSyncNow = { viewModel.triggerManualSync() },
            onDismissRequest = { showReorderHubDialog = false }
        )
    }

    if (stockInProduct != null) {
        val suppNames = suppliers.map { it.name }.filter { it.isNotBlank() }.ifEmpty {
            listOf("Anath Ghosh", "Dabur wholesale", "GOLAM MOSTAFA")
        }
        StockInDialog(
            product = stockInProduct!!,
            suppliersList = suppNames,
            onConfirmStockIn = { updatedProd, purchase, purchaseItem, batch ->
                viewModel.saveProduct(updatedProd) { res ->
                    if (res.isFailure) {
                        Toast.makeText(
                            context,
                            res.exceptionOrNull()?.message ?: "Failed to sync stock update",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                if (purchase != null && purchaseItem != null) {
                    viewModel.recordPurchase(purchase, listOf(purchaseItem))
                }
                if (batch != null) {
                    viewModel.saveBatch(batch)
                }
                stockInProduct = null
            },
            onDismissRequest = { stockInProduct = null }
        )
    }

    if (showDailyDiscountReportDialog && canOpenDailyDiscountReport) {
        com.example.ui.screens.pnl.DailyDiscountReportDialog(
            viewModel = viewModel,
            products = products,
            isOwnerOrAdmin = isOwnerOrAdmin,
            isBn = isBn,
            onDismiss = { showDailyDiscountReportDialog = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.material3.MaterialTheme.appColors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .adaptiveCenteredPage()
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Top RBAC & Cloud Sync Bar
            item {
                PnlTopStatusRow(
                    roleLabel = currentUser?.role?.name ?: "ADMIN",
                    syncStatus = syncStatus,
                    pendingCount = pendingSyncCount,
                    onOpenSyncDialog = { showSyncDialog = true },
                    onSyncNow = {
                        viewModel.triggerManualSync()
                        Toast.makeText(
                            context,
                            if (isBn) "ক্লাউড সিঙ্ক শুরু হয়েছে..." else "Syncing with cloud...",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }

            // 2. Period Selector Tabs
            item {
                PnlPeriodSelector(
                    selectedRange = selectedRange,
                    isBn = isBn,
                    onSelect = { selectedRangeKey = it.name }
                )
            }

            // 2b. Daily Cash Register (Galla) & Day-End Reconciliation Card
            item {
                val appColors = MaterialTheme.appColors
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                    border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showGallaDialog = true }
                        .testTag("pnl_open_galla_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = appColors.lightGoldTint,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.PointOfSale,
                                        contentDescription = null,
                                        tint = appColors.warningAccent
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (isBn) "দৈনিক গাল্লা হিসাব ও মিলকরণ" else "Daily Galla Register & Cash Reconciliation",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) "নগদ টাকা গোনা, ড্রয়ার লেনদেন ও দিন-শেষ Z-রিপোর্ট" else "Count ₹ notes, log cash drops/float & print Z-Report",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = if (isBn) "খুলুন" else "Open",
                            tint = appColors.warningAccent
                        )
                    }
                }
            }

            // 3 & 4. AI Business Advisor + Business Intelligence (2 columns on Expanded tablet)
            item {
                AdaptiveTwoCardRow(
                    spacing = 12.dp,
                    first = {
                        AiBusinessAdvisorCard(
                            period = selectedRange,
                            savedAnalysis = currentSavedAiAnalysis,
                            advisorState = aiAdvisorState,
                            activeAdvisorPeriod = aiAdvisorPeriod,
                            liveTeaser = if (isStatsLoading) "" else advisorReport.liveTeaser,
                            cooldownUntilMs = advisorCooldownUntilMs,
                            isBn = isBn,
                            onRefreshClick = {
                                advisorRefreshTick++
                                Toast.makeText(
                                    context,
                                    if (isBn) "স্টোর বিশ্লেষণ রিফ্রেশ হয়েছে" else "Offline insights refreshed",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onGenerateNewClick = {
                                viewModel.onAdvisorSheetOpened()
                                showAiDialog = true
                            },
                            onOpenSavedDialog = {
                                viewModel.onAdvisorSheetOpened()
                                showAiDialog = true
                            }
                        )
                    },
                    second = {
                        BusinessIntelligenceCard(
                            snapshot = snapshot,
                            isBn = isBn,
                            onExploreClick = { showBiDialog = true }
                        )
                    }
                )
            }

            // 5. NET PROFIT / LOSS Hero Card
            item {
                NetProfitHeroCard(snapshot = snapshot, isBn = isBn)
            }

            // 6 & 7. Profit & Loss Breakdown + Channel Breakdown
            item {
                AdaptiveTwoCardRow(
                    spacing = 12.dp,
                    first = {
                        PnlBreakdownCard(
                            snapshot = snapshot,
                            isBn = isBn,
                            onExpenseDetailsClick = { showFullExpenseDialog = true }
                        )
                    },
                    second = {
                        ChannelBreakdownCard(snapshot = snapshot, isBn = isBn)
                    }
                )
            }

            // 7b. Owner/Admin-only Daily Discount Report ("Discounts by Staff")
            if (canOpenDailyDiscountReport) {
                item {
                    com.example.ui.screens.pnl.DiscountsByStaffEntryCard(
                        isBn = isBn,
                        onOpenClick = { showDailyDiscountReportDialog = true }
                    )
                }
            }

            // 8 & 9. Shop Operating Expense + Stock-Out / Wastage Cost Report
            item {
                AdaptiveTwoCardRow(
                    spacing = 12.dp,
                    first = {
                        ShopOperatingExpenseCard(
                            snapshot = snapshot,
                            isBn = isBn,
                            onViewDetailedReport = { showFullExpenseDialog = true }
                        )
                    },
                    second = {
                        StockOutWastageCard(
                            snapshot = snapshot,
                            isBn = isBn,
                            onViewStockOutReport = { showStockOutDialog = true }
                        )
                    }
                )
            }

            // 10 & 11. Sales Payment Breakdown + Customer Debt Repaid (Khata)
            item {
                AdaptiveTwoCardRow(
                    spacing = 12.dp,
                    first = {
                        SalesPaymentBreakdownCard(
                            snapshot = snapshot,
                            isBn = isBn,
                            onViewDailyTransactions = { showDailySalesDialog = true },
                            onOpenSalesHistory = { showSalesHistoryDialog = true }
                        )
                    },
                    second = {
                        CustomerDebtRepaidCard(
                            snapshot = snapshot,
                            isBn = isBn,
                            onViewRepaymentDetails = { showRepaymentDetailsDialog = true }
                        )
                    }
                )
            }

            // 12 & 13. Valuation & Dues Summary + Staff Payroll & Salary Summary
            item {
                AdaptiveTwoCardRow(
                    spacing = 12.dp,
                    first = { ValuationAndDuesCard(snapshot = snapshot, isBn = isBn) },
                    second = { StaffPayrollCard(snapshot = snapshot, isBn = isBn) }
                )
            }

            // 14 & 15. Monthly Profit Trend + Weekly Sales Trend
            item {
                AdaptiveTwoCardRow(
                    spacing = 12.dp,
                    first = {
                        MonthlyProfitTrendCard(
                            trend = monthlyTrend,
                            selectedSpan = monthlySpan,
                            chartMode = monthlyChartMode,
                            isBn = isBn,
                            onSelectSpan = { monthlySpanKey = it.name },
                            onSelectChartMode = { monthlyChartModeKey = it.name }
                        )
                    },
                    second = {
                        WeeklySalesTrendCard(
                            summary = salesTrendSummary,
                            span = salesTrendSpan,
                            chartMode = salesChartMode,
                            isBn = isBn,
                            onSelectSpan = { salesTrendSpanKey = it.name },
                            onSelectChartMode = { salesChartModeKey = it.name }
                        )
                    }
                )
            }

            // 16. Conditional Low Stock Restocking Alert Banner (only shown when low-stock items exist)
            if (snapshot.lowStockTotalCount > 0) {
                item {
                    PnlLowStockBanner(
                        snapshot = snapshot,
                        isBn = isBn,
                        onOpenReorderHub = { showReorderHubDialog = true }
                    )
                }
            }

            // 17. Bottom Full Business Report Share Button (capped at 600dp & centered on tablets)
            item {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    ShareFullBusinessReportButton(
                        isBn = isBn,
                        onClick = { shareFullBusinessReport(context, isBn, snapshot) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

fun shareFullBusinessReport(
    context: Context,
    isBn: Boolean,
    snapshot: PnlSnapshot
) {
    val rangeLabel = if (isBn) snapshot.period.bnLabel else snapshot.period.enLabel
    val report = buildString {
        if (isBn) {
            appendLine("📈 কালীমাতা ভ্যারাইটি স্টোর - পূর্ণাঙ্গ ব্যবসায়িক রিপোর্ট ($rangeLabel)")
            appendLine("==========================================")
            appendLine("💰 মোট বিক্রি (Revenue): ${PnlCalculations.formatInr(snapshot.totalRevenue)} (${snapshot.completedSalesCount} বিল)")
            appendLine("📦 বিক্রীত পণ্যের ক্রয়মূল্য (COGS): ${PnlCalculations.formatInr(snapshot.cogs)}")
            appendLine("📊 মোট মুনাফা (Gross Profit): ${PnlCalculations.formatInr(snapshot.grossProfit)}")
            if (kotlin.math.abs(snapshot.roundOffAdjustment) >= 0.005) {
                val sign = if (snapshot.roundOffAdjustment > 0) "+" else ""
                appendLine("   ↳ রাউন্ড-অফ সমন্বয় (Round-Off Adj): $sign${PnlCalculations.formatInr(snapshot.roundOffAdjustment)} (রাউন্ড-অফ বাদে মুনাফা: ${PnlCalculations.formatInr(snapshot.productGrossProfitBeforeRoundOff)})")
            }
            if (snapshot.deliveryIncome > 0.005) {
                appendLine("🚚 ডেলিভারি আয় (Delivery Income): +${PnlCalculations.formatInr(snapshot.deliveryIncome)}")
            }
            appendLine("🏪 দোকানের খরচ (ব্যক্তিগত বাদে): ${PnlCalculations.formatInr(snapshot.shopExpensesTotal)}")
            if (snapshot.shopExpenseStockOutTotal > 0.0) {
                appendLine("   ↳ এর মধ্যে দোকান ব্যবহার (Shop Expense Use): ${PnlCalculations.formatInr(snapshot.shopExpenseStockOutTotal)}")
            }
            appendLine("🗑️ স্টক ক্ষতি (Stock Loss): ${PnlCalculations.formatInr(snapshot.stockLossTotal)}")
            appendLine("✨ নিট লাভ (NET PROFIT): ${PnlCalculations.formatInr(snapshot.netProfit)} (${String.format(Locale.US, "%.1f", snapshot.netMarginPct)}%)")
            appendLine("👤 মালিকের উত্তোলন (Owner's Drawing, নিট লাভের বাইরে): ${PnlCalculations.formatInr(snapshot.ownersDrawingTotal)}")
            appendLine("------------------------------------------")
            appendLine("🛒 চ্যানেল: Online ${snapshot.onlineOrdersCount} (${PnlCalculations.formatInr(snapshot.onlineRevenue)}) | Walk-in ${snapshot.walkInOrdersCount} (${PnlCalculations.formatInr(snapshot.walkInRevenue)})")
            val customBreakdown = snapshot.paymentModeSummary.entries
                .filter { !it.isBuiltIn && kotlin.math.abs(it.amount) > 0.005 }
            appendLine("💵 নগদ/নগদ-ধরনের: ${PnlCalculations.formatInr(snapshot.cashSales)} | ব্যাংক/UPI: ${PnlCalculations.formatInr(snapshot.upiSales)} | বাকি: ${PnlCalculations.formatInr(snapshot.creditSales)}")
            if (customBreakdown.isNotEmpty()) {
                appendLine("   ↳ কাস্টম মাধ্যম: ${customBreakdown.joinToString(" | ") { "${it.displayLabel(true)} ${PnlCalculations.formatInr(it.amount)}" }}")
            }
            appendLine("🤝 বাকি আদায়: ${PnlCalculations.formatInr(snapshot.khataRepaidInPeriod)}")
            appendLine("📦 স্টক মূল্যায়ন (Cost): ${PnlCalculations.formatInr(snapshot.inventoryCostValuation)}")
            appendLine("📋 গ্রাহক পাওনা: ${PnlCalculations.formatInr(snapshot.customerReceivables)} | সাপ্লায়ার দেনা: ${PnlCalculations.formatInr(snapshot.supplierPayables)}")
        } else {
            appendLine("📈 Kali Mata Variety Store - Full Business P&L Report ($rangeLabel)")
            appendLine("==========================================")
            appendLine("💰 Total Sales Revenue: ${PnlCalculations.formatInr(snapshot.totalRevenue)} (${snapshot.completedSalesCount} Bills)")
            appendLine("📦 Cost of Goods Sold (COGS): -${PnlCalculations.formatInr(snapshot.cogs)}")
            appendLine("📊 Gross Profit: ${PnlCalculations.formatInr(snapshot.grossProfit)}")
            if (kotlin.math.abs(snapshot.roundOffAdjustment) >= 0.005) {
                val sign = if (snapshot.roundOffAdjustment > 0) "+" else ""
                appendLine("   ↳ Round-Off Adjustment: $sign${PnlCalculations.formatInr(snapshot.roundOffAdjustment)} (Product Profit Excl. Round-Off: ${PnlCalculations.formatInr(snapshot.productGrossProfitBeforeRoundOff)})")
            }
            if (snapshot.deliveryIncome > 0.005) {
                appendLine("🚚 Delivery Income (separate from product margin): +${PnlCalculations.formatInr(snapshot.deliveryIncome)}")
            }
            appendLine("🏪 Shop Expenses (excl. personal): -${PnlCalculations.formatInr(snapshot.shopExpensesTotal)}")
            if (snapshot.shopExpenseStockOutTotal > 0.0) {
                appendLine("   ↳ Includes Shop Expense Use (Stock-OUT): ${PnlCalculations.formatInr(snapshot.shopExpenseStockOutTotal)}")
            }
            appendLine("🗑️ Stock Loss: -${PnlCalculations.formatInr(snapshot.stockLossTotal)}")
            appendLine("✨ NET PROFIT: ${PnlCalculations.formatInr(snapshot.netProfit)} (${String.format(Locale.US, "%.1f", snapshot.netMarginPct)}% Margin)")
            appendLine("👤 Owner's Drawing (outside Net Profit): ${PnlCalculations.formatInr(snapshot.ownersDrawingTotal)}")
            appendLine("------------------------------------------")
            appendLine("🛒 Channels: Online ${snapshot.onlineOrdersCount} (${PnlCalculations.formatInr(snapshot.onlineRevenue)}) | Walk-in ${snapshot.walkInOrdersCount} (${PnlCalculations.formatInr(snapshot.walkInRevenue)})")
            val customBreakdownEn = snapshot.paymentModeSummary.entries
                .filter { !it.isBuiltIn && kotlin.math.abs(it.amount) > 0.005 }
            appendLine("💵 Payments: Cash/Cash-like ${PnlCalculations.formatInr(snapshot.cashSales)} | Bank/UPI ${PnlCalculations.formatInr(snapshot.upiSales)} | Credit ${PnlCalculations.formatInr(snapshot.creditSales)}")
            if (customBreakdownEn.isNotEmpty()) {
                appendLine("   ↳ Custom Modes: ${customBreakdownEn.joinToString(" | ") { "${it.displayLabel(false)} ${PnlCalculations.formatInr(it.amount)}" }}")
            }
            appendLine("🤝 Khata Repaid This Period: +${PnlCalculations.formatInr(snapshot.khataRepaidInPeriod)} (${snapshot.khataRepaidCountInPeriod} payments)")
            appendLine("📦 Inventory Valuation (Cost): ${PnlCalculations.formatInr(snapshot.inventoryCostValuation)}")
            appendLine("📋 Customer Receivables: ${PnlCalculations.formatInr(snapshot.customerReceivables)} | Supplier Payables: ${PnlCalculations.formatInr(snapshot.supplierPayables)}")
            appendLine("👥 Monthly Payroll: ${PnlCalculations.formatInr(snapshot.committedMonthlyPayroll)} | Owed: ${PnlCalculations.formatInr(snapshot.outstandingSalaryOwed)}")
        }
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, report)
    }
    context.startActivity(
        Intent.createChooser(
            intent,
            if (isBn) "ব্যবসায়িক রিপোর্ট শেয়ার করুন" else "Share Full Business Report"
        )
    )
}
