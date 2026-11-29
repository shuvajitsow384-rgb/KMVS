package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiAdvisorUiState
import com.example.data.ai.AiBusinessAdvisorService
import com.example.data.model.Customer
import com.example.data.model.Employee
import com.example.data.model.EmployeeAdvance
import com.example.data.model.EmployeeAttendance
import com.example.data.model.EmployeeSalaryDue
import com.example.data.model.EmployeeSalaryPayment
import com.example.util.RestoredBackupData
import com.example.data.model.Expense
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.example.ui.model.CartItem
import com.example.ui.screens.SavedAiAnalysis
import com.example.ui.screens.StaffActivityLog
import com.example.ui.screens.StorePreferences
import com.example.util.BillDiscountCalculator
import com.example.util.PosCreditSaleLogic
import com.example.util.SaleCostCalculator
import com.example.util.StaffAccessEngine
import java.util.UUID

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
    val posCashReceivedInput = mutableStateOf("")
    val posDiscountInput = mutableStateOf("0")
    val posIsPercentDiscount = mutableStateOf(false)
    val posIsRoundOffEnabled = mutableStateOf(false)
    val posIsCompletingSale = mutableStateOf(false)
    val posHighlightCustomerError = mutableStateOf(false)
    val posPendingCreditLimitWarning =
        mutableStateOf<PosCreditSaleLogic.PayValidationResult.CreditLimitExceeded?>(null)

    init {
        // Schedule periodic background sync only when signed in and authorized
        if (com.example.data.auth.AuthManager.getInstance(application).isAuthorizedStaff()) {
            SyncWorker.schedulePeriodicSync(application)
        }
    }

    // Sync Telemetry
    val syncStatus: StateFlow<SyncStatus> = DataSyncManager.syncStatus
    val pendingSyncCount: StateFlow<Int> = DataSyncManager.pendingSyncCount
    val lastSyncTimestamp: StateFlow<Long?> = DataSyncManager.lastSyncTimestamp
    val lastError: StateFlow<String?> = DataSyncManager.lastError
    val syncLogs: StateFlow<List<SyncLog>> = DataSyncManager.logs

    // Reactive Room data flows
    val products: StateFlow<List<Product>> = repository.products
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    val lowStockProducts: StateFlow<List<Product>> = repository.lowStockProducts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBatches: StateFlow<List<ProductBatch>> = repository.allBatches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stockOutEntries: StateFlow<List<StockOutEntry>> = repository.stockOutEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paymentClaims: StateFlow<List<PaymentClaim>> = repository.paymentClaims
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    private val _openOrdersDialogRequested = MutableStateFlow(false)
    val openOrdersDialogRequested: StateFlow<Boolean> = _openOrdersDialogRequested.asStateFlow()

    fun requestOpenOrdersDialog() {
        _openOrdersDialogRequested.value = true
    }

    fun consumeOpenOrdersDialogRequest() {
        _openOrdersDialogRequested.value = false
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

    fun seedSampleProducts() {
        viewModelScope.launch { repository.seedSampleProducts(force = true) }
    }

    fun deleteProduct(id: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.deleteProduct(id)
            onResult(res)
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

    fun onPosPaymentModeChanged(newMode: String) {
        posSelectedPaymentMode.value = newMode
        // Reset Recv input whenever switching modes so CREDIT defaults to ₹0 and CASH/UPI to netPayable
        posCashReceivedInput.value = ""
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
        posCashReceivedInput.value = ""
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
        if (posIsCompletingSale.value) return

        val selected = posSelectedCustomer.value
        val latestCustomer = if (selected != null) {
            customers.value.find { it.id == selected.id } ?: selected
        } else null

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
                    receivedAmount = resolved.receivedAmount,
                    dueAmount = resolved.dueAmount,
                    previousBalance = customer?.balance ?: 0.0,
                    staffId = staffId,
                    staffName = staffName,
                    dueDate = ""
                )

                viewModelScope.launch {
                    val result = repository.recordSale(
                        sale = finalSale,
                        items = saleItemList,
                        selectedCustomerFallback = customer
                    )
                    if (result.isSuccess) {
                        posCartItems.clear()
                        posCashReceivedInput.value = ""
                        posDiscountInput.value = "0"
                        posIsPercentDiscount.value = false
                        posIsRoundOffEnabled.value = false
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

    suspend fun backfillPublicKhataHistory(): Result<com.example.data.firestore.BackfillResult> {
        return repository.backfillPublicKhataHistory()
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
                    _lastCatalogPublishedTimestamp.value = res.getOrThrow().publishedAtMs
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
        order: OnlineOrder,
        paymentMode: String,
        selectedCustomer: Customer?,
        staffName: String = "",
        onResult: (Result<com.example.data.repository.OnlineOrderCompletionResult>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.completeOnlineOrderAsSale(
                order = order,
                paymentMode = paymentMode,
                selectedCustomer = selectedCustomer,
                staffName = staffName
            )
            onResult(res)
        }
    }

    fun clearSyncError() {
        DataSyncManager.clearError()
    }
}
