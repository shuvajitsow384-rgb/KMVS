package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthManager
import com.example.data.auth.UserRole
import com.example.data.model.CashLedgerEntry
import com.example.ui.i18n.LanguageManager
import com.example.ui.screens.StorePreferences
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.BillDiscountCalculator
import com.example.util.CashPocket
import com.example.util.GallaLedgerSummary
import com.example.util.GallaRegisterCalculator
import com.example.util.LedgerDirection
import com.example.util.OwnerPayoutCalculator
import com.example.util.OwnerPayoutEntry
import com.example.util.OwnerPayoutPeriod
import com.example.util.OwnerPayoutSource
import com.example.util.OwnerPayoutSummary
import com.example.util.RecalculatedPocketBalancesPreview
import com.example.util.StaffAccessEngine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MoneyOverviewDialog(
    viewModel: StoreViewModel,
    liveGallaSummary: GallaLedgerSummary,
    onOpenGallaRegister: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()

    val authCurrentUser by AuthManager.getInstance(context).currentUser.collectAsState()
    val activeStaffId by viewModel.activeStaffId.collectAsState()
    val activeStaffName by viewModel.activeStaffName.collectAsState()
    val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
    val isOwnerActive = activeStaffId == StaffAccessEngine.OWNER_PROFILE_ID
    val isAdminAuth = authCurrentUser == null ||
        authCurrentUser?.role == UserRole.ADMIN ||
        authCurrentUser?.isPermanentAdmin == true
    val isOwner = (isOwnerActive && isAdminAuth) || ownerTempUnlocked

    val cashBalances by viewModel.cashBalances.collectAsState()
    val shiftCashLedger by viewModel.cashLedgerEntries.collectAsState()
    val ledgerEntries by viewModel.ledgerEntries.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val storeInfoState by com.example.data.store.StoreInfoManager.state.collectAsState()
    val isActionInFlight by viewModel.gallaActionInFlight.collectAsState()

    val drawerCash = BillDiscountCalculator.round2(liveGallaSummary.expectedCash)
    val reserveCash = BillDiscountCalculator.round2(cashBalances?.reserveBalance ?: 0.0)
    val bankCash = BillDiscountCalculator.round2(cashBalances?.bankBalance ?: 0.0)
    val totalBusinessMoney = BillDiscountCalculator.round2(drawerCash + reserveCash + bankCash)
    val udharToCollect = remember(customers) {
        BillDiscountCalculator.round2(
            customers.filter { !it.isDeleted && it.balance > 0.005 }.sumOf { it.balance }
        )
    }

    var selectedPocket by remember { mutableStateOf(CashPocket.DRAWER) }
    var showOwnerPayoutsPane by remember { mutableStateOf(false) }
    var selectedOwnerPeriod by remember { mutableStateOf(OwnerPayoutPeriod.ALL_TIME) }
    var pocketLedgerEntries by remember { mutableStateOf<List<CashLedgerEntry>>(emptyList()) }
    var isLoadingLedger by remember { mutableStateOf(false) }

    val ownerPayoutSummary = remember(
        cashRegisterClosings,
        cashDrawerMovements,
        expenses,
        selectedOwnerPeriod,
        isBn
    ) {
        OwnerPayoutCalculator.calculate(
            closings = cashRegisterClosings,
            movements = cashDrawerMovements,
            expenses = expenses,
            period = selectedOwnerPeriod,
            isBn = isBn
        )
    }

    var pocketForOpening by remember { mutableStateOf<CashPocket?>(null) }
    var isLoadingRecalc by remember { mutableStateOf(false) }
    var recalcPreview by remember { mutableStateOf<RecalculatedPocketBalancesPreview?>(null) }
    var showAddCustomerCreditDialog by remember { mutableStateOf(false) }
    var isSavingCustomerCredit by remember { mutableStateOf(false) }
    var showReconcileCreditsDialog by remember { mutableStateOf(false) }
    var isReconcilingCredits by remember { mutableStateOf(false) }
    var showSupplierRefundDialog by remember { mutableStateOf(false) }
    var isSavingSupplierRefund by remember { mutableStateOf(false) }
    var oldRefundCandidates by remember { mutableStateOf<List<com.example.util.OldSupplierRefundCandidate>>(emptyList()) }
    var showOldRefundsDialog by remember { mutableStateOf(false) }
    var brokenRefundCandidates by remember { mutableStateOf<List<com.example.util.BrokenSupplierRefundCandidate>>(emptyList()) }
    var showBrokenRefundsDialog by remember { mutableStateOf(false) }
    var isApplyingBrokenRefunds by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(
        refreshTrigger,
        shiftCashLedger,
        ledgerEntries,
        cashDrawerMovements,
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

    val drawerShiftEntries = remember(liveGallaSummary, isBn) {
        GallaRegisterCalculator.buildCurrentShiftDrawerLedgerEntries(liveGallaSummary, isBn)
    }

    LaunchedEffect(selectedPocket, shiftCashLedger.size, refreshTrigger) {
        if (selectedPocket == CashPocket.DRAWER) {
            isLoadingLedger = false
            return@LaunchedEffect
        }
        isLoadingLedger = true
        val fetched = runCatching { viewModel.loadPocketLedgerHistory(selectedPocket.key) }
            .getOrElse {
                shiftCashLedger.filter {
                    !it.isDeleted && it.pocket.equals(selectedPocket.key, ignoreCase = true)
                }.sortedByDescending { it.createdAt }
            }
        pocketLedgerEntries = fetched
        isLoadingLedger = false
    }

    val displayedLedgerEntries = if (selectedPocket == CashPocket.DRAWER) drawerShiftEntries else pocketLedgerEntries
    val displayedLedgerLoading = if (selectedPocket == CashPocket.DRAWER) false else isLoadingLedger

    if (pocketForOpening != null) {
        val targetPocket = pocketForOpening!!
        SetPocketOpeningBalanceDialog(
            pocket = targetPocket,
            isSaving = isActionInFlight,
            isBn = isBn,
            onConfirm = { amount ->
                viewModel.setPocketOpeningBalance(targetPocket.key, amount) { res ->
                    res.onSuccess {
                        pocketForOpening = null
                        selectedPocket = targetPocket
                        refreshTrigger++
                        Toast.makeText(
                            context,
                            if (isBn) "প্রারম্ভিক ব্যালেন্স সংরক্ষিত হয়েছে" else "Opening balance saved",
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
            },
            onDismiss = { if (!isActionInFlight) pocketForOpening = null }
        )
    }

    if (recalcPreview != null) {
        val preview = recalcPreview!!
        RecalculateBalancesPreviewDialog(
            preview = preview,
            isSaving = isActionInFlight,
            isBn = isBn,
            onConfirmSave = {
                viewModel.applyRecalculateCashBalances(preview) { res ->
                    res.onSuccess {
                        recalcPreview = null
                        refreshTrigger++
                        Toast.makeText(
                            context,
                            if (isBn) "পুনরায় হিসাব সংরক্ষিত হয়েছে" else "Recalculated balances saved",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: if (isBn) "সংরক্ষণ ব্যর্থ হয়েছে" else "Save failed",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismiss = { if (!isActionInFlight) recalcPreview = null }
        )
    }

    if (showAddCustomerCreditDialog) {
        GallaCashMovementDialog(
            initialMovement = null,
            initialType = GallaRegisterCalculator.MOVEMENT_CREDIT_GIVEN,
            customers = customers,
            staffId = activeStaffId,
            staffName = activeStaffName,
            deviceId = StorePreferences.getOrCreateDeviceId(context),
            deviceName = StorePreferences.getDeviceDisplayName(),
            isSaving = isSavingCustomerCredit || isActionInFlight,
            isBn = isBn,
            onSave = { entry ->
                if (!isSavingCustomerCredit && !isActionInFlight) {
                    isSavingCustomerCredit = true
                    viewModel.addCashDrawerMovement(entry) { res ->
                        isSavingCustomerCredit = false
                        res.onSuccess {
                            showAddCustomerCreditDialog = false
                            refreshTrigger++
                            Toast.makeText(
                                context,
                                if (isBn) {
                                    "কাস্টমার খাতা ও গাল্লায় বাকি সংরক্ষিত হয়েছে"
                                } else {
                                    "Customer credit saved to Khata & Galla"
                                },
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
            onDismiss = { if (!isSavingCustomerCredit) showAddCustomerCreditDialog = false },
            onOpenSupplierRefund = {
                showAddCustomerCreditDialog = false
                showSupplierRefundDialog = true
            }
        )
    }

    if (showSupplierRefundDialog) {
        SupplierRefundDialog(
            suppliers = suppliers,
            isSaving = isSavingSupplierRefund || isActionInFlight,
            isBn = isBn,
            onSave = { refundId, supplierId, amount, pocket, note, datetimeMs ->
                if (!isSavingSupplierRefund && !isActionInFlight) {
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
                            refreshTrigger++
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
            onDismiss = { if (!isSavingSupplierRefund) showSupplierRefundDialog = false }
        )
    }

    if (showOldRefundsDialog) {
        OldSupplierRefundsReviewDialog(
            candidates = visibleOldRefundCandidates,
            isBn = isBn,
            suppliers = suppliers,
            isLinking = isActionInFlight,
            onLinkGallaRefundToSupplier = { movementId, supplierId ->
                viewModel.linkOldGallaRefundToSupplier(movementId, supplierId) { res ->
                    res.onSuccess {
                        val remaining = oldRefundCandidates.filterNot {
                            it.id == "mv_$movementId" || it.rawId == movementId
                        }
                        oldRefundCandidates = remaining
                        refreshTrigger++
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
                        refreshTrigger++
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
            isApplying = isApplyingBrokenRefunds || isActionInFlight,
            isBn = isBn,
            onApplyRepairs = { selections ->
                if (!isApplyingBrokenRefunds && !isActionInFlight) {
                    isApplyingBrokenRefunds = true
                    viewModel.applySupplierRefundRepairs(selections) { res ->
                        isApplyingBrokenRefunds = false
                        res.onSuccess { count ->
                            showBrokenRefundsDialog = false
                            refreshTrigger++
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

    if (showReconcileCreditsDialog) {
        GallaReconcileCustomerCreditsDialog(
            isBn = isBn,
            isSubmitting = isReconcilingCredits || isActionInFlight,
            onScanMissingCredits = { viewModel.findMissingCustomerCreditsForGalla() },
            onConfirmReconcile = { choices ->
                if (!isReconcilingCredits && !isActionInFlight) {
                    isReconcilingCredits = true
                    viewModel.confirmReconcileMissingCustomerCredits(choices) { res ->
                        isReconcilingCredits = false
                        res.onSuccess { count ->
                            showReconcileCreditsDialog = false
                            refreshTrigger++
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
            onDismiss = { if (!isReconcilingCredits) showReconcileCreditsDialog = false }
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
                    .testTag("money_overview_dialog")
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
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBn) "ব্যবসার টাকার হিসাব" else "Money Overview",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = adaptiveBodySize(16.sp, 18.sp),
                                    color = appColors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isBn) {
                                        "ড্রয়ার + রিজার্ভ + UPI/ব্যাংক • কার্ডে ট্যাপ করে খাতা দেখুন"
                                    } else {
                                        "Drawer + Reserve + UPI/Bank • Tap any pocket to view ledger"
                                    },
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("money_overview_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isBn) "বন্ধ করুন" else "Close"
                            )
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        val isWideTwoPane = maxWidth >= 600.dp

                        val pocketsSection: @Composable (Modifier) -> Unit = { paneMod ->
                            Column(
                                modifier = paneMod,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // TOTAL BUSINESS MONEY Hero Card
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("money_overview_total_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (isBn) "মোট ব্যবসার টাকা (TOTAL BUSINESS MONEY)" else "TOTAL BUSINESS MONEY",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            letterSpacing = 0.5.sp
                                        )
                                        Text(
                                            text = "₹${formatGallaAmount(totalBusinessMoney)}",
                                            fontSize = 28.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = appColors.textPrimary
                                        )
                                        Text(
                                            text = if (isBn) {
                                                "ড্রয়ার (₹${formatGallaAmount(drawerCash)}) + রিজার্ভ (₹${formatGallaAmount(reserveCash)}) + ব্যাংক (₹${formatGallaAmount(bankCash)})"
                                            } else {
                                                "Drawer (₹${formatGallaAmount(drawerCash)}) + Reserve (₹${formatGallaAmount(reserveCash)}) + Bank (₹${formatGallaAmount(bankCash)})"
                                            },
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }

                                OldSupplierRefundsBanner(
                                    count = visibleOldRefundCandidates.size,
                                    isBn = isBn,
                                    onClick = { showOldRefundsDialog = true },
                                    testTag = "money_old_supplier_refunds_banner"
                                )

                                BrokenSupplierRefundsBanner(
                                    count = brokenRefundCandidates.size,
                                    isBn = isBn,
                                    onClick = { showBrokenRefundsDialog = true },
                                    testTag = "money_broken_supplier_refunds_banner"
                                )

                                // Pocket 1: Drawer Cash
                                PocketBalanceCard(
                                    title = if (isBn) "ড্রয়ার ক্যাশ (দৈনিক গাল্লা)" else "Drawer Cash",
                                    subtitle = if (isBn) "চলতি শিফট • শুরুর খুচরো + জমা − খরচ" else "Current shift • Opening + In − Out",
                                    amount = drawerCash,
                                    icon = Icons.Default.PointOfSale,
                                    accentColor = appColors.warningAccent,
                                    bgTint = appColors.lightGoldTint,
                                    selected = !showOwnerPayoutsPane && selectedPocket == CashPocket.DRAWER,
                                    isNegativeWarning = drawerCash < -0.005,
                                    testTag = "money_pocket_DRAWER",
                                    onClick = {
                                        showOwnerPayoutsPane = false
                                        selectedPocket = CashPocket.DRAWER
                                    },
                                    actionsContent = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onOpenGallaRegister,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("money_open_galla_btn")
                                            ) {
                                                Text(
                                                    text = if (isBn) "দৈনিক গাল্লা" else "Open Daily Galla",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { showAddCustomerCreditDialog = true },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("money_add_customer_credit_btn")
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBn) "কাস্টমার বাকি" else "Customer Credit",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                )

                                // Pocket 2: Reserve Cash
                                PocketBalanceCard(
                                    title = if (isBn) "রিজার্ভ ক্যাশ (সেফ)" else "Reserve Cash",
                                    subtitle = if (isBn) "মহাজন পেমেন্ট ও বড় কেনাকাটার নগদ" else "Cash kept aside for suppliers & purchases",
                                    amount = reserveCash,
                                    icon = Icons.Default.Savings,
                                    accentColor = appColors.successGreen,
                                    bgTint = appColors.lightGreenTint,
                                    selected = !showOwnerPayoutsPane && selectedPocket == CashPocket.RESERVE,
                                    isNegativeWarning = reserveCash < -0.005,
                                    testTag = "money_pocket_RESERVE",
                                    onClick = {
                                        showOwnerPayoutsPane = false
                                        selectedPocket = CashPocket.RESERVE
                                    }
                                )

                                // Pocket 3: UPI / Bank Balance
                                val bankOpeningSet = cashBalances?.bankOpeningSet == true
                                PocketBalanceCard(
                                    title = if (isBn) "UPI / ব্যাংক ব্যালেন্স" else "UPI / Bank Balance",
                                    subtitle = if (isBn) "UPI বিক্রি ও জমা অটো যোগ, পেমেন্ট বাদ" else "Auto tracks UPI sales, bank transfers & withdrawals",
                                    amount = bankCash,
                                    icon = Icons.Default.AccountBalance,
                                    accentColor = appColors.infoAccent,
                                    bgTint = appColors.infoTint,
                                    selected = !showOwnerPayoutsPane && selectedPocket == CashPocket.BANK,
                                    isNegativeWarning = false,
                                    testTag = "money_pocket_BANK",
                                    onClick = {
                                        showOwnerPayoutsPane = false
                                        selectedPocket = CashPocket.BANK
                                    },
                                    actionsContent = if (!bankOpeningSet) {
                                        {
                                            OutlinedButton(
                                                onClick = { pocketForOpening = CashPocket.BANK },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("money_bank_set_opening_btn")
                                            ) {
                                                Text(
                                                    text = if (isBn) "ওপেনিং ব্যালেন্স" else "Set Opening",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    } else null
                                )

                                // Separately below total: Udhar to collect (NOT included in total)
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, appColors.cardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("money_overview_udhar_card")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isBn) "কাস্টমারের কাছে বাকি (উধার)" else "Udhar to Collect",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = appColors.textPrimary
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = appColors.subtleSurface,
                                                    modifier = Modifier.padding(top = 4.dp)
                                                ) {
                                                    Text(
                                                        text = if (isBn) "মোট টাকার হিসাবে ধরা হয়নি" else "Not included in total",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = appColors.textMuted,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "₹${formatGallaAmount(udharToCollect)}",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 17.sp,
                                                color = appColors.dangerAccent
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { showAddCustomerCreditDialog = true },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("money_udhar_add_credit_btn")
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBn) "বাকি যোগ করুন" else "Add Credit",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { showReconcileCreditsDialog = true },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("money_reconcile_credits_btn")
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBn) "বাকি মেলাও" else "Reconcile",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                // Separately below Udhar: Given to Owner (NOT included in total)
                                Surface(
                                    onClick = { showOwnerPayoutsPane = true },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (showOwnerPayoutsPane) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        appColors.elevatedSurface
                                    },
                                    border = BorderStroke(
                                        width = if (showOwnerPayoutsPane) 2.dp else 1.dp,
                                        color = if (showOwnerPayoutsPane) MaterialTheme.colorScheme.primary else appColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("money_overview_owner_payouts_card")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Default.Person,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(19.dp)
                                                        )
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (isBn) "মালিককে দেওয়া টাকা" else "Given to Owner",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = appColors.textPrimary
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = appColors.subtleSurface,
                                                        modifier = Modifier.padding(top = 3.dp)
                                                    ) {
                                                        Text(
                                                            text = if (isBn) "মোট টাকার হিসাবে ধরা হয়নি" else "Not included in total",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = appColors.textMuted,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "₹${formatGallaAmount(ownerPayoutSummary.totalAmount)}",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 17.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        val periodTag = when (selectedOwnerPeriod) {
                                            OwnerPayoutPeriod.ALL_TIME -> if (isBn) "সব সময়" else "All Time"
                                            OwnerPayoutPeriod.TODAY -> if (isBn) "আজ" else "Today"
                                            OwnerPayoutPeriod.THIS_MONTH -> if (isBn) "এই মাস" else "This Month"
                                        }
                                        Text(
                                            text = if (isBn) {
                                                "$periodTag • ক্লোজিং ₹${formatGallaAmount(ownerPayoutSummary.closingHandoversTotal)} + তোলা ₹${formatGallaAmount(ownerPayoutSummary.personalWithdrawalsTotal)}"
                                            } else {
                                                "$periodTag • Closings ₹${formatGallaAmount(ownerPayoutSummary.closingHandoversTotal)} + Withdrawals ₹${formatGallaAmount(ownerPayoutSummary.personalWithdrawalsTotal)}"
                                            },
                                            fontSize = 11.sp,
                                            color = appColors.textSecondary
                                        )
                                    }
                                }

                                if (isOwner) {
                                    OutlinedButton(
                                        onClick = {
                                            if (isLoadingRecalc || isActionInFlight) return@OutlinedButton
                                            isLoadingRecalc = true
                                            scope.launch {
                                                val res = viewModel.previewRecalculateCashBalances()
                                                isLoadingRecalc = false
                                                res.onSuccess { preview ->
                                                    recalcPreview = preview
                                                }.onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        err.message ?: if (isBn) "হিসাব করা যায়নি" else "Failed to recalculate",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        },
                                        enabled = !isLoadingRecalc && !isActionInFlight,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("money_recalculate_balances_btn")
                                    ) {
                                        if (isLoadingRecalc) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isLoadingRecalc) {
                                                if (isBn) "খাতা যাচাই হচ্ছে..." else "Checking ledger entries..."
                                            } else {
                                                if (isBn) "ব্যালেন্স পুনরায় হিসাব করুন (Owner)" else "Recalculate balances"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (isWideTwoPane) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                pocketsSection(
                                    Modifier
                                        .weight(0.48f)
                                        .fillMaxHeight()
                                        .verticalScroll(rememberScrollState())
                                )
                                if (showOwnerPayoutsPane) {
                                    OwnerPayoutLedgerPane(
                                        summary = ownerPayoutSummary,
                                        selectedPeriod = selectedOwnerPeriod,
                                        onPeriodChange = { selectedOwnerPeriod = it },
                                        isBn = isBn,
                                        modifier = Modifier
                                            .weight(0.52f)
                                            .fillMaxHeight()
                                    )
                                } else {
                                    PocketLedgerEntriesPane(
                                        pocket = selectedPocket,
                                        entries = displayedLedgerEntries,
                                        isLoading = displayedLedgerLoading,
                                        liveGallaSummary = liveGallaSummary,
                                        isBn = isBn,
                                        modifier = Modifier
                                            .weight(0.52f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item {
                                    pocketsSection(Modifier.fillMaxWidth())
                                }
                                if (showOwnerPayoutsPane) {
                                    item {
                                        OwnerPayoutLedgerHeaderAndSummary(
                                            summary = ownerPayoutSummary,
                                            selectedPeriod = selectedOwnerPeriod,
                                            onPeriodChange = { selectedOwnerPeriod = it },
                                            isBn = isBn
                                        )
                                    }
                                    if (ownerPayoutSummary.entries.isEmpty()) {
                                        item {
                                            EmptyOwnerPayoutsState(isBn)
                                        }
                                    } else {
                                        items(ownerPayoutSummary.entries, key = { it.id }) { entry ->
                                            OwnerPayoutEntryCard(entry = entry, isBn = isBn)
                                        }
                                    }
                                } else {
                                    item {
                                        PocketLedgerHeaderRow(
                                            pocket = selectedPocket,
                                            entryCount = displayedLedgerEntries.size,
                                            isLoading = displayedLedgerLoading,
                                            isBn = isBn
                                        )
                                    }
                                    if (selectedPocket == CashPocket.DRAWER) {
                                        item {
                                            DrawerShiftReconciliationStrip(
                                                summary = liveGallaSummary,
                                                isBn = isBn
                                            )
                                        }
                                    }
                                    if (displayedLedgerEntries.isEmpty() && !displayedLedgerLoading) {
                                        item {
                                            EmptyPocketLedgerState(selectedPocket, isBn)
                                        }
                                    } else {
                                        items(displayedLedgerEntries, key = { it.id }) { entry ->
                                            CashLedgerEntryRowCard(entry = entry, isBn = isBn)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PocketBalanceCard(
    title: String,
    subtitle: String,
    amount: Double,
    icon: ImageVector,
    accentColor: Color,
    bgTint: Color,
    selected: Boolean,
    isNegativeWarning: Boolean,
    testTag: String,
    onClick: () -> Unit,
    actionsContent: @Composable (() -> Unit)? = null
) {
    val appColors = MaterialTheme.appColors
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) bgTint.copy(alpha = 0.6f) else appColors.cardSurface
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) accentColor else appColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bgTint,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = appColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            fontSize = 11.sp,
                            color = appColors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "₹${formatGallaAmount(amount)}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = if (isNegativeWarning) appColors.dangerAccent else appColors.textPrimary
                )
            }
            if (actionsContent != null) {
                actionsContent()
            }
        }
    }
}

@Composable
private fun PocketLedgerHeaderRow(
    pocket: CashPocket,
    entryCount: Int,
    isLoading: Boolean,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    val pocketLabel = when (pocket) {
        CashPocket.DRAWER -> if (isBn) "ড্রয়ার ক্যাশ খাতা" else "Drawer Cash Ledger"
        CashPocket.RESERVE -> if (isBn) "রিজার্ভ ক্যাশ খাতা" else "Reserve Cash Ledger"
        CashPocket.BANK -> if (isBn) "UPI / ব্যাংক খাতা" else "UPI / Bank Ledger"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$pocketLabel ($entryCount)",
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = appColors.textPrimary
        )
        if (isLoading) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PocketLedgerEntriesPane(
    pocket: CashPocket,
    entries: List<CashLedgerEntry>,
    isLoading: Boolean,
    liveGallaSummary: GallaLedgerSummary,
    isBn: Boolean,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = modifier.testTag("money_overview_ledger_pane")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PocketLedgerHeaderRow(
                pocket = pocket,
                entryCount = entries.size,
                isLoading = isLoading,
                isBn = isBn
            )
            if (pocket == CashPocket.DRAWER) {
                DrawerShiftReconciliationStrip(
                    summary = liveGallaSummary,
                    isBn = isBn
                )
            }
            HorizontalDivider(color = appColors.divider)
            if (entries.isEmpty() && !isLoading) {
                EmptyPocketLedgerState(pocket, isBn)
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        CashLedgerEntryRowCard(entry = entry, isBn = isBn)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerShiftReconciliationStrip(
    summary: GallaLedgerSummary,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = appColors.lightGoldTint,
        border = BorderStroke(1.dp, appColors.accentGold.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("money_drawer_reconcile_strip")
    ) {
        Text(
            text = if (isBn) {
                "চলতি শিফট (${summary.shiftDate}): ওপেনিং ₹${formatGallaAmount(summary.openingFloat)} + জমা ₹${formatGallaAmount(summary.totalCashIn)} − খরচ ₹${formatGallaAmount(summary.totalCashOut)} = ₹${formatGallaAmount(summary.expectedCash)}"
            } else {
                "Current shift (${summary.shiftDate}): Opening ₹${formatGallaAmount(summary.openingFloat)} + In ₹${formatGallaAmount(summary.totalCashIn)} − Out ₹${formatGallaAmount(summary.totalCashOut)} = ₹${formatGallaAmount(summary.expectedCash)}"
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = appColors.warningAccent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun EmptyPocketLedgerState(
    pocket: CashPocket,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ReceiptLong,
                contentDescription = null,
                tint = appColors.textMuted,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = if (isBn) {
                    "${pocket.key} পকেটে এখনো কোনো এন্ট্রি নেই"
                } else {
                    "No ledger entries yet for ${pocket.key}"
                },
                fontSize = 13.sp,
                color = appColors.textSecondary
            )
        }
    }
}

@Composable
private fun CashLedgerEntryRowCard(
    entry: CashLedgerEntry,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val isDrawerOpening = entry.pocket.equals(CashPocket.DRAWER.key, ignoreCase = true) &&
        entry.type.equals("OPENING_BALANCE", ignoreCase = true)
    val isIn = entry.direction.equals(LedgerDirection.IN.key, ignoreCase = true)
    val accent = when {
        isDrawerOpening -> MaterialTheme.colorScheme.primary
        isIn -> appColors.successGreen
        else -> appColors.dangerAccent
    }
    val sign = when {
        isDrawerOpening -> ""
        isIn -> "+"
        else -> "−"
    }
    val badgeText = when {
        isDrawerOpening -> if (isBn) "ওপেনিং" else "OPEN"
        isIn -> if (isBn) "জমা IN" else "IN"
        else -> if (isBn) "খরচ OUT" else "OUT"
    }
    val titleText = if (isDrawerOpening) {
        entry.note.ifBlank { if (isBn) "ওপেনিং (শেষ ক্লোজিং থেকে রাখা)" else "Opening (kept from last closing)" }
    } else {
        entry.type.replace('_', ' ')
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cash_ledger_row_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = badgeText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = titleText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = appColors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isDrawerOpening && entry.note.isNotBlank()) {
                    Text(
                        text = entry.note,
                        fontSize = 12.sp,
                        color = appColors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val meta = buildString {
                    append(fmt.format(Date(entry.createdAt)))
                    if (entry.createdByName.isNotBlank()) {
                        append(" • ")
                        append(entry.createdByName)
                    }
                }
                Text(
                    text = meta,
                    fontSize = 10.5.sp,
                    color = appColors.textMuted
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${sign}₹${formatGallaAmount(entry.amount)}",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.5.sp,
                color = accent
            )
        }
    }
}

@Composable
private fun SetPocketOpeningBalanceDialog(
    pocket: CashPocket,
    isSaving: Boolean,
    isBn: Boolean,
    onConfirm: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    val parsed = amountText.trim().toDoubleOrNull()
    val valid = parsed != null && parsed >= 0.0

    val title = when (pocket) {
        CashPocket.RESERVE -> if (isBn) "রিজার্ভ ক্যাশ ওপেনিং ব্যালেন্স" else "Set Reserve Opening Balance"
        else -> if (isBn) "UPI / ব্যাংক ওপেনিং ব্যালেন্স" else "Set UPI / Bank Opening Balance"
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "এটি একবারের জন্য সেট করা যাবে। পরে পরিবর্তন করতে 'Adjust Balance' ব্যবহার করুন।"
                    } else {
                        "This is a one-time starting balance. Later changes can be logged with Adjust Balance."
                    },
                    fontSize = 12.5.sp,
                    color = MaterialTheme.appColors.textSecondary
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { raw -> amountText = raw.filter { it.isDigit() || it == '.' } },
                    enabled = !isSaving,
                    label = { Text(if (isBn) "বর্তমান ব্যালেন্স (₹)" else "Opening Balance (₹)") },
                    placeholder = { Text("0") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pocket_opening_amount_input")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = { if (valid && !isSaving) onConfirm(parsed!!) },
                enabled = valid && !isSaving,
                modifier = Modifier.testTag("pocket_opening_confirm_btn")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = if (isSaving) {
                        if (isBn) "সংরক্ষণ হচ্ছে..." else "Saving..."
                    } else {
                        if (isBn) "সংরক্ষণ করুন" else "Save"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
private fun RecalculateBalancesPreviewDialog(
    preview: RecalculatedPocketBalancesPreview,
    isSaving: Boolean,
    isBn: Boolean,
    onConfirmSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("money_recalculate_preview_dialog"),
        title = {
            Text(
                text = if (isBn) "ব্যালেন্স পুনরায় হিসাব (যাচাই)" else "Recalculate Balances",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) {
                        "সকল সক্রিয় লেজার এন্ট্রি (${preview.totalActiveEntries}টি) থেকে হিসাব করা হয়েছে:"
                    } else {
                        "Rebuilt from ${preview.totalActiveEntries} active cash_ledger entries:"
                    },
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )

                RecalculatePocketCompareRow(
                    label = if (isBn) "রিজার্ভ ক্যাশ (${preview.reserveEntryCount})" else "Reserve Cash (${preview.reserveEntryCount})",
                    before = preview.beforeReserve,
                    after = preview.afterReserve,
                    diff = preview.reserveDiff,
                    isBn = isBn
                )

                RecalculatePocketCompareRow(
                    label = if (isBn) "UPI / ব্যাংক (${preview.bankEntryCount})" else "UPI / Bank (${preview.bankEntryCount})",
                    before = preview.beforeBank,
                    after = preview.afterBank,
                    diff = preview.bankDiff,
                    isBn = isBn
                )

                if (!preview.hasDifference) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = appColors.lightGreenTint,
                        border = BorderStroke(1.dp, appColors.successGreen.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isBn) {
                                "সব ব্যালেন্স লেজারের সাথে পুরোপুরি মিলে গেছে (কোনো পার্থক্য নেই)।"
                            } else {
                                "Stored balances already match all ledger entries (no difference)."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.successGreen,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(if (preview.hasDifference) (if (isBn) "বাতিল" else "Cancel") else (if (isBn) "বন্ধ করুন" else "Close"))
            }
        },
        confirmButton = {
            if (preview.hasDifference) {
                Button(
                    onClick = onConfirmSave,
                    enabled = !isSaving,
                    modifier = Modifier.testTag("money_recalculate_confirm_btn")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (isSaving) {
                            if (isBn) "সংরক্ষণ হচ্ছে..." else "Saving..."
                        } else {
                            if (isBn) "আপডেট সংরক্ষণ করুন" else "Save Recalculated"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    )
}

@Composable
private fun RecalculatePocketCompareRow(
    label: String,
    before: Double,
    after: Double,
    diff: Double,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    val hasDiff = kotlin.math.abs(diff) > 0.005
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(
            1.dp,
            if (hasDiff) appColors.warningAccent.copy(alpha = 0.6f) else appColors.cardBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = appColors.textPrimary
                )
                val badgeText = if (!hasDiff) {
                    if (isBn) "পার্থক্য নেই" else "No change"
                } else {
                    val sign = if (diff >= 0.0) "+" else "−"
                    "${sign}₹${formatGallaAmount(kotlin.math.abs(diff))}"
                }
                Text(
                    text = badgeText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = if (hasDiff) appColors.warningAccent else appColors.successGreen
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isBn) "আগে: ₹${formatGallaAmount(before)}" else "Before: ₹${formatGallaAmount(before)}",
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )
                Text(
                    text = if (isBn) "পরে: ₹${formatGallaAmount(after)}" else "After: ₹${formatGallaAmount(after)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = appColors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun OwnerPayoutLedgerPane(
    summary: OwnerPayoutSummary,
    selectedPeriod: OwnerPayoutPeriod,
    onPeriodChange: (OwnerPayoutPeriod) -> Unit,
    isBn: Boolean,
    modifier: Modifier = Modifier
) {
    val appColors = MaterialTheme.appColors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = appColors.elevatedSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                OwnerPayoutLedgerHeaderAndSummary(
                    summary = summary,
                    selectedPeriod = selectedPeriod,
                    onPeriodChange = onPeriodChange,
                    isBn = isBn
                )
            }
            if (summary.entries.isEmpty()) {
                item {
                    EmptyOwnerPayoutsState(isBn)
                }
            } else {
                items(summary.entries, key = { it.id }) { entry ->
                    OwnerPayoutEntryCard(entry = entry, isBn = isBn)
                }
            }
        }
    }
}

@Composable
private fun OwnerPayoutLedgerHeaderAndSummary(
    summary: OwnerPayoutSummary,
    selectedPeriod: OwnerPayoutPeriod,
    onPeriodChange: (OwnerPayoutPeriod) -> Unit,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = if (isBn) {
                "মালিককে দেওয়া টাকার খাতা (${summary.entries.size})"
            } else {
                "Given to Owner Ledger (${summary.entries.size})"
            },
            fontWeight = FontWeight.Bold,
            fontSize = 14.5.sp,
            color = appColors.textPrimary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val periods = listOf(
                OwnerPayoutPeriod.ALL_TIME to (if (isBn) "সব সময়" else "All Time"),
                OwnerPayoutPeriod.TODAY to (if (isBn) "আজ" else "Today"),
                OwnerPayoutPeriod.THIS_MONTH to (if (isBn) "এই মাস" else "This Month")
            )
            periods.forEach { (period, label) ->
                val active = selectedPeriod == period
                Surface(
                    onClick = { onPeriodChange(period) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (active) MaterialTheme.colorScheme.primary else appColors.cardSurface,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary else appColors.cardBorder
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("owner_payout_period_${period.name}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else appColors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isBn) "মোট মালিককে দেওয়া" else "Total Given to Owner",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "₹${formatGallaAmount(summary.totalAmount)}",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isBn) {
                            "ক্লোজিং হ্যান্ডওভার: ₹${formatGallaAmount(summary.closingHandoversTotal)}"
                        } else {
                            "Closings: ₹${formatGallaAmount(summary.closingHandoversTotal)}"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = appColors.textSecondary
                    )
                    Text(
                        text = if (isBn) {
                            "ব্যক্তিগত তোলা: ₹${formatGallaAmount(summary.personalWithdrawalsTotal)}"
                        } else {
                            "Withdrawals: ₹${formatGallaAmount(summary.personalWithdrawalsTotal)}"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = appColors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun OwnerPayoutEntryCard(
    entry: OwnerPayoutEntry,
    isBn: Boolean
) {
    val appColors = MaterialTheme.appColors
    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val isClosing = entry.source == OwnerPayoutSource.CLOSING_HANDOVER
    val badgeBg = if (isClosing) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        appColors.lightGoldTint
    }
    val badgeText = if (isClosing) {
        MaterialTheme.colorScheme.primary
    } else {
        appColors.warningAccent
    }
    val badgeLabel = if (isClosing) {
        if (isBn) "ক্লোজিং" else "CLOSING"
    } else {
        if (isBn) "তোলা" else "WITHDRAWAL"
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, appColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("owner_payout_entry_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = badgeLabel,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = entry.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        text = entry.subtitle,
                        fontSize = 11.sp,
                        color = appColors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = timeFmt.format(Date(entry.timestampMillis)),
                    fontSize = 10.5.sp,
                    color = appColors.textMuted
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "₹${formatGallaAmount(entry.amount)}",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun EmptyOwnerPayoutsState(isBn: Boolean) {
    val appColors = MaterialTheme.appColors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isBn) {
                "এই সময়ে মালিককে দেওয়া কোনো এন্ট্রি নেই"
            } else {
                "No owner payouts recorded in this period"
            },
            fontSize = 13.sp,
            color = appColors.textSecondary
        )
    }
}
