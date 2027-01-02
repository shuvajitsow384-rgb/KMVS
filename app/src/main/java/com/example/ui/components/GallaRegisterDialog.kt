package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthManager
import com.example.data.auth.UserRole
import com.example.data.model.CashDrawerMovement
import com.example.data.model.CashRegisterClosing
import com.example.data.store.StoreInfoManager
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isExpandedTabletWidth
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.BengaliReceiptTranslator
import com.example.util.BillDiscountCalculator
import com.example.util.CashPocketEngine
import com.example.util.GallaCashEntryMode
import com.example.util.GallaCategory
import com.example.util.GallaDenominationCount
import com.example.util.GallaHistoryDateFilter
import com.example.util.GallaRegisterCalculator
import com.example.util.ReceiptStoreProfile
import com.example.util.StaffAccessEngine
import com.example.util.ThermalPrintingService
import com.example.util.VarianceReason
import kotlinx.coroutines.launch
import java.util.UUID

@SuppressLint("MissingPermission")
@Composable
fun GallaRegisterDialog(
    viewModel: StoreViewModel,
    staffId: String = "",
    staffName: String = "",
    isOwnerOrAdminOverride: Boolean? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()
    val isExpanded = isExpandedTabletWidth()

    val authCurrentUser by AuthManager.getInstance(context).currentUser.collectAsState()
    val activeStaffId by viewModel.activeStaffId.collectAsState()
    val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
    val isOwnerActive = activeStaffId == StaffAccessEngine.OWNER_PROFILE_ID
    val isAdminAuth = authCurrentUser == null ||
        authCurrentUser?.role == UserRole.ADMIN ||
        authCurrentUser?.isPermanentAdmin == true
    val isOwnerOrAdmin = isOwnerOrAdminOverride ?: ((isOwnerActive && isAdminAuth) || ownerTempUnlocked)

    // Subscribe to reactive dependencies so live ledger refreshes automatically
    val sales by viewModel.sales.collectAsState()
    val saleReturns by viewModel.saleReturns.collectAsState()
    val ledgerEntries by viewModel.ledgerEntries.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val salaryPayments by viewModel.salaryPayments.collectAsState()
    val employeeAdvances by viewModel.employeeAdvances.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
    val cashLedgerEntries by viewModel.cashLedgerEntries.collectAsState()
    val currentShiftId by viewModel.currentShiftId.collectAsState()
    val lastRetainedFloat by viewModel.lastGallaRetainedFloat.collectAsState()
    val gallaActionInFlight by viewModel.gallaActionInFlight.collectAsState()
    val storeInfoState by StoreInfoManager.state.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Today's Closing (3-step), 1 = Movements, 2 = History
    var currentStep by remember { mutableIntStateOf(0) } // 0 = Review, 1 = Count Cash, 2 = Handover & Close
    var showQuickGuide by remember { mutableStateOf(false) }
    var inspectedCategory by remember { mutableStateOf<GallaCategory?>(null) }

    var openingFloatOverrideText by remember { mutableStateOf("") }
    var cashEntryMode by remember { mutableStateOf(GallaCashEntryMode.DIRECT_TOTAL) }
    var directTotalText by remember { mutableStateOf("") }
    val denomCounts = remember { mutableStateMapOf<Int, Int>() }
    var coinsText by remember { mutableStateOf("") }
    var hasInteractedWithDenoms by remember { mutableStateOf(false) }
    val latestActiveClosing = remember(cashRegisterClosings) {
        cashRegisterClosings.filter { !it.isDeleted }.maxByOrNull { it.closedAt }
    }
    val suggestedRetainedFloat = latestActiveClosing?.retainedFloatForNextDay ?: lastRetainedFloat
    var retainedFloatText by remember { mutableStateOf("") }
    var moveToReserveText by remember { mutableStateOf("") }
    var handToOwnerText by remember { mutableStateOf("") }
    var hasUserEditedSplit by remember { mutableStateOf(false) }
    var retainedCappedWarning by remember { mutableStateOf(false) }
    var selectedVarianceReason by remember { mutableStateOf<VarianceReason?>(null) }
    var closingNotes by remember { mutableStateOf("") }
    var isSavingClosing by remember { mutableStateOf(false) }
    var lastSavedClosing by remember { mutableStateOf<CashRegisterClosing?>(null) }

    // Movement dialog & edit/delete state
    var showAddMovementDialog by remember { mutableStateOf(false) }
    var addMovementDefaultType by remember { mutableStateOf(GallaRegisterCalculator.MOVEMENT_CASH_ADDED) }
    var isSavingMovement by remember { mutableStateOf(false) }
    var movementToEdit by remember { mutableStateOf<CashDrawerMovement?>(null) }
    var movementToDelete by remember { mutableStateOf<CashDrawerMovement?>(null) }
    var showReconcileCreditsDialog by remember { mutableStateOf(false) }
    var isReconcilingCredits by remember { mutableStateOf(false) }
    var showSupplierRefundDialog by remember { mutableStateOf(false) }
    var isSavingSupplierRefund by remember { mutableStateOf(false) }
    var editingSupplierRefundLedger by remember { mutableStateOf<com.example.data.model.LedgerEntry?>(null) }
    var oldRefundCandidates by remember { mutableStateOf<List<com.example.util.OldSupplierRefundCandidate>>(emptyList()) }
    var showOldRefundsDialog by remember { mutableStateOf(false) }
    var brokenRefundCandidates by remember { mutableStateOf<List<com.example.util.BrokenSupplierRefundCandidate>>(emptyList()) }
    var showBrokenRefundsDialog by remember { mutableStateOf(false) }
    var isApplyingBrokenRefunds by remember { mutableStateOf(false) }
    var refundScanTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(
        refundScanTrigger,
        cashDrawerMovements,
        ledgerEntries,
        cashLedgerEntries,
        suppliers,
        storeInfoState.reviewedOldSupplierRefundIds
    ) {
        oldRefundCandidates = runCatching { viewModel.findOldSupplierRefundCandidates() }.getOrDefault(emptyList())
        brokenRefundCandidates = runCatching { viewModel.findBrokenSupplierRefundCandidates() }.getOrDefault(emptyList())
    }

    val visibleOldRefundCandidates = remember(
        oldRefundCandidates,
        storeInfoState.reviewedOldSupplierRefundIds
    ) {
        oldRefundCandidates.filter { it.id !in storeInfoState.reviewedOldSupplierRefundIds }
    }

    // History filter, detail, edit & delete state
    var historySearchQuery by remember { mutableStateOf("") }
    var historyFilter by remember { mutableStateOf(GallaHistoryDateFilter.ALL) }
    var detailClosing by remember { mutableStateOf<CashRegisterClosing?>(null) }
    var closingToRecalculate by remember { mutableStateOf<CashRegisterClosing?>(null) }
    var closingToEdit by remember { mutableStateOf<CashRegisterClosing?>(null) }
    var closingToDelete by remember { mutableStateOf<CashRegisterClosing?>(null) }
    var isUpdatingHistoryClosing by remember { mutableStateOf(false) }

    // Z-Report print state
    var isPrintingZReport by remember { mutableStateOf(false) }
    var pendingPrintClosing by remember { mutableStateOf<CashRegisterClosing?>(null) }

    val customOpeningFloat = openingFloatOverrideText.trim().toDoubleOrNull()?.coerceAtLeast(0.0)
    val liveSummary = remember(
        sales,
        saleReturns,
        ledgerEntries,
        expenses,
        purchases,
        salaryPayments,
        employeeAdvances,
        cashDrawerMovements,
        cashRegisterClosings,
        cashLedgerEntries,
        lastRetainedFloat,
        customOpeningFloat,
        storeInfoState.paymentModes,
        storeInfoState.paymentModeBehaviorHistory
    ) {
        viewModel.buildLiveGallaSummary(customOpeningFloat = customOpeningFloat)
    }

    val denomCountSnapshot = GallaDenominationCount(
        counts = denomCounts.toMap(),
        coinsRupees = coinsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
        entryMode = cashEntryMode,
        directTotalRupees = directTotalText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    )
    val hasEnteredCountedCash = when (cashEntryMode) {
        GallaCashEntryMode.DIRECT_TOTAL -> directTotalText.trim().toDoubleOrNull() != null
        GallaCashEntryMode.DENOMINATIONS ->
            hasInteractedWithDenoms ||
                denomCounts.values.any { it > 0 } ||
                coinsText.trim().toDoubleOrNull() != null
    }
    val countedCash = denomCountSnapshot.totalCounted
    val variance = BillDiscountCalculator.round2(countedCash - liveSummary.expectedCash)
    val varianceStatus = GallaRegisterCalculator.classifyVariance(variance)

    androidx.compose.runtime.LaunchedEffect(variance) {
        if (variance < -0.50 && selectedVarianceReason?.isExplainedAsCashIn == true) {
            selectedVarianceReason = null
        }
    }

    // Default split when user hasn't manually edited Keep/Reserve/Owner yet:
    // Keep = min(lastSavedKept, counted), Reserve = 0, Owner = counted - Keep (so Keep + Reserve + Owner == Counted).
    androidx.compose.runtime.LaunchedEffect(countedCash, hasEnteredCountedCash, suggestedRetainedFloat) {
        if (!hasUserEditedSplit) {
            retainedCappedWarning = false
            if (hasEnteredCountedCash) {
                val defaultKeep = BillDiscountCalculator.round2(
                    minOf(suggestedRetainedFloat.coerceAtLeast(0.0), countedCash.coerceAtLeast(0.0))
                )
                val defaultOwner = BillDiscountCalculator.round2((countedCash - defaultKeep).coerceAtLeast(0.0))
                retainedFloatText = if (defaultKeep > 0.005 || suggestedRetainedFloat > 0.005) formatGallaAmount(defaultKeep) else "0"
                moveToReserveText = "0"
                handToOwnerText = if (defaultOwner > 0.005) formatGallaAmount(defaultOwner) else "0"
            } else {
                retainedFloatText = ""
                moveToReserveText = ""
                handToOwnerText = ""
            }
        } else {
            val currentKeep = retainedFloatText.trim().toDoubleOrNull() ?: 0.0
            if (currentKeep > countedCash + 0.005) {
                retainedFloatText = formatGallaAmount(countedCash)
                retainedCappedWarning = true
            }
        }
    }

    val keepInput = retainedFloatText.trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val reserveInput = moveToReserveText.trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val ownerInput = handToOwnerText.trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val closingAllocation = CashPocketEngine.validateClosingAllocation(
        countedCash = countedCash,
        expectedCash = liveSummary.expectedCash,
        keepInDrawer = keepInput,
        moveToReserve = reserveInput,
        handToOwner = ownerInput,
        varianceReason = selectedVarianceReason?.key.orEmpty()
    )

    fun shareZReport(closing: CashRegisterClosing) {
        val text = GallaRegisterCalculator.buildBilingualZReportText(
            closing = closing,
            isBn = isBn,
            storeName = storeInfoState.storeName
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(
                    intent,
                    if (isBn) "Z-রিপোর্ট শেয়ার করুন" else "Share Z-Report"
                )
            )
        }
    }

    fun executeThermalZPrint(closing: CashRegisterClosing) {
        if (isPrintingZReport) return
        val printers = ThermalPrintingService.getPairedPrinters(context)
        val defaultMac = StorePreferences.getDefaultPrinterAddress(context)
        val chosen: BluetoothDevice? = printers.firstOrNull {
            defaultMac.isNotBlank() && it.address.equals(defaultMac, ignoreCase = true)
        } ?: printers.firstOrNull { ThermalPrintingService.isLikelyPrinter(it) }
            ?: printers.firstOrNull()

        if (chosen == null) {
            Toast.makeText(
                context,
                if (isBn) "কোনো জোড়া লাগানো ব্লুটুথ প্রিন্টার পাওয়া যায়নি" else "No paired Bluetooth thermal printer found",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        isPrintingZReport = true
        val profile = ReceiptStoreProfile(
            storeName = storeInfoState.storeName.ifBlank { BengaliReceiptTranslator.STORE_NAME_EN },
            storeNameBn = BengaliReceiptTranslator.STORE_NAME_BN,
            address = storeInfoState.address,
            phone = storeInfoState.phone,
            upiVpa = storeInfoState.upiVpa
        )
        val tuning = ThermalPrintingService.PrintTuningConfig(
            paperWidth = StorePreferences.getPaperWidth(context),
            darkness = StorePreferences.getPrintDarkness(context),
            isBengali = StorePreferences.isReceiptBengali(context),
            feedMm = StoreInfoManager.getFooterFeedMm(context),
            feedCommandMode = StorePreferences.getPaperFeedCommandMode(context),
            speedMode = StorePreferences.getPrintSpeedMode(context),
            includeDynamicUpiQr = false
        )
        scope.launch {
            val res = ThermalPrintingService.printZReportOverBluetooth(
                device = chosen,
                closing = closing,
                storeProfile = profile,
                tuning = tuning
            )
            isPrintingZReport = false
            res.onSuccess {
                Toast.makeText(
                    context,
                    if (isBn) "Z-রিপোর্ট প্রিন্ট হয়েছে" else "Z-Report printed",
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.message ?: if (isBn) "প্রিন্ট ব্যর্থ হয়েছে" else "Print failed",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val btPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
    } else {
        arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
    }
    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.all { it }
        val target = pendingPrintClosing
        pendingPrintClosing = null
        if (granted && target != null) {
            executeThermalZPrint(target)
        } else if (!granted) {
            Toast.makeText(
                context,
                if (isBn) "প্রিন্টের জন্য ব্লুটুথ অনুমতি প্রয়োজন" else "Bluetooth permission required to print",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun requestPrintZReport(closing: CashRegisterClosing) {
        if (ThermalPrintingService.hasBluetoothPermission(context)) {
            executeThermalZPrint(closing)
        } else {
            pendingPrintClosing = closing
            btPermissionLauncher.launch(btPermissions)
        }
    }

    fun buildClosingFromCurrentInputs(): CashRegisterClosing {
        val now = System.currentTimeMillis()
        val draft = CashRegisterClosing(
            id = UUID.randomUUID().toString(),
            shiftDate = liveSummary.shiftDate,
            openedAt = liveSummary.shiftWindowStartMs,
            closedAt = now,
            openingFloat = liveSummary.openingFloat,
            expectedCash = liveSummary.expectedCash,
            countedCash = countedCash,
            variance = variance,
            cashSalesTotal = liveSummary.cashSalesTotal,
            upiSalesTotal = liveSummary.upiSalesTotal,
            creditSalesTotal = liveSummary.creditSalesTotal,
            manualCreditGoodsTotal = liveSummary.manualCreditGoodsTotal,
            khataCashCollected = liveSummary.khataCashCollected,
            cashRefundsTotal = liveSummary.cashRefundsTotal,
            cashExpensesTotal = liveSummary.cashExpensesTotal,
            cashPurchasesTotal = liveSummary.cashPurchasesTotal,
            cashPayrollTotal = liveSummary.cashPayrollTotal,
            cashAddedTotal = liveSummary.cashAddedTotal,
            cashDroppedTotal = liveSummary.cashDroppedTotal,
            customerAdvanceCashTotal = liveSummary.customerAdvanceCashTotal,
            supplierRefundCashTotal = liveSummary.supplierRefundCashTotal,
            udharGivenTotal = liveSummary.udharGivenTotal,
            advanceReturnedTotal = liveSummary.advanceReturnedTotal,
            personalWithdrawalTotal = liveSummary.personalWithdrawalTotal,
            bankDepositTotal = liveSummary.bankDepositTotal,
            upiExpensesTotal = liveSummary.upiExpensesTotal,
            upiPurchasesTotal = liveSummary.upiPurchasesTotal,
            shop2CashOutTotal = liveSummary.shop2CashOutTotal,
            retainedFloatForNextDay = closingAllocation.keepInDrawer,
            movedToReserveAmount = closingAllocation.moveToReserve,
            handedOverAmount = closingAllocation.handToOwner,
            varianceReason = selectedVarianceReason?.key.orEmpty(),
            shiftId = currentShiftId,
            denominationsJson = denomCountSnapshot.toJson(),
            closedByStaffId = staffId,
            closedByStaffName = staffName,
            deviceId = StorePreferences.getOrCreateDeviceId(context),
            deviceName = StorePreferences.getDeviceDisplayName(),
            notes = closingNotes.trim(),
            updatedAt = now,
            isDeleted = false,
            deletedAt = 0L,
            needsSync = true
        )
        return CashPocketEngine.prepareClosingSubmission(
            closing = draft,
            activeShiftId = currentShiftId,
            nowMs = now
        ).closing
    }

    if (showQuickGuide) {
        GallaQuickGuideDialog(
            isBn = isBn,
            onDismiss = { showQuickGuide = false }
        )
    }

    if (inspectedCategory != null) {
        val cat = inspectedCategory!!
        val catTotal = when (cat) {
            GallaCategory.CASH_SALES -> liveSummary.cashSalesTotal
            GallaCategory.KHATA_CASH -> liveSummary.khataCashCollected
            GallaCategory.CUSTOMER_ADVANCE -> liveSummary.customerAdvanceCashTotal
            GallaCategory.FLOAT_IN -> liveSummary.cashAddedTotal
            GallaCategory.SUPPLIER_REFUND -> liveSummary.supplierRefundCashTotal
            GallaCategory.CASH_PURCHASES -> liveSummary.cashPurchasesTotal
            GallaCategory.CASH_REFUNDS -> liveSummary.cashRefundsTotal
            GallaCategory.UDHAR_GIVEN -> liveSummary.udharGivenTotal
            GallaCategory.ADVANCE_RETURNED -> liveSummary.advanceReturnedTotal
            GallaCategory.CASH_EXPENSES -> liveSummary.cashExpensesTotal
            GallaCategory.PERSONAL_WITHDRAWAL -> liveSummary.personalWithdrawalTotal
            GallaCategory.BANK_DEPOSIT -> liveSummary.bankDepositTotal
            GallaCategory.CASH_PAYROLL -> liveSummary.cashPayrollTotal
            GallaCategory.UPI_SALES -> liveSummary.upiSalesTotal
            GallaCategory.CREDIT_SALES -> liveSummary.creditSalesTotal
            GallaCategory.MANUAL_CREDIT_GOODS -> liveSummary.manualCreditGoodsTotal
            GallaCategory.UPI_PURCHASES -> liveSummary.upiPurchasesTotal
            GallaCategory.UPI_EXPENSES -> liveSummary.upiExpensesTotal
            GallaCategory.SHOP2_CASH_OUT -> liveSummary.shop2CashOutTotal
        }
        GallaCategoryDrilldownDialog(
            category = cat,
            items = liveSummary.itemsFor(cat),
            totalAmount = catTotal,
            isBn = isBn,
            onLogMovementClick = {
                addMovementDefaultType = when (cat) {
                    GallaCategory.MANUAL_CREDIT_GOODS -> GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN
                    GallaCategory.CUSTOMER_ADVANCE -> GallaRegisterCalculator.MOVEMENT_CUSTOMER_ADVANCE
                    GallaCategory.SUPPLIER_REFUND -> GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND
                    GallaCategory.PERSONAL_WITHDRAWAL -> GallaRegisterCalculator.MOVEMENT_PERSONAL_WITHDRAWAL
                    GallaCategory.BANK_DEPOSIT -> GallaRegisterCalculator.MOVEMENT_BANK_DEPOSIT
                    GallaCategory.UDHAR_GIVEN -> GallaRegisterCalculator.MOVEMENT_UDHAR_GIVEN
                    GallaCategory.ADVANCE_RETURNED -> GallaRegisterCalculator.MOVEMENT_ADVANCE_RETURNED
                    GallaCategory.CASH_REFUNDS -> GallaRegisterCalculator.MOVEMENT_CUSTOMER_REFUND
                    GallaCategory.SHOP2_CASH_OUT -> GallaRegisterCalculator.MOVEMENT_SHOP2_CASH_OUT
                    else -> GallaRegisterCalculator.MOVEMENT_CASH_ADDED
                }
                selectedTab = 1
                if (cat == GallaCategory.SUPPLIER_REFUND) {
                    editingSupplierRefundLedger = null
                    showSupplierRefundDialog = true
                } else {
                    showAddMovementDialog = true
                }
            },
            onDismiss = { inspectedCategory = null }
        )
    }

    if (showSupplierRefundDialog) {
        SupplierRefundDialog(
            suppliers = suppliers,
            initialLedgerEntry = editingSupplierRefundLedger,
            isSaving = isSavingSupplierRefund || gallaActionInFlight,
            isBn = isBn,
            onSave = { refundId, supplierId, amount, pocket, note, datetimeMs ->
                if (!isSavingSupplierRefund && !gallaActionInFlight) {
                    isSavingSupplierRefund = true
                    viewModel.saveSupplierRefund(
                        refundId = refundId,
                        supplierId = supplierId,
                        amount = amount,
                        pocket = pocket,
                        note = note,
                        datetimeMs = datetimeMs
                    ) { res ->
                        isSavingSupplierRefund = false
                        res.onSuccess {
                            showSupplierRefundDialog = false
                            editingSupplierRefundLedger = null
                            Toast.makeText(
                                context,
                                if (isBn) "সাপ্লায়ার রিফান্ড সংরক্ষিত হয়েছে" else "Supplier refund saved",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "সংরক্ষণ ব্যর্থ হয়েছে" else "Failed to save",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = {
                if (!isSavingSupplierRefund) {
                    showSupplierRefundDialog = false
                    editingSupplierRefundLedger = null
                }
            }
        )
    }

    if (showOldRefundsDialog) {
        OldSupplierRefundsReviewDialog(
            candidates = visibleOldRefundCandidates,
            isBn = isBn,
            suppliers = suppliers,
            isLinking = gallaActionInFlight,
            onLinkGallaRefundToSupplier = { movementId, supplierId ->
                viewModel.linkOldGallaRefundToSupplier(movementId, supplierId) { res ->
                    res.onSuccess {
                        val remaining = oldRefundCandidates.filterNot {
                            it.id == "mv_$movementId" || it.rawId == movementId
                        }
                        oldRefundCandidates = remaining
                        refundScanTrigger++
                        if (remaining.none { it.id !in storeInfoState.reviewedOldSupplierRefundIds }) {
                            showOldRefundsDialog = false
                        }
                        Toast.makeText(
                            context,
                            if (isBn) "সাপ্লায়ার ব্যালেন্স আপডেট হয়েছে (টাকার ব্যালেন্স অপরিবর্তিত)" else "Linked to supplier (only supplier balance updated)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: if (isBn) "লিঙ্ক ব্যর্থ হয়েছে" else "Failed to link",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onMarkReviewed = { candidateId ->
                viewModel.markOldSupplierRefundReviewed(candidateId) { res ->
                    res.onSuccess { syncedNow ->
                        val remaining = oldRefundCandidates.filterNot { it.id == candidateId }
                        oldRefundCandidates = remaining
                        refundScanTrigger++
                        if (remaining.none { it.id !in storeInfoState.reviewedOldSupplierRefundIds }) {
                            showOldRefundsDialog = false
                        }
                        Toast.makeText(
                            context,
                            if (syncedNow) {
                                if (isBn) "সব ডিভাইস থেকে সতর্কতা লুকানো হয়েছে" else "Hidden from warning across all devices"
                            } else {
                                if (isBn) "স্থানীয়ভাবে লুকানো হয়েছে • অনলাইনে সব ডিভাইসে সিঙ্ক হবে" else "Hidden locally • Will sync to all devices when online"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: if (isBn) "চিহ্নিত করতে ব্যর্থ হয়েছে" else "Failed to mark as reviewed",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismiss = { showOldRefundsDialog = false }
        )
    }

    if (showBrokenRefundsDialog) {
        BrokenSupplierRefundsReviewDialog(
            candidates = brokenRefundCandidates,
            isApplying = isApplyingBrokenRefunds || gallaActionInFlight,
            isBn = isBn,
            onApplyRepairs = { selections ->
                if (!isApplyingBrokenRefunds && !gallaActionInFlight) {
                    isApplyingBrokenRefunds = true
                    viewModel.applySupplierRefundRepairs(selections) { res ->
                        isApplyingBrokenRefunds = false
                        res.onSuccess { count ->
                            showBrokenRefundsDialog = false
                            refundScanTrigger++
                            Toast.makeText(
                                context,
                                if (isBn) "$count টি রিফান্ড সংশোধন করা হয়েছে" else "Fixed $count supplier refund(s)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "সংশোধন ব্যর্থ হয়েছে" else "Failed to fix refunds",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { if (!isApplyingBrokenRefunds) showBrokenRefundsDialog = false }
        )
    }

    if (showAddMovementDialog) {
        GallaCashMovementDialog(
            initialMovement = null,
            initialType = addMovementDefaultType,
            customers = customers,
            staffId = staffId,
            staffName = staffName,
            deviceId = StorePreferences.getOrCreateDeviceId(context),
            deviceName = StorePreferences.getDeviceDisplayName(),
            isSaving = isSavingMovement,
            isBn = isBn,
            onSave = { entry ->
                if (!isSavingMovement) {
                    isSavingMovement = true
                    viewModel.addCashDrawerMovement(entry) { res ->
                        isSavingMovement = false
                        res.onSuccess {
                            showAddMovementDialog = false
                            Toast.makeText(
                                context,
                                if (isBn) "ড্রয়ার লেনদেন সংরক্ষিত হয়েছে" else "Drawer movement saved",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "সংরক্ষণ ব্যর্থ হয়েছে" else "Failed to save",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { showAddMovementDialog = false },
            onOpenSupplierRefund = {
                showAddMovementDialog = false
                editingSupplierRefundLedger = null
                showSupplierRefundDialog = true
            }
        )
    }

    if (showReconcileCreditsDialog) {
        GallaReconcileCustomerCreditsDialog(
            isBn = isBn,
            isSubmitting = isReconcilingCredits || gallaActionInFlight,
            onScanMissingCredits = { viewModel.findMissingCustomerCreditsForGalla() },
            onConfirmReconcile = { choices ->
                if (!isReconcilingCredits && !gallaActionInFlight) {
                    isReconcilingCredits = true
                    viewModel.confirmReconcileMissingCustomerCredits(choices) { res ->
                        isReconcilingCredits = false
                        res.onSuccess { count ->
                            showReconcileCreditsDialog = false
                            Toast.makeText(
                                context,
                                if (isBn) {
                                    "$count টি কাস্টমার বাকি গাল্লায় যোগ হয়েছে"
                                } else {
                                    "Added $count missing customer credit(s) to Galla"
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "রিসঙ্ক ব্যর্থ হয়েছে" else "Reconcile failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = {
                if (!isReconcilingCredits) showReconcileCreditsDialog = false
            }
        )
    }

    if (movementToEdit != null) {
        val targetMove = movementToEdit!!
        GallaCashMovementDialog(
            initialMovement = targetMove,
            initialType = targetMove.type,
            customers = customers,
            staffId = staffId,
            staffName = staffName,
            deviceId = StorePreferences.getOrCreateDeviceId(context),
            deviceName = StorePreferences.getDeviceDisplayName(),
            isSaving = isSavingMovement,
            isBn = isBn,
            onSave = { updatedMovement ->
                if (!isSavingMovement) {
                    isSavingMovement = true
                    viewModel.updateCashDrawerMovement(updatedMovement) { res ->
                        isSavingMovement = false
                        res.onSuccess {
                            movementToEdit = null
                            Toast.makeText(
                                context,
                                if (isBn) "ড্রয়ার লেনদেন আপডেট হয়েছে" else "Drawer movement updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "আপডেট ব্যর্থ হয়েছে" else "Update failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { movementToEdit = null }
        )
    }

    if (movementToDelete != null) {
        val target = movementToDelete!!
        val isLinkedSupRefund = target.type.equals(GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND, ignoreCase = true) &&
            ledgerEntries.any {
                !it.isDeleted &&
                    com.example.util.SupplierKhataHelper.isSupplierRefundEntry(it) &&
                    (it.id == target.linkedLedgerId || it.id == target.id)
            }
        AlertDialog(
            onDismissRequest = { movementToDelete = null },
            title = {
                Text(
                    text = if (isLinkedSupRefund) {
                        if (isBn) "সাপ্লায়ার রিফান্ড মুছুন?" else "Delete Supplier Refund?"
                    } else {
                        if (isBn) "লেনদেন মুছুন?" else "Delete Drawer Entry?"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isLinkedSupRefund) {
                        if (isBn) {
                            "₹${formatGallaAmount(target.amount)} (${target.note.ifBlank { "Supplier Refund" }}) মুছে ফেললে সাপ্লায়ারের ব্যালেন্স ও টাকার হিসাব দুটোই আগের অবস্থায় ফিরে যাবে।"
                        } else {
                            "Removing ₹${formatGallaAmount(target.amount)} (${target.note.ifBlank { "Supplier Refund" }}) will reverse both Supplier Khata balance and the money ledger."
                        }
                    } else if (isBn) {
                        "₹${formatGallaAmount(target.amount)} (${target.note.ifBlank { target.type }}) মুছে ফেলতে চান?"
                    } else {
                        "Remove ₹${formatGallaAmount(target.amount)} (${target.note.ifBlank { target.type }}) from today's Galla log?"
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { movementToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCashDrawerMovement(target.id) { res ->
                            movementToDelete = null
                            res.onFailure {
                                Toast.makeText(
                                    context,
                                    it.message ?: if (isBn) "মুছতে ব্যর্থ হয়েছে" else "Delete failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(if (isBn) "মুছুন" else "Delete")
                }
            }
        )
    }

    if (detailClosing != null) {
        val activeDetail = detailClosing!!
        GallaClosingDetailDialog(
            closing = activeDetail,
            isOwnerOrAdmin = isOwnerOrAdmin,
            isPrintingZReport = isPrintingZReport,
            isBn = isBn,
            onPrint = { requestPrintZReport(activeDetail) },
            onShare = { shareZReport(activeDetail) },
            onRecalculate = {
                if (isOwnerOrAdmin) {
                    closingToRecalculate = activeDetail
                }
            },
            onEdit = {
                if (isOwnerOrAdmin) {
                    closingToEdit = activeDetail
                }
            },
            onDelete = {
                if (isOwnerOrAdmin) {
                    closingToDelete = activeDetail
                }
            },
            onDismiss = { detailClosing = null }
        )
    }

    if (isOwnerOrAdmin && closingToRecalculate != null) {
        val targetRecalc = closingToRecalculate!!
        GallaRecalculateClosingDialog(
            closing = targetRecalc,
            isSaving = isUpdatingHistoryClosing,
            isBn = isBn,
            onComputePreview = { preset, openingOverride ->
                viewModel.recalculateHistoricalGallaClosing(
                    existing = targetRecalc,
                    windowPreset = preset,
                    customOpeningFloat = openingOverride
                )
            },
            onApply = { fixedClosing ->
                if (!isUpdatingHistoryClosing) {
                    isUpdatingHistoryClosing = true
                    viewModel.saveCashRegisterClosing(fixedClosing) { res ->
                        isUpdatingHistoryClosing = false
                        res.onSuccess {
                            closingToRecalculate = null
                            if (detailClosing?.id == fixedClosing.id) {
                                detailClosing = fixedClosing
                            }
                            if (lastSavedClosing?.id == fixedClosing.id) {
                                lastSavedClosing = fixedClosing
                            }
                            Toast.makeText(
                                context,
                                if (isBn) "গাল্লা ক্লোজিং পুনরায় মিলিয়ে সংরক্ষণ হয়েছে" else "Galla closing recalculated and saved",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "সংরক্ষণ ব্যর্থ হয়েছে" else "Update failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { closingToRecalculate = null }
        )
    }

    if (isOwnerOrAdmin && closingToEdit != null) {
        val targetClosing = closingToEdit!!
        GallaEditClosingDialog(
            closing = targetClosing,
            isSaving = isUpdatingHistoryClosing,
            isBn = isBn,
            onSave = { updatedClosing ->
                if (!isUpdatingHistoryClosing) {
                    isUpdatingHistoryClosing = true
                    viewModel.saveCashRegisterClosing(updatedClosing) { res ->
                        isUpdatingHistoryClosing = false
                        res.onSuccess {
                            closingToEdit = null
                            if (detailClosing?.id == updatedClosing.id) {
                                detailClosing = updatedClosing
                            }
                            if (lastSavedClosing?.id == updatedClosing.id) {
                                lastSavedClosing = updatedClosing
                            }
                            Toast.makeText(
                                context,
                                if (isBn) "গাল্লা ক্লোজিং আপডেট হয়েছে" else "Galla closing updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "আপডেট ব্যর্থ হয়েছে" else "Update failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            },
            onDismiss = { closingToEdit = null }
        )
    }

    if (isOwnerOrAdmin && closingToDelete != null) {
        val targetClosing = closingToDelete!!
        AlertDialog(
            onDismissRequest = { closingToDelete = null },
            title = {
                Text(
                    text = if (isBn) "গাল্লা ক্লোজিং মুছুন?" else "Delete Galla Closing?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "${targetClosing.shiftDate} তারিখের ₹${formatGallaAmount(targetClosing.countedCash)} ক্লোজিং হিসাব মুছে ফেলতে চান? আগের ক্লোজিং অনুযায়ী ওপেনিং ফ্লোট আপডেট হবে।"
                    } else {
                        "Delete the ${targetClosing.shiftDate} closing record (Counted ₹${formatGallaAmount(targetClosing.countedCash)})? Carried-over float will update automatically."
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { closingToDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCashRegisterClosing(targetClosing) { res ->
                            closingToDelete = null
                            res.onSuccess {
                                if (detailClosing?.id == targetClosing.id) {
                                    detailClosing = null
                                }
                                if (lastSavedClosing?.id == targetClosing.id) {
                                    lastSavedClosing = null
                                }
                                Toast.makeText(
                                    context,
                                    if (isBn) "গাল্লা ক্লোজিং মুছে ফেলা হয়েছে" else "Galla closing deleted",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: if (isBn) "মুছতে ব্যর্থ হয়েছে" else "Delete failed",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("galla_confirm_delete_closing_btn")
                ) {
                    Text(if (isBn) "মুছুন" else "Delete", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = appColors.background,
                tonalElevation = 8.dp,
                modifier = Modifier
                    .adaptiveDialogSurface(compactFillFraction = 0.96f)
                    .fillMaxHeight(if (isTablet) 0.90f else 0.94f)
                    .padding(vertical = 8.dp)
                    .testTag("galla_register_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = appColors.lightGoldTint,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.PointOfSale,
                                        contentDescription = null,
                                        tint = appColors.warningAccent,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBn) "দৈনিক গাল্লা ও ক্যাশ রেজিস্টার" else "Daily Galla & Cash Register",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = adaptiveBodySize(15.5.sp, 17.5.sp),
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isBn) {
                                        "${liveSummary.shiftDate} • ড্রয়ারে থাকার কথা: ₹${formatGallaAmount(liveSummary.expectedCash)}"
                                    } else {
                                        "${liveSummary.shiftDate} • Should Be: ₹${formatGallaAmount(liveSummary.expectedCash)}"
                                    },
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showQuickGuide = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("galla_help_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.HelpOutline,
                                    contentDescription = if (isBn) "ব্যবহারবিধি" else "How Galla works",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = onDismissRequest,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("galla_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = if (isBn) "বন্ধ করুন" else "Close"
                                )
                            }
                        }
                    }

                    // Old unlinked & broken saved supplier refunds banners (read-only until user confirms)
                    if (visibleOldRefundCandidates.isNotEmpty()) {
                        Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            OldSupplierRefundsBanner(
                                count = visibleOldRefundCandidates.size,
                                isBn = isBn,
                                onClick = { showOldRefundsDialog = true },
                                testTag = "galla_old_supplier_refunds_banner"
                            )
                        }
                    }
                    if (brokenRefundCandidates.isNotEmpty()) {
                        Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                            BrokenSupplierRefundsBanner(
                                count = brokenRefundCandidates.size,
                                isBn = isBn,
                                onClick = { showBrokenRefundsDialog = true },
                                testTag = "galla_broken_supplier_refunds_banner"
                            )
                        }
                    }

                    // 3 Mode Tabs: Today's Closing | Movements | History
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = appColors.cardSurface
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = {
                                Text(
                                    text = if (isBn) "আজকের ক্লোজিং" else "Today's Closing",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("galla_tab_count")
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = {
                                Text(
                                    text = if (isBn) {
                                        "ড্রয়ার লেনদেন (${liveSummary.movementsInShift.size})"
                                    } else {
                                        "Movements (${liveSummary.movementsInShift.size})"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("galla_tab_movements")
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = {
                                val activeCount = cashRegisterClosings.count { !it.isDeleted }
                                Text(
                                    text = if (isBn) "পূর্বের হিসাব ($activeCount)" else "History ($activeCount)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("galla_tab_history")
                        )
                    }

                    when (selectedTab) {
                        0 -> {
                            GallaStepProgressBar(
                                currentStep = currentStep,
                                isBn = isBn,
                                onSelectStep = { currentStep = it }
                            )

                            val reviewPane: @Composable () -> Unit = {
                                GallaReviewStepPane(
                                    summary = liveSummary,
                                    openingFloatOverrideText = openingFloatOverrideText,
                                    isBn = isBn,
                                    onOpeningFloatTextChange = { raw ->
                                        openingFloatOverrideText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onInspectCategory = { category -> inspectedCategory = category },
                                    onOpenMovementsTab = { selectedTab = 1 },
                                    onNextStep = { currentStep = 1 },
                                    onAddCustomerCreditClick = {
                                        addMovementDefaultType = GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN
                                        showAddMovementDialog = true
                                    }
                                )
                            }

                            val countPane: @Composable () -> Unit = {
                                GallaCountCashStepPane(
                                    entryMode = cashEntryMode,
                                    directTotalText = directTotalText,
                                    denomCounts = denomCounts,
                                    coinsText = coinsText,
                                    expectedCash = liveSummary.expectedCash,
                                    countedCash = countedCash,
                                    hasEnteredCountedCash = hasEnteredCountedCash,
                                    variance = variance,
                                    varianceStatus = varianceStatus,
                                    isBn = isBn,
                                    onEntryModeChange = { nextMode ->
                                        if (nextMode == GallaCashEntryMode.DIRECT_TOTAL &&
                                            cashEntryMode == GallaCashEntryMode.DENOMINATIONS
                                        ) {
                                            val currentNoteTotal = GallaDenominationCount(
                                                counts = denomCounts.toMap(),
                                                coinsRupees = coinsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                                                entryMode = GallaCashEntryMode.DENOMINATIONS
                                            ).totalCounted
                                            if (currentNoteTotal > 0.005 && directTotalText.isBlank()) {
                                                directTotalText = formatGallaAmount(currentNoteTotal)
                                            }
                                        }
                                        cashEntryMode = nextMode
                                    },
                                    onDirectTotalChange = { raw ->
                                        directTotalText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onCoinsChange = { raw ->
                                        val cleaned = raw.filter { it.isDigit() || it == '.' }
                                        coinsText = cleaned
                                        if (cleaned.isNotBlank()) hasInteractedWithDenoms = true
                                    },
                                    onDenomInteracted = { interacted ->
                                        hasInteractedWithDenoms = interacted
                                    },
                                    onBackToReview = { currentStep = 0 },
                                    onNextStep = { currentStep = 2 }
                                )
                            }

                            val handoverClosePane: @Composable () -> Unit = {
                                GallaHandoverCloseStepPane(
                                    expectedCash = liveSummary.expectedCash,
                                    countedCash = countedCash,
                                    hasEnteredCountedCash = hasEnteredCountedCash,
                                    variance = variance,
                                    varianceStatus = varianceStatus,
                                    retainedFloatText = retainedFloatText,
                                    moveToReserveText = moveToReserveText,
                                    handToOwnerText = handToOwnerText,
                                    retainedCappedWarning = retainedCappedWarning,
                                    allocation = closingAllocation,
                                    selectedVarianceReason = selectedVarianceReason,
                                    closingNotes = closingNotes,
                                    isSavingClosing = isSavingClosing || gallaActionInFlight,
                                    isPrintingZReport = isPrintingZReport,
                                    lastSavedClosing = lastSavedClosing ?: liveSummary.latestClosingToday,
                                    isBn = isBn,
                                    creditGivenTodayTotal = liveSummary.creditGivenTodayTotal,
                                    creditSalesTotal = liveSummary.creditSalesTotal,
                                    manualCreditGoodsTotal = liveSummary.manualCreditGoodsTotal,
                                    udharGivenTotal = liveSummary.udharGivenTotal,
                                    onRetainedFloatChange = { raw ->
                                        hasUserEditedSplit = true
                                        val cleaned = raw.filter { it.isDigit() || it == '.' }
                                        val parsed = cleaned.toDoubleOrNull()
                                        if (parsed != null && parsed > countedCash + 0.005) {
                                            retainedFloatText = formatGallaAmount(countedCash)
                                            retainedCappedWarning = true
                                        } else {
                                            retainedFloatText = cleaned
                                            retainedCappedWarning = false
                                        }
                                    },
                                    onMoveToReserveChange = { raw ->
                                        hasUserEditedSplit = true
                                        moveToReserveText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onHandToOwnerChange = { raw ->
                                        hasUserEditedSplit = true
                                        handToOwnerText = raw.filter { it.isDigit() || it == '.' }
                                    },
                                    onFillRemainingToReserve = {
                                        hasUserEditedSplit = true
                                        val next = BillDiscountCalculator.round2(
                                            (reserveInput + closingAllocation.remainingUnallocated).coerceAtLeast(0.0)
                                        )
                                        moveToReserveText = formatGallaAmount(next)
                                    },
                                    onFillRemainingToOwner = {
                                        hasUserEditedSplit = true
                                        val next = BillDiscountCalculator.round2(
                                            (ownerInput + closingAllocation.remainingUnallocated).coerceAtLeast(0.0)
                                        )
                                        handToOwnerText = formatGallaAmount(next)
                                    },
                                    onSelectVarianceReason = { reason ->
                                        selectedVarianceReason = reason
                                    },
                                    onNotesChange = { closingNotes = it },
                                    onBackToCount = { currentStep = 1 },
                                    onCloseRegister = {
                                        if (!hasEnteredCountedCash) {
                                            Toast.makeText(
                                                context,
                                                if (isBn) {
                                                    "প্রথমে হাতে গোনা নগদ টাকা লিখুন (খালি থাকলে 0 লিখুন)"
                                                } else {
                                                    "Please enter counted cash first (type 0 if drawer is empty)"
                                                },
                                                Toast.LENGTH_LONG
                                            ).show()
                                            return@GallaHandoverCloseStepPane
                                        }
                                        if (!closingAllocation.isBalanced) {
                                            Toast.makeText(
                                                context,
                                                if (isBn) {
                                                    "রাখা + রিজার্ভ + মালিক অবশ্যই গোনা টাকার সমান হতে হবে"
                                                } else {
                                                    "Keep + Reserve + Owner must equal Counted cash"
                                                },
                                                Toast.LENGTH_LONG
                                            ).show()
                                            return@GallaHandoverCloseStepPane
                                        }
                                        if (closingAllocation.requiresVarianceReason && !closingAllocation.isVarianceReasonProvided) {
                                            Toast.makeText(
                                                context,
                                                if (isBn) {
                                                    "টাকার হিসাবে পার্থক্য থাকলে কারণ নির্বাচন আবশ্যিক"
                                                } else {
                                                    "Please select a reason for the cash difference"
                                                },
                                                Toast.LENGTH_LONG
                                            ).show()
                                            return@GallaHandoverCloseStepPane
                                        }
                                        if (!isSavingClosing && !gallaActionInFlight) {
                                            isSavingClosing = true
                                            val record = buildClosingFromCurrentInputs()
                                            viewModel.saveCashRegisterClosingWithTransfer(record) { res ->
                                                isSavingClosing = false
                                                res.onSuccess {
                                                    lastSavedClosing = record
                                                    Toast.makeText(
                                                        context,
                                                        if (isBn) "আজকের গাল্লা সফলভাবে বন্ধ হয়েছে" else "Today's Galla register closed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }.onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        err.message ?: if (isBn) "সংরক্ষণ ব্যর্থ হয়েছে" else "Save failed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        }
                                    },
                                    onPrintReport = {
                                        val target = lastSavedClosing ?: buildClosingFromCurrentInputs()
                                        requestPrintZReport(target)
                                    },
                                    onShareReport = {
                                        val target = lastSavedClosing ?: buildClosingFromCurrentInputs()
                                        shareZReport(target)
                                    }
                                )
                            }

                            if (isExpanded && currentStep > 0) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(0.95f)
                                            .verticalScroll(rememberScrollState())
                                            .padding(bottom = 14.dp)
                                    ) {
                                        reviewPane()
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1.05f)
                                            .verticalScroll(rememberScrollState())
                                            .padding(bottom = 14.dp)
                                    ) {
                                        if (currentStep == 1) countPane() else handoverClosePane()
                                    }
                                }
                            } else {
                                AnimatedContent(
                                    targetState = currentStep,
                                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                                    label = "galla_step_transition",
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) { step ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                            .padding(bottom = 16.dp)
                                    ) {
                                        when (step) {
                                            0 -> reviewPane()
                                            1 -> countPane()
                                            else -> handoverClosePane()
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            GallaMovementsTabPane(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                movements = liveSummary.movementsInShift,
                                isBn = isBn,
                                onOpenAddMovementDialog = {
                                    addMovementDefaultType = GallaRegisterCalculator.MOVEMENT_CASH_ADDED
                                    showAddMovementDialog = true
                                },
                                onOpenAddCustomerCreditDialog = {
                                    addMovementDefaultType = GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN
                                    showAddMovementDialog = true
                                },
                                onOpenReconcileCreditsDialog = {
                                    showReconcileCreditsDialog = true
                                },
                                onRequestEdit = { mv ->
                                    if (mv.type.equals(GallaRegisterCalculator.MOVEMENT_SUPPLIER_REFUND, ignoreCase = true)) {
                                        val linkedId = mv.linkedLedgerId.trim().ifBlank { mv.id }
                                        val linkedLedger = ledgerEntries.firstOrNull {
                                            !it.isDeleted &&
                                                com.example.util.SupplierKhataHelper.isSupplierRefundEntry(it) &&
                                                (it.id == linkedId || it.id == mv.id)
                                        }
                                        if (linkedLedger != null) {
                                            editingSupplierRefundLedger = linkedLedger
                                            showSupplierRefundDialog = true
                                        } else {
                                            movementToEdit = mv
                                        }
                                    } else {
                                        movementToEdit = mv
                                    }
                                },
                                onRequestDelete = { movementToDelete = it }
                            )
                        }

                        else -> {
                            GallaClosingHistoryTabPane(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                closings = cashRegisterClosings,
                                movements = cashDrawerMovements,
                                expenses = expenses,
                                searchQuery = historySearchQuery,
                                selectedFilter = historyFilter,
                                isOwnerOrAdmin = isOwnerOrAdmin,
                                isPrintingZReport = isPrintingZReport,
                                isBn = isBn,
                                onSearchQueryChange = { historySearchQuery = it },
                                onFilterChange = { historyFilter = it },
                                onOpenDetail = { detailClosing = it },
                                onRecalculateClosing = {
                                    if (isOwnerOrAdmin) closingToRecalculate = it
                                },
                                onEditClosing = {
                                    if (isOwnerOrAdmin) closingToEdit = it
                                },
                                onDeleteClosing = {
                                    if (isOwnerOrAdmin) closingToDelete = it
                                },
                                onPrintClosing = { requestPrintZReport(it) },
                                onShareClosing = { shareZReport(it) }
                            )
                        }
                    }
                }
            }
        }
    }
}
