package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Link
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import com.example.data.model.Supplier
import com.example.ui.components.AddEditCustomerDialog
import com.example.ui.components.CustomPaymentAndKhataDialog
import com.example.ui.components.CustomerKhataCard
import com.example.ui.components.CustomerKhataQrDialog
import com.example.ui.components.CustomerLedgerDialog
import com.example.ui.components.SupplierKhataHistoryDialog
import com.example.ui.components.SupplierPurchaseBillDialog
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
import com.example.util.KhataLinkHelper
import com.example.util.KhataUtils
import com.example.util.SupplierKhataHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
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
    val paymentClaims by viewModel.paymentClaims.collectAsState()

    val isTablet = isTabletWidth()

    // Active Tab: 0 = Customer Khata, 1 = Payment Claims, 2 = Supplier Dues, 3 = Transaction History
    var activeSubTab by rememberSaveable { mutableIntStateOf(0) }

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
    var showSupplierPurchaseBillDialog by remember { mutableStateOf(false) }
    var purchaseBillInitialSupplier by remember { mutableStateOf<Supplier?>(null) }
    var selectedSupplierForHistoryId by remember { mutableStateOf<String?>(null) }
    var supplierHistoryInitialTab by remember { mutableIntStateOf(0) }
    var customerPendingLinkRegen by remember { mutableStateOf<Customer?>(null) }
    var customerForQrPopup by remember { mutableStateOf<Customer?>(null) }
    var customerPendingDelete by remember { mutableStateOf<Customer?>(null) }

    val customersById = remember(customers) { customers.associateBy { it.id } }
    val resolvedPaymentClaims = remember(paymentClaims, customersById) {
        paymentClaims.map { claim ->
            val cust = customersById[claim.customerId]
            if (cust != null) {
                claim.copy(
                    customerName = claim.customerName.ifBlank { cust.name },
                    customerPhone = claim.customerPhone.ifBlank { cust.phone },
                    shareToken = claim.shareToken.ifBlank { cust.shareToken },
                    dueBalanceAtClaim = if (claim.dueBalanceAtClaim == 0.0 && KhataLinkHelper.isClaimPending(claim.status)) {
                        cust.balance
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

    val sendCustomerReminder: (Customer, Boolean) -> Unit = { cust, viaWhatsApp ->
        if (!KhataLinkHelper.isValidShareToken(cust.shareToken) || cust.needsSync) {
            viewModel.ensureCustomerShareLink(cust.id, regenerate = false) { res ->
                res.onSuccess { syncedCustomer ->
                    if (viaWhatsApp) {
                        KhataUtils.sendWhatsAppReminder(context, syncedCustomer, isBn)
                    } else {
                        KhataUtils.sendSmsReminder(context, syncedCustomer, isBn)
                    }
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: if (isBn) "খাতা লিঙ্ক সিঙ্ক করা যায়নি" else "Failed to sync Khata link",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } else {
            if (viaWhatsApp) {
                KhataUtils.sendWhatsAppReminder(context, cust, isBn)
            } else {
                KhataUtils.sendSmsReminder(context, cust, isBn)
            }
        }
    }

    // Stat Totals
    val totalToCollect = remember(customers) { customers.sumOf { it.balance } }
    val totalToPay = remember(suppliers) { suppliers.sumOf { it.balance } }

    val customerAgingMap = remember(customers, allLedgerEntries) {
        customers.associate { cust ->
            cust.id to KhataUtils.computeCustomerAging(cust, allLedgerEntries)
        }
    }

    val dueCustomersCount = remember(customers) { customers.count { it.balance > 0.01 } }
    val overdueCount30d = remember(customers, customerAgingMap) {
        customers.count { cust ->
            cust.balance > 0.01 && (customerAgingMap[cust.id]?.oldestUnpaidDays ?: 0L) >= 30L
        }
    }
    val overdueCount15to29 = remember(customers, customerAgingMap) {
        customers.count { cust ->
            cust.balance > 0.01 && (customerAgingMap[cust.id]?.oldestUnpaidDays ?: 0L) in 15L..29L
        }
    }
    val highBalanceCount = remember(customers) {
        customers.count { cust -> cust.balance > 0.01 && cust.balance >= 2500.0 }
    }
    val hasAnyAlerts = overdueCount30d > 0 || overdueCount15to29 > 0 || highBalanceCount > 0
    val pendingClaimsCount = remember(resolvedPaymentClaims) {
        resolvedPaymentClaims.count { KhataLinkHelper.isClaimPending(it.status) }
    }

    LaunchedEffect(overdueCount30d, overdueCount15to29, highBalanceCount) {
        val shouldReset = (selectedFilterTag == "OVERDUE_30D" && overdueCount30d == 0) ||
            (selectedFilterTag == "OVERDUE_15_29D" && overdueCount15to29 == 0) ||
            (selectedFilterTag == "HIGH_BALANCE" && highBalanceCount == 0)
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

    val filteredCustomers = remember(customers, customerAgingMap, searchQuery, selectedFilterTag, sortByRisk) {
        val base = customers.filter { cust ->
            val matchesQ = cust.name.contains(searchQuery, ignoreCase = true) || cust.phone.contains(searchQuery)
            val agingDays = customerAgingMap[cust.id]?.oldestUnpaidDays ?: 0L
            val matchesFilter = when (selectedFilterTag) {
                "ONLINE_LINKS" -> cust.shareToken.isNotBlank()
                "ALL_DUES" -> cust.balance > 0.01
                "OVERDUE_30D" -> cust.balance > 0.01 && agingDays >= 30L
                "OVERDUE_15_29D" -> cust.balance > 0.01 && agingDays in 15L..29L
                "HIGH_BALANCE" -> cust.balance > 0.01 && cust.balance >= 2500.0
                "SETTLED" -> cust.balance <= 0.01
                else -> true
            }
            matchesQ && matchesFilter
        }
        if (sortByRisk) {
            base.sortedWith(
                compareByDescending<Customer> {
                    if (it.balance > 0.01) customerAgingMap[it.id]?.oldestUnpaidDays ?: 0L else -1L
                }.thenByDescending { it.balance }
            )
        } else {
            base
        }
    }
    val customerTabletRows = remember(filteredCustomers) { filteredCustomers.chunked(2) }

    val filteredSuppliers = remember(suppliers, searchQuery, selectedSupplierFilter) {
        suppliers.filter { sup ->
            val matchesSearch = searchQuery.isBlank() ||
                sup.name.contains(searchQuery, ignoreCase = true) ||
                sup.phone.contains(searchQuery, ignoreCase = true)
            val matchesFilter = when (selectedSupplierFilter) {
                "PENDING_DUES" -> sup.balance > 0.0
                "SETTLED" -> sup.balance <= 0.0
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.appColors.background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("khata_main_list"),
            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Compact Top Summary Card (To Collect / To Pay) — scrolls smoothly with page
            item(key = "khata_top_summary") {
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
                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                    color = MaterialTheme.appColors.textSecondary
                                )
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", totalToCollect)}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.successGreen
                                )
                            }
                        }

                        VerticalDivider(
                            modifier = Modifier
                                .height(36.dp)
                                .padding(horizontal = 8.dp),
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
                                    color = MaterialTheme.appColors.textSecondary
                                )
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", totalToPay)}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.appColors.accentMaroon
                                )
                            }
                        }
                    }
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
                        text = { Text("Supplier Dues", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    )
                    Tab(
                        selected = activeSubTab == 3,
                        onClick = { activeSubTab = 3 },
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

                    item(key = "cust_search_row") {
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
                    }

                    item(key = "cust_filter_chips") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                "ONLINE_LINKS" to "🔗 Online Links (${customers.count { it.shareToken.isNotBlank() }})",
                                "ALL" to "All (${customers.size})",
                                "ALL_DUES" to "🚨 All Dues ($dueCustomersCount)",
                                "OVERDUE_30D" to "🔴 30d+ Overdue ($overdueCount30d)",
                                "OVERDUE_15_29D" to "🟡 15-29d ($overdueCount15to29)",
                                "HIGH_BALANCE" to "🚨 High Balance ($highBalanceCount)",
                                "SETTLED" to "✅ Settled (${customers.count { it.balance <= 0.01 }})"
                            ).forEach { (filterKey, chipText) ->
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
                        items(customerTabletRows, key = { "cust_row_${it.first().id}" }) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                pair.forEach { customer ->
                                    CustomerKhataCard(
                                        customer = customer,
                                        agingInfo = customerAgingMap[customer.id] ?: KhataUtils.CustomerAgingInfo(0L, null),
                                        isBn = isBn,
                                        isTablet = isTablet,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        onCardClick = { selectedCustomerForLedger = customer },
                                        onEditClick = { customerToEdit = customer },
                                        onDeleteRequest = { customerPendingDelete = customer },
                                        onOpenPaymentDialog = { customPaymentCustomer = customer },
                                        onCopyKhataLink = { copyCustomerKhataLink(customer) },
                                        onShowKhataQr = { openCustomerKhataQr(customer) },
                                        onShareKhataLink = { shareCustomerKhataLink(customer, false) },
                                        onRegenerateKhataLink = { customerPendingLinkRegen = customer },
                                        onSendSmsClick = { sendCustomerReminder(customer, false) },
                                        onSendWhatsAppClick = { sendCustomerReminder(customer, true) }
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        items(filteredCustomers, key = { "cust_${it.id}" }) { customer ->
                            CustomerKhataCard(
                                customer = customer,
                                agingInfo = customerAgingMap[customer.id] ?: KhataUtils.CustomerAgingInfo(0L, null),
                                isBn = isBn,
                                isTablet = isTablet,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                onCardClick = { selectedCustomerForLedger = customer },
                                onEditClick = { customerToEdit = customer },
                                onDeleteRequest = { customerPendingDelete = customer },
                                onOpenPaymentDialog = { customPaymentCustomer = customer },
                                onCopyKhataLink = { copyCustomerKhataLink(customer) },
                                onShowKhataQr = { openCustomerKhataQr(customer) },
                                onShareKhataLink = { shareCustomerKhataLink(customer, false) },
                                onRegenerateKhataLink = { customerPendingLinkRegen = customer },
                                onSendSmsClick = { sendCustomerReminder(customer, false) },
                                onSendWhatsAppClick = { sendCustomerReminder(customer, true) }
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
                                        val sup = suppliers.firstOrNull { it.balance > 0 } ?: suppliers.firstOrNull()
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
                                        purchaseBillInitialSupplier = null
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

                    item(key = "sup_search_row") {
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
                    }

                    item(key = "sup_filter_chips") {
                        val supplierChipColors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.appColors.primaryButtonBg,
                            selectedLabelColor = Color.White,
                            containerColor = MaterialTheme.appColors.cardSurface,
                            labelColor = MaterialTheme.appColors.textSecondary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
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
                                label = { Text("Pending Dues (${suppliers.count { it.balance > 0.0 }})", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold) },
                                colors = supplierChipColors
                            )
                            FilterChip(
                                selected = selectedSupplierFilter == "SETTLED",
                                onClick = { selectedSupplierFilter = "SETTLED" },
                                label = { Text("Settled (${suppliers.count { it.balance <= 0.0 }})", fontSize = adaptiveBodySize(11.sp, 14.sp), fontWeight = FontWeight.Bold) },
                                colors = supplierChipColors
                            )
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
                        items(supplierTabletRows, key = { "sup_row_${it.first().id}" }) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                pair.forEach { supplier ->
                                    val billsCount = purchases.count {
                                        SupplierKhataHelper.matchesSupplierPurchase(supplier, it)
                                    }
                                    SupplierCardItem(
                                        supplier = supplier,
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
                                            val shareText = "Kali Mata Variety Store - Supplier: ${supplier.name}\nPhone: ${supplier.phone.ifBlank { "N/A" }}\nPayable Balance: Rs. ${String.format(Locale.US, "%.2f", supplier.balance)}"
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, title)
                                                putExtra(Intent.EXTRA_TEXT, shareText)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, title))
                                        },
                                        onEditClick = { supplierToEdit = supplier },
                                        onDeleteClick = {
                                            viewModel.deleteSupplier(supplier.id) {
                                                Toast.makeText(context, "Supplier Deleted", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onPayClick = { customPaymentSupplier = supplier },
                                        onAddBillClick = {
                                            purchaseBillInitialSupplier = supplier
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
                        items(filteredSuppliers, key = { "sup_${it.id}" }) { supplier ->
                            val billsCount = purchases.count {
                                SupplierKhataHelper.matchesSupplierPurchase(supplier, it)
                            }
                            SupplierCardItem(
                                supplier = supplier,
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
                                    val shareText = "Kali Mata Variety Store - Supplier: ${supplier.name}\nPhone: ${supplier.phone.ifBlank { "N/A" }}\nPayable Balance: Rs. ${String.format(Locale.US, "%.2f", supplier.balance)}"
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, title)
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, title))
                                },
                                onEditClick = { supplierToEdit = supplier },
                                onDeleteClick = {
                                    viewModel.deleteSupplier(supplier.id) {
                                        Toast.makeText(context, "Supplier Deleted", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onPayClick = { customPaymentSupplier = supplier },
                                onAddBillClick = {
                                    purchaseBillInitialSupplier = supplier
                                    showSupplierPurchaseBillDialog = true
                                }
                            )
                        }
                    }
                }

                3 -> {
                    khataTransactionHistoryItems(
                        state = historyState,
                        isBn = isBn,
                        isTablet = isTablet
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
            viewModel.approvePaymentClaim(claim, confirmedBy) { res ->
                res.onSuccess {
                    Toast.makeText(
                        context,
                        if (isBn) "পেমেন্ট দাবি অনুমোদিত হয়েছে" else "Claim Approved",
                        Toast.LENGTH_SHORT
                    ).show()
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

    // Modal: Custom Payment & Khata (Customer)
    if (customPaymentCustomer != null) {
        val cust = customPaymentCustomer!!
        CustomPaymentAndKhataDialog(
            partyName = cust.name,
            currentDueBalance = cust.balance,
            isSupplier = false,
            onDismissRequest = { customPaymentCustomer = null },
            onSavePayment = { amount, isCreditGiven, mode, note ->
                if (amount <= 0.0) return@CustomPaymentAndKhataDialog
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
                        needsSync = true
                    )
                    viewModel.addLedgerEntry(entry) { res ->
                        res.onSuccess {
                            Toast.makeText(context, if (isBn) "এন্ট্রি সফলভাবে সংরক্ষিত হয়েছে" else "Entry Saved Successfully", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Failed to sync entry", Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    viewModel.recordCustomerPayment(cust.id, amount, mode, note) { res ->
                        res.onSuccess {
                            Toast.makeText(context, if (isBn) "পেমেন্ট সফলভাবে সংরক্ষিত হয়েছে" else "Payment Saved Successfully", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Failed to sync payment", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                customPaymentCustomer = null
            }
        )
    }

    // Modal: Custom Payment & Khata (Supplier)
    if (customPaymentSupplier != null) {
        val sup = customPaymentSupplier!!
        CustomPaymentAndKhataDialog(
            partyName = sup.name,
            currentDueBalance = sup.balance,
            isSupplier = true,
            onDismissRequest = { customPaymentSupplier = null },
            onSavePayment = { amount, isCreditGiven, mode, note ->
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
                        needsSync = true
                    )
                    viewModel.addLedgerEntry(entry)
                } else {
                    viewModel.recordSupplierPayment(sup.id, amount, mode, note)
                }
                Toast.makeText(context, if (isBn) "মহাজন পেমেন্ট রেকর্ড করা হয়েছে" else "Supplier Payment Recorded", Toast.LENGTH_SHORT).show()
                customPaymentSupplier = null
            }
        )
    }

    // Modal: Supplier Purchase Bill
    if (showSupplierPurchaseBillDialog) {
        SupplierPurchaseBillDialog(
            suppliers = suppliers,
            products = products,
            initialSupplier = purchaseBillInitialSupplier,
            onDismissRequest = {
                showSupplierPurchaseBillDialog = false
                purchaseBillInitialSupplier = null
            },
            onSaveNewProduct = { newProd, onSaved ->
                viewModel.saveProduct(newProd, onSaved)
            },
            onSavePurchaseBill = { purchase, items, paidAmt, priceUpdates ->
                viewModel.recordPurchase(purchase, items, priceUpdates) {
                    if (paidAmt > 0) {
                        viewModel.recordSupplierPayment(purchase.supplierId, paidAmt, "CASH", "Purchase Bill Payment")
                    }
                    showSupplierPurchaseBillDialog = false
                    purchaseBillInitialSupplier = null
                    Toast.makeText(context, "Purchase Bill Saved Successfully", Toast.LENGTH_SHORT).show()
                }
            }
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
            initialTab = supplierHistoryInitialTab,
            onDismiss = { selectedSupplierForHistoryId = null },
            onPayDuesClick = { sup ->
                customPaymentSupplier = sup
            },
            onAddBillClick = { sup ->
                purchaseBillInitialSupplier = sup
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
            }
        )
    }

    // Modal: Customer Ledger / Details
    if (selectedCustomerForLedger != null) {
        val activeCustomer = customers.find { it.id == selectedCustomerForLedger!!.id } ?: selectedCustomerForLedger!!
        CustomerLedgerDialog(
            customer = activeCustomer,
            allLedgerEntries = allLedgerEntries,
            sales = sales,
            allSaleItems = allSaleItems,
            onDismiss = { selectedCustomerForLedger = null },
            onRecordPayment = { amount, mode, note ->
                if (amount <= 0.0) return@CustomerLedgerDialog
                viewModel.recordCustomerPayment(activeCustomer.id, amount, mode, note) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "পেমেন্ট রেকর্ড হয়েছে" else "Payment Recorded", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to record payment", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onAddDebit = { amount, note ->
                if (amount <= 0.0) return@CustomerLedgerDialog
                val entry = LedgerEntry(
                    id = UUID.randomUUID().toString(),
                    partyType = "CUSTOMER",
                    partyId = activeCustomer.id,
                    partyName = activeCustomer.name,
                    type = "CREDIT_GIVEN",
                    amount = amount,
                    datetime = System.currentTimeMillis(),
                    note = note.ifBlank { "Manual Credit" },
                    needsSync = true
                )
                viewModel.addLedgerEntry(entry) { res ->
                    res.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to add credit entry", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onApplyInterest = { amount, note ->
                if (amount <= 0.0) return@CustomerLedgerDialog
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
                    res.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Failed to apply interest", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onShareKhataLink = { cust -> shareCustomerKhataLink(cust, false) },
            onRegenerateKhataLink = { cust -> customerPendingLinkRegen = cust },
            onSendSmsReminder = { cust -> sendCustomerReminder(cust, false) },
            onSendWhatsAppReminder = { cust -> sendCustomerReminder(cust, true) }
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
        val qrTarget = customers.find { it.id == customerForQrPopup!!.id } ?: customerForQrPopup!!
        CustomerKhataQrDialog(
            customer = qrTarget,
            isBn = isBn,
            onCopyLink = { copyCustomerKhataLink(qrTarget) },
            onShareLink = { shareCustomerKhataLink(qrTarget, false) },
            onDismiss = { customerForQrPopup = null }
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

    // Modal: Add Customer
    if (showAddCustomerDialog) {
        AddEditCustomerDialog(
            customer = null,
            onDismiss = { showAddCustomerDialog = false },
            onSave = { newCustomer ->
                viewModel.saveCustomer(newCustomer) { res ->
                    res.onSuccess {
                        Toast.makeText(context, if (isBn) "গ্রাহক যোগ হয়েছে" else "Customer Added", Toast.LENGTH_SHORT).show()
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
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onCardClick)
            .testTag("khata_supplier_card_${supplier.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.appColors.cardSurface),
        border = BorderStroke(1.dp, MaterialTheme.appColors.cardBorder)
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
                        color = MaterialTheme.appColors.elevatedSurface,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(supplier.name.take(2).uppercase(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.appColors.textPrimary)
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column {
                        Text(supplier.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.appColors.textPrimary)
                        Text(
                            text = if (supplier.phone.isNotBlank()) "Ph: ${supplier.phone}" else "No Phone",
                            fontSize = 11.sp,
                            color = MaterialTheme.appColors.textSecondary
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text("Payable Balance", fontSize = 10.sp, color = MaterialTheme.appColors.textSecondary)
                    Text(
                        text = "₹${String.format(Locale.US, "%.2f", supplier.balance)}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.accentMaroon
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
                        modifier = Modifier.size(if (isTablet) 48.dp else 32.dp)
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
