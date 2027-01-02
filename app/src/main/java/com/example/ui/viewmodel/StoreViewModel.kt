package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiAdvisorErrorKind
import com.example.data.ai.AiAdvisorUiState
import com.example.data.ai.AiBusinessAdvisorService
import com.example.data.ai.AiServiceConfig
import com.example.data.ai.VoiceAiBoostFailureException
import com.example.data.ai.VoiceAiBoostUiState
import com.example.data.ai.VoiceOrderAiService
import com.example.data.model.CashBalancesEntity
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashLedgerEntry
import com.example.data.model.CashRegisterClosing
import com.example.data.model.Customer
import com.example.data.model.CustomerAccountLink
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.util.RestoredBackupData
import com.example.data.model.Expense
import com.example.data.model.KhataRequest
import com.example.data.model.LedgerEntry
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.RewardCoupon
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.Shop2Charge
import com.example.data.model.Shop2Payment
import com.example.data.model.Shop2ShortageItem
import com.example.data.model.StockOutEntry
import com.example.data.model.StockTransfer
import com.example.data.model.Supplier
import com.example.data.repository.HeldBillResumeResult
import com.example.data.repository.StoreRepository
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncLog
import com.example.data.sync.SyncStatus
import com.example.data.sync.SyncWorker
import com.example.util.PnlCalculations
import com.example.util.PnlSnapshot
import com.example.util.PnlTimeRange
import com.example.util.StockOutPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.example.ui.model.CartItem
import com.example.ui.screens.SavedAiAnalysis
import com.example.ui.screens.StaffActivityLog
import com.example.ui.screens.StorePreferences
import android.content.Context
import com.example.data.firestore.FirestoreServiceAccountReader
import com.example.data.firestore.LegacyAuthAccount
import com.example.data.firestore.LegacyFirebaseConfig
import com.example.data.firestore.LegacyFirebaseReader
import com.example.data.firestore.ServiceAccountCredentials
import com.example.data.firestore.ServiceAccountSummary
import com.example.util.BackupExporter
import com.example.util.BillDiscountCalculator
import com.example.util.CategoryDeleteResult
import com.example.util.CategoryPolicy
import com.example.util.CategoryRenameResult
import com.example.util.CashPocketEngine
import com.example.util.CouponValidationResult
import com.example.util.CsvTransferImporter
import com.example.util.FullStoreTransferBundle
import com.example.util.GallaLedgerSummary
import com.example.util.GallaRegisterCalculator
import com.example.util.LoyaltyConfig
import com.example.util.LoyaltyCouponCalculator
import com.example.util.LoyaltyRedemptionPreview
import com.example.util.MergeConflictPolicy
import com.example.util.MergeSummaryReport
import com.example.util.PosCartLogic
import com.example.util.PosCreditSaleLogic
import com.example.util.PurchaseBillHelper
import com.example.util.QuotaResetCalculator
import com.example.util.RoundOffCalculator
import com.example.util.RoundOffMode
import com.example.util.SaleCostCalculator
import com.example.util.Shop2AccountSummary
import com.example.util.Shop2ReceivePaymentOption
import com.example.util.SplitPaymentLogic
import com.example.util.StaffAccessEngine
import com.example.util.StockTransferEngine
import com.example.util.StockTransferItemLine
import com.example.util.SupplierCashPaymentPlan
import com.example.util.SupplierPurchaseBillDraftState
import com.example.util.TransferCloudCancelHandle
import com.example.util.TransferScopeSelection
import com.example.util.VoiceLocaleOption
import kotlinx.coroutines.flow.combine
import java.util.UUID

sealed class StoreMigrationUiState {
    data object Idle : StoreMigrationUiState()
    data class ConnectingAndReading(val stageLabel: String, val fetchedCount: Int = 0) : StoreMigrationUiState()
    data class PreviewReady(val bundle: FullStoreTransferBundle, val isFirebaseSource: Boolean) : StoreMigrationUiState()
    data class MergingAndSyncing(
        val stageLabel: String,
        val step: Int,
        val totalSteps: Int,
        val processedCount: Int = 0,
        val totalCount: Int = 0,
        val currentBatch: Int = 0,
        val totalBatches: Int = 0,
        val canFinishLocally: Boolean = false
    ) : StoreMigrationUiState()
    data class Completed(val summary: MergeSummaryReport) : StoreMigrationUiState()
    data class Error(
        val message: String,
        val showJsonFallbackHint: Boolean = true,
        val isQuotaExhausted: Boolean = false
    ) : StoreMigrationUiState()
}

class StoreViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = StoreRepository.getInstance(application)
    private val aiAdvisorService = AiBusinessAdvisorService()
    private var aiAdvisorJob: Job? = null

    // ViewModel-scoped POS transient UI session (survives rotation, split-screen resize & tab switches)
    val posCartItems = mutableStateListOf<CartItem>()
    val posSelectedTab = mutableIntStateOf(0)
    val posSearchQuery = mutableStateOf("")
    val posSelectedCategory = mutableStateOf("All Items")
    var posCatalogScrollBookmark = com.example.util.PosCatalogScrollBookmark()
    val posIsGlobalWholesaleMode = mutableStateOf(false)
    val posSelectedCustomer = mutableStateOf<Customer?>(null)
    val posSelectedPaymentMode = mutableStateOf(PosCreditSaleLogic.PAYMENT_MODE_CASH)
    val posCashReceivedInput = mutableStateOf<String?>(null)
    val posSplitCashInput = mutableStateOf("")
    val posSplitUpiInput = mutableStateOf("")
    val posDiscountInput = mutableStateOf("0")
    val posIsPercentDiscount = mutableStateOf(false)
    val posRoundOffMode = mutableStateOf(StorePreferences.getDefaultPosRoundOffMode(application))
    val posIsRoundOffEnabled = mutableStateOf(posRoundOffMode.value != RoundOffMode.OFF)
    val posIsCompletingSale = mutableStateOf(false)
    val posCurrentCheckoutId = mutableStateOf<String?>(null)
    val posDepositExtraToKhata = mutableStateOf(true)
    val posDueDate = mutableStateOf("")
    val posHighlightCustomerError = mutableStateOf(false)
    val posPendingCreditLimitWarning =
        mutableStateOf<PosCreditSaleLogic.PayValidationResult.CreditLimitExceeded?>(null)
    val posAppliedCouponCode = mutableStateOf("")
    val posAppliedCouponDiscount = mutableStateOf(0.0)
    val posRedeemedLoyaltyPoints = mutableStateOf(0.0)
    val posLoyaltyDiscountAmount = mutableStateOf(0.0)

    fun ensurePosCheckoutId(): String {
        val current = posCurrentCheckoutId.value?.trim()
        if (!current.isNullOrBlank()) return current
        val created = UUID.randomUUID().toString()
        posCurrentCheckoutId.value = created
        return created
    }

    fun resetPosCheckoutId() {
        posCurrentCheckoutId.value = null
    }

    private val _purchaseBillDraft = MutableStateFlow(SupplierPurchaseBillDraftState())
    val purchaseBillDraft: StateFlow<SupplierPurchaseBillDraftState> = _purchaseBillDraft.asStateFlow()

    private val purchaseSaveGuard = com.example.data.sync.PurchaseSaveGuard()
    val isSavingPurchaseBill: StateFlow<Boolean> = purchaseSaveGuard.isSaving

    init {
        // Schedule periodic background sync only when signed in and authorized
        if (com.example.data.auth.AuthManager.getInstance(application).isAuthorizedStaff()) {
            SyncWorker.schedulePeriodicSync(application)
        }
        viewModelScope.launch {
            repository.remoteWipeAppliedEvents.collect {
                clearTransientUiSession()
            }
        }
        viewModelScope.launch {
            repository.repairUnscaledVariantCosts()
            repository.repairSupplierPurchaseLedgers()
            _lastGallaRetainedFloat.value = repository.getLatestRetainedFloatSync()
        }
    }

    // Sync Telemetry
    val syncStatus: StateFlow<SyncStatus> = DataSyncManager.syncStatus
    val pendingSyncCount: StateFlow<Int> = DataSyncManager.pendingSyncCount
    val lastSyncTimestamp: StateFlow<Long?> = DataSyncManager.lastSyncTimestamp
    val lastError: StateFlow<String?> = DataSyncManager.lastError
    val lastErrorDetails: StateFlow<com.example.util.RawSyncErrorDetails?> = DataSyncManager.lastErrorDetails
    val syncLogs: StateFlow<List<SyncLog>> = DataSyncManager.logs
    val defaultDbMigrationProgress: StateFlow<StoreRepository.DefaultDbMigrationProgress> =
        repository.defaultDbMigrationProgress
    val missingBillsReport: StateFlow<com.example.data.sync.MissingSalesReconciler.MissingBillsReport> =
        repository.missingBillsReport
    private val _isCheckingMissingBills = MutableStateFlow(false)
    val isCheckingMissingBills: StateFlow<Boolean> = _isCheckingMissingBills.asStateFlow()
    val khataSyncReport: StateFlow<com.example.data.sync.KhataSyncReconciler.KhataSyncReport> =
        repository.khataSyncReport
    private val _isCheckingKhataSync = MutableStateFlow(false)
    val isCheckingKhataSync: StateFlow<Boolean> = _isCheckingKhataSync.asStateFlow()

    private val _hasProductsLoaded = MutableStateFlow(false)
    private val _hasSalesLoaded = MutableStateFlow(false)
    private val _hasSaleItemsLoaded = MutableStateFlow(false)
    private val _hasExpensesLoaded = MutableStateFlow(false)

    val isPnlStatsLoaded: StateFlow<Boolean> = combine(
        _hasProductsLoaded,
        _hasSalesLoaded,
        _hasSaleItemsLoaded,
        _hasExpensesLoaded
    ) { productsLoaded, salesLoaded, saleItemsLoaded, expensesLoaded ->
        productsLoaded && salesLoaded && saleItemsLoaded && expensesLoaded
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Reactive Room data flows (share a single products StateFlow so Room never runs duplicate SELECT * FROM products queries)
    val products: StateFlow<List<Product>> = repository.products
        .onEach { _hasProductsLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val managedCategories: StateFlow<List<String>> = combine(
        products,
        com.example.data.store.StoreInfoManager.state
    ) { productList, storeInfo ->
        CategoryPolicy.resolveAvailableCategories(
            configuredCategories = storeInfo.productCategories,
            categoriesCustomized = storeInfo.categoriesCustomized,
            products = productList
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CategoryPolicy.DEFAULT_CATEGORIES)

    private val _isUpdatingCategories = MutableStateFlow(false)
    val isUpdatingCategories: StateFlow<Boolean> = _isUpdatingCategories.asStateFlow()

    val customers: StateFlow<List<Customer>> = repository.customers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suppliers: StateFlow<List<Supplier>> = repository.suppliers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchases: StateFlow<List<Purchase>> = repository.purchases
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allPurchaseItems: StateFlow<List<PurchaseItem>> = repository.allPurchaseItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sales: StateFlow<List<Sale>> = repository.sales
        .onEach { _hasSalesLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val heldSales: StateFlow<List<Sale>> = repository.heldSales
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val saleReturns: StateFlow<List<SaleReturn>> = repository.saleReturns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allReturnItems: StateFlow<List<ReturnItem>> = repository.allReturnItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSaleItems: StateFlow<List<SaleItem>> = repository.allSaleItems
        .onEach { _hasSaleItemsLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<Expense>> = repository.expenses
        .onEach { _hasExpensesLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ledgerEntries: StateFlow<List<LedgerEntry>> = repository.ledgerEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Single source of truth for live customer balances computed directly from ledger entries
     * (never from cached Customer.balance), shared across POS Bill screen and customer selectors.
     */
    val customerLedgerBalances: StateFlow<Map<String, Double>> = ledgerEntries
        .map { entries -> com.example.utils.LedgerCalculator.calculateAllCustomerBalances(entries) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val lowStockProducts: StateFlow<List<Product>> = combine(products) { (productList) ->
        productList.filter { com.example.util.LowStockAlertPolicy.isActiveLowStockAlert(it) }.sortedBy { it.currentStock }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBatches: StateFlow<List<ProductBatch>> = repository.allBatches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockOutEntries: StateFlow<List<StockOutEntry>> = repository.stockOutEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _recentlyResolvedRecoverySignatures = MutableStateFlow<Map<String, String>>(emptyMap())

    private val rawProductRecoveryInspection: StateFlow<com.example.util.ProductRecoveryInspection> = combine(
        combine(products, allBatches, allPurchaseItems) { prodList, batchList, purchList ->
            Triple(prodList, batchList, purchList)
        },
        combine(allSaleItems, stockOutEntries, repository.dismissedProductRecovery) { saleList, stockOutList, dismissedMap ->
            Triple(saleList, stockOutList, dismissedMap)
        }
    ) { (prodList, batchList, purchList), (saleList, stockOutList, dismissedMap) ->
        com.example.util.ProductRecoveryEngine.inspectCandidates(
            products = prodList,
            batches = batchList,
            purchaseItems = purchList,
            saleItems = saleList,
            stockOutEntries = stockOutList,
            dismissedSignatures = dismissedMap
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.util.ProductRecoveryInspection())

    val productRecoveryInspection: StateFlow<com.example.util.ProductRecoveryInspection> = combine(
        rawProductRecoveryInspection,
        _recentlyResolvedRecoverySignatures
    ) { inspection, recentlyResolved ->
        if (recentlyResolved.isEmpty()) {
            inspection
        } else {
            val activeKeys = inspection.activeCandidates.associate { it.productId to it.issueSignature }
            val stillRelevant = recentlyResolved.filter { (pid, sig) -> activeKeys[pid] == sig }
            if (stillRelevant.size != recentlyResolved.size) {
                _recentlyResolvedRecoverySignatures.value = stillRelevant
            }
            if (stillRelevant.isEmpty()) {
                inspection
            } else {
                inspection.copy(
                    activeCandidates = inspection.activeCandidates.filterNot { cand ->
                        stillRelevant[cand.productId] == cand.issueSignature
                    }
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.util.ProductRecoveryInspection())

    val recoverableProductsCount: StateFlow<Int> = productRecoveryInspection
        .map { it.activeCount }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val paymentClaims: StateFlow<List<PaymentClaim>> = repository.paymentClaims
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingKhataRequests: StateFlow<List<KhataRequest>> = repository.pendingKhataRequests
    val rejectedOrRevokedKhataRequests: StateFlow<List<KhataRequest>> = repository.rejectedOrRevokedKhataRequests
    val approvedCustomerAccounts: StateFlow<List<CustomerAccountLink>> = repository.approvedCustomerAccounts

    val employees: StateFlow<List<Employee>> = repository.employees
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val attendance: StateFlow<List<EmployeeAttendance>> = repository.attendance
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val salaryDues: StateFlow<List<EmployeeSalaryDue>> = repository.salaryDues
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val salaryPayments: StateFlow<List<EmployeeSalaryPayment>> = repository.salaryPayments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val employeeAdvances: StateFlow<List<EmployeeAdvance>> = repository.employeeAdvances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashRegisterClosings: StateFlow<List<CashRegisterClosing>> = repository.cashRegisterClosings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashDrawerMovements: StateFlow<List<CashDrawerMovement>> = repository.cashDrawerMovements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashLedgerEntries: StateFlow<List<CashLedgerEntry>> = repository.cashLedgerEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashBalances: StateFlow<CashBalancesEntity?> = repository.cashBalances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val currentShiftId: StateFlow<String> = cashRegisterClosings
        .map { GallaRegisterCalculator.resolveActiveShiftId(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "shift_initial")

    val rewardCoupons: StateFlow<List<RewardCoupon>> = repository.rewardCoupons
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val loyaltyTransactions: StateFlow<List<LoyaltyTransaction>> = repository.loyaltyTransactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockTransfers: StateFlow<List<StockTransfer>> = repository.stockTransfers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shop2Payments: StateFlow<List<Shop2Payment>> = repository.shop2Payments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shop2Shortages: StateFlow<List<Shop2ShortageItem>> = repository.shop2Shortages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shop2Charges: StateFlow<List<Shop2Charge>> = repository.shop2Charges
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shop2AccountSummary: StateFlow<Shop2AccountSummary> = repository.shop2AccountSummary
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Shop2AccountSummary())

    private val _isShop2ActionInFlight = MutableStateFlow(false)
    val isShop2ActionInFlight: StateFlow<Boolean> = _isShop2ActionInFlight.asStateFlow()

    private val _pinnedQuickProductIds = MutableStateFlow(
        StorePreferences.getPinnedQuickProductIds(application).toSet()
    )
    val pinnedQuickProductIds: StateFlow<Set<String>> = _pinnedQuickProductIds.asStateFlow()

    private val _loyaltyConfig = MutableStateFlow(StorePreferences.getLoyaltyConfig(application))
    val loyaltyConfig: StateFlow<LoyaltyConfig> = _loyaltyConfig.asStateFlow()

    private val _voiceAutoAddSingleMatch = MutableStateFlow(
        StorePreferences.isVoiceAutoAddSingleMatch(application)
    )
    val voiceAutoAddSingleMatch: StateFlow<Boolean> = _voiceAutoAddSingleMatch.asStateFlow()

    private val _voiceLocaleOption = MutableStateFlow(StorePreferences.getVoiceLocaleOption(application))
    val voiceLocaleOption: StateFlow<VoiceLocaleOption> = _voiceLocaleOption.asStateFlow()

    private val _voiceContinuousMode = MutableStateFlow(StorePreferences.isVoiceContinuousMode(application))
    val voiceContinuousMode: StateFlow<Boolean> = _voiceContinuousMode.asStateFlow()

    private val _voiceSoundFeedbackEnabled = MutableStateFlow(StorePreferences.isVoiceSoundFeedbackEnabled(application))
    val voiceSoundFeedbackEnabled: StateFlow<Boolean> = _voiceSoundFeedbackEnabled.asStateFlow()

    private val _voiceSpokenConfirmEnabled = MutableStateFlow(StorePreferences.isVoiceSpokenConfirmEnabled(application))
    val voiceSpokenConfirmEnabled: StateFlow<Boolean> = _voiceSpokenConfirmEnabled.asStateFlow()

    private val _voiceAiBoostEnabled = MutableStateFlow(StorePreferences.isVoiceAiBoostEnabled(application))
    val voiceAiBoostEnabled: StateFlow<Boolean> = _voiceAiBoostEnabled.asStateFlow()

    private val _receiptTearOffCouponId = MutableStateFlow(StorePreferences.getReceiptTearOffCouponId(application))
    val receiptTearOffCouponId: StateFlow<String> = _receiptTearOffCouponId.asStateFlow()

    private val _receiptTearOffEnabled = MutableStateFlow(StorePreferences.isReceiptTearOffEnabled(application))
    val receiptTearOffEnabled: StateFlow<Boolean> = _receiptTearOffEnabled.asStateFlow()

    fun setReceiptTearOffCoupon(couponId: String, enabled: Boolean) {
        StorePreferences.setReceiptTearOffCoupon(getApplication(), couponId, enabled)
        _receiptTearOffCouponId.value = couponId
        _receiptTearOffEnabled.value = enabled
    }

    private val voiceOrderAiService: VoiceOrderAiService by lazy { VoiceOrderAiService() }
    private val _voiceAiBoostState = MutableStateFlow<VoiceAiBoostUiState>(VoiceAiBoostUiState.Idle)
    val voiceAiBoostState: StateFlow<VoiceAiBoostUiState> = _voiceAiBoostState.asStateFlow()
    private var voiceAiBoostJob: Job? = null

    private val _lastGallaRetainedFloat = MutableStateFlow(0.0)
    val lastGallaRetainedFloat: StateFlow<Double> = _lastGallaRetainedFloat.asStateFlow()

    private val _gallaActionInFlight = MutableStateFlow(false)
    val gallaActionInFlight: StateFlow<Boolean> = _gallaActionInFlight.asStateFlow()

    fun togglePinnedQuickProduct(productId: String) {
        val updated = StorePreferences.togglePinnedQuickProductId(getApplication(), productId)
        _pinnedQuickProductIds.value = updated.toSet()
    }

    fun updateLoyaltyConfig(config: LoyaltyConfig) {
        StorePreferences.saveLoyaltyConfig(getApplication(), config)
        _loyaltyConfig.value = config
    }

    fun setVoiceAutoAddSingleMatch(enabled: Boolean) {
        StorePreferences.setVoiceAutoAddSingleMatch(getApplication(), enabled)
        _voiceAutoAddSingleMatch.value = enabled
    }

    fun setVoiceLocaleOption(option: VoiceLocaleOption) {
        StorePreferences.setVoiceLocaleOption(getApplication(), option)
        _voiceLocaleOption.value = option
    }

    fun setVoiceContinuousMode(enabled: Boolean) {
        StorePreferences.setVoiceContinuousMode(getApplication(), enabled)
        _voiceContinuousMode.value = enabled
    }

    fun setVoiceSoundFeedbackEnabled(enabled: Boolean) {
        StorePreferences.setVoiceSoundFeedbackEnabled(getApplication(), enabled)
        _voiceSoundFeedbackEnabled.value = enabled
    }

    fun setVoiceSpokenConfirmEnabled(enabled: Boolean) {
        StorePreferences.setVoiceSpokenConfirmEnabled(getApplication(), enabled)
        _voiceSpokenConfirmEnabled.value = enabled
    }

    fun setVoiceAiBoostEnabled(enabled: Boolean) {
        StorePreferences.setVoiceAiBoostEnabled(getApplication(), enabled)
        _voiceAiBoostEnabled.value = enabled
    }

    fun resetVoiceAiBoostState() {
        voiceAiBoostJob?.cancel()
        voiceAiBoostJob = null
        _voiceAiBoostState.value = VoiceAiBoostUiState.Idle
    }

    fun resolveVoiceOrderWithAi(
        spokenTranscript: String,
        hypotheses: List<String>,
        isGlobalWholesaleMode: Boolean,
        isBn: Boolean,
        onResolved: (List<com.example.util.StagedVoiceLine>) -> Unit
    ) {
        resolveVoiceOrderAndCommandsWithAi(
            spokenTranscript = spokenTranscript,
            hypotheses = hypotheses,
            isGlobalWholesaleMode = isGlobalWholesaleMode,
            isBn = isBn,
            onResolved = { resolution ->
                if (resolution.items.isNotEmpty()) {
                    onResolved(resolution.items)
                }
            }
        )
    }

    fun resolveVoiceOrderAndCommandsWithAi(
        spokenTranscript: String,
        hypotheses: List<String>,
        isGlobalWholesaleMode: Boolean,
        isBn: Boolean,
        onResolved: (com.example.data.ai.VoiceOrderAiResolution) -> Unit
    ) {
        val trimmed = spokenTranscript.trim()
        if (trimmed.isBlank()) {
            _voiceAiBoostState.value = VoiceAiBoostUiState.Idle
            return
        }
        val guard = AiServiceConfig.sharedCooldownGuard
        if (guard.isCoolingDown()) {
            _voiceAiBoostState.value = VoiceAiBoostUiState.Error(
                message = AiServiceConfig.voiceUnavailableMessage(isBn),
                isAppCheckError = false,
                cooldownUntilMillis = guard.cooldownUntilMillis()
            )
            return
        }
        val cartSnapshotNames = posCartItems
            .map { it.product.nameEn.ifBlank { it.product.nameBn } }
            .filter { it.isNotBlank() }
            .distinct()
        val aliasesSnapshot = com.example.data.ai.VoiceAliasStore.aliases.value

        voiceAiBoostJob?.cancel()
        _voiceAiBoostState.value = VoiceAiBoostUiState.Loading
        voiceAiBoostJob = viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                voiceOrderAiService.resolveVoiceOrderAndCommands(
                    spokenTranscript = trimmed,
                    hypotheses = hypotheses,
                    products = products.value,
                    isGlobalWholesaleMode = isGlobalWholesaleMode,
                    isBn = isBn,
                    learnedAliases = aliasesSnapshot,
                    activeCartItemNames = cartSnapshotNames
                )
            }
            res.onSuccess { resolution ->
                val matchedCount = resolution.items.count { it.selectedMatch != null }
                _voiceAiBoostState.value = VoiceAiBoostUiState.Success(
                    resolvedCount = matchedCount,
                    commandCount = resolution.commands.size
                )
                if (resolution.items.isNotEmpty() || resolution.commands.isNotEmpty()) {
                    onResolved(resolution)
                }
            }.onFailure { err ->
                val failure = err as? VoiceAiBoostFailureException
                _voiceAiBoostState.value = VoiceAiBoostUiState.Error(
                    message = AiServiceConfig.voiceUnavailableMessage(isBn),
                    isAppCheckError = failure?.isAppCheckError ?: AiServiceConfig.isAppCheckFailure(err),
                    cooldownUntilMillis = failure?.cooldownUntilMillis ?: guard.cooldownUntilMillis()
                )
            }
        }
    }

    fun buildLiveGallaSummary(
        customOpeningFloat: Double? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): GallaLedgerSummary {
        val storeInfo = com.example.data.store.StoreInfoManager.state.value
        return GallaRegisterCalculator.calculateLiveSummary(
            sales = sales.value,
            saleItems = allSaleItems.value,
            saleReturns = saleReturns.value,
            returnItems = allReturnItems.value,
            products = products.value,
            ledgerEntries = ledgerEntries.value,
            expenses = expenses.value,
            purchases = purchases.value,
            salaryPayments = salaryPayments.value,
            movements = cashDrawerMovements.value,
            closings = cashRegisterClosings.value,
            configuredPaymentModes = storeInfo.paymentModes,
            behaviorHistory = storeInfo.paymentModeBehaviorHistory,
            customOpeningFloat = customOpeningFloat,
            fallbackRetainedFloat = 0.0,
            nowMillis = nowMillis,
            employeeAdvances = employeeAdvances.value,
            cashLedgerEntries = cashLedgerEntries.value
        )
    }

    fun recalculateHistoricalGallaClosing(
        existing: CashRegisterClosing,
        windowPreset: com.example.util.GallaRecalcWindowPreset,
        customOpeningFloat: Double? = null
    ): CashRegisterClosing {
        val storeInfo = com.example.data.store.StoreInfoManager.state.value
        return GallaRegisterCalculator.recalculateHistoricalClosing(
            existing = existing,
            windowPreset = windowPreset,
            sales = sales.value,
            saleItems = allSaleItems.value,
            saleReturns = saleReturns.value,
            returnItems = allReturnItems.value,
            products = products.value,
            ledgerEntries = ledgerEntries.value,
            expenses = expenses.value,
            purchases = purchases.value,
            salaryPayments = salaryPayments.value,
            movements = cashDrawerMovements.value,
            allClosings = cashRegisterClosings.value,
            configuredPaymentModes = storeInfo.paymentModes,
            behaviorHistory = storeInfo.paymentModeBehaviorHistory,
            customOpeningFloat = customOpeningFloat,
            employeeAdvances = employeeAdvances.value,
            cashLedgerEntries = cashLedgerEntries.value
        )
    }

    // App-wide Active Staff Session & Owner PIN State
    private val _activeStaffId = MutableStateFlow(StorePreferences.getActiveStaffId(application))
    val activeStaffId: StateFlow<String> = _activeStaffId.asStateFlow()

    private val _activeStaffName = MutableStateFlow(StorePreferences.getActiveStaffName(application))
    val activeStaffName: StateFlow<String> = _activeStaffName.asStateFlow()

    private val _activeStaffRole = MutableStateFlow(StorePreferences.getActiveStaffRole(application))
    val activeStaffRole: StateFlow<String> = _activeStaffRole.asStateFlow()

    private val _ownerPinEnabled = MutableStateFlow(StorePreferences.isOwnerPinEnabled(application))
    val ownerPinEnabled: StateFlow<Boolean> = _ownerPinEnabled.asStateFlow()

    private val _ownerPin = MutableStateFlow(StorePreferences.getOwnerPin(application))
    val ownerPin: StateFlow<String> = _ownerPin.asStateFlow()

    private val _ownerTempUnlocked = MutableStateFlow(false)
    val ownerTempUnlocked: StateFlow<Boolean> = _ownerTempUnlocked.asStateFlow()

    private val _staffActivityLogs = MutableStateFlow(StorePreferences.getStaffActivityLogs(application))
    val staffActivityLogs: StateFlow<List<StaffActivityLog>> = _staffActivityLogs.asStateFlow()

    fun switchActiveStaffProfile(id: String, name: String, roleLabel: String) {
        val ctx = getApplication<Application>()
        _activeStaffId.value = id
        _activeStaffName.value = name
        _activeStaffRole.value = roleLabel
        _ownerTempUnlocked.value = false
        StorePreferences.setActiveStaffProfile(ctx, id, name, roleLabel)
        logStaffActivity("Switched active profile to $name ($roleLabel)", category = "ACCESS")
    }

    fun updateOwnerPinSettings(enabled: Boolean, newPin: String) {
        val ctx = getApplication<Application>()
        _ownerPinEnabled.value = enabled
        _ownerPin.value = newPin
        StorePreferences.setOwnerPin(ctx, newPin)
        StorePreferences.setOwnerPinEnabled(ctx, enabled)
        StorePreferences.resetAdminLockouts(ctx)
        logStaffActivity(
            if (enabled) "Updated Owner PIN protection" else "Disabled Owner PIN protection",
            category = "ACCESS"
        )
    }

    fun setOwnerTempUnlocked(unlocked: Boolean, reason: String = "") {
        _ownerTempUnlocked.value = unlocked
        if (unlocked) {
            val suffix = if (reason.isNotBlank()) " for $reason" else ""
            logStaffActivity("Owner PIN temporarily unlocked session$suffix", category = "ACCESS")
        } else {
            logStaffActivity("Re-locked temporary Owner PIN access", category = "ACCESS")
        }
    }

    fun logStaffActivity(action: String, category: String = "GENERAL", actorOverride: String? = null) {
        val ctx = getApplication<Application>()
        val actor = actorOverride?.takeIf { it.isNotBlank() } ?: _activeStaffName.value.ifBlank { "Store Owner" }
        StorePreferences.appendStaffActivityLog(ctx, actor, action, category)
        _staffActivityLogs.value = StorePreferences.getStaffActivityLogs(ctx)
    }

    fun clearStaffActivityLogs() {
        val ctx = getApplication<Application>()
        StorePreferences.clearStaffActivityLogs(ctx)
        _staffActivityLogs.value = emptyList()
    }

    val onlineOrders: StateFlow<List<OnlineOrder>> = repository.onlineOrders
    val newPendingOrderAlerts: SharedFlow<OnlineOrder> = repository.newPendingOrderAlerts
    val remoteWipeAppliedEvents: SharedFlow<Long> = repository.remoteWipeAppliedEvents

    private val _openOrdersDialogRequested = MutableStateFlow(false)
    val openOrdersDialogRequested: StateFlow<Boolean> = _openOrdersDialogRequested.asStateFlow()

    fun requestOpenOrdersDialog() {
        _openOrdersDialogRequested.value = true
    }

    fun consumeOpenOrdersDialogRequest() {
        _openOrdersDialogRequested.value = false
    }

    private val _openPaymentClaimsRequested = MutableStateFlow(false)
    val openPaymentClaimsRequested: StateFlow<Boolean> = _openPaymentClaimsRequested.asStateFlow()

    fun requestOpenPaymentClaims() {
        _openPaymentClaimsRequested.value = true
    }

    fun consumeOpenPaymentClaimsRequest() {
        _openPaymentClaimsRequested.value = false
    }

    private val _openLowStockFilterRequested = MutableStateFlow(false)
    val openLowStockFilterRequested: StateFlow<Boolean> = _openLowStockFilterRequested.asStateFlow()

    fun requestOpenLowStockFilter() {
        _openLowStockFilterRequested.value = true
    }

    fun consumeOpenLowStockFilterRequest() {
        _openLowStockFilterRequested.value = false
    }

    private val _aiAdvisorState = MutableStateFlow<AiAdvisorUiState>(AiAdvisorUiState.Idle)
    val aiAdvisorState: StateFlow<AiAdvisorUiState> = _aiAdvisorState.asStateFlow()

    private val _aiAdvisorPeriod = MutableStateFlow<PnlTimeRange?>(null)
    val aiAdvisorPeriod: StateFlow<PnlTimeRange?> = _aiAdvisorPeriod.asStateFlow()

    // In-memory only: never persisted across app restarts or sheet re-opens.
    private val _advisorCooldownUntilMs = MutableStateFlow(0L)
    val advisorCooldownUntilMs: StateFlow<Long> = _advisorCooldownUntilMs.asStateFlow()

    private val _advisorChatMessages = MutableStateFlow<List<com.example.data.ai.AdvisorChatMessage>>(emptyList())
    val advisorChatMessages: StateFlow<List<com.example.data.ai.AdvisorChatMessage>> = _advisorChatMessages.asStateFlow()

    private val _isAdvisorChatBusy = MutableStateFlow(false)
    val isAdvisorChatBusy: StateFlow<Boolean> = _isAdvisorChatBusy.asStateFlow()
    private var advisorChatJob: Job? = null

    private val _savedAiAnalyses = MutableStateFlow<Map<PnlTimeRange, SavedAiAnalysis>>(
        run {
            StorePreferences.cleanupInvalidZeroRevenueAiAnalysesOnce(application)
            PnlTimeRange.entries.mapNotNull { range ->
                StorePreferences.getSavedAiAnalysis(application, range.key)?.let { range to it }
            }.toMap()
        }
    )
    val savedAiAnalyses: StateFlow<Map<PnlTimeRange, SavedAiAnalysis>> = _savedAiAnalyses.asStateFlow()

    private val _lastSavedAiAnalysis = MutableStateFlow(
        StorePreferences.getLastSavedAiAnalysis(application)
    )
    val lastSavedAiAnalysis: StateFlow<SavedAiAnalysis?> = _lastSavedAiAnalysis.asStateFlow()

    private val _isPublishingCatalog = MutableStateFlow(false)
    val isPublishingCatalog: StateFlow<Boolean> = _isPublishingCatalog.asStateFlow()

    private val _publishCatalogProgress = MutableStateFlow(0 to 0)
    val publishCatalogProgress: StateFlow<Pair<Int, Int>> = _publishCatalogProgress.asStateFlow()

    private val _lastCatalogPublishedTimestamp = MutableStateFlow(
        StorePreferences.getLastCatalogPublishedTimestamp(application)
    )
    val lastCatalogPublishedTimestamp: StateFlow<Long> = _lastCatalogPublishedTimestamp.asStateFlow()

    private val _lastCatalogPublishResult = MutableStateFlow<com.example.util.PublishCatalogResult?>(null)
    val lastCatalogPublishResult: StateFlow<com.example.util.PublishCatalogResult?> = _lastCatalogPublishResult.asStateFlow()

    private val _isWipingStoreData = MutableStateFlow(false)
    val isWipingStoreData: StateFlow<Boolean> = _isWipingStoreData.asStateFlow()

    private val _wipeProgressMessage = MutableStateFlow("")
    val wipeProgressMessage: StateFlow<String> = _wipeProgressMessage.asStateFlow()

    private val _migrationState = MutableStateFlow<StoreMigrationUiState>(StoreMigrationUiState.Idle)
    val migrationState: StateFlow<StoreMigrationUiState> = _migrationState.asStateFlow()

    private val _isRepairingProducts = MutableStateFlow(false)
    val isRepairingProducts: StateFlow<Boolean> = _isRepairingProducts.asStateFlow()

    private val _cloudDiagnosticsState = MutableStateFlow<com.example.util.CloudDiagnosticsUiState>(
        com.example.util.CloudDiagnosticsUiState.Idle
    )
    val cloudDiagnosticsState: StateFlow<com.example.util.CloudDiagnosticsUiState> =
        _cloudDiagnosticsState.asStateFlow()
    private var cloudDiagnosticsJob: Job? = null

    private val _legacyConfig = MutableStateFlow(LegacyFirebaseConfig())
    val legacyConfig: StateFlow<LegacyFirebaseConfig> = _legacyConfig.asStateFlow()

    private val _legacySignedInAccount = MutableStateFlow<LegacyAuthAccount?>(null)
    val legacySignedInAccount: StateFlow<LegacyAuthAccount?> = _legacySignedInAccount.asStateFlow()

    private var legacyServiceAccountCreds: ServiceAccountCredentials? = null
    private val _legacyServiceAccount = MutableStateFlow<ServiceAccountSummary?>(null)
    val legacyServiceAccount: StateFlow<ServiceAccountSummary?> = _legacyServiceAccount.asStateFlow()

    private var migrationFetchJob: Job? = null
    private var migrationMergeJob: Job? = null

    fun isPnlStatsReady(): Boolean {
        val localLoaded = isPnlStatsLoaded.value
        val initialSyncEmpty = syncStatus.value == SyncStatus.SYNCING &&
            sales.value.isEmpty() &&
            products.value.isEmpty()
        return localLoaded && !initialSyncEmpty
    }

    private fun hasSalesDataForPeriod(period: PnlTimeRange): Boolean {
        val now = System.currentTimeMillis()
        val minTime = when (period) {
            PnlTimeRange.TODAY -> PnlCalculations.startOfTodayMillis(now)
            PnlTimeRange.THIS_WEEK -> PnlCalculations.startOfWeekMillis(now)
            PnlTimeRange.THIS_MONTH -> PnlCalculations.startOfMonthMillis(now)
            PnlTimeRange.ALL_TIME -> Long.MIN_VALUE
        }
        return sales.value.any { sale ->
            !sale.isHeld &&
                !sale.paymentMode.equals("HOLD", ignoreCase = true) &&
                sale.datetime >= minTime
        }
    }

    fun onAdvisorSheetOpened() {
        _advisorCooldownUntilMs.value = 0L
        if (_aiAdvisorState.value is AiAdvisorUiState.Error || _aiAdvisorState.value is AiAdvisorUiState.Success) {
            _aiAdvisorState.value = AiAdvisorUiState.Idle
        }
    }

    fun analyzeBusinessWithAi(
        snapshot: PnlSnapshot,
        period: PnlTimeRange,
        isBn: Boolean,
        report: com.example.data.ai.AdvisorIntelligenceReport? = null,
        forceRefresh: Boolean = false
    ) {
        val statsStillLoading = !isPnlStatsReady() ||
            (snapshot.totalRevenue <= 0.0 && snapshot.completedSalesCount == 0 && hasSalesDataForPeriod(period))
        if (statsStillLoading) {
            aiAdvisorJob?.cancel()
            _aiAdvisorPeriod.value = period
            _aiAdvisorState.value = AiAdvisorUiState.Loading
            aiAdvisorJob = viewModelScope.launch {
                isPnlStatsLoaded.first { it }
                if (_aiAdvisorState.value is AiAdvisorUiState.Loading && _aiAdvisorPeriod.value == period) {
                    _aiAdvisorState.value = AiAdvisorUiState.Idle
                }
            }
            return
        }

        val cached = _savedAiAnalyses.value[period]
        if (!forceRefresh && cached != null) {
            val throttle = AiBusinessAdvisorService.checkCacheThrottle(
                generatedAtMillis = cached.generatedAtMillis,
                adviceText = cached.adviceText
            )
            if (throttle.hasFreshCache) {
                _aiAdvisorPeriod.value = period
                _aiAdvisorState.value = AiAdvisorUiState.Idle
                return
            }
        }

        _advisorCooldownUntilMs.value = 0L
        val hasSavedAdvice = cached != null
        aiAdvisorJob?.cancel()
        _aiAdvisorPeriod.value = period
        _aiAdvisorState.value = AiAdvisorUiState.Loading
        aiAdvisorJob = viewModelScope.launch {
            aiAdvisorService.streamAdvice(
                snapshot = snapshot,
                period = period,
                isBn = isBn,
                hasSavedAdvice = hasSavedAdvice,
                report = report
            ).collect { state ->
                when (state) {
                    is AiAdvisorUiState.Success -> {
                        val isInvalidEmptySnapshot = snapshot.totalRevenue <= 0.0 &&
                            snapshot.completedSalesCount == 0 &&
                            (hasSalesDataForPeriod(period) || !isPnlStatsReady())
                        if (isInvalidEmptySnapshot) {
                            _aiAdvisorState.value = AiAdvisorUiState.Idle
                            return@collect
                        }
                        _aiAdvisorState.value = state
                        _advisorCooldownUntilMs.value = 0L
                        val saved = SavedAiAnalysis(
                            adviceText = state.adviceText,
                            generatedAtMillis = state.generatedAtMillis,
                            snapshotRevenue = snapshot.totalRevenue,
                            snapshotProfit = snapshot.netProfit,
                            snapshotMargin = snapshot.netMarginPct,
                            snapshotBillCount = snapshot.completedSalesCount,
                            hasSnapshot = true
                        )
                        StorePreferences.saveAiAnalysis(
                            context = getApplication(),
                            periodKey = period.key,
                            adviceText = state.adviceText,
                            generatedAtMillis = state.generatedAtMillis,
                            snapshotRevenue = snapshot.totalRevenue,
                            snapshotProfit = snapshot.netProfit,
                            snapshotMargin = snapshot.netMarginPct,
                            snapshotBillCount = snapshot.completedSalesCount
                        )
                        _savedAiAnalyses.value = _savedAiAnalyses.value + (period to saved)
                        _lastSavedAiAnalysis.value = saved
                    }
                    is AiAdvisorUiState.Error -> {
                        _advisorCooldownUntilMs.value = 0L
                        _aiAdvisorState.value = state
                    }
                    else -> {
                        _aiAdvisorState.value = state
                    }
                }
            }
        }
    }

    fun sendAdvisorChatMessage(
        question: String,
        snapshot: PnlSnapshot,
        report: com.example.data.ai.AdvisorIntelligenceReport,
        period: PnlTimeRange,
        isBn: Boolean
    ) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return

        advisorChatJob?.cancel()
        val now = System.currentTimeMillis()
        val priorHistory = _advisorChatMessages.value.filter { !it.isStreaming }
        val userMsg = com.example.data.ai.AdvisorChatMessage(
            id = "u_$now",
            isUser = true,
            text = trimmed,
            timestampMillis = now
        )
        val replyId = "a_${now + 1}"
        val pendingReply = com.example.data.ai.AdvisorChatMessage(
            id = replyId,
            isUser = false,
            text = "",
            isStreaming = true,
            timestampMillis = now + 1
        )
        _advisorChatMessages.value = priorHistory + userMsg + pendingReply
        _isAdvisorChatBusy.value = true

        // Privacy: send ONLY aggregate Khata customer count to Gemini (never names, phones, or addresses).
        val khataDueCount = customers.value.count { !it.isDeleted && it.balance > 0.0 }

        fun updateReply(
            text: String,
            streaming: Boolean,
            offlineFallback: Boolean,
            fallbackNote: String? = null,
            technicalDetails: String? = null
        ) {
            _advisorChatMessages.value = _advisorChatMessages.value.map { msg ->
                if (msg.id == replyId) {
                    msg.copy(
                        text = text,
                        isStreaming = streaming,
                        isOfflineFallback = offlineFallback,
                        fallbackNote = fallbackNote,
                        technicalDetails = technicalDetails
                    )
                } else msg
            }
        }

        advisorChatJob = viewModelScope.launch {
            try {
                aiAdvisorService.streamChatReply(
                    question = trimmed,
                    history = priorHistory,
                    snapshot = snapshot,
                    report = report,
                    khataDueCustomerCount = khataDueCount,
                    period = period,
                    isBn = isBn
                ).collect { state ->
                    when (state) {
                        is AiAdvisorUiState.Loading -> {
                            // Keep streaming placeholder active
                        }
                        is AiAdvisorUiState.Streaming -> {
                            updateReply(
                                text = state.partialText,
                                streaming = true,
                                offlineFallback = false
                            )
                        }
                        is AiAdvisorUiState.Success -> {
                            updateReply(
                                text = state.adviceText,
                                streaming = false,
                                offlineFallback = false
                            )
                            _isAdvisorChatBusy.value = false
                        }
                        is AiAdvisorUiState.Error -> {
                            _advisorCooldownUntilMs.value = 0L
                            val offlineAnswer = com.example.data.ai.AdvisorIntelligenceEngine.answerQuestionOffline(
                                question = trimmed,
                                snapshot = snapshot,
                                report = report,
                                products = products.value,
                                customers = customers.value,
                                isBn = isBn
                            )
                            val note = state.message.ifBlank {
                                AiBusinessAdvisorService.restingSummaryMessage(isBn)
                            }
                            updateReply(
                                text = offlineAnswer,
                                streaming = false,
                                offlineFallback = true,
                                fallbackNote = note,
                                technicalDetails = state.technicalDetails.takeIf { it.isNotBlank() }
                            )
                            _isAdvisorChatBusy.value = false
                        }
                        is AiAdvisorUiState.Idle -> {
                            _isAdvisorChatBusy.value = false
                        }
                    }
                }
            } finally {
                _isAdvisorChatBusy.value = false
            }
        }
    }

    fun clearAdvisorChat() {
        advisorChatJob?.cancel()
        _advisorChatMessages.value = emptyList()
        _isAdvisorChatBusy.value = false
    }

    fun resetAiAdvisorState() {
        aiAdvisorJob?.cancel()
        advisorChatJob?.cancel()
        _advisorCooldownUntilMs.value = 0L
        _aiAdvisorState.value = AiAdvisorUiState.Idle
        _aiAdvisorPeriod.value = null
        _advisorChatMessages.value = emptyList()
        _isAdvisorChatBusy.value = false
    }

    fun saveProduct(product: Product, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.saveProduct(product)
            onResult(res)
        }
    }

    fun setLowStockDismissed(
        productIds: List<String>,
        dismissed: Boolean,
        onResult: (Result<com.example.data.repository.LowStockDismissSyncResult>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.setLowStockDismissed(productIds, dismissed)
            onResult(res)
        }
    }

    suspend fun resolveProductFullImageFile(product: Product): java.io.File? {
        return repository.resolveProductFullImageFile(product)
    }

    fun seedSampleProducts() {
        viewModelScope.launch { repository.seedSampleProducts(force = true) }
    }

    fun deleteProduct(id: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.deleteProduct(id)
            if (res.isSuccess) {
                posCartItems.removeAll { it.product.id == id }
            }
            onResult(res)
        }
    }

    fun addProductCategory(rawName: String, onResult: (Result<String>) -> Unit = {}) {
        if (_isUpdatingCategories.value) return
        _isUpdatingCategories.value = true
        viewModelScope.launch {
            try {
                val res = repository.addProductCategory(rawName)
                res.onSuccess { added ->
                    logStaffActivity("Added product category '$added'", category = "OPERATIONS")
                }
                onResult(res)
            } finally {
                _isUpdatingCategories.value = false
            }
        }
    }

    fun renameProductCategory(
        oldName: String,
        newName: String,
        onResult: (Result<CategoryRenameResult>) -> Unit = {}
    ) {
        if (_isUpdatingCategories.value) return
        _isUpdatingCategories.value = true
        viewModelScope.launch {
            try {
                val res = repository.renameProductCategory(oldName, newName)
                res.onSuccess { outcome ->
                    if (posSelectedCategory.value.equals(outcome.oldName, ignoreCase = true)) {
                        posSelectedCategory.value = outcome.newName
                    }
                    logStaffActivity(
                        "Renamed category '${outcome.oldName}' to '${outcome.newName}' (${outcome.updatedProductsCount} products updated)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isUpdatingCategories.value = false
            }
        }
    }

    fun deleteProductCategory(
        targetName: String,
        replacementName: String?,
        onResult: (Result<CategoryDeleteResult>) -> Unit = {}
    ) {
        if (_isUpdatingCategories.value) return
        _isUpdatingCategories.value = true
        viewModelScope.launch {
            try {
                val res = repository.deleteProductCategory(targetName, replacementName)
                res.onSuccess { outcome ->
                    if (posSelectedCategory.value.equals(outcome.deletedName, ignoreCase = true)) {
                        posSelectedCategory.value = "All Items"
                    }
                    val reassignNote = if (outcome.reassignedProductsCount > 0 && !outcome.replacementName.isNullOrBlank()) {
                        " (${outcome.reassignedProductsCount} moved to '${outcome.replacementName}')"
                    } else ""
                    logStaffActivity(
                        "Deleted category '${outcome.deletedName}'$reassignNote",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isUpdatingCategories.value = false
            }
        }
    }

    fun restoreDefaultCategories(onResult: (Result<List<String>>) -> Unit = {}) {
        if (_isUpdatingCategories.value) return
        _isUpdatingCategories.value = true
        viewModelScope.launch {
            try {
                val res = repository.restoreDefaultCategories()
                res.onSuccess {
                    logStaffActivity("Restored default product categories", category = "OPERATIONS")
                }
                onResult(res)
            } finally {
                _isUpdatingCategories.value = false
            }
        }
    }

    fun saveCustomer(customer: Customer, onResult: (Result<Customer>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.saveCustomer(customer)
            onResult(res)
        }
    }

    fun createCustomerWithOpeningDue(
        customer: Customer,
        openingDue: Double = 0.0,
        openingDueNote: String = "",
        proofPhotoUri: String = "",
        onResult: (Result<Customer>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.createCustomerWithOpeningDue(
                customer = customer,
                openingDue = openingDue,
                openingDueNote = openingDueNote,
                proofPhotoUri = proofPhotoUri
            )
            onResult(res)
        }
    }

    fun ensureCustomerShareLink(
        customerId: String,
        regenerate: Boolean = false,
        onResult: (Result<Customer>) -> Unit
    ) {
        viewModelScope.launch {
            val res = repository.ensureCustomerShareLink(customerId, regenerate)
            onResult(res)
        }
    }

    fun syncCustomerPublicKhata(customerId: String) {
        viewModelScope.launch {
            repository.reconcileCustomerPublicKhata(customerId)
        }
    }

    fun deleteCustomer(id: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.deleteCustomer(id)
            onResult(res)
        }
    }

    fun recordCustomerPayment(
        customerId: String,
        amount: Double,
        paymentMode: String,
        note: String,
        proofPhotoUri: String = "",
        onComplete: () -> Unit = {},
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (amount <= 0.0) {
            onResult(Result.failure(IllegalArgumentException("Amount must be greater than 0")))
            return
        }
        viewModelScope.launch {
            val res = repository.recordCustomerPayment(customerId, amount, paymentMode, note, proofPhotoUri)
            if (res.isSuccess) onComplete()
            onResult(res)
        }
    }

    fun addLedgerEntry(
        entry: LedgerEntry,
        onComplete: () -> Unit = {},
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (entry.amount <= 0.0) {
            onResult(Result.failure(IllegalArgumentException("Amount must be greater than 0")))
            return
        }
        viewModelScope.launch {
            val res = repository.addLedgerEntry(entry)
            if (res.isSuccess) onComplete()
            onResult(res)
        }
    }

    fun updateLedgerEntry(entry: LedgerEntry, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.updateLedgerEntry(entry)
            onResult(res)
        }
    }

    fun deleteLedgerEntry(entryId: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.deleteLedgerEntry(entryId)
            onResult(res)
        }
    }

    fun updateLedgerEntrySmsStatus(
        entryId: String,
        status: String,
        sentAt: Long = System.currentTimeMillis()
    ) {
        viewModelScope.launch {
            repository.updateLedgerEntrySmsStatus(entryId, status, sentAt)
        }
    }

    fun setCustomerDontSendSms(
        customerId: String,
        dontSendSms: Boolean
    ) {
        viewModelScope.launch {
            repository.setCustomerDontSendSms(customerId, dontSendSms)
        }
    }

    fun getLastCreatedLedgerEntryId(customerId: String): String? =
        repository.getLastCreatedLedgerEntryId(customerId)

    fun approvePaymentClaim(
        claim: PaymentClaim,
        confirmedBy: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.approvePaymentClaim(claim, confirmedBy)
            onResult(res)
        }
    }

    fun rejectPaymentClaim(
        claim: PaymentClaim,
        reason: String,
        rejectedBy: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.rejectPaymentClaim(claim, reason, rejectedBy)
            onResult(res)
        }
    }

    fun saveBatch(batch: ProductBatch) {
        viewModelScope.launch { repository.saveBatch(batch) }
    }

    fun deleteBatch(id: String) {
        viewModelScope.launch { repository.deleteBatch(id) }
    }

    fun recordStockOut(
        plan: StockOutPlan,
        targetBatchId: String? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.recordStockOut(plan, targetBatchId = targetBatchId)
            onResult(result)
        }
    }

    fun reconcileStuckBatches(onResult: (Result<Int>) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.reconcileStuckBatches()
            onResult(result)
        }
    }

    fun updateQuickExpiry(
        productId: String,
        batchId: String?,
        newExpiryDate: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.updateQuickExpiry(
                productId = productId,
                batchId = batchId,
                newExpiryDate = newExpiryDate
            )
            onResult(result)
        }
    }

    fun clearSoldOutExpiryDates(
        productIds: List<String>? = null,
        onResult: (Result<Int>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.clearSoldOutExpiryDates(productIds)
            onResult(result)
        }
    }

    fun applyClearancePrice(
        productId: String,
        batchId: String?,
        newSellingPrice: Double,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.applyClearancePrice(
                productId = productId,
                batchId = batchId,
                newSellingPrice = newSellingPrice
            )
            onResult(result)
        }
    }

    fun undoStockOut(expense: Expense, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.undoStockOutFromExpense(expense)
            onResult(result)
        }
    }

    fun recordExpense(expense: Expense, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.recordExpense(expense)
            onComplete()
        }
    }

    fun deleteExpense(id: String) {
        viewModelScope.launch { repository.deleteExpense(id) }
    }

    fun saveSupplier(supplier: Supplier, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveSupplier(supplier)
            onComplete()
        }
    }

    fun deleteSupplier(id: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteSupplier(id)
            onComplete()
        }
    }

    fun recordSupplierPayment(
        supplierId: String,
        amount: Double,
        paidVia: String,
        note: String,
        cashSourcePlan: SupplierCashPaymentPlan? = null,
        includeOwnerAddedCash: Boolean = false,
        proofPhotoUri: String = "",
        onComplete: () -> Unit = {}
    ) {
        if (amount <= 0.0) return
        viewModelScope.launch {
            repository.recordSupplierPayment(
                supplierId = supplierId,
                amount = amount,
                paidVia = paidVia,
                note = note,
                cashSourcePlan = cashSourcePlan,
                includeOwnerAddedCash = includeOwnerAddedCash,
                createdByName = _activeStaffName.value,
                proofPhotoUri = proofPhotoUri
            )
            onComplete()
        }
    }

    fun openSupplierPurchaseBillDraft(
        initialSupplier: Supplier?,
        defaultSuppliers: List<Supplier>
    ) {
        val current = _purchaseBillDraft.value
        if (current.isActive && !current.isEditMode) {
            if (initialSupplier != null && !current.hasUnsavedChanges() && current.selectedSupplierId != initialSupplier.id) {
                _purchaseBillDraft.value = current.copy(
                    selectedSupplierId = initialSupplier.id,
                    selectedSupplierFallback = initialSupplier
                )
            }
            return
        }
        val resolvedSup = initialSupplier ?: defaultSuppliers.firstOrNull()
        _purchaseBillDraft.value = SupplierPurchaseBillDraftState(
            isActive = true,
            billId = java.util.UUID.randomUUID().toString(),
            selectedSupplierId = resolvedSup?.id,
            selectedSupplierFallback = resolvedSup,
            billDateMillis = System.currentTimeMillis()
        )
    }

    fun openPurchaseBillEditDraft(
        purchase: Purchase,
        items: List<PurchaseItem>
    ) {
        val closings = cashRegisterClosings.value
        val activeShiftId = GallaRegisterCalculator.resolveActiveShiftId(closings)
        val latestClosedAt = closings.maxOfOrNull { it.closedAt } ?: 0L
        val isLegacyInCurrentShift = latestClosedAt <= 0L || purchase.datetime >= latestClosedAt
        _purchaseBillDraft.value = PurchaseBillHelper.buildEditDraftState(
            purchase = purchase,
            items = items,
            products = products.value,
            suppliers = suppliers.value,
            batches = allBatches.value,
            cashLedgerEntries = cashLedgerEntries.value,
            activeShiftId = activeShiftId,
            isLegacyBillInCurrentShift = isLegacyInCurrentShift
        )
    }

    fun updateSupplierPurchaseBillDraft(
        transform: (SupplierPurchaseBillDraftState) -> SupplierPurchaseBillDraftState
    ) {
        _purchaseBillDraft.value = transform(_purchaseBillDraft.value)
    }

    fun applyCreatedProductToPurchaseBill(createdProduct: Product) {
        _purchaseBillDraft.value = PurchaseBillHelper.applyCreatedProductToDraft(
            draft = _purchaseBillDraft.value,
            createdProduct = createdProduct
        )
    }

    fun clearSupplierPurchaseBillDraft() {
        _purchaseBillDraft.value = SupplierPurchaseBillDraftState(
            billId = java.util.UUID.randomUUID().toString()
        )
    }

    fun recordPurchase(
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, com.example.util.ProductPriceUpdate> = emptyMap(),
        cashSourcePlan: SupplierCashPaymentPlan? = null,
        includeOwnerAddedCash: Boolean = false,
        onError: (String) -> Unit = {},
        onComplete: () -> Unit = {}
    ) {
        // Atomic check before launching coroutine so rapid double-taps can never enter twice
        if (!purchaseSaveGuard.tryAcquire()) {
            android.util.Log.w(
                "PurchaseBillSave",
                "Ignoring duplicate Save tap while purchase save is in progress (id=${purchase.id})"
            )
            return
        }
        val tapStartNs = System.nanoTime()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val outcome = repository.recordPurchase(
                    purchase = purchase,
                    items = items,
                    priceUpdates = priceUpdates,
                    cashSourcePlan = cashSourcePlan,
                    includeOwnerAddedCash = includeOwnerAddedCash,
                    createdByName = _activeStaffName.value
                )
                val uiRoundTripMs = (System.nanoTime() - tapStartNs) / 1_000_000L
                android.util.Log.i(
                    "PurchaseBillSave",
                    "ViewModel save complete id=${outcome.purchase.id} alreadySaved=${outcome.alreadySaved} " +
                        "roomTxMs=${outcome.roomTxMs}ms totalRepoMs=${outcome.totalMs}ms uiRoundTripMs=${uiRoundTripMs}ms"
                )
                withContext(Dispatchers.Main) {
                    purchaseSaveGuard.release()
                    onComplete()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    purchaseSaveGuard.release()
                    throw e
                }
                android.util.Log.e("PurchaseBillSave", "Purchase bill save failed id=${purchase.id}", e)
                val errMsg = e.message?.takeIf { it.isNotBlank() } ?: "Failed to save purchase bill"
                withContext(Dispatchers.Main) {
                    purchaseSaveGuard.release()
                    onError(errMsg)
                }
            }
        }
    }

    fun updatePurchase(
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, com.example.util.ProductPriceUpdate> = emptyMap(),
        cashSourcePlan: SupplierCashPaymentPlan? = null,
        includeOwnerAddedCash: Boolean = false,
        onError: (String) -> Unit = {},
        onComplete: () -> Unit = {}
    ) {
        if (!purchaseSaveGuard.tryAcquire()) {
            android.util.Log.w(
                "PurchaseBillUpdate",
                "Ignoring duplicate Update tap while purchase update is in progress (id=${purchase.id})"
            )
            return
        }
        val tapStartNs = System.nanoTime()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val outcome = repository.updatePurchase(
                    purchase = purchase,
                    items = items,
                    priceUpdates = priceUpdates,
                    cashSourcePlan = cashSourcePlan,
                    includeOwnerAddedCash = includeOwnerAddedCash,
                    createdByName = _activeStaffName.value
                )
                val uiRoundTripMs = (System.nanoTime() - tapStartNs) / 1_000_000L
                android.util.Log.i(
                    "PurchaseBillUpdate",
                    "ViewModel update complete id=${outcome.purchase.id} " +
                        "roomTxMs=${outcome.roomTxMs}ms totalRepoMs=${outcome.totalMs}ms uiRoundTripMs=${uiRoundTripMs}ms"
                )
                withContext(Dispatchers.Main) {
                    purchaseSaveGuard.release()
                    onComplete()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    purchaseSaveGuard.release()
                    throw e
                }
                android.util.Log.e("PurchaseBillUpdate", "Purchase bill update failed id=${purchase.id}", e)
                val errMsg = e.message?.takeIf { it.isNotBlank() } ?: "Failed to update purchase bill"
                withContext(Dispatchers.Main) {
                    purchaseSaveGuard.release()
                    onError(errMsg)
                }
            }
        }
    }

    fun deletePurchase(purchaseId: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deletePurchase(purchaseId)
            onComplete()
        }
    }

    fun getItemsForPurchase(purchaseId: String): Flow<List<PurchaseItem>> {
        return repository.getItemsForPurchase(purchaseId)
    }

    suspend fun getItemsForPurchaseSync(purchaseId: String): List<PurchaseItem> {
        return repository.getItemsForPurchaseSync(purchaseId)
    }

    fun saveEmployee(employee: Employee, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveEmployee(employee)
            if (_activeStaffId.value == employee.id) {
                if (!employee.isActive) {
                    switchActiveStaffProfile(StaffAccessEngine.OWNER_PROFILE_ID, "Store Owner", "Full Access")
                } else {
                    _activeStaffName.value = employee.name
                    _activeStaffRole.value = employee.role
                    StorePreferences.setActiveStaffProfile(getApplication(), employee.id, employee.name, employee.role)
                }
            }
            onComplete()
        }
    }

    fun deleteEmployee(id: String) {
        viewModelScope.launch {
            repository.deleteEmployee(id)
            if (_activeStaffId.value == id) {
                switchActiveStaffProfile(StaffAccessEngine.OWNER_PROFILE_ID, "Store Owner", "Full Access")
            }
        }
    }

    fun recordAttendance(entry: EmployeeAttendance, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.recordAttendance(entry)
            onComplete()
        }
    }

    fun recordSalaryDue(due: EmployeeSalaryDue, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.recordSalaryDue(due)
            onComplete()
        }
    }

    fun recordSalaryPayment(payment: EmployeeSalaryPayment, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.recordSalaryPayment(payment)
            onComplete()
        }
    }

    fun recordEmployeeAdvance(advance: EmployeeAdvance, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.recordEmployeeAdvance(advance)
            onComplete()
        }
    }

    fun disburseStaffSalary(
        employee: Employee,
        monthYear: String,
        grossEarnedForMonth: Double,
        alreadyPaidBefore: Double,
        payoutAmount: Double,
        deductPendingAdvances: Boolean,
        pendingAdvancesAmount: Double,
        paymentMode: String = "CASH",
        note: String = "",
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.disburseSalaryWithExpense(
                employee = employee,
                monthYear = monthYear,
                grossEarnedForMonth = grossEarnedForMonth,
                alreadyPaidBefore = alreadyPaidBefore,
                payoutAmount = payoutAmount,
                deductPendingAdvances = deductPendingAdvances,
                pendingAdvancesAmount = pendingAdvancesAmount,
                paymentMode = paymentMode,
                note = note
            )
            val advNote = if (deductPendingAdvances && pendingAdvancesAmount > 0.0) {
                " (deducted ₹${pendingAdvancesAmount.toInt()} advance)"
            } else ""
            logStaffActivity(
                "Paid ₹${payoutAmount.toInt()} salary to ${employee.name} for $monthYear$advNote — logged in Expenses",
                category = "PAYROLL"
            )
            onComplete()
        }
    }

    fun issueStaffAdvance(
        employee: Employee,
        amount: Double,
        note: String = "",
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.issueAdvanceWithExpense(employee, amount, note)
            logStaffActivity(
                "Issued ₹${amount.toInt()} advance to ${employee.name} — logged in Expenses",
                category = "PAYROLL"
            )
            onComplete()
        }
    }

    fun restoreBackup(data: RestoredBackupData, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.restoreBackup(data)
            onComplete()
        }
    }

    fun pushStoreSettingsToCloud(
        storeName: String,
        proprietor: String,
        phone: String,
        address: String,
        upiId: String,
        onlineOrderingEnabled: Boolean,
        homeDeliveryEnabled: Boolean
    ) {
        viewModelScope.launch {
            repository.pushStoreSettingsToCloud(
                storeName = storeName,
                proprietor = proprietor,
                phone = phone,
                address = address,
                upiId = upiId,
                onlineOrderingEnabled = onlineOrderingEnabled,
                homeDeliveryEnabled = homeDeliveryEnabled
            )
        }
    }

    fun pushDeliveryChargeSettingsToCloud(
        deliveryChargeEnabled: Boolean,
        deliveryChargePaise: Long,
        freeDeliveryAbovePaise: Long,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.pushDeliveryChargeSettingsToCloud(
                deliveryChargeEnabled = deliveryChargeEnabled,
                deliveryChargePaise = deliveryChargePaise,
                freeDeliveryAbovePaise = freeDeliveryAbovePaise
            )
            onResult(res)
        }
    }

    fun onPosPaymentModeChanged(newMode: String, currentNetPayable: Double? = null) {
        posSelectedPaymentMode.value = newMode
        if (newMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true)) {
            posCashReceivedInput.value = "0"
        } else if (newMode.equals(PosCreditSaleLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)) {
            posCashReceivedInput.value = null
            if (posSplitCashInput.value.isBlank() && posSplitUpiInput.value.isBlank() && currentNetPayable != null) {
                posSplitCashInput.value = "0"
                posSplitUpiInput.value = SplitPaymentLogic.formatSplitInputValue(currentNetPayable)
            }
        } else {
            if (posCashReceivedInput.value == "0") {
                posCashReceivedInput.value = null
            }
        }
        posPendingCreditLimitWarning.value = null
        posHighlightCustomerError.value =
            PosCreditSaleLogic.isCreditMissingCustomer(newMode, posSelectedCustomer.value)
    }

    fun onPosRoundOffModeChanged(newMode: RoundOffMode) {
        posRoundOffMode.value = newMode
        posIsRoundOffEnabled.value = newMode != RoundOffMode.OFF
    }

    fun resetPosRoundOffToDefault() {
        val defaultMode = StorePreferences.getDefaultPosRoundOffMode(getApplication())
        onPosRoundOffModeChanged(defaultMode)
    }

    fun onPosCustomerSelected(customer: Customer?) {
        val previousId = posSelectedCustomer.value?.id
        posSelectedCustomer.value = customer
        if (customer == null || customer.id != previousId) {
            clearPosLoyaltyRedemption()
        }
        posPendingCreditLimitWarning.value = null
        posHighlightCustomerError.value =
            PosCreditSaleLogic.isCreditMissingCustomer(posSelectedPaymentMode.value, customer)
    }

    fun applyPosCoupon(code: String, eligibleBillAmount: Double): CouponValidationResult {
        val res = LoyaltyCouponCalculator.validateAndComputeCouponDiscount(
            rawCode = code,
            coupons = rewardCoupons.value,
            eligibleBillAmount = eligibleBillAmount
        )
        if (res.isValid && res.coupon != null) {
            posAppliedCouponCode.value = res.coupon.code.trim().uppercase()
            posAppliedCouponDiscount.value = res.discountAmount
        }
        return res
    }

    fun clearPosCoupon() {
        posAppliedCouponCode.value = ""
        posAppliedCouponDiscount.value = 0.0
    }

    fun applyPosLoyaltyRedemption(
        requestedPoints: Double?,
        payableAfterOtherDiscounts: Double
    ): LoyaltyRedemptionPreview {
        val customer = posSelectedCustomer.value?.let { sel ->
            customers.value.find { it.id == sel.id } ?: sel
        }
        val preview = LoyaltyCouponCalculator.calculateMaxRedeemablePoints(
            customerAvailablePoints = customer?.loyaltyPoints ?: 0.0,
            payableAfterOtherDiscounts = payableAfterOtherDiscounts,
            config = _loyaltyConfig.value,
            requestedPoints = requestedPoints
        )
        posRedeemedLoyaltyPoints.value = preview.pointsToRedeem
        posLoyaltyDiscountAmount.value = preview.discountAmount
        return preview
    }

    fun clearPosLoyaltyRedemption() {
        posRedeemedLoyaltyPoints.value = 0.0
        posLoyaltyDiscountAmount.value = 0.0
    }

    fun onPosHeldBillRestored(
        restoredMode: String,
        restoredCustomer: Customer?,
        heldSale: Sale? = null
    ) {
        resetPosCheckoutId()
        ensurePosCheckoutId()
        posSelectedPaymentMode.value = restoredMode
        posSelectedCustomer.value = restoredCustomer
        val restoredSplit = heldSale?.let { SplitPaymentLogic.parseSplitAmounts(it.notes) }
        if (restoredMode.equals(PosCreditSaleLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)) {
            posCashReceivedInput.value = null
            if (restoredSplit != null) {
                posSplitCashInput.value = SplitPaymentLogic.formatSplitInputValue(restoredSplit.cashAmount)
                posSplitUpiInput.value = SplitPaymentLogic.formatSplitInputValue(restoredSplit.upiAmount)
            } else {
                val target = heldSale?.finalAmount ?: 0.0
                posSplitCashInput.value = "0"
                posSplitUpiInput.value = SplitPaymentLogic.formatSplitInputValue(target)
            }
        } else {
            posSplitCashInput.value = ""
            posSplitUpiInput.value = ""
            posCashReceivedInput.value = if (restoredMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true)) "0" else null
        }
        if (heldSale != null && heldSale.roundOffPaise != 0L) {
            val beforeRound = (heldSale.totalAmount - heldSale.discount).coerceAtLeast(0.0)
            onPosRoundOffModeChanged(RoundOffCalculator.inferModeFromPaise(beforeRound, heldSale.roundOffPaise))
        } else {
            onPosRoundOffModeChanged(RoundOffMode.OFF)
        }
        posPendingCreditLimitWarning.value = null
        posHighlightCustomerError.value =
            PosCreditSaleLogic.isCreditMissingCustomer(restoredMode, restoredCustomer)
    }

    fun dismissPosCreditLimitWarning() {
        posPendingCreditLimitWarning.value = null
    }

    /**
     * ViewModel-level Pay handler enforcing Credit (Udhar) validation, received/due calculation,
     * split payment encoding, customer credit-limit checks, double-tap protection, and atomic persistence.
     */
    fun submitPosSale(
        rawSubtotal: Double,
        calculatedDiscount: Double,
        finalTotal: Double,
        staffId: String,
        staffName: String,
        isBn: Boolean,
        discountType: String = "",
        discountValue: Double = 0.0,
        roundOffPaise: Long = 0L,
        allowCreditLimitOverride: Boolean = false,
        loyaltyPointsRedeemed: Double = posRedeemedLoyaltyPoints.value,
        loyaltyDiscountAmount: Double = posLoyaltyDiscountAmount.value,
        appliedCouponCode: String = posAppliedCouponCode.value,
        couponDiscountAmount: Double = posAppliedCouponDiscount.value,
        onEmptyCart: () -> Unit = {},
        onRequireCustomer: (String) -> Unit = {},
        onSuccess: (Sale, List<SaleItem>, Boolean) -> Unit = { _, _, _ -> },
        onFailure: (String) -> Unit = {}
    ) {
        if (posCartItems.isEmpty()) {
            onEmptyCart()
            return
        }
        if (posIsCompletingSale.value) return

        val selected = posSelectedCustomer.value
        val latestCustomer = if (selected != null) {
            val baseCustomer = customers.value.find { it.id == selected.id } ?: selected
            val liveBalance = com.example.utils.LedgerCalculator.calculateCustomerBalance(
                baseCustomer.id,
                ledgerEntries.value
            )
            baseCustomer.copy(balance = liveBalance)
        } else null

        val activeMode = posSelectedPaymentMode.value
        val isSplitMode = activeMode.equals(PosCreditSaleLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)
        val splitCashArg = if (isSplitMode) posSplitCashInput.value else null
        val splitUpiArg = if (isSplitMode) posSplitUpiInput.value else null

        val effectiveReceived = PosCreditSaleLogic.resolveEffectiveReceivedAmount(
            paymentMode = activeMode,
            rawReceivedInput = posCashReceivedInput.value,
            netPayable = finalTotal,
            splitCashInput = splitCashArg,
            splitUpiInput = splitUpiArg
        )
        val excess = (effectiveReceived - finalTotal).coerceAtLeast(0.0)

        val validation = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = posCartItems.isNotEmpty(),
            paymentMode = activeMode,
            selectedCustomer = latestCustomer,
            rawReceivedInput = posCashReceivedInput.value,
            netPayable = finalTotal,
            allowCreditLimitOverride = allowCreditLimitOverride,
            splitCashInput = splitCashArg,
            splitUpiInput = splitUpiArg
        )

        when (validation) {
            is PosCreditSaleLogic.PayValidationResult.EmptyCart -> {
                onEmptyCart()
                return
            }
            is PosCreditSaleLogic.PayValidationResult.MissingCustomerForCredit -> {
                posHighlightCustomerError.value = true
                onRequireCustomer(validation.localizedMessage(isBn))
                return
            }
            is PosCreditSaleLogic.PayValidationResult.CreditLimitExceeded -> {
                posPendingCreditLimitWarning.value = validation
                return
            }
            is PosCreditSaleLogic.PayValidationResult.Valid -> {
                posPendingCreditLimitWarning.value = null
                posIsCompletingSale.value = true

                val resolved = validation.resolvedPayment
                val customer = latestCustomer
                val saleId = ensurePosCheckoutId()
                val timestamp = System.currentTimeMillis()
                val cartSnapshot = posCartItems.toList()
                val roundedDiscount = BillDiscountCalculator.round2(calculatedDiscount.coerceAtLeast(0.0))
                val storedDiscountType = if (roundedDiscount > 0.0) discountType else ""
                val storedDiscountValue = if (roundedDiscount > 0.0) {
                    BillDiscountCalculator.round2(discountValue.coerceAtLeast(0.0))
                } else 0.0

                val normalizedSaleItems = cartSnapshot.map { cItem ->
                    SaleCostCalculator.normalizeSaleItem(
                        SaleItem(
                            id = UUID.randomUUID().toString(),
                            saleId = saleId,
                            productId = cItem.product.id,
                            productNameEn = cItem.product.nameEn,
                            productNameBn = cItem.product.nameBn,
                            unitType = cItem.unitType,
                            quantity = cItem.quantity,
                            unitPrice = cItem.unitPrice,
                            costPrice = cItem.costPrice,
                            subtotal = BillDiscountCalculator.round2(cItem.subtotal),
                            totalCost = cItem.costPrice * cItem.quantity,
                            mrp = cItem.mrp,
                            variantBarcode = cItem.variantBarcode
                        ),
                        cItem.product
                    )
                }
                val saleItemList = BillDiscountCalculator.applyProportionalDiscountToSaleItems(
                    items = normalizedSaleItems,
                    billDiscountAmount = roundedDiscount
                )

                val resolvedDueDate = posDueDate.value.trim().ifBlank {
                    (timestamp + 7L * 24 * 60 * 60 * 1000).toString()
                }

                val extraToDeposit = if (posDepositExtraToKhata.value && customer != null && excess > 0.005) {
                    BillDiscountCalculator.round2(excess)
                } else 0.0
                val persistedReceivedAmount = when {
                    extraToDeposit > 0.005 -> BillDiscountCalculator.round2(finalTotal + extraToDeposit)
                    effectiveReceived > finalTotal + 0.005 && resolved.dueAmount <= 0.005 -> BillDiscountCalculator.round2(effectiveReceived)
                    else -> resolved.receivedAmount
                }

                val saleNotes = if (resolved.effectivePaymentMode.equals(PosCreditSaleLogic.PAYMENT_MODE_SPLIT, ignoreCase = true)) {
                    val split = SplitPaymentLogic.resolveSplitSettlement(
                        cashInput = posSplitCashInput.value,
                        upiInput = posSplitUpiInput.value,
                        netPayable = finalTotal
                    )
                    SplitPaymentLogic.encodeSplitNotes(
                        existingNotes = "",
                        cashApplied = split.cashAppliedToSale,
                        upiApplied = split.upiAppliedToSale
                    )
                } else {
                    ""
                }

                val deviceId = StorePreferences.getOrCreateDeviceId(getApplication())
                val deviceName = StorePreferences.getDeviceDisplayName()

                val safeCouponCode = appliedCouponCode.trim().uppercase()
                val safeCouponDiscount = if (safeCouponCode.isNotBlank()) {
                    BillDiscountCalculator.round2(couponDiscountAmount.coerceAtLeast(0.0))
                } else 0.0
                val safeRedeemedPoints = if (customer != null) {
                    loyaltyPointsRedeemed.coerceIn(0.0, customer.loyaltyPoints.coerceAtLeast(0.0))
                } else 0.0
                val safeLoyaltyDiscount = if (customer != null && safeRedeemedPoints > 0.001) {
                    BillDiscountCalculator.round2(loyaltyDiscountAmount.coerceAtLeast(0.0))
                } else 0.0
                val predictedEarnedPoints = if (customer != null) {
                    LoyaltyCouponCalculator.calculatePointsEarned(
                        netPayable = finalTotal,
                        dueAmount = resolved.dueAmount,
                        config = _loyaltyConfig.value
                    )
                } else 0.0

                val finalSale = Sale(
                    id = saleId,
                    datetime = timestamp,
                    totalAmount = rawSubtotal,
                    discount = roundedDiscount,
                    discountType = storedDiscountType,
                    discountValue = storedDiscountValue,
                    finalAmount = finalTotal,
                    paymentMode = resolved.effectivePaymentMode,
                    customerId = customer?.id ?: "",
                    customerName = customer?.name ?: "Walk-in Customer",
                    isHeld = false,
                    notes = saleNotes,
                    receivedAmount = persistedReceivedAmount,
                    dueAmount = resolved.dueAmount,
                    previousBalance = customer?.balance ?: 0.0,
                    khataDeposit = extraToDeposit,
                    staffId = staffId,
                    staffName = staffName,
                    dueDate = resolvedDueDate,
                    roundOffPaise = roundOffPaise,
                    createdByDeviceId = deviceId,
                    createdByDeviceName = deviceName,
                    duplicateDismissed = false,
                    loyaltyPointsEarned = predictedEarnedPoints,
                    loyaltyPointsRedeemed = safeRedeemedPoints,
                    loyaltyDiscountAmount = safeLoyaltyDiscount,
                    appliedCouponCode = safeCouponCode,
                    couponDiscountAmount = safeCouponDiscount
                )

                viewModelScope.launch {
                    val result = repository.recordSale(
                        sale = finalSale,
                        items = saleItemList,
                        selectedCustomerFallback = customer,
                        depositExtraToKhata = posDepositExtraToKhata.value,
                        excessAmount = extraToDeposit
                    )
                    if (result.isSuccess) {
                        posCurrentCheckoutId.value = null
                        posCartItems.clear()
                        posCashReceivedInput.value = null
                        posSplitCashInput.value = ""
                        posSplitUpiInput.value = ""
                        posDiscountInput.value = "0"
                        posIsPercentDiscount.value = false
                        clearPosCoupon()
                        clearPosLoyaltyRedemption()
                        resetPosRoundOffToDefault()
                        posDepositExtraToKhata.value = true
                        posDueDate.value = ""
                        posSelectedCustomer.value = null
                        posSelectedPaymentMode.value = PosCreditSaleLogic.PAYMENT_MODE_CASH
                        posHighlightCustomerError.value = false
                        posSelectedTab.intValue = 0
                        posIsCompletingSale.value = false
                        onSuccess(finalSale, saleItemList, resolved.autoSwitchedFromCreditToCash)
                    } else {
                        posIsCompletingSale.value = false
                        val errMsg = result.exceptionOrNull()?.message
                            ?: if (isBn) "বিল সংরক্ষণ করা যায়নি" else "Failed to save sale"
                        onFailure(errMsg)
                    }
                }
            }
        }
    }

    fun recordSale(
        sale: Sale,
        items: List<SaleItem>,
        onFailure: (String) -> Unit = {},
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.recordSale(sale, items)
            if (res.isSuccess) {
                onComplete()
            } else {
                onFailure(res.exceptionOrNull()?.message ?: "Failed to save sale")
            }
        }
    }

    private val _heldBillResumeInFlightId = MutableStateFlow<String?>(null)
    val heldBillResumeInFlightId: StateFlow<String?> = _heldBillResumeInFlightId.asStateFlow()

    fun holdSale(sale: Sale, items: List<SaleItem>, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.holdSale(sale, items)
            onComplete()
        }
    }

    fun resumeHeldBill(
        sale: Sale,
        fallbackItems: List<SaleItem>,
        isBn: Boolean,
        onClaimed: (Sale, List<SaleItem>) -> Unit,
        onAlreadyResumed: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (_heldBillResumeInFlightId.value != null) return
        _heldBillResumeInFlightId.value = sale.id
        viewModelScope.launch {
            try {
                when (val res = repository.resumeHeldBill(sale, fallbackItems)) {
                    is HeldBillResumeResult.Claimed -> {
                        onClaimed(res.sale, res.items)
                    }
                    is HeldBillResumeResult.AlreadyResumed -> {
                        val msg = if (isBn) {
                            "এই হোল্ড বিলটি অন্য ডিভাইস থেকে ইতিমধ্যেই রিজিউম করা হয়েছে"
                        } else {
                            "Already resumed on another device"
                        }
                        onAlreadyResumed(msg)
                    }
                    is HeldBillResumeResult.AlreadyInProgress -> Unit
                    is HeldBillResumeResult.Failed -> {
                        onError(
                            res.message.ifBlank {
                                if (isBn) "বিল রিজিউম করা যায়নি" else "Failed to resume held bill"
                            }
                        )
                    }
                }
            } finally {
                _heldBillResumeInFlightId.value = null
            }
        }
    }

    fun deleteHeldSale(saleId: String) {
        viewModelScope.launch {
            repository.deleteHeldSale(saleId)
        }
    }

    fun deleteSale(saleId: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteSale(saleId)
            onComplete()
        }
    }

    fun dismissDuplicateWarning(saleId: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.dismissDuplicateWarning(saleId)
            onComplete()
        }
    }

    private val _isLoadingOlderSales = MutableStateFlow(false)
    val isLoadingOlderSales: StateFlow<Boolean> = _isLoadingOlderSales.asStateFlow()

    fun loadOlderSalesHistory(onResult: (Result<Int>) -> Unit = {}) {
        if (_isLoadingOlderSales.value) return
        viewModelScope.launch {
            _isLoadingOlderSales.value = true
            try {
                val earliestCompleted = repository.database.saleDao().getAllSalesSync()
                    .filter { !it.isHeld && !it.paymentMode.equals("HOLD", ignoreCase = true) && !it.isDeleted }
                    .minOfOrNull { it.datetime }
                val anchored = repository.getAnchoredRecentWindowStartMs()
                val cutoffMs = if (earliestCompleted != null && earliestCompleted > 0L) {
                    minOf(earliestCompleted, anchored)
                } else {
                    anchored
                }
                val res = repository.loadOlderSalesHistoryBefore(cutoffMs)
                onResult(res)
            } finally {
                _isLoadingOlderSales.value = false
            }
        }
    }

    fun recordSaleReturn(saleReturn: SaleReturn, returnItems: List<ReturnItem>, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val resolvedReturn = saleReturn.copy(
                voucherNumber = saleReturn.voucherNumber.ifBlank { saleReturn.id },
                staffId = saleReturn.staffId.ifBlank { _activeStaffId.value },
                staffName = saleReturn.staffName.ifBlank { _activeStaffName.value }
            )
            val linkedItems = returnItems.map { item ->
                item.copy(returnId = resolvedReturn.id)
            }
            repository.recordSaleReturn(resolvedReturn, linkedItems)
            val actionSummary = if (resolvedReturn.type.equals("REPLACE", ignoreCase = true)) {
                val deltaText = when {
                    resolvedReturn.totalRefundAmount > 0.005 -> "refunded ₹${"%.2f".format(resolvedReturn.totalRefundAmount)}"
                    resolvedReturn.totalRefundAmount < -0.005 -> "collected ₹${"%.2f".format(kotlin.math.abs(resolvedReturn.totalRefundAmount))}"
                    else -> "even exchange"
                }
                "Processed Exchange ${resolvedReturn.voucherNumber} ($deltaText • ${resolvedReturn.paymentMode})"
            } else {
                "Processed Return ${resolvedReturn.voucherNumber} (₹${"%.2f".format(resolvedReturn.totalRefundAmount)} • ${resolvedReturn.paymentMode})"
            }
            logStaffActivity(actionSummary, "OPERATIONS")
            onComplete()
        }
    }

    fun deleteSaleReturn(returnId: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteSaleReturn(returnId)
            logStaffActivity("Undid / deleted return voucher #$returnId", "OPERATIONS")
            onComplete()
        }
    }

    suspend fun getItemsForSaleSync(saleId: String): List<SaleItem> {
        return repository.getItemsForSaleSync(saleId)
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            repository.triggerManualSync()
        }
    }

    fun resumeFromQuotaPauseAndSync() {
        viewModelScope.launch {
            repository.resumeFromQuotaPauseAndSync()
        }
    }

    fun retrySyncAfterQuotaPause() {
        viewModelScope.launch {
            repository.triggerManualSync(
                ignoreQuotaPause = true,
                restartReason = com.example.util.ListenerRestartReason.QUOTA_ERROR_RETRY
            )
        }
    }

    private val _isDirectionalCloudSyncRunning = MutableStateFlow(false)
    val isDirectionalCloudSyncRunning: StateFlow<Boolean> = _isDirectionalCloudSyncRunning.asStateFlow()

    fun verifyCloudServerCounts(force: Boolean = false, bypassQuotaPause: Boolean = false) {
        if (!force && cloudDiagnosticsJob?.isActive == true) return
        cloudDiagnosticsJob?.cancel()
        cloudDiagnosticsJob = viewModelScope.launch {
            _cloudDiagnosticsState.value = com.example.util.CloudDiagnosticsUiState.Checking
            try {
                val diag = repository.verifyCloudServerCounts(bypassQuotaPause = bypassQuotaPause)
                _cloudDiagnosticsState.value = com.example.util.CloudDiagnosticsUiState.Loaded(diag)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val rawMsg = com.example.util.FirestoreSyncErrorHelper.extractCompleteRawMessage(e)
                _cloudDiagnosticsState.value = com.example.util.CloudDiagnosticsUiState.Error(
                    message = rawMsg,
                    projectId = repository.getConnectedProjectId()
                )
            }
        }
    }

    fun forceUploadLocalDataToCloud(
        onResult: (Result<String>) -> Unit = {}
    ) {
        if (_isDirectionalCloudSyncRunning.value) return
        viewModelScope.launch {
            _isDirectionalCloudSyncRunning.value = true
            try {
                val res = repository.forceUploadLocalDataToCloud()
                res.onSuccess { msg ->
                    logStaffActivity("Force uploaded local data to cloud: $msg", category = "OPERATIONS")
                }
                onResult(res)
                verifyCloudServerCounts(force = true)
            } finally {
                _isDirectionalCloudSyncRunning.value = false
            }
        }
    }

    private val _isExportingFullLocalDb = MutableStateFlow(false)
    val isExportingFullLocalDb: StateFlow<Boolean> = _isExportingFullLocalDb.asStateFlow()

    fun exportFullLocalDatabaseToUri(
        uri: android.net.Uri,
        storeName: String = "",
        onResult: (Result<com.example.util.FullLocalExportSummary>) -> Unit = {}
    ) {
        if (_isExportingFullLocalDb.value) return
        viewModelScope.launch {
            _isExportingFullLocalDb.value = true
            try {
                val res = repository.exportFullLocalDatabaseToUri(uri = uri, storeName = storeName)
                res.onSuccess { summary ->
                    logStaffActivity(
                        "Exported full local database (${summary.totalRecords} records across ${summary.tableCount} tables)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isExportingFullLocalDb.value = false
            }
        }
    }

    fun testDefaultDbWriteAndRead(
        onResult: (Result<com.example.data.firestore.DefaultDbPreflightResult>) -> Unit = {}
    ) {
        if (_isDirectionalCloudSyncRunning.value) return
        viewModelScope.launch {
            _isDirectionalCloudSyncRunning.value = true
            try {
                val res = repository.testDefaultDbWriteAndRead()
                res.onSuccess { probe ->
                    logStaffActivity(
                        "Preflight write+read probe passed on ${probe.databaseId}",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isDirectionalCloudSyncRunning.value = false
            }
        }
    }

    fun startOrResumeDefaultDbMigrationUpload(
        onResult: (Result<String>) -> Unit = {}
    ) {
        if (_isDirectionalCloudSyncRunning.value) return
        viewModelScope.launch {
            _isDirectionalCloudSyncRunning.value = true
            try {
                val res = repository.startOrResumeDefaultDbMigrationUpload()
                res.onSuccess { msg ->
                    logStaffActivity("Default DB migration upload: $msg", category = "OPERATIONS")
                    verifyCloudServerCounts(force = true)
                }
                onResult(res)
            } finally {
                _isDirectionalCloudSyncRunning.value = false
            }
        }
    }

    fun checkTabletMigrationStatus(
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.checkTabletMigrationStatusFromCloud()
            res.onSuccess { unlocked ->
                if (unlocked) {
                    logStaffActivity("Phone unlocked after tablet completion flag confirmed", category = "OPERATIONS")
                    verifyCloudServerCounts(force = true)
                }
            }
            onResult(res)
        }
    }

    fun unlockPhoneAfterTabletMigration(
        onResult: (Result<String>) -> Unit = {}
    ) {
        if (_isDirectionalCloudSyncRunning.value) return
        viewModelScope.launch {
            _isDirectionalCloudSyncRunning.value = true
            try {
                val res = repository.unlockPhoneAfterTabletMigration()
                res.onSuccess { msg ->
                    logStaffActivity("Phone manually unlocked after tablet migration: $msg", category = "OPERATIONS")
                    verifyCloudServerCounts(force = true)
                }
                onResult(res)
            } finally {
                _isDirectionalCloudSyncRunning.value = false
            }
        }
    }

    fun checkMissingBillsAgainstCloud(
        daysBack: Int = 2,
        onResult: (Result<com.example.data.sync.MissingSalesReconciler.MissingBillsReport>) -> Unit = {}
    ) {
        if (_isCheckingMissingBills.value) return
        viewModelScope.launch {
            _isCheckingMissingBills.value = true
            try {
                val res = repository.checkMissingLocalBillsAgainstCloud(daysBack = daysBack)
                onResult(res)
            } finally {
                _isCheckingMissingBills.value = false
            }
        }
    }

    fun uploadVerifiedMissingBills(
        saleIds: List<String>,
        onResult: (Result<String>) -> Unit = {}
    ) {
        if (_isDirectionalCloudSyncRunning.value) return
        viewModelScope.launch {
            _isDirectionalCloudSyncRunning.value = true
            try {
                val res = repository.uploadVerifiedMissingBills(saleIds)
                res.onSuccess { msg ->
                    logStaffActivity("Missing bills upload: $msg", category = "OPERATIONS")
                    verifyCloudServerCounts(force = true)
                }
                onResult(res)
            } finally {
                _isDirectionalCloudSyncRunning.value = false
            }
        }
    }

    fun refreshKhataSyncReport() {
        viewModelScope.launch {
            repository.refreshKhataSyncReport()
        }
    }

    fun checkKhataSyncAgainstCloud(
        onResult: (Result<com.example.data.sync.KhataSyncReconciler.KhataSyncReport>) -> Unit = {}
    ) {
        if (_isCheckingKhataSync.value) return
        viewModelScope.launch {
            _isCheckingKhataSync.value = true
            try {
                val res = repository.checkKhataSyncAgainstCloud()
                onResult(res)
            } finally {
                _isCheckingKhataSync.value = false
            }
        }
    }

    fun uploadVerifiedKhataEntries(
        entryIds: List<String>,
        onResult: (Result<String>) -> Unit = {}
    ) {
        if (_isDirectionalCloudSyncRunning.value) return
        viewModelScope.launch {
            _isDirectionalCloudSyncRunning.value = true
            try {
                val res = repository.uploadVerifiedKhataEntries(entryIds)
                res.onSuccess { msg ->
                    logStaffActivity("Khata & Supplier upload: $msg", category = "OPERATIONS")
                    verifyCloudServerCounts(force = true)
                }
                onResult(res)
            } finally {
                _isDirectionalCloudSyncRunning.value = false
            }
        }
    }

    fun pullAllDataFromCloud(
        onResult: (Result<StoreRepository.CloudPullSummary>) -> Unit = {}
    ) {
        if (_isDirectionalCloudSyncRunning.value) return
        viewModelScope.launch {
            _isDirectionalCloudSyncRunning.value = true
            try {
                val res = repository.pullAllDataFromCloud()
                res.onSuccess { summary ->
                    logStaffActivity(
                        "Pulled cloud data (${summary.products} products, ${summary.batches} batches, ${summary.customers} customers, ${summary.suppliers} suppliers, ${summary.sales} POS bills, ${summary.ledgers} ledgers)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
                verifyCloudServerCounts(force = true)
            } finally {
                _isDirectionalCloudSyncRunning.value = false
            }
        }
    }

    val khataItemsBackfillProgress: StateFlow<com.example.util.KhataItemsBackfillProgress> =
        repository.khataItemsBackfillProgress

    suspend fun backfillPublicKhataHistory(): Result<com.example.data.firestore.BackfillResult> {
        return repository.backfillPublicKhataHistory()
    }

    fun refreshKhataItemsBackfillProgress() {
        viewModelScope.launch {
            repository.refreshKhataItemsBackfillProgress()
        }
    }

    suspend fun runKhataItemsBackfillBatch(
        maxWritesPerRun: Int = 200
    ): Result<com.example.util.KhataItemsBackfillProgress> {
        return repository.runKhataItemsBackfillBatch(maxWritesPerRun)
    }

    fun publishOnlineCatalog(
        onResult: (Result<com.example.util.PublishCatalogResult>) -> Unit = {}
    ) {
        if (_isPublishingCatalog.value) return
        _isPublishingCatalog.value = true
        _publishCatalogProgress.value = 0 to products.value.size
        viewModelScope.launch {
            try {
                val res = repository.publishOnlineCatalog { done, total ->
                    _publishCatalogProgress.value = done to total
                }
                if (res.isSuccess) {
                    val summary = res.getOrThrow()
                    _lastCatalogPublishedTimestamp.value = summary.publishedAtMs
                    _lastCatalogPublishResult.value = summary
                }
                onResult(res)
            } finally {
                _isPublishingCatalog.value = false
            }
        }
    }

    fun makeAllProductsVisibleOnline(
        onResult: (Result<com.example.util.PublishCatalogResult>) -> Unit = {}
    ) {
        if (_isPublishingCatalog.value) return
        _isPublishingCatalog.value = true
        _publishCatalogProgress.value = 0 to products.value.size
        viewModelScope.launch {
            try {
                val res = repository.makeAllProductsVisibleOnline { done, total ->
                    _publishCatalogProgress.value = done to total
                }
                if (res.isSuccess) {
                    val summary = res.getOrThrow()
                    _lastCatalogPublishedTimestamp.value = summary.publishedAtMs
                    _lastCatalogPublishResult.value = summary
                }
                onResult(res)
            } finally {
                _isPublishingCatalog.value = false
            }
        }
    }

    suspend fun uploadCloudBackupSnapshot(
        backupId: String,
        storeName: String,
        accountEmail: String,
        folderName: String,
        payloadJson: String
    ): Result<Unit> {
        return repository.uploadCloudBackupSnapshot(
            backupId = backupId,
            storeName = storeName,
            accountEmail = accountEmail,
            folderName = folderName,
            payloadJson = payloadJson
        )
    }

    suspend fun fetchCloudBackupSnapshots(): Result<List<com.example.data.firestore.CloudBackupSnapshotInfo>> {
        return repository.fetchCloudBackupSnapshots()
    }

    fun refreshOrders(onResult: (Result<Int>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.refreshOrders()
            onResult(res.map { it.size })
        }
    }

    fun updateOrderStatus(
        order: OnlineOrder,
        newStatus: String,
        reason: String = "",
        paymentStatus: String? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.updateOrderStatus(order, newStatus, reason, paymentStatus)
            onResult(res)
        }
    }

    fun saveEditedOnlineOrder(
        updatedOrder: OnlineOrder,
        onResult: (Result<OnlineOrder>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.saveEditedOnlineOrder(updatedOrder)
            onResult(res)
        }
    }

    fun completeOnlineOrder(
        request: com.example.util.OnlineOrderCompletionRequest,
        onResult: (Result<com.example.data.repository.OnlineOrderCompletionResult>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.completeOnlineOrderAsSale(request)
            onResult(res)
        }
    }

    fun completeOnlineOrder(
        order: OnlineOrder,
        paymentMode: String,
        selectedCustomer: Customer?,
        staffName: String = "",
        discountType: com.example.util.BillDiscountType = com.example.util.BillDiscountType.AMOUNT,
        discountValue: Double = 0.0,
        onResult: (Result<com.example.data.repository.OnlineOrderCompletionResult>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.completeOnlineOrderAsSale(
                order = order,
                paymentMode = paymentMode,
                selectedCustomer = selectedCustomer,
                staffName = staffName,
                discountType = discountType,
                discountValue = discountValue
            )
            onResult(res)
        }
    }

    fun ensureOrRotatePublicBillLink(
        sale: Sale,
        items: List<SaleItem>,
        storeName: String,
        orderId: String? = null,
        forceRegenerate: Boolean = false,
        onResult: (Result<Pair<String, String>>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.ensureOrRotatePublicBillLink(
                sale = sale,
                items = items,
                storeName = storeName,
                orderId = orderId,
                forceRegenerate = forceRegenerate
            )
            onResult(res)
        }
    }

    fun revokePublicBillLink(
        saleId: String,
        token: String,
        orderId: String? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.revokePublicBillLink(
                saleId = saleId,
                token = token,
                orderId = orderId
            )
            onResult(res)
        }
    }

    fun markPublicBillLinkShared(
        saleId: String,
        orderId: String? = null,
        onResult: (Result<Long>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.markPublicBillLinkShared(
                saleId = saleId,
                orderId = orderId
            )
            onResult(res)
        }
    }

    /**
     * Strictly Room-only query for the Owner/Admin Daily Discount Report.
     * Performs ZERO Firestore reads, writes, or listeners.
     */
    fun loadRoomSalesForDiscountReport(
        dayStartMs: Long,
        dayEndMs: Long,
        baselineStartMs: Long,
        onResult: (Triple<List<Sale>, List<Sale>, Map<String, List<SaleItem>>>) -> Unit
    ) {
        viewModelScope.launch {
            val data = repository.loadRoomSalesForDiscountReport(
                dayStartMs = dayStartMs,
                dayEndMs = dayEndMs,
                baselineStartMs = baselineStartMs
            )
            onResult(data)
        }
    }

    fun saveCustomPaymentModes(
        modes: List<com.example.data.model.PaymentModeOption>,
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.saveCustomPaymentModes(modes)
            onResult(res)
        }
    }

    fun approveKhataRequest(
        request: KhataRequest,
        customer: Customer,
        reviewedBy: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.approveKhataRequest(request, customer, reviewedBy)
            onResult(res)
        }
    }

    fun createCustomerAndApproveKhataRequest(
        request: KhataRequest,
        customerName: String,
        customerPhone: String,
        creditLimit: Double,
        reviewedBy: String,
        onResult: (Result<Customer>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.createCustomerAndApproveKhataRequest(
                request = request,
                customerName = customerName,
                customerPhone = customerPhone,
                creditLimit = creditLimit,
                reviewedBy = reviewedBy
            )
            onResult(res)
        }
    }

    fun rejectKhataRequest(
        uid: String,
        reviewedBy: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.rejectKhataRequest(uid, reviewedBy)
            onResult(res)
        }
    }

    fun revokeCustomerKhataAccess(
        link: CustomerAccountLink,
        reviewedBy: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.revokeCustomerKhataAccess(link, reviewedBy)
            onResult(res)
        }
    }

    fun resetKhataRequest(
        uid: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.resetKhataRequest(uid)
            onResult(res)
        }
    }

    fun wipeAllBusinessData(
        isBn: Boolean,
        onResult: (Result<com.example.data.repository.StoreRepository.WipeStoreDataResult>) -> Unit
    ) {
        if (_isWipingStoreData.value) return
        _isWipingStoreData.value = true
        _wipeProgressMessage.value = if (isBn) {
            "ক্লাউড সিঙ্ক বিরতি দেওয়া হচ্ছে এবং ডেটা মুছে ফেলা হচ্ছে..."
        } else {
            "Pausing cloud sync & preparing reset..."
        }
        viewModelScope.launch {
            try {
                val res = repository.wipeAllBusinessData { stage, deletedCount ->
                    _wipeProgressMessage.value = when (stage) {
                        "local_database" -> if (isBn) {
                            "ফোনের লোকাল ডেটাবেস পরিষ্কার করা হচ্ছে..."
                        } else {
                            "Clearing local phone database..."
                        }
                        else -> if (isBn) {
                            "ফায়ারবেস ক্লাউড থেকে মুছে ফেলা হচ্ছে (${deletedCount}টি রেকর্ড)..."
                        } else {
                            "Deleting cloud records ($stage • $deletedCount removed)..."
                        }
                    }
                }
                if (res.isSuccess) {
                    clearTransientUiSession()
                    val summary = res.getOrThrow()
                    logStaffActivity(
                        "Wiped all store business data (${summary.cloudDeletedDocs} cloud records cleared)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isWipingStoreData.value = false
                _wipeProgressMessage.value = ""
            }
        }
    }

    fun wipeLocalDeviceDataOnly(
        isBn: Boolean,
        onResult: (Result<com.example.data.repository.StoreRepository.WipeStoreDataResult>) -> Unit
    ) {
        if (_isWipingStoreData.value) return
        _isWipingStoreData.value = true
        _wipeProgressMessage.value = if (isBn) {
            "শুধু এই ফোনের লোকাল ডেটা পরিষ্কার করা হচ্ছে..."
        } else {
            "Clearing local phone data only..."
        }
        viewModelScope.launch {
            try {
                val res = repository.wipeLocalDeviceDataOnly(restartCloudListeners = false)
                if (res.isSuccess) {
                    clearTransientUiSession()
                    logStaffActivity(
                        "Cleared local phone store data (cloud untouched)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isWipingStoreData.value = false
                _wipeProgressMessage.value = ""
            }
        }
    }

    fun clearPhoneCacheAndPullFromCloud(
        onResult: (Result<Int>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.clearPhoneCacheAndPullFromCloud()
            if (res.isSuccess) {
                clearTransientUiSession()
                logStaffActivity(
                    "Cleared phone cache & pulled ${res.getOrDefault(0)} cloud products",
                    category = "OPERATIONS"
                )
            }
            onResult(res)
        }
    }

    fun clearTransientUiSession() {
        posCartItems.clear()
        posSelectedTab.intValue = 0
        posSearchQuery.value = ""
        posSelectedCategory.value = "All Items"
        posCatalogScrollBookmark = com.example.util.PosCatalogScrollBookmark()
        posIsGlobalWholesaleMode.value = false
        posSelectedCustomer.value = null
        posSelectedPaymentMode.value = PosCreditSaleLogic.PAYMENT_MODE_CASH
        posCashReceivedInput.value = null
        posSplitCashInput.value = ""
        posSplitUpiInput.value = ""
        posDiscountInput.value = "0"
        posIsPercentDiscount.value = false
        clearPosCoupon()
        clearPosLoyaltyRedemption()
        resetPosRoundOffToDefault()
        posDepositExtraToKhata.value = true
        posDueDate.value = ""
        posIsCompletingSale.value = false
        posCurrentCheckoutId.value = null
        posHighlightCustomerError.value = false
        posPendingCreditLimitWarning.value = null
        clearSupplierPurchaseBillDraft()
        _lastCatalogPublishResult.value = null
        _lastCatalogPublishedTimestamp.value = 0L
        _savedAiAnalyses.value = emptyMap()
        resetAiAdvisorState()
    }

    suspend fun buildFullBackupJson(storeName: String): String {
        val bundle = repository.buildFullStoreExportBundle(storeName)
        return BackupExporter.buildFullBackupV2Json(storeName = storeName, bundle = bundle)
    }

    fun updateLegacyConfig(config: LegacyFirebaseConfig) {
        _legacyConfig.value = config
        _legacySignedInAccount.value = LegacyFirebaseReader.getCurrentSignedInAccount(getApplication(), config)
    }

    fun loadLegacyGoogleServicesJson(
        rawJson: String,
        onResult: (Result<LegacyFirebaseConfig>) -> Unit = {}
    ) {
        if (FirestoreServiceAccountReader.isServiceAccountJson(rawJson)) {
            val saRes = FirestoreServiceAccountReader.parseServiceAccountJson(rawJson)
            saRes.onSuccess { creds ->
                legacyServiceAccountCreds = creds
                _legacyServiceAccount.value = creds.toSummary()
                val updated = _legacyConfig.value.copy(projectId = creds.projectId)
                _legacyConfig.value = updated
                if (_migrationState.value is StoreMigrationUiState.Error) {
                    _migrationState.value = StoreMigrationUiState.Idle
                }
                onResult(Result.success(updated))
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
            return
        }

        val parsed = LegacyFirebaseReader.parseGoogleServicesJson(
            rawJson = rawJson,
            databaseIdOverride = _legacyConfig.value.databaseId
        )
        parsed.onSuccess { cfg ->
            _legacyConfig.value = cfg
            _legacySignedInAccount.value = LegacyFirebaseReader.getCurrentSignedInAccount(getApplication(), cfg)
            if (_migrationState.value is StoreMigrationUiState.Error) {
                _migrationState.value = StoreMigrationUiState.Idle
            }
        }
        onResult(parsed)
    }

    fun loadLegacyServiceAccountJson(
        rawJson: String,
        onResult: (Result<ServiceAccountSummary>) -> Unit = {}
    ) {
        val parsed = FirestoreServiceAccountReader.parseServiceAccountJson(rawJson)
        if (parsed.isFailure) {
            // If user picked google-services.json here by mistake, still auto-fill project config & explain clearly
            val gsAttempt = LegacyFirebaseReader.parseGoogleServicesJson(
                rawJson = rawJson,
                databaseIdOverride = _legacyConfig.value.databaseId
            )
            if (gsAttempt.isSuccess) {
                val cfg = gsAttempt.getOrThrow()
                _legacyConfig.value = cfg
                _legacySignedInAccount.value = LegacyFirebaseReader.getCurrentSignedInAccount(getApplication(), cfg)
                onResult(
                    Result.failure(
                        IllegalArgumentException(
                            "Loaded '${cfg.projectId}' into Project Config, but that file is google-services.json—not a Service Account key. Download a Service Account private key JSON from Firebase Console → Project Settings → Service Accounts."
                        )
                    )
                )
                return
            }
            onResult(Result.failure(parsed.exceptionOrNull()!!))
            return
        }

        val creds = parsed.getOrThrow()
        legacyServiceAccountCreds = creds
        val summary = creds.toSummary()
        _legacyServiceAccount.value = summary
        _legacyConfig.value = _legacyConfig.value.copy(projectId = creds.projectId)
        if (_migrationState.value is StoreMigrationUiState.Error) {
            _migrationState.value = StoreMigrationUiState.Idle
        }
        onResult(Result.success(summary))
    }

    fun clearLegacyServiceAccount() {
        legacyServiceAccountCreds = null
        _legacyServiceAccount.value = null
    }

    fun signInToLegacyFirebase(
        context: Context,
        onResult: (Result<LegacyAuthAccount>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = LegacyFirebaseReader.signInWithGoogle(context, _legacyConfig.value)
            res.onSuccess { account ->
                _legacySignedInAccount.value = account
                if (_migrationState.value is StoreMigrationUiState.Error) {
                    _migrationState.value = StoreMigrationUiState.Idle
                }
            }
            onResult(res)
        }
    }

    fun fetchLegacyFirebasePreview(
        context: Context,
        scopeSelection: TransferScopeSelection = TransferScopeSelection()
    ) {
        migrationFetchJob?.cancel()
        migrationFetchJob = viewModelScope.launch {
            _migrationState.value = StoreMigrationUiState.ConnectingAndReading("connecting", 0)
            val serviceCreds = legacyServiceAccountCreds
            val res = if (serviceCreds != null) {
                FirestoreServiceAccountReader.fetchStoreBundle(
                    creds = serviceCreds,
                    databaseIdOverride = _legacyConfig.value.databaseId,
                    scope = scopeSelection,
                    onProgress = { stage, count ->
                        _migrationState.value = StoreMigrationUiState.ConnectingAndReading(stage, count)
                    }
                )
            } else {
                LegacyFirebaseReader.fetchStoreBundle(
                    context = context,
                    config = _legacyConfig.value,
                    scope = scopeSelection,
                    onProgress = { stage, count ->
                        _migrationState.value = StoreMigrationUiState.ConnectingAndReading(stage, count)
                    }
                )
            }
            _migrationState.value = res.fold(
                onSuccess = { bundle ->
                    if (bundle.totalRecordsCount == 0 && bundle.productCategories.isEmpty()) {
                        StoreMigrationUiState.Error(
                            message = "Connected to '${_legacyConfig.value.projectId}', but no store records were found. Verify Database ID or switch to Backup JSON.",
                            showJsonFallbackHint = true
                        )
                    } else {
                        StoreMigrationUiState.PreviewReady(bundle = bundle, isFirebaseSource = true)
                    }
                },
                onFailure = { err ->
                    val errMsg = err.message ?: "Failed to read data from previous Firebase project."
                    StoreMigrationUiState.Error(
                        message = errMsg,
                        showJsonFallbackHint = true,
                        isQuotaExhausted = QuotaResetCalculator.isQuotaOrServerExhaustedError(errMsg)
                    )
                }
            )
        }
    }

    fun loadBackupJsonForTransfer(jsonOrCsvText: String) {
        val res = CsvTransferImporter.parseAuto(jsonOrCsvText)
        _migrationState.value = res.fold(
            onSuccess = { bundle ->
                if (bundle.totalRecordsCount == 0 && bundle.productCategories.isEmpty()) {
                    StoreMigrationUiState.Error(
                        message = "The selected file or pasted text contains 0 records.",
                        showJsonFallbackHint = false
                    )
                } else {
                    StoreMigrationUiState.PreviewReady(bundle = bundle, isFirebaseSource = false)
                }
            },
            onFailure = { err ->
                StoreMigrationUiState.Error(
                    message = err.message ?: "Invalid Amar Dukan JSON or CSV/TSV data.",
                    showJsonFallbackHint = false
                )
            }
        )
    }

    private var activeTransferCloudCancelHandle: TransferCloudCancelHandle? = null

    fun finishTransferLocallyAndSyncLater() {
        activeTransferCloudCancelHandle?.requestFinishLocally()
    }

    fun executeStoreDataTransfer(
        scopeSelection: TransferScopeSelection,
        policy: MergeConflictPolicy
    ) {
        val currentPreview = _migrationState.value as? StoreMigrationUiState.PreviewReady ?: return
        if (migrationMergeJob?.isActive == true) return
        val cancelHandle = TransferCloudCancelHandle()
        activeTransferCloudCancelHandle = cancelHandle
        migrationMergeJob = viewModelScope.launch {
            try {
                _migrationState.value = StoreMigrationUiState.MergingAndSyncing("snapshot", 1, 5)
                val res = repository.mergeAndSyncTransferredData(
                    bundle = currentPreview.bundle,
                    scopeSelection = scopeSelection,
                    policy = policy,
                    cancelHandle = cancelHandle,
                    onProgress = { progress ->
                        _migrationState.value = StoreMigrationUiState.MergingAndSyncing(
                            stageLabel = progress.stage,
                            step = progress.completedSteps,
                            totalSteps = progress.totalSteps,
                            processedCount = progress.processedCount,
                            totalCount = progress.totalCount,
                            currentBatch = progress.currentBatch,
                            totalBatches = progress.totalBatches,
                            canFinishLocally = progress.canFinishLocally
                        )
                    }
                )
                _migrationState.value = res.fold(
                    onSuccess = { summary ->
                        val syncNote = if (summary.cloudSyncSucceeded) {
                            "${summary.cloudDocsUploaded} cloud docs synced"
                        } else {
                            "${summary.cloudDocsUploaded}/${summary.cloudDocsTotal} cloud docs synced, remaining queued"
                        }
                        logStaffActivity(
                            "Transferred data from ${summary.sourceLabel}: +${summary.totalAdded} added, ${summary.totalUpdated} updated ($syncNote)",
                            category = "OPERATIONS"
                        )
                        StoreMigrationUiState.Completed(summary)
                    },
                    onFailure = { err ->
                        StoreMigrationUiState.Error(
                            message = err.message ?: "Failed to merge and sync store data.",
                            showJsonFallbackHint = false
                        )
                    }
                )
            } finally {
                if (activeTransferCloudCancelHandle === cancelHandle) {
                    activeTransferCloudCancelHandle = null
                }
            }
        }
    }

    fun clearMigrationPreviewToIdle() {
        migrationFetchJob?.cancel()
        if (migrationMergeJob?.isActive == true) return
        _migrationState.value = StoreMigrationUiState.Idle
    }

    fun resetMigrationWizard(context: Context) {
        migrationFetchJob?.cancel()
        if (migrationMergeJob?.isActive == true) return
        LegacyFirebaseReader.cleanup(context)
        legacyServiceAccountCreds = null
        _legacyServiceAccount.value = null
        _legacySignedInAccount.value = null
        _migrationState.value = StoreMigrationUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        legacyServiceAccountCreds = null
        _legacyServiceAccount.value = null
    }

    fun dismissProductRecovery(candidate: com.example.util.ProductRecoveryCandidate) {
        repository.dismissProductRecovery(candidate.productId, candidate.issueSignature)
    }

    fun dismissAllProductRecoveries(candidates: List<com.example.util.ProductRecoveryCandidate>) {
        if (candidates.isEmpty()) return
        val entries = candidates.associate { it.productId to it.issueSignature }
        repository.dismissAllProductRecoveries(entries)
    }

    fun undismissProductRecovery(productId: String) {
        repository.undismissProductRecovery(productId)
    }

    fun applyProductRecoveryCandidate(
        candidate: com.example.util.ProductRecoveryCandidate,
        restoreStockFromBatches: Boolean,
        onResult: (Result<Product>) -> Unit = {}
    ) {
        if (_isRepairingProducts.value) return
        val targetProduct = if (restoreStockFromBatches) {
            candidate.proposedProduct
        } else {
            candidate.safeFixProduct
        }
        viewModelScope.launch {
            _isRepairingProducts.value = true
            try {
                val res = repository.applyProductRecoveryFix(
                    updatedProduct = targetProduct,
                    clearStaleBatches = false
                )
                res.onSuccess { updated ->
                    _recentlyResolvedRecoverySignatures.value =
                        _recentlyResolvedRecoverySignatures.value + (candidate.productId to candidate.issueSignature)
                    val actionLabel = if (restoreStockFromBatches && candidate.hasZeroStockWithBatch) {
                        "Restored stock & details for ${candidate.displayName} (${updated.currentStock} ${updated.unitType})"
                    } else {
                        "Fixed product details for ${candidate.displayName}"
                    }
                    logStaffActivity(actionLabel, category = "INVENTORY")
                }
                onResult(res)
            } finally {
                _isRepairingProducts.value = false
            }
        }
    }

    fun keepZeroStockAndClearBatches(
        candidate: com.example.util.ProductRecoveryCandidate,
        applySafeMetadataToo: Boolean = true,
        onResult: (Result<Int>) -> Unit = {}
    ) {
        if (_isRepairingProducts.value) return
        viewModelScope.launch {
            _isRepairingProducts.value = true
            try {
                val res: Result<Int> = if (applySafeMetadataToo && candidate.hasSafeMetadataFix) {
                    val fixRes = repository.applyProductRecoveryFix(
                        updatedProduct = candidate.safeFixProduct,
                        clearStaleBatches = true
                    )
                    fixRes.map { candidate.activeBatchCount }
                } else {
                    repository.clearZeroStockStaleBatches(candidate.productId)
                }
                res.onSuccess { clearedCount ->
                    _recentlyResolvedRecoverySignatures.value =
                        _recentlyResolvedRecoverySignatures.value + (candidate.productId to candidate.issueSignature)
                    logStaffActivity(
                        "Kept 0 stock & cleared $clearedCount stale batch(es) for ${candidate.displayName}",
                        category = "INVENTORY"
                    )
                }
                onResult(res)
            } finally {
                _isRepairingProducts.value = false
            }
        }
    }

    fun repairSafeProductMetadata(
        candidates: List<com.example.util.ProductRecoveryCandidate>,
        onResult: (Result<com.example.util.ProductRecoveryReport>) -> Unit = {}
    ) {
        if (_isRepairingProducts.value) return
        viewModelScope.launch {
            _isRepairingProducts.value = true
            try {
                val targetIds = candidates.filter { it.hasSafeMetadataFix }.map { it.productId }.toSet()
                val res = repository.repairSafeProductMetadata(targetIds)
                res.onSuccess { report ->
                    if (report.repairedProductsCount > 0) {
                        val repairedMap = candidates
                            .filter { it.hasSafeMetadataFix && !it.hasZeroStockWithBatch }
                            .associate { it.productId to it.issueSignature }
                        if (repairedMap.isNotEmpty()) {
                            _recentlyResolvedRecoverySignatures.value =
                                _recentlyResolvedRecoverySignatures.value + repairedMap
                        }
                        logStaffActivity(
                            "Repaired ${report.repairedProductsCount} products safely (names: ${report.namesRecovered}, cost: ${report.costsRecovered}, price: ${report.pricesRecovered})",
                            category = "INVENTORY"
                        )
                    }
                }
                onResult(res)
            } finally {
                _isRepairingProducts.value = false
            }
        }
    }

    fun repairBlankAndZeroStockProducts(
        onResult: (Result<com.example.util.ProductRecoveryReport>) -> Unit = {}
    ) {
        if (_isRepairingProducts.value) return
        viewModelScope.launch {
            _isRepairingProducts.value = true
            try {
                val snapshotCandidates = productRecoveryInspection.value.activeCandidates
                val res = repository.repairBlankAndZeroStockProducts()
                res.onSuccess { report ->
                    if (report.repairedProductsCount > 0) {
                        val resolved = snapshotCandidates.associate { it.productId to it.issueSignature }
                        if (resolved.isNotEmpty()) {
                            _recentlyResolvedRecoverySignatures.value =
                                _recentlyResolvedRecoverySignatures.value + resolved
                        }
                        logStaffActivity(
                            "Repaired ${report.repairedProductsCount} restored products (names: ${report.namesRecovered}, stock: ${report.stockRecovered}, cost: ${report.costsRecovered}, price: ${report.pricesRecovered})",
                            category = "INVENTORY"
                        )
                    }
                }
                onResult(res)
            } finally {
                _isRepairingProducts.value = false
            }
        }
    }

    fun clearSyncError() {
        DataSyncManager.clearError()
    }

    fun saveCashRegisterClosing(
        closing: CashRegisterClosing,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        saveCashRegisterClosingWithTransfer(closing, onResult)
    }

    fun saveCashRegisterClosingWithTransfer(
        closing: CashRegisterClosing,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.saveCashRegisterClosingWithTransfer(closing)
                if (res.isSuccess) {
                    _lastGallaRetainedFloat.value = repository.getLatestRetainedFloatSync()
                    val reserveNote = if (closing.movedToReserveAmount > 0.0) {
                        ", Reserve ₹${"%.2f".format(closing.movedToReserveAmount)}"
                    } else ""
                    logStaffActivity(
                        "Saved Galla closing for ${closing.shiftDate} (Counted ₹${"%.2f".format(closing.countedCash)}$reserveNote, Variance ₹${"%.2f".format(closing.variance)})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun setPocketOpeningBalance(
        pocket: String,
        amount: Double,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.setPocketOpeningBalance(
                    pocket = pocket,
                    amount = amount,
                    byName = _activeStaffName.value
                )
                if (res.isSuccess) {
                    logStaffActivity(
                        "Set $pocket opening balance to ₹${"%.2f".format(amount)}",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun adjustPocketBalance(
        pocket: String,
        signedDelta: Double,
        note: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.adjustPocketBalance(
                    pocket = pocket,
                    signedDelta = signedDelta,
                    note = note,
                    byName = _activeStaffName.value
                )
                if (res.isSuccess) {
                    val sign = if (signedDelta >= 0) "+" else "-"
                    logStaffActivity(
                        "Adjusted $pocket balance ($sign₹${"%.2f".format(kotlin.math.abs(signedDelta))}): $note",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    suspend fun loadPocketLedgerHistory(pocket: String): List<CashLedgerEntry> =
        repository.loadPocketLedgerHistory(pocket)

    suspend fun previewRecalculateCashBalances(): Result<com.example.util.RecalculatedPocketBalancesPreview> =
        repository.previewRecalculateCashBalances()

    fun applyRecalculateCashBalances(
        preview: com.example.util.RecalculatedPocketBalancesPreview,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.applyRecalculateCashBalances(
                    preview = preview,
                    byName = _activeStaffName.value
                )
                if (res.isSuccess) {
                    logStaffActivity(
                        "Recalculated Reserve (₹${"%.2f".format(preview.beforeReserve)} -> ₹${"%.2f".format(preview.afterReserve)}) and Bank (₹${"%.2f".format(preview.beforeBank)} -> ₹${"%.2f".format(preview.afterBank)}) from cash ledger",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun deleteCashRegisterClosing(
        closing: CashRegisterClosing,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.deleteCashRegisterClosing(closing.id)
                if (res.isSuccess) {
                    _lastGallaRetainedFloat.value = repository.getLatestRetainedFloatSync()
                    logStaffActivity(
                        "Deleted Galla closing for ${closing.shiftDate} (Counted ₹${"%.2f".format(closing.countedCash)})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun addCashDrawerMovement(
        movement: CashDrawerMovement,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.addCashDrawerMovement(movement)
                if (res.isSuccess) {
                    logStaffActivity(
                        "Recorded ${movement.type} ₹${"%.2f".format(movement.amount)} (${movement.pocket})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun updateCashDrawerMovement(
        movement: CashDrawerMovement,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.updateCashDrawerMovement(movement)
                if (res.isSuccess) {
                    logStaffActivity(
                        "Updated ${movement.type} ₹${"%.2f".format(movement.amount)} (${movement.pocket})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun deleteCashDrawerMovement(
        movementId: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.deleteCashDrawerMovement(movementId)
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    suspend fun findMissingCustomerCreditsForGalla(): List<com.example.util.MissingGallaCreditCandidate> =
        repository.findMissingCustomerCreditsForGalla()

    suspend fun findOldSupplierRefundCandidates(): List<com.example.util.OldSupplierRefundCandidate> =
        repository.findOldSupplierRefundCandidates()

    suspend fun findBrokenSupplierRefundCandidates(): List<com.example.util.BrokenSupplierRefundCandidate> =
        repository.findBrokenSupplierRefundCandidates()

    fun linkOldGallaRefundToSupplier(
        movementId: String,
        supplierId: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.linkOldGallaRefundToSupplier(
                    movementId = movementId,
                    supplierId = supplierId
                )
                if (res.isSuccess) {
                    logStaffActivity(
                        "Linked old Galla refund ($movementId) to supplier ($supplierId)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun markOldSupplierRefundReviewed(
        candidateId: String,
        onResult: (Result<Boolean>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.markOldSupplierRefundReviewed(candidateId)
                if (res.isSuccess) {
                    logStaffActivity(
                        "Marked old supplier refund ($candidateId) as reviewed (hidden across devices)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun applySupplierRefundRepairs(
        selections: List<com.example.util.SupplierRefundRepairSelection>,
        onResult: (Result<Int>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.applySupplierRefundRepairs(
                    selections = selections,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                if (res.isSuccess) {
                    val count = res.getOrDefault(0)
                    logStaffActivity(
                        "Fixed $count saved supplier refund record(s)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    suspend fun loadSupplierRefundForEdit(refundId: String): Pair<LedgerEntry?, CashDrawerMovement?> =
        repository.getSupplierRefundForEdit(refundId)

    fun saveSupplierRefund(
        refundId: String,
        supplierId: String,
        amount: Double,
        pocket: com.example.util.CashPocket,
        note: String,
        datetimeMs: Long = 0L,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.saveSupplierRefund(
                    refundId = refundId,
                    supplierId = supplierId,
                    amount = amount,
                    pocket = pocket,
                    note = note,
                    datetimeMs = datetimeMs,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                if (res.isSuccess) {
                    logStaffActivity(
                        "Saved Supplier Refund ₹${"%.2f".format(amount)} (${pocket.key})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun deleteSupplierRefund(
        refundId: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.deleteSupplierRefund(
                    refundId = refundId,
                    staffName = _activeStaffName.value
                )
                if (res.isSuccess) {
                    logStaffActivity(
                        "Deleted Supplier Refund ($refundId)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun confirmReconcileMissingCustomerCredits(
        choices: List<com.example.util.ReconcileGallaCreditChoice>,
        onResult: (Result<Int>) -> Unit = {}
    ) {
        if (_gallaActionInFlight.value) return
        _gallaActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.confirmReconcileMissingCustomerCredits(
                    choices = choices,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                if (res.isSuccess) {
                    val count = res.getOrNull() ?: 0
                    if (count > 0) {
                        logStaffActivity(
                            "Reconciled $count missing customer credit(s) into Daily Galla",
                            category = "OPERATIONS"
                        )
                    }
                }
                onResult(res)
            } finally {
                _gallaActionInFlight.value = false
            }
        }
    }

    fun saveRewardCoupon(
        coupon: RewardCoupon,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.saveRewardCoupon(coupon)
            if (res.isSuccess) {
                logStaffActivity("Saved reward coupon '${coupon.code.trim().uppercase()}'", category = "OPERATIONS")
            }
            onResult(res)
        }
    }

    fun deleteRewardCoupon(
        couponId: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.deleteRewardCoupon(couponId)
            onResult(res)
        }
    }

    fun adjustCustomerLoyaltyPoints(
        customerId: String,
        pointsDelta: Double,
        note: String,
        onResult: (Result<Customer>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.adjustCustomerLoyaltyPoints(
                customerId = customerId,
                pointsDelta = pointsDelta,
                note = note,
                staffId = _activeStaffId.value,
                staffName = _activeStaffName.value
            )
            if (res.isSuccess) {
                val updated = res.getOrNull()
                if (updated != null && posSelectedCustomer.value?.id == updated.id) {
                    posSelectedCustomer.value = updated
                }
                logStaffActivity(
                    "Adjusted loyalty points (${if (pointsDelta >= 0) "+" else ""}${"%.1f".format(pointsDelta)} pts) for ${updated?.name ?: customerId}",
                    category = "OPERATIONS"
                )
            }
            onResult(res)
        }
    }

    /**
     * Loads the customer's most recent completed bill items into [posCartItems],
     * respecting live stock availability. Returns Pair(addedLinesCount, skippedOutOfStockCount).
     */
    fun repeatCustomerLastBill(
        customerId: String,
        onResult: (Result<Pair<Int, Int>>) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val lastSale = sales.value
                    .filter {
                        !it.isDeleted &&
                            !it.isHeld &&
                            !it.paymentMode.equals("HOLD", ignoreCase = true) &&
                            it.customerId == customerId
                    }
                    .maxByOrNull { it.datetime }
                    ?: return@launch onResult(Result.failure(IllegalStateException("No previous bill found")))

                val prevItems = repository.getItemsForSaleSync(lastSale.id)
                if (prevItems.isEmpty()) {
                    return@launch onResult(Result.failure(IllegalStateException("Previous bill has no items")))
                }

                val prodById = products.value.associateBy { it.id }
                var addedCount = 0
                var skippedCount = 0

                ensurePosCheckoutId()
                for (prev in prevItems) {
                    val product = prodById[prev.productId]
                    if (product == null || product.isDeleted || product.currentStock <= 0.0001) {
                        skippedCount++
                        continue
                    }
                    val baseMult = PosCartLogic.toBaseMultiplier(product, prev.unitType, prev.variantBarcode).coerceAtLeast(0.0001)
                    val alreadyInCartBase = posCartItems
                        .filter { it.product.id == product.id }
                        .sumOf { it.quantity * PosCartLogic.toBaseMultiplier(product, it.unitType, it.variantBarcode) }
                    val remainingBase = (product.currentStock - alreadyInCartBase).coerceAtLeast(0.0)
                    val maxOrderUnits = remainingBase / baseMult
                    val qtyToAdd = prev.quantity.coerceAtMost(maxOrderUnits)
                    if (qtyToAdd <= 0.0001) {
                        skippedCount++
                        continue
                    }
                    val existingIdx = posCartItems.indexOfFirst {
                        it.product.id == product.id &&
                            it.unitType == prev.unitType &&
                            it.variantBarcode == prev.variantBarcode
                    }
                    if (existingIdx >= 0) {
                        val existing = posCartItems[existingIdx]
                        posCartItems[existingIdx] = existing.copy(
                            quantity = BillDiscountCalculator.round2(existing.quantity + qtyToAdd),
                            exactSubtotal = null
                        )
                    } else {
                        val unitPrice = if (prev.unitPrice > 0.0) prev.unitPrice else product.sellingPrice
                        val costPrice = if (prev.costPrice > 0.0) prev.costPrice else product.costPrice
                        posCartItems.add(
                            CartItem(
                                id = UUID.randomUUID().toString(),
                                product = product,
                                unitType = prev.unitType.ifBlank { product.unitType },
                                quantity = BillDiscountCalculator.round2(qtyToAdd),
                                unitPrice = unitPrice,
                                costPrice = costPrice,
                                mrp = product.mrp,
                                variantBarcode = prev.variantBarcode
                            )
                        )
                    }
                    addedCount++
                }
                onResult(Result.success(addedCount to skippedCount))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onResult(Result.failure(e))
            }
        }
    }

    // -------------------------------------------------------------------------
    // Shop 2 Stock Transfers, Payments & Short/Damaged Actions
    // -------------------------------------------------------------------------

    fun sendStockTransfer(
        transferId: String,
        draftLines: List<StockTransferItemLine>,
        note: String,
        onResult: (Result<StockTransfer>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.sendStockTransfer(
                    transferId = transferId,
                    draftLines = draftLines,
                    note = note,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                res.onSuccess { created ->
                    val itemCount = StockTransferEngine.itemsFromJson(created.itemsJson).size
                    logStaffActivity(
                        "Sent Shop 2 transfer ${created.transferNumber} ($itemCount items, ₹${StockTransferEngine.formatRupees(created.sentTotalAmount)})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun cancelStockTransfer(
        transferId: String,
        cancelReason: String = "",
        onResult: (Result<StockTransfer>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.cancelStockTransfer(
                    transferId = transferId,
                    cancelReason = cancelReason
                )
                res.onSuccess { cancelled ->
                    logStaffActivity(
                        "Cancelled Shop 2 transfer ${cancelled.transferNumber} (stock returned)",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun receiveStockTransfer(
        transferId: String,
        receivedQtyByLineId: Map<String, Double>,
        paymentOption: Shop2ReceivePaymentOption,
        partPayAmount: Double,
        note: String,
        receivedBaseQtyByLineId: Map<String, Double> = emptyMap(),
        onResult: (Result<StockTransfer>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.receiveStockTransfer(
                    transferId = transferId,
                    receivedQtyByLineId = receivedQtyByLineId,
                    paymentOption = paymentOption,
                    partPayAmount = partPayAmount,
                    note = note,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value,
                    receivedBaseQtyByLineId = receivedBaseQtyByLineId
                )
                res.onSuccess { received ->
                    logStaffActivity(
                        "Received Shop 2 transfer ${received.transferNumber}: Charged ₹${StockTransferEngine.formatRupees(received.receivedTotalAmount)} (Adv ₹${StockTransferEngine.formatRupees(received.advanceAppliedAmount)}, Cash ₹${StockTransferEngine.formatRupees(received.paidCashAmount)}, UPI ₹${StockTransferEngine.formatRupees(received.paidUpiAmount)}, Due ₹${StockTransferEngine.formatRupees(received.creditDueAmount)})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun recordShop2Payment(
        paymentId: String,
        amount: Double,
        paymentMode: String,
        note: String,
        onResult: (Result<Shop2Payment>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.recordShop2Payment(
                    paymentId = paymentId,
                    amount = amount,
                    paymentMode = paymentMode,
                    note = note,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                res.onSuccess { payment ->
                    logStaffActivity(
                        "Recorded Shop 2 ${payment.paymentKind} ₹${StockTransferEngine.formatRupees(payment.amount)} via ${payment.paymentMode}",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun reverseShop2Payment(
        paymentId: String,
        reverseReason: String,
        onResult: (Result<Shop2Payment>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.reverseShop2Payment(
                    paymentId = paymentId,
                    reverseReason = reverseReason,
                    reversedByName = _activeStaffName.value
                )
                res.onSuccess { reversed ->
                    logStaffActivity(
                        "Reversed Shop 2 ${reversed.paymentMode} payment ₹${StockTransferEngine.formatRupees(reversed.amount)} (${reversed.reverseReason})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun resolveShop2Shortage(
        shortageId: String,
        writeOffAsLoss: Boolean,
        resolutionNote: String,
        onResult: (Result<Shop2ShortageItem>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.resolveShop2Shortage(
                    shortageId = shortageId,
                    writeOffAsLoss = writeOffAsLoss,
                    resolutionNote = resolutionNote,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                res.onSuccess { resolved ->
                    val actionWord = if (writeOffAsLoss) "Wrote off loss" else "Returned to stock"
                    logStaffActivity(
                        "$actionWord Shop 2 short/damaged: ${resolved.productName} (${resolved.shortQty} ${resolved.unitType}, ₹${StockTransferEngine.formatRupees(resolved.lossAmount)})",
                        category = "INVENTORY"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun updateShop2Profile(
        shop2Name: String,
        shop2Phone: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.updateShop2Profile(shop2Name, shop2Phone)
                res.onSuccess {
                    val label = shop2Name.trim().ifBlank { "Shop 2" }
                    logStaffActivity("Updated Shop 2 profile ($label)", category = "OPERATIONS")
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun recordShop2OpeningDue(
        chargeId: String,
        amount: Double,
        datetimeMs: Long,
        note: String,
        onResult: (Result<Shop2Charge>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.recordShop2OpeningDue(
                    chargeId = chargeId,
                    amount = amount,
                    datetimeMs = datetimeMs,
                    note = note,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                res.onSuccess { created ->
                    logStaffActivity(
                        "Added Shop 2 opening due ₹${StockTransferEngine.formatRupees(created.amount)}",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun recordShop2CashGiven(
        chargeId: String,
        amount: Double,
        sourcePocket: String,
        shop2DisplayName: String,
        note: String,
        onResult: (Result<Shop2Charge>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.recordShop2CashGiven(
                    chargeId = chargeId,
                    amount = amount,
                    sourcePocket = sourcePocket,
                    shop2DisplayName = shop2DisplayName,
                    note = note,
                    staffId = _activeStaffId.value,
                    staffName = _activeStaffName.value
                )
                res.onSuccess { created ->
                    logStaffActivity(
                        "Gave ₹${StockTransferEngine.formatRupees(created.amount)} to ${shop2DisplayName.ifBlank { "Shop 2" }} from ${created.sourcePocket}",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }

    fun reverseShop2Charge(
        chargeId: String,
        reverseReason: String,
        onResult: (Result<Shop2Charge>) -> Unit = {}
    ) {
        if (_isShop2ActionInFlight.value) return
        _isShop2ActionInFlight.value = true
        viewModelScope.launch {
            try {
                val res = repository.reverseShop2Charge(
                    chargeId = chargeId,
                    reverseReason = reverseReason,
                    reversedByName = _activeStaffName.value
                )
                res.onSuccess { reversed ->
                    logStaffActivity(
                        "Reversed Shop 2 ${reversed.entryKind} ₹${StockTransferEngine.formatRupees(reversed.amount)} (${reversed.reverseReason})",
                        category = "OPERATIONS"
                    )
                }
                onResult(res)
            } finally {
                _isShop2ActionInFlight.value = false
            }
        }
    }
}
