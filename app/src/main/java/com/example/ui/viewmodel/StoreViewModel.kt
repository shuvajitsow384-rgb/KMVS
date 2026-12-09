package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiAdvisorUiState
import com.example.data.ai.AiBusinessAdvisorService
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
import com.example.data.model.OnlineOrder
import com.example.data.model.PaymentClaim
import com.example.data.model.Product
import com.example.data.model.ProductBatch
import com.example.data.model.Purchase
import com.example.data.model.PurchaseItem
import com.example.data.model.ReturnItem
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.SaleReturn
import com.example.data.model.StockOutEntry
import com.example.data.model.Supplier
import com.example.data.repository.StoreRepository
import com.example.data.sync.DataSyncManager
import com.example.data.sync.SyncLog
import com.example.data.sync.SyncStatus
import com.example.data.sync.SyncWorker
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
import com.example.util.CsvTransferImporter
import com.example.util.FullStoreTransferBundle
import com.example.util.MergeConflictPolicy
import com.example.util.MergeSummaryReport
import com.example.util.PosCreditSaleLogic
import com.example.util.PurchaseBillHelper
import com.example.util.QuotaResetCalculator
import com.example.util.SaleCostCalculator
import com.example.util.StaffAccessEngine
import com.example.util.SupplierPurchaseBillDraftState
import com.example.util.TransferCloudCancelHandle
import com.example.util.TransferScopeSelection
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
    val posIsGlobalWholesaleMode = mutableStateOf(false)
    val posSelectedCustomer = mutableStateOf<Customer?>(null)
    val posSelectedPaymentMode = mutableStateOf(PosCreditSaleLogic.PAYMENT_MODE_CASH)
    val posCashReceivedInput = mutableStateOf<String?>(null)
    val posDiscountInput = mutableStateOf("0")
    val posIsPercentDiscount = mutableStateOf(false)
    val posIsRoundOffEnabled = mutableStateOf(false)
    val posIsCompletingSale = mutableStateOf(false)
    val posDepositExtraToKhata = mutableStateOf(true)
    val posDueDate = mutableStateOf("")
    val posHighlightCustomerError = mutableStateOf(false)
    val posPendingCreditLimitWarning =
        mutableStateOf<PosCreditSaleLogic.PayValidationResult.CreditLimitExceeded?>(null)

    private val _purchaseBillDraft = MutableStateFlow(SupplierPurchaseBillDraftState())
    val purchaseBillDraft: StateFlow<SupplierPurchaseBillDraftState> = _purchaseBillDraft.asStateFlow()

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
        }
    }

    // Sync Telemetry
    val syncStatus: StateFlow<SyncStatus> = DataSyncManager.syncStatus
    val pendingSyncCount: StateFlow<Int> = DataSyncManager.pendingSyncCount
    val lastSyncTimestamp: StateFlow<Long?> = DataSyncManager.lastSyncTimestamp
    val lastError: StateFlow<String?> = DataSyncManager.lastError
    val syncLogs: StateFlow<List<SyncLog>> = DataSyncManager.logs

    // Reactive Room data flows (share a single products StateFlow so Room never runs duplicate SELECT * FROM products queries)
    val products: StateFlow<List<Product>> = repository.products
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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val heldSales: StateFlow<List<Sale>> = repository.heldSales
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val saleReturns: StateFlow<List<SaleReturn>> = repository.saleReturns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allReturnItems: StateFlow<List<ReturnItem>> = repository.allReturnItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSaleItems: StateFlow<List<SaleItem>> = repository.allSaleItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<Expense>> = repository.expenses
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
        productList.filter { it.currentStock <= it.lowStockThreshold }.sortedBy { it.currentStock }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBatches: StateFlow<List<ProductBatch>> = repository.allBatches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockOutEntries: StateFlow<List<StockOutEntry>> = repository.stockOutEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recoverableProductsCount: StateFlow<Int> = combine(
        products,
        allBatches,
        allPurchaseItems,
        allSaleItems,
        stockOutEntries
    ) { prodList, batchList, purchItemList, saleItemList, stockOutList ->
        com.example.util.ProductRecoveryEngine.previewRecoverableCount(
            products = prodList,
            batches = batchList,
            purchaseItems = purchItemList,
            saleItems = saleItemList,
            stockOutEntries = stockOutList
        )
    }
        .flowOn(Dispatchers.Default)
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

    private val _savedAiAnalyses = MutableStateFlow<Map<PnlTimeRange, SavedAiAnalysis>>(
        PnlTimeRange.entries.mapNotNull { range ->
            StorePreferences.getSavedAiAnalysis(application, range.key)?.let { range to it }
        }.toMap()
    )
    val savedAiAnalyses: StateFlow<Map<PnlTimeRange, SavedAiAnalysis>> = _savedAiAnalyses.asStateFlow()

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

    fun analyzeBusinessWithAi(snapshot: PnlSnapshot, period: PnlTimeRange, isBn: Boolean) {
        aiAdvisorJob?.cancel()
        _aiAdvisorPeriod.value = period
        aiAdvisorJob = viewModelScope.launch {
            aiAdvisorService.streamAdvice(snapshot = snapshot, period = period, isBn = isBn)
                .collect { state ->
                    _aiAdvisorState.value = state
                    if (state is AiAdvisorUiState.Success) {
                        StorePreferences.saveAiAnalysis(
                            context = getApplication(),
                            periodKey = period.key,
                            adviceText = state.adviceText,
                            generatedAtMillis = state.generatedAtMillis
                        )
                        _savedAiAnalyses.value = _savedAiAnalyses.value + (
                            period to SavedAiAnalysis(
                                adviceText = state.adviceText,
                                generatedAtMillis = state.generatedAtMillis
                            )
                        )
                    }
                }
        }
    }

    fun resetAiAdvisorState() {
        aiAdvisorJob?.cancel()
        _aiAdvisorState.value = AiAdvisorUiState.Idle
        _aiAdvisorPeriod.value = null
    }

    fun saveProduct(product: Product, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.saveProduct(product)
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
        onComplete: () -> Unit = {},
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (amount <= 0.0) {
            onResult(Result.failure(IllegalArgumentException("Amount must be greater than 0")))
            return
        }
        viewModelScope.launch {
            val res = repository.recordCustomerPayment(customerId, amount, paymentMode, note)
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

    fun recordStockOut(plan: StockOutPlan, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.recordStockOut(plan)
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
        onComplete: () -> Unit = {}
    ) {
        if (amount <= 0.0) return
        viewModelScope.launch {
            repository.recordSupplierPayment(supplierId, amount, paidVia, note)
            onComplete()
        }
    }

    fun openSupplierPurchaseBillDraft(
        initialSupplier: Supplier?,
        defaultSuppliers: List<Supplier>
    ) {
        val current = _purchaseBillDraft.value
        if (current.isActive) {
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
            selectedSupplierId = resolvedSup?.id,
            selectedSupplierFallback = resolvedSup,
            billDateMillis = System.currentTimeMillis()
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
        _purchaseBillDraft.value = SupplierPurchaseBillDraftState()
    }

    fun recordPurchase(
        purchase: Purchase,
        items: List<PurchaseItem>,
        priceUpdates: Map<String, com.example.util.ProductPriceUpdate> = emptyMap(),
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.recordPurchase(purchase, items, priceUpdates)
            onComplete()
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

    fun onPosPaymentModeChanged(newMode: String) {
        posSelectedPaymentMode.value = newMode
        if (newMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true)) {
            posCashReceivedInput.value = "0"
        } else {
            if (posCashReceivedInput.value == "0") {
                posCashReceivedInput.value = null
            }
        }
        posPendingCreditLimitWarning.value = null
        posHighlightCustomerError.value =
            PosCreditSaleLogic.isCreditMissingCustomer(newMode, posSelectedCustomer.value)
    }

    fun onPosCustomerSelected(customer: Customer?) {
        posSelectedCustomer.value = customer
        posPendingCreditLimitWarning.value = null
        posHighlightCustomerError.value =
            PosCreditSaleLogic.isCreditMissingCustomer(posSelectedPaymentMode.value, customer)
    }

    fun onPosHeldBillRestored(restoredMode: String, restoredCustomer: Customer?) {
        posSelectedPaymentMode.value = restoredMode
        posSelectedCustomer.value = restoredCustomer
        posCashReceivedInput.value = if (restoredMode.equals(PosCreditSaleLogic.PAYMENT_MODE_CREDIT, ignoreCase = true)) "0" else null
        posPendingCreditLimitWarning.value = null
        posHighlightCustomerError.value =
            PosCreditSaleLogic.isCreditMissingCustomer(restoredMode, restoredCustomer)
    }

    fun dismissPosCreditLimitWarning() {
        posPendingCreditLimitWarning.value = null
    }

    /**
     * ViewModel-level Pay handler enforcing Credit (Udhar) validation, received/due calculation,
     * customer credit-limit checks, double-tap protection, and atomic persistence.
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
        allowCreditLimitOverride: Boolean = false,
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

        val effectiveReceived = PosCreditSaleLogic.resolveEffectiveReceivedAmount(
            paymentMode = posSelectedPaymentMode.value,
            rawReceivedInput = posCashReceivedInput.value,
            netPayable = finalTotal
        )
        val excess = (effectiveReceived - finalTotal).coerceAtLeast(0.0)

        val validation = PosCreditSaleLogic.validateSaleSubmission(
            cartNotEmpty = posCartItems.isNotEmpty(),
            paymentMode = posSelectedPaymentMode.value,
            selectedCustomer = latestCustomer,
            rawReceivedInput = posCashReceivedInput.value,
            netPayable = finalTotal,
            allowCreditLimitOverride = allowCreditLimitOverride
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
                val saleId = UUID.randomUUID().toString()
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
                    notes = "",
                    receivedAmount = persistedReceivedAmount,
                    dueAmount = resolved.dueAmount,
                    previousBalance = customer?.balance ?: 0.0,
                    khataDeposit = extraToDeposit,
                    staffId = staffId,
                    staffName = staffName,
                    dueDate = resolvedDueDate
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
                        posCartItems.clear()
                        posCashReceivedInput.value = null
                        posDiscountInput.value = "0"
                        posIsPercentDiscount.value = false
                        posIsRoundOffEnabled.value = false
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

    fun holdSale(sale: Sale, items: List<SaleItem>, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.holdSale(sale, items)
            onComplete()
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
                val friendly = com.example.util.FirestoreSyncErrorHelper.classify(e)
                _cloudDiagnosticsState.value = com.example.util.CloudDiagnosticsUiState.Error(
                    message = friendly.messageEn,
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
                        "Pulled cloud data (${summary.products} products, ${summary.batches} batches, ${summary.customers} customers, ${summary.sales} POS bills)",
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
        posIsGlobalWholesaleMode.value = false
        posSelectedCustomer.value = null
        posSelectedPaymentMode.value = PosCreditSaleLogic.PAYMENT_MODE_CASH
        posCashReceivedInput.value = null
        posDiscountInput.value = "0"
        posIsPercentDiscount.value = false
        posIsRoundOffEnabled.value = false
        posDepositExtraToKhata.value = true
        posDueDate.value = ""
        posIsCompletingSale.value = false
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

    fun repairBlankAndZeroStockProducts(
        onResult: (Result<com.example.util.ProductRecoveryReport>) -> Unit = {}
    ) {
        if (_isRepairingProducts.value) return
        viewModelScope.launch {
            _isRepairingProducts.value = true
            try {
                val res = repository.repairBlankAndZeroStockProducts()
                res.onSuccess { report ->
                    if (report.repairedProductsCount > 0) {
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
}
