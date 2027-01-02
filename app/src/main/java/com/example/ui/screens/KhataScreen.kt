package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.auth.AuthUser
import com.example.data.auth.UserRole
import com.example.data.model.Customer
import com.example.data.model.LedgerEntry
import com.example.data.model.Product
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.model.Supplier
import com.example.ui.components.AddEditCustomerDialog
import com.example.ui.components.BrokenSupplierRefundsBanner
import com.example.ui.components.BrokenSupplierRefundsReviewDialog
import com.example.ui.components.CustomPaymentAndKhataDialog
import com.example.ui.components.CustomerKhataCard
import com.example.ui.components.CustomerKhataQrDialog
import com.example.ui.components.CustomerLedgerDialog
import com.example.ui.components.DeleteSupplierConfirmDialog
import com.example.ui.components.DeleteSupplierLedgerEntryDialog
import com.example.ui.components.EditSupplierLedgerEntryDialog
import com.example.ui.components.KhataSyncCheckBanner
import com.example.ui.components.SupplierKhataHistoryDialog
import com.example.ui.components.SupplierPurchaseBillDialog
import com.example.ui.components.SupplierRefundDialog
import com.example.ui.screens.expense.AddEditSupplierDialog
import com.example.ui.screens.khata.KhataPaymentClaimsDialogs
import com.example.ui.screens.khata.KhataTransactionHistoryDialogs
import com.example.ui.screens.khata.khataPaymentClaimsItems
import com.example.ui.screens.khata.khataTransactionHistoryItems
import com.example.ui.screens.khata.rememberKhataPaymentClaimsState
import com.example.ui.screens.khata.rememberKhataTransactionHistoryState
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.BrokenSupplierRefundCandidate
import com.example.util.CashPocket
import com.example.util.KhataLinkHelper
import com.example.util.KhataUtils
import com.example.util.SupplierContactHelper
import com.example.util.SupplierKhataHelper
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun KhataScreen(
    viewModel: StoreViewModel,
    currentUser: AuthUser? = null
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali

    val canAccessKhata = currentUser == null ||
            currentUser.isPermanentAdmin ||
            currentUser.role == UserRole.ADMIN ||
            currentUser.role == UserRole.STORE_MANAGER ||
            currentUser.canViewKhata

    if (!canAccessKhata) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (isBn) "খাতা দেখার অনুমতি নেই" else "Khata Access Restricted",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        return
    }

    val customers by viewModel.customers.collectAsState()
    val suppliers by viewModel.suppliers.collectAsState()
    val purchases by viewModel.purchases.collectAsState()
    val allPurchaseItems by viewModel.allPurchaseItems.collectAsState()
    val sales by viewModel.sales.collectAsState()
    val allSaleItems by viewModel.allSaleItems.collectAsState()
    val products by viewModel.products.collectAsState()
    val allLedgerEntries by viewModel.ledgerEntries.collectAsState()
    val loyaltyTransactions by viewModel.loyaltyTransactions.collectAsState()
    val loyaltyConfig by viewModel.loyaltyConfig.collectAsState()
    val paymentClaims by viewModel.paymentClaims.collectAsState()
    val pendingKhataRequests by viewModel.pendingKhataRequests.collectAsState()
    val rejectedOrRevokedKhataRequests by viewModel.rejectedOrRevokedKhataRequests.collectAsState()
    val approvedCustomerAccounts by viewModel.approvedCustomerAccounts.collectAsState()
    val managedCategories by viewModel.managedCategories.collectAsState()
    val purchaseBillDraft by viewModel.purchaseBillDraft.collectAsState()
    val isSavingPurchaseBill by viewModel.isSavingPurchaseBill.collectAsState()
    val cashBalances by viewModel.cashBalances.collectAsState()
    val cashLedgerEntries by viewModel.cashLedgerEntries.collectAsState()
    val cashRegisterClosings by viewModel.cashRegisterClosings.collectAsState()
    val cashDrawerMovements by viewModel.cashDrawerMovements.collectAsState()
    val khataSyncReport by viewModel.khataSyncReport.collectAsState()
    val isCheckingKhataSync by viewModel.isCheckingKhataSync.collectAsState()
    val isDirectionalCloudSyncRunning by viewModel.isDirectionalCloudSyncRunning.collectAsState()
    LaunchedEffect(Unit) {
        viewModel.refreshKhataSyncReport()
    }
    val reserveAvailable = cashBalances?.reserveBalance ?: 0.0
    val drawerAvailable = remember(
        cashLedgerEntries,
        cashRegisterClosings,
        cashDrawerMovements,
        purchases,
        allLedgerEntries,
        sales
    ) {
        viewModel.buildLiveGallaSummary().expectedCash
    }
    val signedInStaffUser by com.example.data.auth.AuthManager.getInstance(context).currentUser.collectAsState()
    val reviewerLabel = remember(signedInStaffUser) {
        signedInStaffUser?.email?.ifBlank { signedInStaffUser?.displayName.orEmpty() }.orEmpty().ifBlank { "Staff" }
    }
    val approvedAccountsByCustomerId = remember(approvedCustomerAccounts) {
        approvedCustomerAccounts.filter { it.isApproved }.groupBy { it.linkedCustomerId }
    }

    val isTablet = isTabletWidth()

    // Active Tab: 0 = Customer Khata, 1 = Payment Claims, 2 = Khata Requests, 3 = Supplier Dues, 4 = Transfer, 5 = Transaction History
    var activeSubTab by rememberSaveable { mutableIntStateOf(0) }
    val openPaymentClaimsRequested by viewModel.openPaymentClaimsRequested.collectAsState()
    LaunchedEffect(openPaymentClaimsRequested) {
        if (openPaymentClaimsRequested) {
            activeSubTab = 1
            viewModel.consumeOpenPaymentClaimsRequest()
        }
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilterTag by rememberSaveable { mutableStateOf("ALL") }
    var sortByRisk by rememberSaveable { mutableStateOf(false) }
    var selectedSupplierFilter by rememberSaveable { mutableStateOf("ALL") }

    // Dialog State Variables
    var customerToEdit by remember { mutableStateOf<Customer?>(null) }
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var selectedCustomerForLedger by remember { mutableStateOf<Customer?>(null) }
    var customPaymentCustomer by remember { mutableStateOf<Customer?>(null) }

    var customPaymentSupplier by remember { mutableStateOf<Supplier?>(null) }
    var showAddSupplierDialog by remember { mutableStateOf(false) }
    var supplierToEdit by remember { mutableStateOf<Supplier?>(null) }
    var showSupplierPurchaseBillDialog by rememberSaveable { mutableStateOf(false) }
    var selectedSupplierForHistoryId by remember { mutableStateOf<String?>(null) }
    var supplierHistoryInitialTab by remember { mutableIntStateOf(0) }
    var customerPendingLinkRegen by remember { mutableStateOf<Customer?>(null) }
    var customerForQrPopup by remember { mutableStateOf<Customer?>(null) }
    var customerPendingDelete by remember { mutableStateOf<Customer?>(null) }
    var supplierPendingDelete by remember { mutableStateOf<Supplier?>(null) }
    var supplierLedgerEntryToEdit by remember { mutableStateOf<LedgerEntry?>(null) }
    var supplierLedgerEntryToDelete by remember { mutableStateOf<LedgerEntry?>(null) }
    var supplierForRefund by remember { mutableStateOf<Supplier?>(null) }
    var refundEntryToEdit by remember { mutableStateOf<LedgerEntry?>(null) }
    var isSavingSupplierRefund by remember { mutableStateOf(false) }
    var brokenRefundCandidates by remember { mutableStateOf<List<BrokenSupplierRefundCandidate>>(emptyList()) }
    var showBrokenRefundsDialog by remember { mutableStateOf(false) }
    var isApplyingBrokenRefunds by remember { mutableStateOf(false) }
    var brokenRefundScanTrigger by remember { mutableIntStateOf(0) }
    val gallaActionInFlight by viewModel.gallaActionInFlight.collectAsState()
    var busyKhataRequestUid by remember { mutableStateOf<String?>(null) }
    var accountPendingRevoke by remember { mutableStateOf<Pair<Customer, com.example.data.model.CustomerAccountLink>?>(null) }

    LaunchedEffect(brokenRefundScanTrigger, suppliers.size, allLedgerEntries.size, cashLedgerEntries.size, cashDrawerMovements.size) {
        brokenRefundCandidates = runCatching { viewModel.findBrokenSupplierRefundCandidates() }.getOrDefault(emptyList())
    }

    val customersById = remember(customers) { customers.associateBy { it.id } }
    val customerLiveBalanceMap = remember(customers, allLedgerEntries) {
        LedgerCalculator.computeLiveCustomerBalances(customers, allLedgerEntries)
    }
    fun liveCustomerBalanceOf(customer: Customer): Double =
        customerLiveBalanceMap[customer.id] ?: LedgerCalculator.roundMoney(customer.balance)
    fun resolveLiveCustomer(customer: Customer): Customer {
        val liveBal = liveCustomerBalanceOf(customer)
        return if (customer.balance == liveBal) customer else customer.copy(balance = liveBal)
    }
    val resolvedPaymentClaims = remember(paymentClaims, customersById, customerLiveBalanceMap) {
        paymentClaims.map { claim ->
            val cust = customersById[claim.customerId]
            if (cust != null) {
                claim.copy(
                    customerName = claim.customerName.ifBlank { cust.name },
                    customerPhone = claim.customerPhone.ifBlank { cust.phone },
                    shareToken = claim.shareToken.ifBlank { cust.shareToken },
                    dueBalanceAtClaim = if (claim.dueBalanceAtClaim == 0.0 && KhataLinkHelper.isClaimPending(claim.status)) {
                        liveCustomerBalanceOf(cust)
                    } else {
                        claim.dueBalanceAtClaim
                    }
                )
            } else {
                claim.copy(
                    customerName = claim.customerName.ifBlank {
                        if (claim.customerId.isNotBlank()) "Customer (${claim.customerId.take(6)})" else "Customer"
                    }
                )
            }
        }
    }

    val shareCustomerKhataLink: (Customer, Boolean) -> Unit = { cust, regenerate ->
        viewModel.ensureCustomerShareLink(cust.id, regenerate = regenerate) { res ->
            res.onSuccess { syncedCustomer ->
                if (regenerate) {
                    Toast.makeText(
                        context,
                        if (isBn) "নতুন খাতা লিঙ্ক তৈরি হয়েছে" else "New Khata link generated",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                KhataUtils.shareKhataLink(context, syncedCustomer, isBn)
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.message ?: if (isBn) "খাতা লিঙ্ক তৈরি করা যায়নি" else "Failed to generate Khata link",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val copyCustomerKhataLink: (Customer) -> Unit = { cust ->
        if (KhataLinkHelper.isValidShareToken(cust.shareToken) && !cust.needsSync) {
            viewModel.syncCustomerPublicKhata(cust.id)
            KhataUtils.copyKhataLink(context, cust, isBn)
        } else {
            viewModel.ensureCustomerShareLink(cust.id, regenerate = false) { res ->
                res.onSuccess { syncedCustomer ->
                    KhataUtils.copyKhataLink(context, syncedCustomer, isBn)
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: if (isBn) "খাতা লিঙ্ক তৈরি করা যায়নি" else "Failed to generate Khata link",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val openCustomerKhataQr: (Customer) -> Unit = { cust ->
        if (KhataLinkHelper.isValidShareToken(cust.shareToken) && !cust.needsSync) {
            viewModel.syncCustomerPublicKhata(cust.id)
            customerForQrPopup = cust
        } else {
            viewModel.ensureCustomerShareLink(cust.id, regenerate = false) { res ->
                res.onSuccess { syncedCustomer ->
                    customerForQrPopup = syncedCustomer
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: if (isBn) "খাতা QR তৈরি করা যায়নি" else "Failed to prepare Khata QR",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun promptKhataEntryNotification(
        customer: Customer,
        type: com.example.util.CustomerNotificationEventType,
        amount: Double,
        previousDue: Double,
        newDue: Double,
        paymentMode: String = "CASH",
        note: String = "",
        entryId: String? = null,
        label: String
    ) {
        if (kotlin.math.abs(newDue - previousDue) <= 0.005 && amount <= 0.005) return

        val existingToken = customer.shareToken.trim()
            .takeIf { KhataLinkHelper.isValidShareToken(it) && !customer.needsSync }

        fun dispatchWithToken(token: String?) {
            val event = com.example.util.CustomerNotificationService.buildEventForKhataEntry(
                context = context,
                type = type,
                customer = customer,
                amount = amount,
                previousDue = previousDue,
                newTotalDue = newDue,
                paymentMode = paymentMode,
                note = note,
                shareTokenOverride = token
            )
            com.example.util.CustomerNotificationService.dispatchPostEntrySms(
                context = context,
                customer = customer,
                event = event,
                entryId = entryId,
                isBn = isBn,
                label = label
            )
        }

        if (existingToken != null || com.example.util.CustomerNotificationService.normalizePhoneNumber(customer.phone) == null || customer.dontSendSms) {
            if (existingToken != null) {
                viewModel.syncCustomerPublicKhata(customer.id)
            }
            dispatchWithToken(existingToken)
        } else {
            viewModel.ensureCustomerShareLink(customer.id, regenerate = false) { res ->
                val ensuredToken = res.getOrNull()?.shareToken?.trim()
                    ?.takeIf { KhataLinkHelper.isValidShareToken(it) }
                dispatchWithToken(ensuredToken)
            }
        }
    }

    val sendCustomerReminder: (Customer, Boolean) -> Unit = { cust, viaWhatsApp ->
        val channel = if (viaWhatsApp) {
            com.example.util.NotificationChannel.WHATSAPP
        } else {
            com.example.util.NotificationChannel.SMS
        }
        val existingToken = cust.shareToken.trim()
            .takeIf { KhataLinkHelper.isValidShareToken(it) && !cust.needsSync }

        fun sendWithToken(target: Customer, token: String?) {
            val liveTarget = resolveLiveCustomer(target)
            val event = com.example.util.CustomerNotificationService.buildEventForKhataEntry(
                context = context,
                type = com.example.util.CustomerNotificationEventType.BALANCE_REMINDER,
                customer = liveTarget,
                amount = 0.0,
                previousDue = liveTarget.balance,
                newTotalDue = liveTarget.balance,
                shareTokenOverride = token
            )
            val shortSms = StorePreferences.isShortKhataSmsEnabled(context)
            if (!viaWhatsApp && com.example.util.CustomerNotificationService.normalizePhoneNumber(target.phone) != null) {
                com.example.util.CustomerNotificationService.requestPrompt(
                    customerName = target.name,
                    rawPhone = target.phone,
                    event = event,
                    isBn = isBn,
                    label = "KhataReminderSms",
                    shortSms = shortSms
                )
            } else {
                val msg = com.example.util.CustomerNotificationService.buildMessage(event, shortSms = shortSms && !viaWhatsApp)
                com.example.util.CustomerNotificationService.send(
                    context = context,
                    message = msg,
                    rawPhone = target.phone,
                    channel = channel,
                    isBn = isBn,
                    label = if (viaWhatsApp) "KhataReminderWhatsApp" else "KhataReminderSms"
                )
            }
        }

        if (existingToken != null) {
            viewModel.syncCustomerPublicKhata(cust.id)
            sendWithToken(cust, existingToken)
        } else {
            viewModel.ensureCustomerShareLink(cust.id, regenerate = false) { res ->
                val synced = res.getOrNull() ?: cust
                val ensuredToken = synced.shareToken.trim()
                    .takeIf { KhataLinkHelper.isValidShareToken(it) }
                // Never abort if share-link sync fails: omit the 🔗 line and still send the message.
                sendWithToken(synced, ensuredToken)
            }
        }
    }

    val sendCustomerBillNotification: (Customer, Sale, List<SaleItem>, Boolean) -> Unit = { cust, sale, saleItems, viaWhatsApp ->
        val channel = if (viaWhatsApp) {
            com.example.util.NotificationChannel.WHATSAPP
        } else {
            com.example.util.NotificationChannel.SMS
        }
        val existingToken = cust.shareToken.trim()
            .takeIf { KhataLinkHelper.isValidShareToken(it) && !cust.needsSync }

        fun sendBillWithToken(target: Customer, token: String?) {
            val event = com.example.util.CustomerNotificationService.buildEventForSale(
                context = context,
                sale = sale,
                items = saleItems,
                customer = target,
                customerBalanceOverride = com.example.util.BengaliReceiptTranslator.resolveBillSnapshotBalance(sale),
                shareTokenOverride = token
            )
            val msg = event?.let { com.example.util.CustomerNotificationService.buildMessage(it) }
                ?: com.example.util.BengaliReceiptTranslator.buildFormattedReceiptText(context, sale, saleItems, isBn)
            com.example.util.CustomerNotificationService.send(
                context = context,
                message = msg,
                rawPhone = target.phone,
                channel = channel,
                isBn = isBn,
                label = if (viaWhatsApp) "KhataBillWhatsApp" else "KhataBillSms"
            )
        }

        if (existingToken != null) {
            viewModel.syncCustomerPublicKhata(cust.id)
            sendBillWithToken(cust, existingToken)
        } else {
            viewModel.ensureCustomerShareLink(cust.id, regenerate = false) { res ->
                val synced = res.getOrNull() ?: cust
                val ensuredToken = synced.shareToken.trim()
                    .takeIf { KhataLinkHelper.isValidShareToken(it) }
                sendBillWithToken(synced, ensuredToken)
            }
        }
    }

    // Stat Totals
    val failedSmsEntriesByCustomerId = remember(allLedgerEntries) {
        allLedgerEntries
            .filter { !KhataUtils.isSupplierParty(it) && it.smsStatus.equals("FAILED", ignoreCase = true) }
            .sortedByDescending { it.datetime }
            .groupBy { it.partyId }
    }
    val totalFailedSmsCount = remember(failedSmsEntriesByCustomerId) {
        failedSmsEntriesByCustomerId.values.sumOf { it.size }
    }
    val exhaustedFailedSmsCount = remember(failedSmsEntriesByCustomerId) {
        failedSmsEntriesByCustomerId.values.flatten().count {
            it.smsRetryCount >= com.example.notifications.KhataSmsRetryWorker.MAX_AUTO_RETRIES
        }
    }
    val totalToCollect = remember(customers, customerLiveBalanceMap) {
        LedgerCalculator.roundMoney(
            customers.fold(LedgerCalculator.toMoneyBigDecimal(0.0)) { acc, cust ->
                acc.add(LedgerCalculator.toMoneyBigDecimal(customerLiveBalanceMap[cust.id] ?: LedgerCalculator.roundMoney(cust.balance)))
            }.toDouble()
        )
    }
    val supplierLiveBalanceMap = remember(suppliers, allLedgerEntries) {
        SupplierKhataHelper.computeLiveSupplierBalances(suppliers, allLedgerEntries)
    }
    val pendingSuppliersCount = remember(suppliers, supplierLiveBalanceMap) {
        suppliers.count { sup ->
            LedgerCalculator.roundMoney(supplierLiveBalanceMap[sup.id] ?: sup.balance) > 0.0
        }
    }
    val settledSuppliersCount = remember(suppliers, supplierLiveBalanceMap) {
        suppliers.count { sup ->
            val roundedBal = LedgerCalculator.roundMoney(supplierLiveBalanceMap[sup.id] ?: sup.balance)
            LedgerCalculator.isSettled(roundedBal) || roundedBal <= 0.0
        }
    }
    val totalToPay = remember(suppliers, supplierLiveBalanceMap) {
        LedgerCalculator.roundMoney(
            suppliers.fold(LedgerCalculator.toMoneyBigDecimal(0.0)) { acc, sup ->
                val liveBal = supplierLiveBalanceMap[sup.id] ?: LedgerCalculator.roundMoney(sup.balance)
                acc.add(LedgerCalculator.toMoneyBigDecimal(liveBal))
            }.toDouble()
        )
    }

    val customerAgingMap = remember(customers, allLedgerEntries, customerLiveBalanceMap) {
        customers.associate { cust ->
            val liveCust = resolveLiveCustomer(cust)
            cust.id to KhataUtils.computeCustomerAging(liveCust, allLedgerEntries)
        }
    }

    val dueCustomersCount = remember(customers, customerLiveBalanceMap) {
        customers.count { LedgerCalculator.roundMoney(customerLiveBalanceMap[it.id] ?: it.balance) > 0.0 }
    }
    val overdueCount30d = remember(customers, customerAgingMap, customerLiveBalanceMap) {
        customers.count { cust ->
            LedgerCalculator.roundMoney(customerLiveBalanceMap[cust.id] ?: cust.balance) > 0.0 && (customerAgingMap[cust.id]?.oldestUnpaidDays ?: 0L) >= 30L
        }
    }
    val overdueCount15to29 = remember(customers, customerAgingMap, customerLiveBalanceMap) {
        customers.count { cust ->
            LedgerCalculator.roundMoney(customerLiveBalanceMap[cust.id] ?: cust.balance) > 0.0 && (customerAgingMap[cust.id]?.oldestUnpaidDays ?: 0L) in 15L..29L
        }
    }
    val highBalanceCount = remember(customers, customerLiveBalanceMap) {
        customers.count { cust -> LedgerCalculator.roundMoney(customerLiveBalanceMap[cust.id] ?: cust.balance) >= 2500.0 }
    }
    val onlineLinksCount = remember(customers) {
        customers.count { it.shareToken.isNotBlank() }
    }
    val settledCustomersCount = remember(customers, customerLiveBalanceMap) {
        customers.count { (customerLiveBalanceMap[it.id] ?: LedgerCalculator.roundMoney(it.balance)) <= 0.01 }
    }
    val failedSmsCustomersCount = failedSmsEntriesByCustomerId.size
    val customerFilterChips = remember(
        totalFailedSmsCount,
        failedSmsCustomersCount,
        onlineLinksCount,
        customers.size,
        dueCustomersCount,
        overdueCount30d,
        overdueCount15to29,
        highBalanceCount,
        settledCustomersCount
    ) {
        buildList {
            if (totalFailedSmsCount > 0) {
                add("FAILED_SMS" to "⚠️ Failed SMS ($failedSmsCustomersCount)")
            }
            add("ONLINE_LINKS" to "🔗 Online Links ($onlineLinksCount)")
            add("ALL" to "All (${customers.size})")
            add("ALL_DUES" to "🚨 All Dues ($dueCustomersCount)")
            add("OVERDUE_30D" to "🔴 30d+ Overdue ($overdueCount30d)")
            add("OVERDUE_15_29D" to "🟡 15-29d ($overdueCount15to29)")
            add("HIGH_BALANCE" to "🚨 High Balance ($highBalanceCount)")
            add("SETTLED" to "✅ Settled ($settledCustomersCount)")
        }
    }
    val supplierBillsCountMap = remember(suppliers, purchases) {
        suppliers.associate { sup ->
            sup.id to purchases.count { SupplierKhataHelper.matchesSupplierPurchase(sup, it) }
        }
    }
    val sharedShortDateFormat = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
    val customerFilterScrollState = rememberScrollState()
    val supplierFilterScrollState = rememberScrollState()
    val hasAnyAlerts = overdueCount30d > 0 || overdueCount15to29 > 0 || highBalanceCount > 0
    val pendingClaimsCount = remember(resolvedPaymentClaims) {
        resolvedPaymentClaims.count { KhataLinkHelper.isClaimPending(it.status) }
    }

    LaunchedEffect(overdueCount30d, overdueCount15to29, highBalanceCount, totalFailedSmsCount) {
        val shouldReset = (selectedFilterTag == "OVERDUE_30D" && overdueCount30d == 0) ||
            (selectedFilterTag == "OVERDUE_15_29D" && overdueCount15to29 == 0) ||
            (selectedFilterTag == "HIGH_BALANCE" && highBalanceCount == 0) ||
            (selectedFilterTag == "FAILED_SMS" && totalFailedSmsCount == 0)
        if (shouldReset) {
            selectedFilterTag = "ALL"
        }
    }

    val listState = rememberLazyListState()
    var previousSubTab by rememberSaveable { mutableIntStateOf(activeSubTab) }
    LaunchedEffect(activeSubTab) {
        if (previousSubTab != activeSubTab) {
            previousSubTab = activeSubTab
            listState.scrollToItem(0)
        }
    }

    val filteredCustomers = remember(customers, customerLiveBalanceMap, customerAgingMap, failedSmsEntriesByCustomerId, searchQuery, selectedFilterTag, sortByRisk) {
        val base = customers.filter { cust ->
            val matchesQ = cust.name.contains(searchQuery, ignoreCase = true) || cust.phone.contains(searchQuery)
            val agingDays = customerAgingMap[cust.id]?.oldestUnpaidDays ?: 0L
            val roundedBal = LedgerCalculator.roundMoney(customerLiveBalanceMap[cust.id] ?: cust.balance)
            val matchesFilter = when (selectedFilterTag) {
                "FAILED_SMS" -> failedSmsEntriesByCustomerId[cust.id].orEmpty().isNotEmpty()
                "ONLINE_LINKS" -> cust.shareToken.isNotBlank()
                "ALL_DUES" -> roundedBal > 0.0
                "OVERDUE_30D" -> roundedBal > 0.0 && agingDays >= 30L
                "OVERDUE_15_29D" -> roundedBal > 0.0 && agingDays in 15L..29L
                "HIGH_BALANCE" -> roundedBal >= 2500.0
                "SETTLED" -> LedgerCalculator.isSettled(roundedBal) || roundedBal <= 0.0
                else -> true
            }
            matchesQ && matchesFilter
        }
        if (sortByRisk) {
            base.sortedWith(
                compareByDescending<Customer> {
                    val liveBal = LedgerCalculator.roundMoney(customerLiveBalanceMap[it.id] ?: it.balance)
                    if (liveBal > 0.0) customerAgingMap[it.id]?.oldestUnpaidDays ?: 0L else -1L
                }.thenByDescending { customerLiveBalanceMap[it.id] ?: LedgerCalculator.roundMoney(it.balance) }
            )
        } else {
            base
        }
    }
    val customerTabletRows = remember(filteredCustomers) { filteredCustomers.chunked(2) }

    val filteredSuppliers = remember(suppliers, supplierLiveBalanceMap, searchQuery, selectedSupplierFilter) {
        suppliers.filter { sup ->
            val matchesSearch = searchQuery.isBlank() ||
                sup.name.contains(searchQuery, ignoreCase = true) ||
                sup.phone.contains(searchQuery, ignoreCase = true)
            val roundedBal = LedgerCalculator.roundMoney(supplierLiveBalanceMap[sup.id] ?: sup.balance)
            val matchesFilter = when (selectedSupplierFilter) {
                "PENDING_DUES" -> roundedBal > 0.0
                "SETTLED" -> LedgerCalculator.isSettled(roundedBal) || roundedBal <= 0.0
                else -> true
            }
            matchesSearch && matchesFilter
        }
    }
    val supplierTabletRows = remember(filteredSuppliers) { filteredSuppliers.chunked(2) }

    val claimsState = rememberKhataPaymentClaimsState(resolvedPaymentClaims)
    val historyState = rememberKhataTransactionHistoryState(
        ledgerEntries = allLedgerEntries,
        customers = customers,
        suppliers = suppliers,
        allSaleItems = allSaleItems
    )
    val shop2TransferState = if (activeSubTab == 4) {
        rememberShop2TransferHubState(viewModel = viewModel, isBn = isBn)
    } else {
        null
    }
    val shop2DateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.appColors.background)
    ) {
        val availableHeight = maxHeight
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("khata_main_list"),
            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {

            // 1. Compact Top Summary Card (To Collect / To Pay + discreet Check Cloud icon)
            item(key = "khata_top_summary") {
                val hasKhataMismatch = khataSyncReport.totalWaitingCount > 0 ||
                    khataSyncReport.cloudOnlyCount > 0 ||
                    khataSyncReport.deletedOnCloudCount > 0
                val hasKhataError = !khataSyncReport.errorMessage.isNullOrBlank()
                val isKhataVerifiedInSync = khataSyncReport.isCloudCheckDone && !hasKhataMismatch && !hasKhataError
                val checkIconTint = when {
                    hasKhataError -> MaterialTheme.colorScheme.error
                    hasKhataMismatch -> MaterialTheme.appColors.accentGold
                    isKhataVerifiedInSync -> MaterialTheme.appColors.successGreen
                    else -> MaterialTheme.appColors.textSecondary
                }
                val runCloudCheck: () -> Unit = {
                    viewModel.checkKhataSyncAgainstCloud { res ->
                        res.onSuccess { report ->
                            val msg = when {
                                report.totalWaitingCount == 0 && report.cloudOnlyCount == 0 && report.deletedOnCloudCount == 0 ->
                                    if (isBn) "সব খাতা ও মহাজন এন্ট্রি ক্লাউডে মিলে গেছে" else "All Khata & Supplier entries match cloud"
                                report.totalWaitingCount > 0 ->
                                    if (isBn) "${report.totalWaitingCount}টি এন্ট্রি ক্লাউডে নেই" else "${report.totalWaitingCount} entry(ies) missing in cloud"
                                else ->
                                    if (isBn) "ক্লাউডে ${report.cloudOnlyCount}টি অতিরিক্ত এন্ট্রি আছে" else "${report.cloudOnlyCount} cloud-only entry(ies) found"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "যাচাই ব্যর্থ হয়েছে" else "Cloud check failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left half: To Collect (পাবো)
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.appColors.lightGreenTint,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.SouthWest,
                                        contentDescription = null,
                                        tint = MaterialTheme.appColors.successGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "To Collect (পাবো)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.appColors.textSecondary,
                                    maxLines = 1
                                )
                                Text(
                                    text = "₹${LedgerCalculator.formatMoney(totalToCollect)}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.successGreen,
                                    maxLines = 1
                                )
                            }
                        }

                        VerticalDivider(
                            modifier = Modifier
                                .height(36.dp)
                                .padding(horizontal = 6.dp),
                            color = MaterialTheme.appColors.cardBorder
                        )

                        // Right half: To Pay (দেবো)
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.appColors.restockAlertTint,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.NorthEast,
                                        contentDescription = null,
                                        tint = MaterialTheme.appColors.accentMaroon,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "To Pay (দেবো)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.appColors.textSecondary,
                                    maxLines = 1
                                )
                                Text(
                                    text = SupplierKhataHelper.formatSupplierBalanceDisplay(totalToPay),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    color = when {
                                        totalToPay > 0.0 -> MaterialTheme.appColors.accentMaroon
                                        totalToPay < 0.0 -> MaterialTheme.appColors.infoAccent
                                        else -> MaterialTheme.appColors.successGreen
                                    }
                                )
                            }
                        }

                        IconButton(
                            onClick = runCloudCheck,
                            enabled = !isCheckingKhataSync && !isDirectionalCloudSyncRunning,
                            modifier = Modifier.testTag("khata_header_check_cloud_button")
                        ) {
                            if (isCheckingKhataSync) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = checkIconTint
                                )
                            } else {
                                Icon(
                                    imageVector = if (isKhataVerifiedInSync) Icons.Default.CloudDone else Icons.Default.CloudSync,
                                    contentDescription = if (isBn) "ক্লাউডে খাতা যাচাই করুন" else "Check Khata & Supplier sync with cloud",
                                    tint = checkIconTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            val showKhataSyncBanner = khataSyncReport.totalWaitingCount > 0 ||
                khataSyncReport.cloudOnlyCount > 0 ||
                khataSyncReport.deletedOnCloudCount > 0 ||
                !khataSyncReport.errorMessage.isNullOrBlank()
            if (showKhataSyncBanner) {
                item(key = "khata_sync_check_banner") {
                    KhataSyncCheckBanner(
                        report = khataSyncReport,
                        isChecking = isCheckingKhataSync,
                        isUploading = isDirectionalCloudSyncRunning,
                        isBn = isBn,
                        onCheckCloud = {
                            viewModel.checkKhataSyncAgainstCloud { res ->
                                res.onSuccess { report ->
                                    val msg = when {
                                        report.totalWaitingCount == 0 && report.cloudOnlyCount == 0 && report.deletedOnCloudCount == 0 ->
                                            if (isBn) "সব খাতা ও মহাজন এন্ট্রি ক্লাউডে মিলে গেছে" else "All Khata & Supplier entries match cloud"
                                        report.totalWaitingCount > 0 ->
                                            if (isBn) "${report.totalWaitingCount}টি এন্ট্রি ক্লাউডে নেই" else "${report.totalWaitingCount} entry(ies) missing in cloud"
                                        else ->
                                            if (isBn) "ক্লাউডে ${report.cloudOnlyCount}টি অতিরিক্ত এন্ট্রি আছে" else "${report.cloudOnlyCount} cloud-only entry(ies) found"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: if (isBn) "যাচাই ব্যর্থ হয়েছে" else "Cloud check failed",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        onUploadEntries = { entryIds ->
                            viewModel.uploadVerifiedKhataEntries(entryIds) { res ->
                                val msg = res.fold(
                                    onSuccess = { it },
                                    onFailure = { it.message ?: if (isBn) "আপলোড ব্যর্থ হয়েছে" else "Upload failed" }
                                )
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }
            }

            // 2. Conditional Alerts Banner Row (hidden when all alert counts are 0; shows only > 0 chips)
            if (hasAnyAlerts) {
                item(key = "khata_alerts_banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .testTag("khata_alerts_banner"),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.appColors.lightRedTint,
                        border = BorderStroke(1.dp, MaterialTheme.appColors.dangerAccent.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.appColors.dangerAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isBn) "সতর্কতা:" else "Alerts:",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.dangerAccent
                                    )
                                }

                                if (overdueCount30d > 0) {
                                    val isSelected = activeSubTab == 0 && selectedFilterTag == "OVERDUE_30D"
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFDC2626),
                                        border = if (isSelected) BorderStroke(1.5.dp, Color.White) else null,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                selectedFilterTag = if (isSelected) "ALL" else "OVERDUE_30D"
                                                activeSubTab = 0
                                            }
                                            .testTag("khata_alert_30d_chip")
                                    ) {
                                        Text(
                                            text = if (isBn) "$overdueCount30d মেয়াদোত্তীর্ণ 30d+" else "$overdueCount30d Overdue 30d+",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                if (overdueCount15to29 > 0) {
                                    val isSelected = activeSubTab == 0 && selectedFilterTag == "OVERDUE_15_29D"
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFFEA580C),
                                        border = if (isSelected) BorderStroke(1.5.dp, Color.White) else null,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                selectedFilterTag = if (isSelected) "ALL" else "OVERDUE_15_29D"
                                                activeSubTab = 0
                                            }
                                            .testTag("khata_alert_15_29d_chip")
                                    ) {
                                        Text(
                                            text = if (isBn) "$overdueCount15to29 (১৫-২৯ দিন)" else "$overdueCount15to29 15-29 Days",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                if (highBalanceCount > 0) {
                                    val isSelected = activeSubTab == 0 && selectedFilterTag == "HIGH_BALANCE"
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.appColors.primaryButtonBg,
                                        border = if (isSelected) BorderStroke(1.5.dp, Color.White) else null,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                selectedFilterTag = if (isSelected) "ALL" else "HIGH_BALANCE"
                                                activeSubTab = 0
                                            }
                                            .testTag("khata_alert_high_balance_chip")
                                    ) {
                                        Text(
                                            text = if (isBn) "$highBalanceCount বেশি বাকি (₹2500+)" else "$highBalanceCount High Balance (₹2500+)",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    activeSubTab = 0
                                    sortByRisk = true
                                    selectedFilterTag = if (dueCustomersCount > 0) "ALL_DUES" else "ALL"
                                    Toast.makeText(
                                        context,
                                        if (isBn) "ঝুঁকি অনুযায়ী গ্রাহক সাজানো হয়েছে" else "Customer Khata sorted by highest risk",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(40.dp)
                                    .testTag("khata_alerts_bell_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Notifications,
                                    contentDescription = if (isBn) "ঝুঁকিপূর্ণ গ্রাহক দেখুন" else "View high-risk customers",
                                    tint = MaterialTheme.appColors.dangerAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Left-aligned Sub Navigation Tabs Bar with Navy Underline
            item(key = "khata_sub_tabs") {
                ScrollableTabRow(
                    selectedTabIndex = activeSubTab,
                    edgePadding = 14.dp,
                    containerColor = MaterialTheme.appColors.cardSurface,
                    contentColor = MaterialTheme.appColors.navyPrimary,
                    indicator = { tabPositions ->
                        if (activeSubTab < tabPositions.size) {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[activeSubTab]),
                                color = MaterialTheme.appColors.navyPrimary,
                                height = 3.dp
                            )
                        }
                    }
                ) {
                    Tab(
                        selected = activeSubTab == 0,
                        onClick = { activeSubTab = 0 },
                        selectedContentColor = MaterialTheme.appColors.navyPrimary,
                        unselectedContentColor = MaterialTheme.appColors.textSecondary,
                        text = { Text("Customer Khata", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    )
                    Tab(
                        selected = activeSubTab == 1,
                        onClick = { activeSubTab = 1 },
                        selectedContentColor = MaterialTheme.appColors.navyPrimary,
                        unselectedContentColor = MaterialTheme.appColors.textSecondary,
                        text = {
                            val claimsLabel = if (pendingClaimsCount > 0) "Payment Claims ($pendingClaimsCount)" else "Payment Claims"
                            Text(claimsLabel, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    )
                    Tab(
                        selected = activeSubTab == 2,
                        onClick = { activeSubTab = 2 },
                        selectedContentColor = MaterialTheme.appColors.navyPrimary,
                        unselectedContentColor = MaterialTheme.appColors.textSecondary,
                        modifier = Modifier.testTag("khata_requests_tab"),
                        text = {
                            val reqLabel = if (pendingKhataRequests.isNotEmpty()) {
                                "Khata Requests (${pendingKhataRequests.size})"
                            } else {
                                "Khata Requests"
                            }
                            Text(reqLabel, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    )
                    Tab(
                        selected = activeSubTab == 3,
                        onClick = { activeSubTab = 3 },
                        selectedContentColor = MaterialTheme.appColors.navyPrimary,
                        unselectedContentColor = MaterialTheme.appColors.textSecondary,
                        text = { Text("Supplier Dues", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    )
                    Tab(
                        selected = activeSubTab == 4,
                        onClick = { activeSubTab = 4 },
                        selectedContentColor = MaterialTheme.appColors.navyPrimary,
                        unselectedContentColor = MaterialTheme.appColors.textSecondary,
                        modifier = Modifier.testTag("khata_transfer_tab"),
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocalShipping,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text("Transfer", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    )
                    Tab(
                        selected = activeSubTab == 5,
                        onClick = { activeSubTab = 5 },
                        selectedContentColor = MaterialTheme.appColors.navyPrimary,
                        unselectedContentColor = MaterialTheme.appColors.textSecondary,
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text("Transaction History", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    )
                }
            }

            // 4. Unified Sub-Tab Body Items
            when (activeSubTab) {
                0 -> {
                    if (totalFailedSmsCount > 0) {
                        item(key = "undelivered_sms_banner") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.appColors.lightRedTint,
                                border = BorderStroke(1.dp, MaterialTheme.appColors.dangerAccent.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedFilterTag = if (selectedFilterTag == "FAILED_SMS") "ALL" else "FAILED_SMS"
                                    }
                                    .testTag("khata_undelivered_sms_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isBn) {
                                                "$totalFailedSmsCount টি SMS পৌঁছায়নি"
                                            } else {
                                                "$totalFailedSmsCount SMS not delivered"
                                            },
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.appColors.dangerAccent
                                        )
                                        Text(
                                            text = when {
                                                exhaustedFailedSmsCount > 0 -> if (isBn) {
                                                    "$exhaustedFailedSmsCount টি ৩ বার চেষ্টার পরও ব্যর্থ — গ্রাহক কার্ড থেকে আবার পাঠান"
                                                } else {
                                                    "$exhaustedFailedSmsCount failed after 3 auto-retries — tap to view & retry"
                                                }
                                                else -> if (isBn) {
                                                    "নেটওয়ার্ক থাকলে স্বয়ংক্রিয়ভাবে আবার পাঠানো হবে — দেখতে ট্যাপ করুন"
                                                } else {
                                                    "Auto-retry scheduled when signal returns — tap to filter"
                                                }
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.appColors.textSecondary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (selectedFilterTag == "FAILED_SMS") {
                                            if (isBn) "সব দেখুন" else "Show All"
                                        } else {
                                            if (isBn) "দেখুন ›" else "View ›"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.appColors.dangerAccent
                                    )
                                }
                            }
                        }
                    }

                    if (pendingKhataRequests.isNotEmpty()) {
                        item(key = "pending_khata_requests_banner") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.appColors.lightGoldTint,
                                border = BorderStroke(1.dp, MaterialTheme.appColors.warningAccent.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { activeSubTab = 2 }
                                    .testTag("khata_requests_pending_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isBn) {
                                            "${pendingKhataRequests.size}টি নতুন অনলাইন খাতা অনুরোধ অপেক্ষমাণ আছে"
                                        } else {
                                            "${pendingKhataRequests.size} pending Online Khata request(s) waiting for approval"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.warningAccent,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isBn) "দেখুন ›" else "Review ›",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.appColors.navyPrimary
                                    )
                                }
                            }
                        }
                    }

                    item(key = "cust_header_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Customer Accounts",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textPrimary
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.appColors.elevatedSurface,
                                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                                    modifier = Modifier
                                        .then(if (isTablet) Modifier.size(48.dp) else Modifier)
                                        .clickable {
                                            selectedFilterTag = if (selectedFilterTag == "ONLINE_LINKS") "ALL" else "ONLINE_LINKS"
                                            Toast.makeText(
                                                context,
                                                if (isBn) "কোনো গ্রাহকের কার্ডে 'খাতা লিঙ্ক শেয়ার করুন' ট্যাপ করুন" else "Tap 'Share Khata link' on any customer card",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Link,
                                            contentDescription = "Filter Online Khata Links",
                                            tint = MaterialTheme.appColors.textPrimary,
                                            modifier = Modifier.padding(6.dp).size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Button(
                                    onClick = { showAddCustomerDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.appColors.primaryButtonBg,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = if (isTablet) Modifier.heightIn(min = 48.dp) else Modifier
                                ) {
                                    Icon(imageVector = Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add Customer", fontSize = adaptiveBodySize(12.sp, 14.sp), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    stickyHeader(key = "cust_sticky_search_filters", contentType = "sticky_filter_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.appColors.background)
                                .padding(top = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Search by customer name or phone...", fontSize = adaptiveBodySize(12.sp, 14.sp)) },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.appColors.cardSurface,
                                        unfocusedContainerColor = MaterialTheme.appColors.cardSurface,
                                        focusedBorderColor = MaterialTheme.appColors.navyPrimary,
                                        unfocusedBorderColor = MaterialTheme.appColors.cardBorder
                                    )
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                OutlinedButton(
                                    onClick = { sortByRisk = !sortByRisk },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, if (sortByRisk) MaterialTheme.appColors.primaryButtonBg else MaterialTheme.appColors.cardBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (sortByRisk) MaterialTheme.appColors.primaryButtonBg else MaterialTheme.appColors.cardSurface,
                                        contentColor = if (sortByRisk) Color.White else MaterialTheme.appColors.navyPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = if (isTablet) Modifier.heightIn(min = 48.dp) else Modifier
                                ) {
                                    Icon(Icons.Default.SwapVert, contentDescription = "Sort by Risk", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Risk", fontSize = adaptiveBodySize(12.sp, 14.sp), fontWeight = FontWeight.Bold)
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(customerFilterScrollState)
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                customerFilterChips.forEach { (filterKey, chipText) ->
                                    val isSel = selectedFilterTag == filterKey
                                    FilterChip(
                                        selected = isSel,
                                        onClick = { selectedFilterTag = filterKey },
                                        label = { Text(chipText, fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.appColors.accentGold,
                                            selectedLabelColor = Color(0xFF1F1600),
                                            containerColor = MaterialTheme.appColors.cardSurface,
                                            labelColor = MaterialTheme.appColors.textSecondary
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = MaterialTheme.appColors.cardBorder.copy(alpha = 0.7f))
                        }
                    }

                    if (filteredCustomers.isEmpty()) {
                        item(key = "customer_empty_state") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.appColors.textMuted,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (isBn) "কোনো গ্রাহক পাওয়া যায়নি" else "No matching customers found",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (isBn) "অনুসন্ধান বা ফিল্টার পরিবর্তন করে দেখুন" else "Try clearing search or switching filter chips",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.appColors.textSecondary
                                    )
                                }
                            }
                        }
                    } else if (isTablet) {
                        items(
                            items = customerTabletRows,
                            key = { "cust_row_${it.first().id}" },
                            contentType = { "customer_tablet_row" }
                        ) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                pair.forEach { rawCustomer ->
                                    val customer = resolveLiveCustomer(rawCustomer)
                                    val failedSmsEntries = failedSmsEntriesByCustomerId[customer.id].orEmpty()
                                    val linkedAccounts = approvedAccountsByCustomerId[customer.id].orEmpty()
                                    CustomerKhataCard(
                                        customer = customer,
                                        agingInfo = customerAgingMap[customer.id] ?: KhataUtils.CustomerAgingInfo(0L, null),
                                        isBn = isBn,
                                        isTablet = isTablet,
                                        modifier = Modifier.weight(1f),
                                        failedSmsEntries = failedSmsEntries,
                                        linkedOnlineAccounts = linkedAccounts,
                                        onRevokeOnlineKhata = { link -> accountPendingRevoke = customer to link },
                                        onRetrySmsClick = if (failedSmsEntries.isNotEmpty()) {
                                            {
                                                com.example.util.CustomerNotificationService.retryAllFailedSmsForCustomer(
                                                    context = context,
                                                    customer = customer,
                                                    failedEntries = failedSmsEntries,
                                                    currentTotalDueOverride = customer.balance,
                                                    isBn = isBn
                                                )
                                            }
                                        } else null,
                                        onToggleDontSendSms = { newDontSend ->
                                            viewModel.setCustomerDontSendSms(customer.id, newDontSend)
                                        },
                                        onCardClick = { selectedCustomerForLedger = customer },
                                        onEditClick = { customerToEdit = customer },
                                        onDeleteRequest = { customerPendingDelete = customer },
                                        onOpenPaymentDialog = { customPaymentCustomer = customer },
                                        onCopyKhataLink = { copyCustomerKhataLink(customer) },
                                        onShowKhataQr = { openCustomerKhataQr(customer) },
                                        onShareKhataLink = { shareCustomerKhataLink(customer, false) },
                                        onRegenerateKhataLink = { customerPendingLinkRegen = customer },
                                        onSendSmsClick = { sendCustomerReminder(customer, false) },
                                        onSendWhatsAppClick = { sendCustomerReminder(customer, true) },
                                        sharedShortDateFormat = sharedShortDateFormat
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        items(
                            items = filteredCustomers,
                            key = { "cust_${it.id}" },
                            contentType = { "customer_card" }
                        ) { rawCustomer ->
                            val customer = resolveLiveCustomer(rawCustomer)
                            val failedSmsEntries = failedSmsEntriesByCustomerId[customer.id].orEmpty()
                            val linkedAccounts = approvedAccountsByCustomerId[customer.id].orEmpty()
                            CustomerKhataCard(
                                customer = customer,
                                agingInfo = customerAgingMap[customer.id] ?: KhataUtils.CustomerAgingInfo(0L, null),
                                isBn = isBn,
                                isTablet = isTablet,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                failedSmsEntries = failedSmsEntries,
                                linkedOnlineAccounts = linkedAccounts,
                                onRevokeOnlineKhata = { link -> accountPendingRevoke = customer to link },
                                onRetrySmsClick = if (failedSmsEntries.isNotEmpty()) {
                                    {
                                        com.example.util.CustomerNotificationService.retryAllFailedSmsForCustomer(
                                            context = context,
                                            customer = customer,
                                            failedEntries = failedSmsEntries,
                                            currentTotalDueOverride = customer.balance,
                                            isBn = isBn
                                        )
                                    }
                                } else null,
                                onToggleDontSendSms = { newDontSend ->
                                    viewModel.setCustomerDontSendSms(customer.id, newDontSend)
                                },
                                onCardClick = { selectedCustomerForLedger = customer },
                                onEditClick = { customerToEdit = customer },
                                onDeleteRequest = { customerPendingDelete = customer },
                                onOpenPaymentDialog = { customPaymentCustomer = customer },
                                onCopyKhataLink = { copyCustomerKhataLink(customer) },
                                onShowKhataQr = { openCustomerKhataQr(customer) },
                                onShareKhataLink = { shareCustomerKhataLink(customer, false) },
                                onRegenerateKhataLink = { customerPendingLinkRegen = customer },
                                onSendSmsClick = { sendCustomerReminder(customer, false) },
                                onSendWhatsAppClick = { sendCustomerReminder(customer, true) },
                                sharedShortDateFormat = sharedShortDateFormat
                            )
                        }
                    }
                }

                1 -> {
                    khataPaymentClaimsItems(
                        state = claimsState,
                        isBn = isBn,
                        isTablet = isTablet
                    )
                }

                2 -> {
                    item(key = "khata_requests_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isBn) "অনলাইন খাতা অনুরোধ (${pendingKhataRequests.size})" else "Khata Requests (${pendingKhataRequests.size})",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textPrimary
                            )
                            Text(
                                text = if (isBn) {
                                    "গ্রাহকের টাইপ করা নম্বর যাচাইকৃত নয় — অনুমোদন ও লিঙ্ক করার আগে কল বা WhatsApp-এ নিশ্চিত হয়ে নিন।"
                                } else {
                                    "Numbers typed by customers are not OTP-verified. Call or WhatsApp to confirm before approving & linking."
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.appColors.textSecondary
                            )
                        }
                    }
                    if (pendingKhataRequests.isEmpty()) {
                        item(key = "khata_requests_empty") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (isBn) "কোনো অপেক্ষমাণ খাতা অনুরোধ নেই" else "No pending Khata requests",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (isBn) {
                                            "অনলাইন স্টোর থেকে গ্রাহক খাতা অ্যাক্সেস চাইলে এখানে দেখতে পাবেন।"
                                        } else {
                                            "When customers request private Khata access from the web store, they will appear here."
                                        },
                                        fontSize = 12.sp,
                                        color = MaterialTheme.appColors.textSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        items(pendingKhataRequests, key = { "kreq_${it.uid}" }) { req ->
                            com.example.ui.screens.khata.KhataRequestItemCard(
                                request = req,
                                customers = customers,
                                approvedAccounts = approvedCustomerAccounts,
                                isBn = isBn,
                                isBusy = busyKhataRequestUid == req.uid,
                                onApproveLink = { request, customer ->
                                    busyKhataRequestUid = request.uid
                                    viewModel.approveKhataRequest(request, customer, reviewerLabel) { res ->
                                        busyKhataRequestUid = null
                                        res.onSuccess {
                                            Toast.makeText(
                                                context,
                                                if (isBn) "${customer.name}-এর সাথে খাতা লিঙ্ক ও ব্যাকফিল সম্পন্ন!" else "Approved & linked to ${customer.name}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                err.message ?: (if (isBn) "অনুমোদন ব্যর্থ হয়েছে" else "Approval failed"),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                onCreateCustomerAndApprove = { request, name, phone, creditLimit ->
                                    busyKhataRequestUid = request.uid
                                    viewModel.createCustomerAndApproveKhataRequest(
                                        request = request,
                                        customerName = name,
                                        customerPhone = phone,
                                        creditLimit = creditLimit,
                                        reviewedBy = reviewerLabel
                                    ) { res ->
                                        busyKhataRequestUid = null
                                        res.onSuccess { created ->
                                            Toast.makeText(
                                                context,
                                                if (isBn) "${created.name} তৈরি ও অনলাইন খাতায় লিঙ্ক হয়েছে!" else "Created ${created.name} & approved Khata access",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                err.message ?: (if (isBn) "গ্রাহক তৈরি ব্যর্থ হয়েছে" else "Failed to create & link"),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                onReject = { request ->
                                    busyKhataRequestUid = request.uid
                                    viewModel.rejectKhataRequest(request.uid, reviewerLabel) { res ->
                                        busyKhataRequestUid = null
                                        res.onSuccess {
                                            Toast.makeText(
                                                context,
                                                if (isBn) "খাতা অনুরোধ বাতিল করা হয়েছে" else "Khata request rejected",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                err.message ?: (if (isBn) "বাতিল ব্যর্থ হয়েছে" else "Reject failed"),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                    }

                    if (rejectedOrRevokedKhataRequests.isNotEmpty()) {
                        item(key = "closed_khata_requests_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isBn) {
                                        "বাতিল / প্রত্যাহৃত অনুরোধ (${rejectedOrRevokedKhataRequests.size})"
                                    } else {
                                        "Rejected & Revoked Requests (${rejectedOrRevokedKhataRequests.size})"
                                    },
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "গ্রাহককে আবার অনুরোধ পাঠানোর অনুমতি দিতে 'অনুরোধ রিসেট করুন' ট্যাপ করুন।"
                                    } else {
                                        "Tap 'Reset request' to remove a rejected or revoked record so the customer can ask again."
                                    },
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.appColors.textSecondary
                                )
                            }
                        }
                        items(rejectedOrRevokedKhataRequests, key = { "closed_kreq_${it.uid}" }) { req ->
                            com.example.ui.screens.khata.ClosedKhataRequestCard(
                                request = req,
                                isBn = isBn,
                                isBusy = busyKhataRequestUid == req.uid,
                                onResetRequest = { request ->
                                    busyKhataRequestUid = request.uid
                                    viewModel.resetKhataRequest(request.uid) { res ->
                                        busyKhataRequestUid = null
                                        res.onSuccess {
                                            Toast.makeText(
                                                context,
                                                if (isBn) {
                                                    "অনুরোধ রিসেট হয়েছে — গ্রাহক এখন আবার অনুরোধ পাঠাতে পারবেন"
                                                } else {
                                                    "Request reset — customer can now request Khata access again"
                                                },
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                err.message ?: (if (isBn) "রিসেট ব্যর্থ হয়েছে" else "Reset failed"),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                    }
                }

                3 -> {
                    item(key = "sup_header_row") {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Supplier Accounts",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.appColors.textPrimary,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val sup = suppliers.firstOrNull {
                                            LedgerCalculator.roundMoney(supplierLiveBalanceMap[it.id] ?: it.balance) > 0.0
                                        } ?: suppliers.firstOrNull()
                                        if (sup != null) customPaymentSupplier = sup
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D), contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = if (isTablet) Modifier.heightIn(min = 48.dp) else Modifier
                                ) {
                                    Icon(imageVector = Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pay Dues", fontSize = adaptiveBodySize(11.sp, 13.sp), fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = { showAddSupplierDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.appColors.cardSurface,
                                        contentColor = MaterialTheme.appColors.navyPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = if (isTablet) Modifier.heightIn(min = 48.dp) else Modifier
                                ) {
                                    Icon(imageVector = Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add Supplier", fontSize = adaptiveBodySize(11.sp, 13.sp), fontWeight = FontWeight.Bold)
                                }

                                Button(
                                    onClick = {
                                        viewModel.openSupplierPurchaseBillDraft(
                                            initialSupplier = null,
                                            defaultSuppliers = suppliers
                                        )
                                        showSupplierPurchaseBillDialog = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (MaterialTheme.appColors.isDark) Color(0xFF881B38) else MaterialTheme.appColors.accentMaroon,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = if (isTablet) Modifier.heightIn(min = 48.dp) else Modifier
                                ) {
                                    Icon(imageVector = Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New Purchase", fontSize = adaptiveBodySize(11.sp, 13.sp), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    if (brokenRefundCandidates.isNotEmpty()) {
                        item(key = "sup_broken_refunds_banner") {
                            Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                                BrokenSupplierRefundsBanner(
                                    count = brokenRefundCandidates.size,
                                    isBn = isBn,
                                    onClick = { showBrokenRefundsDialog = true },
                                    testTag = "khata_broken_supplier_refunds_banner"
                                )
                            }
                        }
                    }

                    stickyHeader(key = "sup_sticky_search_filters", contentType = "sticky_filter_header") {
                        val supplierChipColors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
                            selectedLabelColor = Color.White,
                            containerColor = MaterialTheme.appColors.cardSurface,
                            labelColor = MaterialTheme.appColors.textSecondary
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.appColors.background)
                                .padding(top = 6.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search supplier by name, phone...", fontSize = adaptiveBodySize(12.sp, 14.sp)) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.appColors.cardSurface,
                                    unfocusedContainerColor = MaterialTheme.appColors.cardSurface,
                                    focusedBorderColor = MaterialTheme.appColors.navyPrimary,
                                    unfocusedBorderColor = MaterialTheme.appColors.cardBorder
                                )
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(supplierFilterScrollState)
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedSupplierFilter == "ALL",
                                    onClick = { selectedSupplierFilter = "ALL" },
                                    label = { Text("All (${suppliers.size})", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold) },
                                    colors = supplierChipColors
                                )
                                FilterChip(
                                    selected = selectedSupplierFilter == "PENDING_DUES",
                                    onClick = { selectedSupplierFilter = "PENDING_DUES" },
                                    label = { Text("Pending Dues ($pendingSuppliersCount)", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold) },
                                    colors = supplierChipColors
                                )
                                FilterChip(
                                    selected = selectedSupplierFilter == "SETTLED",
                                    onClick = { selectedSupplierFilter = "SETTLED" },
                                    label = { Text("Settled ($settledSuppliersCount)", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold) },
                                    colors = supplierChipColors
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = MaterialTheme.appColors.cardBorder.copy(alpha = 0.7f))
                        }
                    }

                    if (filteredSuppliers.isEmpty()) {
                        item(key = "supplier_empty_state") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
                                border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.appColors.textMuted,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (isBn) "কোনো মহাজন পাওয়া যায়নি" else "No matching suppliers found",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (isBn) "অনুসন্ধান বা ফিল্টার পরিবর্তন করে দেখুন" else "Try clearing search or switching filter chips",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.appColors.textSecondary
                                    )
                                }
                            }
                        }
                    } else if (isTablet) {
                        items(
                            items = supplierTabletRows,
                            key = { "sup_row_${it.first().id}" },
                            contentType = { "supplier_tablet_row" }
                        ) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                pair.forEach { supplier ->
                                    val billsCount = supplierBillsCountMap[supplier.id] ?: 0
                                    val liveBalance = supplierLiveBalanceMap[supplier.id] ?: LedgerCalculator.roundMoney(supplier.balance)
                                    SupplierCardItem(
                                        supplier = supplier,
                                        liveBalance = liveBalance,
                                        billsCount = billsCount,
                                        isTablet = isTablet,
                                        modifier = Modifier.weight(1f),
                                        onCardClick = {
                                            supplierHistoryInitialTab = 0
                                            selectedSupplierForHistoryId = supplier.id
                                        },
                                        onBillsClick = {
                                            supplierHistoryInitialTab = 1
                                            selectedSupplierForHistoryId = supplier.id
                                        },
                                        onShareClick = {
                                            val title = "Supplier Account: ${supplier.name}"
                                            val balanceText = SupplierKhataHelper.formatSupplierBalanceDisplay(liveBalance)
                                            val shareText = "Kali Mata Variety Store - Supplier: ${supplier.name}\nPhone: ${supplier.phone.ifBlank { "N/A" }}\nBalance: $balanceText"
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, title)
                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, title))
                                        },
                                        onEditClick = { supplierToEdit = supplier },
                                        onDeleteClick = { supplierPendingDelete = supplier },
                                        onPayClick = { customPaymentSupplier = supplier },
                                        onAddBillClick = {
                                            viewModel.openSupplierPurchaseBillDraft(
                                                initialSupplier = supplier,
                                                defaultSuppliers = suppliers
                                            )
                                            showSupplierPurchaseBillDialog = true
                                        }
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        items(
                            items = filteredSuppliers,
                            key = { "sup_${it.id}" },
                            contentType = { "supplier_card" }
                        ) { supplier ->
                            val billsCount = supplierBillsCountMap[supplier.id] ?: 0
                            val liveBalance = supplierLiveBalanceMap[supplier.id] ?: LedgerCalculator.roundMoney(supplier.balance)
                            SupplierCardItem(
                                supplier = supplier,
                                liveBalance = liveBalance,
                                billsCount = billsCount,
                                isTablet = isTablet,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                onCardClick = {
                                    supplierHistoryInitialTab = 0
                                    selectedSupplierForHistoryId = supplier.id
                                },
                                onBillsClick = {
                                    supplierHistoryInitialTab = 1
                                    selectedSupplierForHistoryId = supplier.id
                                },
                                onShareClick = {
                                    val title = "Supplier Account: ${supplier.name}"
                                    val balanceText = SupplierKhataHelper.formatSupplierBalanceDisplay(liveBalance)
                                    val shareText = "Kali Mata Variety Store - Supplier: ${supplier.name}\nPhone: ${supplier.phone.ifBlank { "N/A" }}\nBalance: $balanceText"
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, title)
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, title))
                                },
                                onEditClick = { supplierToEdit = supplier },
                                onDeleteClick = { supplierPendingDelete = supplier },
                                onPayClick = { customPaymentSupplier = supplier },
                                onAddBillClick = {
                                    viewModel.openSupplierPurchaseBillDraft(
                                        initialSupplier = supplier,
                                        defaultSuppliers = suppliers
                                    )
                                    showSupplierPurchaseBillDialog = true
                                }
                            )
                        }
                    }
                }

                4 -> {
                    if (shop2TransferState != null) {
                        shop2TransferSectionItems(
                            state = shop2TransferState,
                            isBn = isBn,
                            isTablet = isTablet,
                            availableHeight = availableHeight,
                            dateFmt = shop2DateFmt,
                            embeddedMode = true
                        )
                    }
                }

                5 -> {
                    khataTransactionHistoryItems(
                        state = historyState,
                        isBn = isBn,
                        isTablet = isTablet,
                        onRetryFailedSms = { entry, cust ->
                            val resolvedCustomer = (cust ?: customers.find { it.id == entry.partyId })?.let(::resolveLiveCustomer)
                            com.example.util.CustomerNotificationService.retryFailedSms(
                                context = context,
                                entry = entry,
                                customer = resolvedCustomer,
                                currentTotalDueOverride = resolvedCustomer?.balance,
                                isBn = isBn
                            )
                        }
                    )
                }
            }
        }
    }

    KhataPaymentClaimsDialogs(
        state = claimsState,
        currentUser = currentUser,
        isBn = isBn,
        onApproveClaim = { claim, confirmedBy ->
            val claimCustomer = customers.find { it.id == claim.customerId }?.let(::resolveLiveCustomer)
            val previousDue = claimCustomer?.balance ?: 0.0
            viewModel.approvePaymentClaim(claim, confirmedBy) { res ->
                res.onSuccess {
                    Toast.makeText(
                        context,
                        if (isBn) "পেমেন্ট দাবি অনুমোদিত হয়েছে" else "Claim Approved",
                        Toast.LENGTH_SHORT
                    ).show()
                    if (claimCustomer != null && claim.claimedAmount > 0.005) {
                        val newDue = (previousDue - claim.claimedAmount).coerceAtLeast(0.0)
                        val createdEntryId = viewModel.getLastCreatedLedgerEntryId(claimCustomer.id)
                        promptKhataEntryNotification(
                            customer = claimCustomer,
                            type = com.example.util.CustomerNotificationEventType.PAYMENT_RECEIVED,
                            amount = claim.claimedAmount,
                            previousDue = previousDue,
                            newDue = newDue,
                            paymentMode = "UPI",
                            note = claim.note,
                            entryId = createdEntryId,
                            label = "KhataApproveClaim"
                        )
                    }
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: if (isBn) "দাবি অনুমোদন করা যায়নি" else "Failed to approve claim",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        },
        onRejectClaim = { claim, reason, rejectedBy ->
            viewModel.rejectPaymentClaim(claim, reason, rejectedBy) { res ->
                res.onSuccess {
                    Toast.makeText(
                        context,
                        if (isBn) "পেমেন্ট দাবি প্রত্যাখ্যাত হয়েছে" else "Claim Rejected",
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: if (isBn) "দাবি প্রত্যাখ্যান করা যায়নি" else "Failed to reject claim",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    )

    KhataTransactionHistoryDialogs(state = historyState)

    if (shop2TransferState != null) {
        Shop2TransferHubDialogs(state = shop2TransferState, viewModel = viewModel, isBn = isBn)
    }

    // Modal: Custom Payment & Khata (Customer)
    if (customPaymentCustomer != null) {
        val rawCust = customPaymentCustomer!!
        val cust = resolveLiveCustomer(customers.find { it.id == rawCust.id } ?: rawCust)
        CustomPaymentAndKhataDialog(
            partyName = cust.name,
            currentDueBalance = cust.balance,
            isSupplier = false,
            drawerAvailable = drawerAvailable,
            reserveAvailable = reserveAvailable,
            onDismissRequest = { customPaymentCustomer = null },
            onSavePaymentWithCashSource = { amount, isCreditGiven, mode, note, cashSource, proofPhotoUri ->
                if (amount <= 0.0) return@CustomPaymentAndKhataDialog
                val previousDue = cust.balance
                if (isCreditGiven) {
                    val entry = LedgerEntry(
                        id = UUID.randomUUID().toString(),
                        partyType = "CUSTOMER",
                        partyId = cust.id,
                        partyName = cust.name,
                        type = "CREDIT_GIVEN",
                        amount = amount,
                        datetime = System.currentTimeMillis(),
                        note = note.ifBlank {
                            when (com.example.util.CustomerCreditCashSource.fromKeyOrNull(cashSource)) {
                                com.example.util.CustomerCreditCashSource.DRAWER -> "Cash Udhar Given (Galla)"
                                com.example.util.CustomerCreditCashSource.RESERVE -> "Cash Udhar Given (Reserve)"
                                else -> "Manual Credit Entry"
                            }
                        },
                        cashSource = cashSource,
                        proofPhotoUri = proofPhotoUri,
                        needsSync = true
                    )
                    viewModel.addLedgerEntry(entry) { res ->
                        res.onSuccess {
                            Toast.makeText(context, if (isBn) "এন্ট্রি সফলভাবে সংরক্ষিত হয়েছে" else "Entry Saved Successfully", Toast.LENGTH_SHORT).show()
                            val newDue = (previousDue + amount).coerceAtLeast(0.0)
                            promptKhataEntryNotification(
                                customer = cust,
                                type = com.example.util.CustomerNotificationEventType.MANUAL_DEBIT,
                                amount = amount,
                                previousDue = previousDue,
                                newDue = newDue,
                                note = note,
                                entryId = entry.id,
                                label = "KhataCardManualDebit"
                            )
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Failed to sync entry", Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    viewModel.recordCustomerPayment(cust.id, amount, mode, note, proofPhotoUri) { res ->
                        res.onSuccess {
                            Toast.makeText(context, if (isBn) "পেমেন্ট সফলভাবে সংরক্ষিত হয়েছে" else "Payment Saved Successfully", Toast.LENGTH_SHORT).show()
                            val newDue = (previousDue - amount).coerceAtLeast(0.0)
                            val createdEntryId = viewModel.getLastCreatedLedgerEntryId(cust.id)
                            promptKhataEntryNotification(
                                customer = cust,
                                type = com.example.util.CustomerNotificationEventType.PAYMENT_RECEIVED,
                                amount = amount,
                                previousDue = previousDue,
                                newDue = newDue,
                                paymentMode = mode,
                                note = note,
                                entryId = createdEntryId,
                                label = "KhataCardReceivePayment"
                            )
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Failed to sync payment", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                customPaymentCustomer = null
            },
            onSavePayment = { amount, isCreditGiven, mode, note, proofPhotoUri ->
                if (amount <= 0.0) return@CustomPaymentAndKhataDialog
                val previousDue = cust.balance
                if (isCreditGiven) {
                    val entry = LedgerEntry(
                        id = UUID.randomUUID().toString(),
                        partyType = "CUSTOMER",
                        partyId = cust.id,
                        partyName = cust.name,
                        type = "CREDIT_GIVEN",
                        amount = amount,
                        datetime = System.currentTimeMillis(),
                        note = note.ifBlank { "Manual Credit Entry" },
                        proofPhotoUri = proofPhotoUri,
                        needsSync = true
                    )
                    viewModel.addLedgerEntry(entry) { res ->
                        res.onSuccess {
                            Toast.makeText(context, if (isBn) "এন্ট্রি সফলভাবে সংরক্ষিত হয়েছে" else "Entry Saved Successfully", Toast.LENGTH_SHORT).show()
                            val newDue = (previousDue + amount).coerceAtLeast(0.0)
                            promptKhataEntryNotification(
                                customer = cust,
                                type = com.example.util.CustomerNotificationEventType.MANUAL_DEBIT,
                                amount = amount,
                                previousDue = previousDue,
                                newDue = newDue,
                                note = note,
                                entryId = entry.id,
                                label = "KhataCardManualDebit"
                            )
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Failed to sync entry", Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    viewModel.recordCustomerPayment(cust.id, amount, mode, note, proofPhotoUri) { res ->
                        res.onSuccess {
                            Toast.makeText(context, if (isBn) "পেমেন্ট সফলভাবে সংরক্ষিত হয়েছে" else "Payment Saved Successfully", Toast.LENGTH_SHORT).show()
                            val newDue = (previousDue - amount).coerceAtLeast(0.0)
                            val createdEntryId = viewModel.getLastCreatedLedgerEntryId(cust.id)
                            promptKhataEntryNotification(
                                customer = cust,
                                type = com.example.util.CustomerNotificationEventType.PAYMENT_RECEIVED,
                                amount = amount,
                                previousDue = previousDue,
                                newDue = newDue,
                                paymentMode = mode,
                                note = note,
                                entryId = createdEntryId,
                                label = "KhataCardReceivePayment"
                            )
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Failed to sync payment", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                customPaymentCustomer = null
            },
            onSaveAdjustment = { amount, note, proofPhotoUri ->
                if (amount <= 0.0) return@CustomPaymentAndKhataDialog
                val previousDue = cust.balance
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = cust.id,
                    partyName = cust.name,
                    type = "CREDIT_REDUCED",
                    amount = amount,
                    datetime = System.currentTimeMillis(),
                    note = note.ifBlank { "Manual Adjustment" },
                    proofPhotoUri = proofPhotoUri,
                    needsSync = true
                )
                viewModel.addLedgerEntry(entry) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "সমন্বয় সংরক্ষিত হয়েছে" else "Adjustment Saved", Toast.LENGTH_SHORT).show()
                        val newDue = (previousDue - amount).coerceAtLeast(0.0)
                        promptKhataEntryNotification(
                            customer = cust,
                            type = com.example.util.CustomerNotificationEventType.MANUAL_CREDIT,
                            amount = amount,
                            previousDue = previousDue,
                            newDue = newDue,
                            note = note,
                            entryId = entry.id,
                            label = "KhataCardManualCredit"
                        )
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to sync adjustment", Toast.LENGTH_LONG).show()
                    }
                }
                customPaymentCustomer = null
            }
        )
    }

    // Modal: Custom Payment & Khata (Supplier)
    if (customPaymentSupplier != null) {
        val sup = customPaymentSupplier!!
        val liveDueBalance = supplierLiveBalanceMap[sup.id] ?: LedgerCalculator.roundMoney(sup.balance)
        CustomPaymentAndKhataDialog(
            partyName = sup.name,
            currentDueBalance = liveDueBalance,
            isSupplier = true,
            drawerAvailable = drawerAvailable,
            reserveAvailable = reserveAvailable,
            onDismissRequest = { customPaymentSupplier = null },
            onSavePaymentWithPlan = { amount, isCreditGiven, mode, note, cashPlan, includeOwnerAdded, proofPhotoUri ->
                if (amount <= 0.0) return@CustomPaymentAndKhataDialog
                if (isCreditGiven) {
                    val entry = LedgerEntry(
                        id = UUID.randomUUID().toString(),
                        partyType = "SUPPLIER",
                        partyId = sup.id,
                        partyName = sup.name,
                        type = "CREDIT_TAKEN",
                        amount = amount,
                        datetime = System.currentTimeMillis(),
                        note = note.ifBlank { "Supplier Due Added" },
                        proofPhotoUri = proofPhotoUri,
                        needsSync = true
                    )
                    viewModel.addLedgerEntry(entry)
                } else {
                    viewModel.recordSupplierPayment(
                        supplierId = sup.id,
                        amount = amount,
                        paidVia = mode,
                        note = note,
                        cashSourcePlan = cashPlan,
                        includeOwnerAddedCash = includeOwnerAdded,
                        proofPhotoUri = proofPhotoUri
                    )
                }
                Toast.makeText(context, if (isBn) "মহাজন পেমেন্ট রেকর্ড করা হয়েছে" else "Supplier Payment Recorded", Toast.LENGTH_SHORT).show()
                customPaymentSupplier = null
            },
            onSavePayment = { _, _, _, _, _ -> }
        )
    }

    // Modal: Supplier Purchase Bill
    if (showSupplierPurchaseBillDialog) {
        SupplierPurchaseBillDialog(
            suppliers = suppliers,
            products = products,
            draftState = purchaseBillDraft,
            onDraftChange = { transform ->
                viewModel.updateSupplierPurchaseBillDraft(transform)
            },
            onClearDraft = {
                viewModel.clearSupplierPurchaseBillDraft()
            },
            managedCategories = managedCategories,
            isSaving = isSavingPurchaseBill,
            drawerAvailable = drawerAvailable,
            reserveAvailable = reserveAvailable,
            onSaveNewProduct = { newProd, onResult ->
                viewModel.saveProduct(newProd, onResult)
            },
            onDismissRequest = {
                if (!isSavingPurchaseBill) {
                    showSupplierPurchaseBillDialog = false
                }
            },
            onSavePurchaseBillWithCashPlan = { purchase, items, _, priceUpdates, cashPlan, includeOwnerAdded ->
                if (purchaseBillDraft.isEditMode) {
                    viewModel.updatePurchase(
                        purchase = purchase,
                        items = items,
                        priceUpdates = priceUpdates,
                        cashSourcePlan = cashPlan,
                        includeOwnerAddedCash = includeOwnerAdded,
                        onError = { errMsg ->
                            Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                        },
                        onComplete = {
                            viewModel.clearSupplierPurchaseBillDraft()
                            showSupplierPurchaseBillDialog = false
                            Toast.makeText(
                                context,
                                if (isBn) "ক্রয় বিল আপডেট হয়েছে" else "Purchase bill updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                } else {
                    viewModel.recordPurchase(
                        purchase = purchase,
                        items = items,
                        priceUpdates = priceUpdates,
                        cashSourcePlan = cashPlan,
                        includeOwnerAddedCash = includeOwnerAdded,
                        onError = { errMsg ->
                            Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                        },
                        onComplete = {
                            viewModel.clearSupplierPurchaseBillDraft()
                            showSupplierPurchaseBillDialog = false
                            Toast.makeText(context, "Purchase bill saved", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            },
            onSavePurchaseBill = { _, _, _, _ -> }
        )
    }

    // Modal: Full Supplier Khata & History (Ledger + Purchase Bills & Items)
    val activeSupplierForHistory = remember(suppliers, selectedSupplierForHistoryId) {
        selectedSupplierForHistoryId?.let { targetId ->
            suppliers.find { it.id == targetId }
        }
    }
    if (activeSupplierForHistory != null) {
        SupplierKhataHistoryDialog(
            supplier = activeSupplierForHistory,
            allLedgerEntries = allLedgerEntries,
            purchases = purchases,
            allPurchaseItems = allPurchaseItems,
            products = products,
            initialTab = supplierHistoryInitialTab,
            onDismiss = { selectedSupplierForHistoryId = null },
            onPayDuesClick = { sup ->
                customPaymentSupplier = sup
            },
            onAddBillClick = { sup ->
                viewModel.openSupplierPurchaseBillDraft(
                    initialSupplier = sup,
                    defaultSuppliers = suppliers
                )
                showSupplierPurchaseBillDialog = true
            },
            onShareStatementClick = { sup, statementText ->
                val title = "Supplier Statement: ${sup.name}"
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, statementText)
                }
                context.startActivity(Intent.createChooser(shareIntent, title))
            },
            onEditSupplierClick = { sup ->
                supplierToEdit = sup
            },
            onEditLedgerEntryClick = { entry ->
                if (SupplierKhataHelper.isSupplierRefundEntry(entry)) {
                    refundEntryToEdit = entry
                    supplierForRefund = suppliers.find { it.id == entry.partyId } ?: activeSupplierForHistory
                } else {
                    supplierLedgerEntryToEdit = entry
                }
            },
            onDeleteLedgerEntryClick = { entry ->
                supplierLedgerEntryToDelete = entry
            },
            onEditBillClick = { purch, billItems ->
                viewModel.openPurchaseBillEditDraft(purch, billItems)
                showSupplierPurchaseBillDialog = true
            },
            onRefundClick = { targetSup ->
                refundEntryToEdit = null
                supplierForRefund = targetSup
            }
        )
    }

    supplierLedgerEntryToEdit?.let { entry ->
        EditSupplierLedgerEntryDialog(
            entry = entry,
            isBn = isBn,
            onDismiss = { supplierLedgerEntryToEdit = null },
            onConfirm = { updatedEntry ->
                viewModel.updateLedgerEntry(updatedEntry) { res ->
                    res.onSuccess {
                        supplierLedgerEntryToEdit = null
                        Toast.makeText(
                            context,
                            if (isBn) "লেনদেন এন্ট্রি আপডেট হয়েছে" else "Ledger entry updated",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: if (isBn) "আপডেট ব্যর্থ হয়েছে" else "Failed to update ledger entry",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    supplierLedgerEntryToDelete?.let { entry ->
        if (SupplierKhataHelper.isSupplierRefundEntry(entry)) {
            val pocketLabel = SupplierKhataHelper.refundPocketLabel(entry.cashSource, isBn)
            AlertDialog(
                onDismissRequest = { if (!gallaActionInFlight) supplierLedgerEntryToDelete = null },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(
                        text = if (isBn) "রিফান্ড এন্ট্রি মুছবেন?" else "Delete Supplier Refund?",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = if (isBn) {
                            "এই ₹${LedgerCalculator.formatMoney(entry.amount)} রিফান্ডটি মুছে ফেললে সরবরাহকারীর খাতার হিসাব এবং $pocketLabel-এর টাকার লেজার উভয়ই আগের অবস্থায় ফিরে যাবে।"
                        } else {
                            "Deleting this ₹${LedgerCalculator.formatMoney(entry.amount)} refund will reverse both the supplier Khata balance and the $pocketLabel money ledger entry together."
                        }
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteSupplierRefund(
                                refundId = entry.id,
                                onResult = { res ->
                                    res.onSuccess {
                                        supplierLedgerEntryToDelete = null
                                        Toast.makeText(
                                            context,
                                            if (isBn) "রিফান্ড মুছে হিসাব রিভার্স করা হয়েছে" else "Refund deleted and balances reversed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.message ?: if (isBn) "রিফান্ড মুছতে ব্যর্থ" else "Failed to delete refund",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            )
                        },
                        enabled = !gallaActionInFlight,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("khata_confirm_delete_supplier_refund_btn")
                    ) {
                        Text(if (isBn) "মুছে রিভার্স করুন" else "Delete & Reverse")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { supplierLedgerEntryToDelete = null },
                        enabled = !gallaActionInFlight,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isBn) "বাতিল" else "Cancel")
                    }
                }
            )
        } else {
            DeleteSupplierLedgerEntryDialog(
                entry = entry,
                isBn = isBn,
                onDismiss = { supplierLedgerEntryToDelete = null },
                onConfirmDelete = { target ->
                    viewModel.deleteLedgerEntry(target.id) { res ->
                        res.onSuccess {
                            supplierLedgerEntryToDelete = null
                            Toast.makeText(
                                context,
                                if (isBn) "লেনদেন এন্ট্রি মুছে ফেলা হয়েছে" else "Ledger entry deleted",
                                Toast.LENGTH_SHORT
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.message ?: if (isBn) "মুছে ফেলা ব্যর্থ হয়েছে" else "Failed to delete ledger entry",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }
    }

    if (supplierForRefund != null || refundEntryToEdit != null) {
        val editingEntry = refundEntryToEdit
        val initialSupId = editingEntry?.partyId?.takeIf { it.isNotBlank() } ?: supplierForRefund?.id.orEmpty()
        SupplierRefundDialog(
            suppliers = suppliers,
            initialSupplierId = initialSupId,
            initialLedgerEntry = editingEntry,
            initialPocket = CashPocket.DRAWER,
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
                        datetimeMs = datetimeMs,
                        onResult = { res ->
                            isSavingSupplierRefund = false
                            res.onSuccess {
                                refundEntryToEdit = null
                                supplierForRefund = null
                                Toast.makeText(
                                    context,
                                    if (editingEntry != null) {
                                        if (isBn) "রিফান্ড আপডেট হয়েছে" else "Supplier refund updated"
                                    } else {
                                        if (isBn) "রিফান্ড সেভ হয়েছে" else "Supplier refund saved"
                                    },
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: if (isBn) "রিফান্ড সেভ করা যায়নি" else "Failed to save supplier refund",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )
                }
            },
            onDismiss = {
                if (!isSavingSupplierRefund && !gallaActionInFlight) {
                    refundEntryToEdit = null
                    supplierForRefund = null
                }
            }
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
                            brokenRefundScanTrigger++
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

    // Modal: Customer Ledger / Details
    if (selectedCustomerForLedger != null) {
        val rawActiveCustomer = customers.find { it.id == selectedCustomerForLedger!!.id } ?: selectedCustomerForLedger!!
        val activeCustomer = resolveLiveCustomer(rawActiveCustomer)
        CustomerLedgerDialog(
            customer = activeCustomer,
            allLedgerEntries = allLedgerEntries,
            sales = sales,
            allSaleItems = allSaleItems,
            loyaltyTransactions = loyaltyTransactions,
            loyaltyConfig = loyaltyConfig,
            onAdjustLoyaltyPoints = { delta, note, cb ->
                viewModel.adjustCustomerLoyaltyPoints(activeCustomer.id, delta, note, cb)
            },
            drawerAvailable = drawerAvailable,
            reserveAvailable = reserveAvailable,
            onAddDebitWithCashSource = { amount, note, cashSource, proofPhotoUri ->
                if (amount <= 0.0) return@CustomerLedgerDialog
                val previousDue = activeCustomer.balance
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = activeCustomer.id,
                    partyName = activeCustomer.name,
                    type = "CREDIT_GIVEN",
                    amount = amount,
                    datetime = System.currentTimeMillis(),
                    note = note.ifBlank {
                        when (com.example.util.CustomerCreditCashSource.fromKeyOrNull(cashSource)) {
                            com.example.util.CustomerCreditCashSource.DRAWER -> "Cash Udhar Given (Galla)"
                            com.example.util.CustomerCreditCashSource.RESERVE -> "Cash Udhar Given (Reserve)"
                            else -> "Manual Credit"
                        }
                    },
                    cashSource = cashSource,
                    proofPhotoUri = proofPhotoUri,
                    needsSync = true
                )
                viewModel.addLedgerEntry(entry) { res ->
                    res.onSuccess {
                        val newDue = (previousDue + amount).coerceAtLeast(0.0)
                        promptKhataEntryNotification(
                            customer = activeCustomer,
                            type = com.example.util.CustomerNotificationEventType.MANUAL_DEBIT,
                            amount = amount,
                            previousDue = previousDue,
                            newDue = newDue,
                            note = note,
                            entryId = entry.id,
                            label = "CustomerLedgerManualDebit"
                        )
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to add credit entry", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onEditCreditEntry = { updatedEntry ->
                viewModel.updateLedgerEntry(updatedEntry) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "বাকি এন্ট্রি আপডেট হয়েছে" else "Credit entry updated", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to update credit entry", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onUpdateLedgerEntryPhotos = { updatedEntry ->
                viewModel.updateLedgerEntry(updatedEntry) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "রসিদের ছবি আপডেট হয়েছে" else "Receipt photos updated", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to update photos", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDeleteCreditEntry = { targetEntry ->
                viewModel.deleteLedgerEntry(targetEntry.id) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "বাকি এন্ট্রি মুছে ফেলা হয়েছে" else "Credit entry deleted", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to delete credit entry", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { selectedCustomerForLedger = null },
            onRecordPayment = { amount, mode, note, proofPhotoUri ->
                if (amount <= 0.0) return@CustomerLedgerDialog
                val previousDue = activeCustomer.balance
                viewModel.recordCustomerPayment(activeCustomer.id, amount, mode, note, proofPhotoUri) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "পেমেন্ট রেকর্ড হয়েছে" else "Payment Recorded", Toast.LENGTH_SHORT).show()
                        val newDue = (previousDue - amount).coerceAtLeast(0.0)
                        val createdEntryId = viewModel.getLastCreatedLedgerEntryId(activeCustomer.id)
                        promptKhataEntryNotification(
                            customer = activeCustomer,
                            type = com.example.util.CustomerNotificationEventType.PAYMENT_RECEIVED,
                            amount = amount,
                            previousDue = previousDue,
                            newDue = newDue,
                            paymentMode = mode,
                            note = note,
                            entryId = createdEntryId,
                            label = "CustomerLedgerReceivePayment"
                        )
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to record payment", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onAddDebit = { amount, note, proofPhotoUri ->
                if (amount <= 0.0) return@CustomerLedgerDialog
                val previousDue = activeCustomer.balance
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = activeCustomer.id,
                    partyName = activeCustomer.name,
                    type = "CREDIT_GIVEN",
                    amount = amount,
                    datetime = System.currentTimeMillis(),
                    note = note.ifBlank { "Manual Credit" },
                    proofPhotoUri = proofPhotoUri,
                    needsSync = true
                )
                viewModel.addLedgerEntry(entry) { res ->
                    res.onSuccess {
                        val newDue = (previousDue + amount).coerceAtLeast(0.0)
                        promptKhataEntryNotification(
                            customer = activeCustomer,
                            type = com.example.util.CustomerNotificationEventType.MANUAL_DEBIT,
                            amount = amount,
                            previousDue = previousDue,
                            newDue = newDue,
                            note = note,
                            entryId = entry.id,
                            label = "CustomerLedgerManualDebit"
                        )
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to add credit entry", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onAddAdjustment = { amount, note, proofPhotoUri ->
                if (amount <= 0.0) return@CustomerLedgerDialog
                val previousDue = activeCustomer.balance
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = activeCustomer.id,
                    partyName = activeCustomer.name,
                    type = "CREDIT_REDUCED",
                    amount = amount,
                    datetime = System.currentTimeMillis(),
                    note = note.ifBlank { "Manual Adjustment" },
                    proofPhotoUri = proofPhotoUri,
                    needsSync = true
                )
                viewModel.addLedgerEntry(entry) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "সমন্বয় সংরক্ষিত হয়েছে" else "Adjustment Saved", Toast.LENGTH_SHORT).show()
                        val newDue = (previousDue - amount).coerceAtLeast(0.0)
                        promptKhataEntryNotification(
                            customer = activeCustomer,
                            type = com.example.util.CustomerNotificationEventType.MANUAL_CREDIT,
                            amount = amount,
                            previousDue = previousDue,
                            newDue = newDue,
                            note = note,
                            entryId = entry.id,
                            label = "CustomerLedgerManualCredit"
                        )
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to save adjustment", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onApplyInterest = { amount, note ->
                if (amount <= 0.0) return@CustomerLedgerDialog
                val previousDue = activeCustomer.balance
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = activeCustomer.id,
                    partyName = activeCustomer.name,
                    type = "INTEREST",
                    amount = amount,
                    datetime = System.currentTimeMillis(),
                    note = note,
                    needsSync = true
                )
                viewModel.addLedgerEntry(entry) { res ->
                    res.onSuccess {
                        val newDue = (previousDue + amount).coerceAtLeast(0.0)
                        promptKhataEntryNotification(
                            customer = activeCustomer,
                            type = com.example.util.CustomerNotificationEventType.MANUAL_DEBIT,
                            amount = amount,
                            previousDue = previousDue,
                            newDue = newDue,
                            note = note,
                            entryId = entry.id,
                            label = "CustomerLedgerInterest"
                        )
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to apply interest", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onShareKhataLink = { cust -> shareCustomerKhataLink(cust, false) },
            onRegenerateKhataLink = { cust -> customerPendingLinkRegen = cust },
            onSendSmsReminder = { cust -> sendCustomerReminder(cust, false) },
            onSendWhatsAppReminder = { cust -> sendCustomerReminder(cust, true) },
            onSendBillNotification = { cust, sale, items, viaWhatsApp ->
                sendCustomerBillNotification(cust, sale, items, viaWhatsApp)
            },
            onEnsureShareToken = { customerId, callback ->
                viewModel.ensureCustomerShareLink(customerId, regenerate = false) { res ->
                    callback(
                        res.getOrNull()?.shareToken?.trim()
                            ?.takeIf { KhataLinkHelper.isValidShareToken(it) }
                    )
                }
            }
        )
    }

    // Confirmation dialog for regenerating a customer's Khata share link
    if (customerPendingLinkRegen != null) {
        val targetCust = customerPendingLinkRegen!!
        AlertDialog(
            onDismissRequest = { customerPendingLinkRegen = null },
            title = {
                Text(if (isBn) "নতুন খাতা লিঙ্ক তৈরি করবেন?" else "Regenerate Khata Link?")
            },
            text = {
                Text(
                    if (isBn) {
                        "${targetCust.name}-এর পুরোনো খাতা লিঙ্ক বাতিল হয়ে যাবে এবং নতুন একটি নিরাপদ লিঙ্ক তৈরি হবে।"
                    } else {
                        "This will revoke ${targetCust.name}'s previous Khata link and generate a new secure link."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        customerPendingLinkRegen = null
                        shareCustomerKhataLink(targetCust, true)
                    },
                    modifier = Modifier.testTag("confirm_regenerate_khata_link")
                ) {
                    Text(if (isBn) "তৈরি ও শেয়ার করুন" else "Regenerate & Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { customerPendingLinkRegen = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Counter QR Code Popup for Customer Digital Khata
    if (customerForQrPopup != null) {
        val rawQrTarget = customers.find { it.id == customerForQrPopup!!.id } ?: customerForQrPopup!!
        val qrTarget = resolveLiveCustomer(rawQrTarget)
        CustomerKhataQrDialog(
            customer = qrTarget,
            isBn = isBn,
            onCopyLink = { copyCustomerKhataLink(qrTarget) },
            onShareLink = { shareCustomerKhataLink(qrTarget, false) },
            onDismiss = { customerForQrPopup = null }
        )
    }

    // Confirmation dialog before revoking private Online Khata access
    if (accountPendingRevoke != null) {
        val (revokeCust, revokeLink) = accountPendingRevoke!!
        val acctDesc = revokeLink.email.ifBlank { revokeLink.phone.ifBlank { revokeLink.name } }
        AlertDialog(
            onDismissRequest = { accountPendingRevoke = null },
            title = {
                Text(
                    text = if (isBn) "অনলাইন খাতা অ্যাক্সেস বাতিল করবেন?" else "Revoke Online Khata Access?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (isBn) {
                        "${revokeCust.name}-এর সাথে লিঙ্ক থাকা অনলাইন অ্যাকাউন্ট ($acctDesc)-এর অ্যাক্সেস বাতিল করা হবে এবং তাদের ক্লাউড খাতা কপি মুছে ফেলা হবে।"
                    } else {
                        "This removes private Online Khata access for $acctDesc (linked to ${revokeCust.name}) and deletes their private cloud ledger mirror."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        accountPendingRevoke = null
                        viewModel.revokeCustomerKhataAccess(revokeLink, reviewerLabel) { res ->
                            res.onSuccess {
                                Toast.makeText(
                                    context,
                                    if (isBn) "অনলাইন খাতা অ্যাক্সেস বাতিল হয়েছে" else "Online Khata access revoked",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: (if (isBn) "বাতিল ব্যর্থ হয়েছে" else "Failed to revoke access"),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.appColors.dangerAccent)
                ) {
                    Text(if (isBn) "অ্যাক্সেস বাতিল করুন" else "Revoke Access", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { accountPendingRevoke = null }) {
                    Text(if (isBn) "ফিরে যান" else "Cancel")
                }
            }
        )
    }

    // Confirmation dialog before deleting a customer (prevents accidental mis-taps)
    if (customerPendingDelete != null) {
        val deleteTarget = customerPendingDelete!!
        AlertDialog(
            onDismissRequest = { customerPendingDelete = null },
            title = {
                Text(
                    text = if (isBn) "${deleteTarget.name}-কে মুছে ফেলবেন?" else "Delete ${deleteTarget.name}?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (isBn) {
                        "এই গ্রাহকের অ্যাকাউন্ট মুছে ফেলা হবে এবং তাঁর ডিজিটাল খাতা লিঙ্ক বাতিল হয়ে যাবে।"
                    } else {
                        "This removes the customer account and revokes their active digital Khata link."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        customerPendingDelete = null
                        viewModel.deleteCustomer(deleteTarget.id) { res ->
                            res.onSuccess {
                                Toast.makeText(
                                    context,
                                    if (isBn) "গ্রাহক মুছে ফেলা হয়েছে" else "Customer Deleted",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.message ?: "Failed to delete customer",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_delete_customer")
                ) {
                    Text(if (isBn) "মুছে ফেলুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { customerPendingDelete = null }) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }

    // Confirmation dialog before deleting a supplier (with balance/bills warnings & 3s protection)
    if (supplierPendingDelete != null) {
        val sup = supplierPendingDelete!!
        val linkedBillsCount = remember(purchases, sup.id, sup.name) {
            purchases.count { SupplierKhataHelper.matchesSupplierPurchase(sup, it) }
        }
        val linkedLedgerCount = remember(allLedgerEntries, sup.id, sup.name) {
            allLedgerEntries.count { SupplierKhataHelper.matchesSupplierLedgerEntry(sup, it) }
        }
        val liveBalance = supplierLiveBalanceMap[sup.id] ?: LedgerCalculator.roundMoney(sup.balance)
        DeleteSupplierConfirmDialog(
            supplier = sup.copy(balance = liveBalance),
            billsCount = linkedBillsCount,
            paymentHistoryCount = linkedLedgerCount,
            onDismiss = { supplierPendingDelete = null },
            onConfirmDelete = {
                supplierPendingDelete = null
                viewModel.deleteSupplier(sup.id) {
                    Toast.makeText(
                        context,
                        if (isBn) "সরবরাহকারী মুছে ফেলা হয়েছে" else "Supplier Deleted",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    // Modal: Add Customer
    if (showAddCustomerDialog) {
        val activeStaffId by viewModel.activeStaffId.collectAsState()
        val ownerTempUnlocked by viewModel.ownerTempUnlocked.collectAsState()
        val isAdminForAdd = com.example.util.CustomerFormValidator.isAdminSession(
            effectiveUser = currentUser,
            activeStaffId = activeStaffId,
            ownerTempUnlocked = ownerTempUnlocked
        )
        AddEditCustomerDialog(
            customer = null,
            isAdmin = isAdminForAdd,
            onDismiss = { showAddCustomerDialog = false },
            onSave = { newCustomer ->
                viewModel.saveCustomer(newCustomer) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "গ্রাহক যোগ হয়েছে" else "Customer Added", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to save customer", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onSaveNewWithDue = { newCustomer, openingDue, openingDueNote, proofPhotoUri ->
                viewModel.createCustomerWithOpeningDue(
                    customer = newCustomer,
                    openingDue = openingDue,
                    openingDueNote = openingDueNote,
                    proofPhotoUri = proofPhotoUri
                ) { res ->
                    res.onSuccess {
                        val msg = if (openingDue > 0.005) {
                            val dueFmt = if (openingDue % 1.0 == 0.0) openingDue.toLong().toString() else String.format(Locale.US, "%.2f", openingDue)
                            if (isBn) "₹$dueFmt পূর্বের বাকি সহ গ্রাহক যোগ হয়েছে" else "Customer added with ₹$dueFmt previous due"
                        } else {
                            if (isBn) "গ্রাহক যোগ হয়েছে" else "Customer Added"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to save customer", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    // Modal: Edit Customer
    if (customerToEdit != null) {
        AddEditCustomerDialog(
            customer = customerToEdit,
            onDismiss = { customerToEdit = null },
            onSave = { updated ->
                viewModel.saveCustomer(updated) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "গ্রাহক আপডেট হয়েছে" else "Customer Updated", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to update customer", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDelete = { id ->
                viewModel.deleteCustomer(id) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "গ্রাহক মুছে ফেলা হয়েছে" else "Customer Deleted", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to delete customer", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    // Modal: Add Supplier
    if (showAddSupplierDialog) {
        AddEditSupplierDialog(
            supplier = null,
            isBn = isBn,
            onDismiss = { showAddSupplierDialog = false },
            onSave = { savedSupplier, openingBal ->
                viewModel.saveSupplier(savedSupplier) {
                    if (openingBal > 0.0) {
                        val openingEntry = LedgerEntry(
                            id = UUID.randomUUID().toString(),
                            partyType = "SUPPLIER",
                            partyId = savedSupplier.id,
                            partyName = savedSupplier.name,
                            type = "OPENING_BALANCE",
                            amount = openingBal,
                            datetime = System.currentTimeMillis(),
                            note = if (isBn) "মহাজনের প্রারম্ভিক বাকি" else "Supplier Opening Due",
                            referenceId = "OPENING",
                            needsSync = true
                        )
                        viewModel.addLedgerEntry(openingEntry)
                    }
                }
                showAddSupplierDialog = false
                Toast.makeText(context, if (isBn) "মহাজন যোগ হয়েছে" else "Supplier Added", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Modal: Edit Supplier
    if (supplierToEdit != null) {
        AddEditSupplierDialog(
            supplier = supplierToEdit,
            isBn = isBn,
            onDismiss = { supplierToEdit = null },
            onSave = { updatedSupplier, _ ->
                viewModel.saveSupplier(updatedSupplier)
                supplierToEdit = null
                Toast.makeText(context, "Supplier Updated", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupplierCardItem(
    supplier: Supplier,
    liveBalance: Double,
    billsCount: Int,
    isTablet: Boolean = false,
    modifier: Modifier = Modifier,
    onCardClick: () -> Unit,
    onBillsClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onPayClick: () -> Unit,
    onAddBillClick: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val appColors = MaterialTheme.appColors
    val displayPhone = remember(supplier.phone) {
        SupplierContactHelper.formatDisplayPhone(supplier.phone)
    }
    val canWhatsApp = remember(supplier.phone) {
        SupplierContactHelper.buildWhatsAppUriString(supplier.phone) != null
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onCardClick)
            .testTag("khata_supplier_card_${supplier.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
        border = BorderStroke(1.dp, appColors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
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
                        shape = CircleShape,
                        color = appColors.elevatedSurface,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(supplier.name.take(2).uppercase(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = appColors.textPrimary)
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = supplier.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = appColors.textPrimary,
                            maxLines = 1
                        )
                        if (displayPhone.isNotBlank()) {
                            FlowRow(
                                modifier = Modifier.padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Ph: $displayPhone",
                                    fontSize = 11.sp,
                                    color = appColors.textSecondary,
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable {
                                            SupplierContactHelper.dialSupplier(context, supplier.phone, isBn)
                                        }
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = appColors.infoAccent.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .size(if (isTablet) 32.dp else 26.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            SupplierContactHelper.dialSupplier(context, supplier.phone, isBn)
                                        }
                                        .testTag("khata_supplier_call_${supplier.id}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Call,
                                            contentDescription = if (isBn) "${supplier.name}-কে কল করুন" else "Call ${supplier.name}",
                                            tint = appColors.infoAccent,
                                            modifier = Modifier.size(if (isTablet) 16.dp else 14.dp)
                                        )
                                    }
                                }
                                if (canWhatsApp) {
                                    Surface(
                                        shape = CircleShape,
                                        color = appColors.successGreen.copy(alpha = 0.14f),
                                        modifier = Modifier
                                            .align(Alignment.CenterVertically)
                                            .size(if (isTablet) 32.dp else 26.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                SupplierContactHelper.openSupplierWhatsApp(context, supplier.phone, isBn)
                                            }
                                            .testTag("khata_supplier_whatsapp_${supplier.id}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Chat,
                                                contentDescription = if (isBn) "${supplier.name}-কে হোয়াটসঅ্যাপ করুন" else "WhatsApp ${supplier.name}",
                                                tint = appColors.successGreen,
                                                modifier = Modifier.size(if (isTablet) 16.dp else 14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = if (isBn) "ফোন নম্বর নেই" else "No Phone",
                                fontSize = 11.sp,
                                color = appColors.textSecondary
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    val roundedLiveBalance = LedgerCalculator.roundMoney(liveBalance)
                    Text(
                        text = when {
                            roundedLiveBalance < 0.0 -> "Advance Paid"
                            LedgerCalculator.isSettled(roundedLiveBalance) -> "Settled"
                            else -> "Payable Balance"
                        },
                        fontSize = 10.sp,
                        color = MaterialTheme.appColors.textSecondary
                    )
                    Text(
                        text = SupplierKhataHelper.formatSupplierBalanceDisplay(roundedLiveBalance),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            LedgerCalculator.isSettled(roundedLiveBalance) -> MaterialTheme.appColors.successGreen
                            roundedLiveBalance < 0.0 -> MaterialTheme.appColors.infoAccent
                            else -> MaterialTheme.appColors.accentMaroon
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.appColors.bottomBarSelectedPill,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onBillsClick)
                            .testTag("khata_supplier_bills_chip_${supplier.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Work, contentDescription = null, tint = MaterialTheme.appColors.textPrimary, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("$billsCount Bills & Items", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.appColors.textPrimary)
                        }
                    }

                    IconButton(
                        onClick = onShareClick,
                        modifier = Modifier.size(if (isTablet) 48.dp else 32.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share Supplier", tint = MaterialTheme.appColors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier.size(if (isTablet) 48.dp else 32.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Supplier", tint = MaterialTheme.appColors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier
                            .size(if (isTablet) 48.dp else 32.dp)
                            .testTag("khata_supplier_delete_${supplier.id}")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Supplier", tint = MaterialTheme.appColors.dangerAccent, modifier = Modifier.size(16.dp))
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onAddBillClick,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = if (isTablet) 48.dp else 32.dp)
                    ) {
                        Text("+ Bill", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Button(
                        onClick = onPayClick,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (MaterialTheme.appColors.isDark) Color(0xFF881B38) else MaterialTheme.appColors.accentMaroon,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = if (isTablet) 48.dp else 32.dp)
                    ) {
                        Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pay", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
