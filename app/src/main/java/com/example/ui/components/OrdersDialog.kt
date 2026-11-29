package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.auth.AuthManager
import com.example.data.model.Customer
import com.example.data.model.OnlineOrder
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.data.sync.SyncStatus
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.ui.viewmodel.StoreViewModel
import com.example.util.OnlineOrderReview
import com.example.util.OnlineOrderSaleHelper
import com.example.util.PosCartLogic
import com.example.util.ReceiptPrinter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun OrdersDialog(
    viewModel: StoreViewModel? = null,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val isBn = LanguageManager.isBengali

    val ordersState = viewModel?.onlineOrders?.collectAsState()
    val productsState = viewModel?.products?.collectAsState()
    val customersState = viewModel?.customers?.collectAsState()
    val syncStatusState = viewModel?.syncStatus?.collectAsState()
    val currentUser by AuthManager.getInstance(context).currentUser.collectAsState()
    val allOrders = ordersState?.value ?: emptyList()
    val allProducts = productsState?.value ?: emptyList()
    val allCustomers = customersState?.value ?: emptyList()
    val syncStatus = syncStatusState?.value ?: SyncStatus.LIVE_ACTIVE
    val productMap = remember(allProducts) { allProducts.associateBy { it.id } }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Pending, 1 = In Progress, 2 = History
    var isSearchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showQrScanner by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var updatingOrderId by remember { mutableStateOf<String?>(null) }
    var rejectingOrder by remember { mutableStateOf<OnlineOrder?>(null) }
    var reviewingAcceptOrder by remember { mutableStateOf<OnlineOrder?>(null) }
    var completingOrder by remember { mutableStateOf<OnlineOrder?>(null) }
    var showAddCustomerForCompletion by remember { mutableStateOf(false) }
    var newlyCreatedCustomer by remember { mutableStateOf<Customer?>(null) }
    var completedSaleReceipt by remember { mutableStateOf<Triple<Sale, List<SaleItem>, String>?>(null) }

    val pendingOrders = remember(allOrders) { allOrders.filter { it.isPendingTab } }
    val inProgressOrders = remember(allOrders) { allOrders.filter { it.isInProgressTab } }
    val historyOrders = remember(allOrders) { allOrders.filter { it.isHistoryTab } }

    val activeTabOrders = when (selectedTab) {
        0 -> pendingOrders
        1 -> inProgressOrders
        else -> historyOrders
    }

    val filteredOrders = remember(activeTabOrders, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            activeTabOrders
        } else {
            activeTabOrders.filter { order ->
                order.orderNumber.lowercase(Locale.ROOT).contains(q) ||
                    order.id.lowercase(Locale.ROOT).contains(q) ||
                    order.customerName.lowercase(Locale.ROOT).contains(q) ||
                    order.customerPhone.lowercase(Locale.ROOT).contains(q) ||
                    order.items.any {
                        it.nameEn.lowercase(Locale.ROOT).contains(q) ||
                            it.nameBn.lowercase(Locale.ROOT).contains(q)
                    }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val tabletWidth = isTabletWidth()
        AdaptiveDialogContainer {
            Surface(
                modifier = Modifier
                    .adaptiveDialogSurface(wasFullScreenOnPhone = true)
                    .then(if (tabletWidth) Modifier.clip(RoundedCornerShape(24.dp)) else Modifier),
                shape = if (tabletWidth) RoundedCornerShape(24.dp) else androidx.compose.ui.graphics.RectangleShape,
                color = MaterialTheme.colorScheme.background,
                tonalElevation = if (tabletWidth) 8.dp else 0.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Top App Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (isBn) "পিছনে" else "Back"
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "আগত অনলাইন অর্ডার" else "Incoming Orders",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val syncPrefix = when (syncStatus) {
                                SyncStatus.OFFLINE -> if (isBn) "অফলাইন মোড" else "Offline Mode"
                                SyncStatus.ERROR -> if (isBn) "সিঙ্ক সতর্কতা" else "Sync Issue"
                                SyncStatus.SYNCING -> if (isBn) "সিঙ্ক হচ্ছে..." else "Syncing Orders..."
                                SyncStatus.LIVE_ACTIVE -> if (isBn) "লাইভ ফায়ারস্টোর সিঙ্ক সক্রিয়" else "Live Firestore Sync Active"
                            }
                            Text(
                                text = if (isBn) {
                                    "$syncPrefix • ${allOrders.size} টি অর্ডার"
                                } else {
                                    "$syncPrefix • ${allOrders.size} Total Orders"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // 1. Scan Order QR / Barcode
                        IconButton(
                            onClick = { showQrScanner = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("orders_scan_qr_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = if (isBn) "অর্ডার QR স্ক্যান করুন" else "Scan Order QR"
                            )
                        }

                        // 2. Refresh Orders from Firestore
                        IconButton(
                            onClick = {
                                if (viewModel == null) {
                                    Toast.makeText(
                                        context,
                                        if (isBn) "ফায়ারস্টোর সংযোগ উপলব্ধ নয়" else "Store connection unavailable",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@IconButton
                                }
                                isRefreshing = true
                                viewModel.refreshOrders { res ->
                                    isRefreshing = false
                                    res.onSuccess { count ->
                                        Toast.makeText(
                                            context,
                                            if (isBn) "রিফ্রেশ সম্পন্ন • $count টি অর্ডার" else "Orders refreshed • $count total",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.message ?: (if (isBn) "রিফ্রেশ ব্যর্থ হয়েছে" else "Refresh failed"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            enabled = !isRefreshing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("orders_refresh_button")
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = appColors.navyPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = if (isBn) "রিফ্রেশ" else "Refresh"
                                )
                            }
                        }

                        // 3. Toggle Search Bar
                        IconButton(
                            onClick = {
                                if (isSearchVisible) {
                                    isSearchVisible = false
                                    searchQuery = ""
                                } else {
                                    isSearchVisible = true
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("orders_search_button")
                        ) {
                            Icon(
                                imageVector = if (isSearchVisible) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = if (isBn) "খুঁজুন" else "Search"
                            )
                        }
                    }

                    // Expandable Search Input Row
                    AnimatedVisibility(visible = isSearchVisible) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = if (isBn) "অর্ডার #, নাম, ফোন বা পণ্য দিয়ে খুঁজুন..." else "Search Order #, customer, phone, or item...",
                                    fontSize = 13.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = appColors.textSecondary
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = if (isBn) "মুছুন" else "Clear search"
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = appColors.elevatedSurface,
                                unfocusedContainerColor = appColors.elevatedSurface,
                                focusedBorderColor = appColors.navyPrimary,
                                unfocusedBorderColor = appColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("orders_search_input")
                        )
                    }

                    // Tabs: Pending | In Progress | History
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = appColors.navyPrimary,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                color = appColors.navyPrimary,
                                height = 3.dp
                            )
                        }
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = {
                                val base = if (isBn) "অপেক্ষারত" else "Pending"
                                Text(
                                    text = if (pendingOrders.isNotEmpty()) "$base (${pendingOrders.size})" else base,
                                    fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedTab == 0) appColors.navyPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = {
                                val base = if (isBn) "প্রক্রিয়াধীন" else "In Progress"
                                Text(
                                    text = if (inProgressOrders.isNotEmpty()) "$base (${inProgressOrders.size})" else base,
                                    fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedTab == 1) appColors.navyPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = {
                                val base = if (isBn) "ইতিহাস" else "History"
                                Text(
                                    text = if (historyOrders.isNotEmpty()) "$base (${historyOrders.size})" else base,
                                    fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedTab == 2) appColors.navyPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        )
                    }

                    HorizontalDivider(color = appColors.cardBorder)

                    // Orders List or Empty State
                    if (filteredOrders.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingBag,
                                    contentDescription = null,
                                    tint = appColors.textMuted,
                                    modifier = Modifier.size(72.dp)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) {
                                        if (isBn) "\"$searchQuery\" এর জন্য কোনো অর্ডার পাওয়া যায়নি" else "No matching orders for \"$searchQuery\""
                                    } else {
                                        when (selectedTab) {
                                            0 -> if (isBn) "কোনো অপেক্ষারত অর্ডার নেই" else "No Pending Orders"
                                            1 -> if (isBn) "কোনো প্রক্রিয়াধীন অর্ডার নেই" else "No Orders In Progress"
                                            else -> if (isBn) "কোনো অতীত অর্ডার নেই" else "No Order History"
                                        }
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) {
                                        if (isBn) "অন্য অর্ডার নম্বর, নাম বা ফোন নম্বর দিয়ে চেষ্টা করুন।" else "Try a different Order #, customer name, or phone number."
                                    } else {
                                        if (isBn) "আপনার অনলাইন ওয়েব স্টোর থেকে আসা অর্ডারসমূহ এখানে লাইভ প্রদর্শিত হবে।" else "New customer orders from your web storefront will appear here live."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = adaptiveBodySize(12.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                if (searchQuery.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedButton(onClick = { searchQuery = "" }) {
                                        Text(if (isBn) "সার্চ মুছুন" else "Clear Search")
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("orders_list"),
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(filteredOrders, key = { it.id }) { order ->
                                val pendingReview = remember(order, productMap) {
                                    if (order.isPendingTab) {
                                        OnlineOrderSaleHelper.reviewOrder(order, productMap)
                                    } else {
                                        null
                                    }
                                }
                                OnlineOrderCard(
                                    order = order,
                                    review = pendingReview,
                                    isBn = isBn,
                                    isUpdating = updatingOrderId == order.id,
                                    onPrint = { printOrderSlip(context, order, isBn) },
                                    onCall = { dialPhone(context, order.customerPhone, isBn) },
                                    onWhatsApp = { messageOnWhatsApp(context, order, isBn) },
                                    onOpenMap = { openOrderLocation(context, order, isBn) },
                                    onAcceptClick = { reviewingAcceptOrder = order },
                                    onCompleteClick = {
                                        newlyCreatedCustomer = null
                                        completingOrder = order
                                    },
                                    onUpdateStatus = { newStatus, paymentStatus ->
                                        if (viewModel == null) {
                                            Toast.makeText(
                                                context,
                                                if (isBn) "স্টোর সংযোগ উপলব্ধ নয়" else "Store connection unavailable",
                                                Toast.LENGTH_LONG
                                            ).show()
                                            return@OnlineOrderCard
                                        }
                                        updatingOrderId = order.id
                                        viewModel.updateOrderStatus(
                                            order = order,
                                            newStatus = newStatus,
                                            paymentStatus = paymentStatus
                                        ) { res ->
                                            updatingOrderId = null
                                            res.onSuccess {
                                                Toast.makeText(
                                                    context,
                                                    if (isBn) "অর্ডার স্ট্যাটাস আপডেট হয়েছে" else "Order updated to $newStatus",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: (if (isBn) "অর্ডার আপডেট করা যায়নি" else "Failed to update order"),
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    },
                                    onRejectClick = { rejectingOrder = order }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // QR / Barcode Scanner for Order Lookup
    if (showQrScanner) {
        BarcodeScannerDialog(
            onDismissRequest = { showQrScanner = false },
            onScanResult = { rawCode, _ ->
                showQrScanner = false
                val token = extractScannedOrderToken(rawCode)
                if (token.isNotBlank()) {
                    searchQuery = token
                    isSearchVisible = true
                    val q = token.lowercase(Locale.ROOT)
                    val match = allOrders.firstOrNull { order ->
                        order.orderNumber.lowercase(Locale.ROOT).contains(q) ||
                            order.id.lowercase(Locale.ROOT).contains(q) ||
                            order.customerPhone.lowercase(Locale.ROOT).contains(q)
                    }
                    if (match != null) {
                        selectedTab = when {
                            match.isPendingTab -> 0
                            match.isInProgressTab -> 1
                            else -> 2
                        }
                        Toast.makeText(
                            context,
                            if (isBn) "অর্ডার পাওয়া গেছে: #${match.orderNumber}" else "Found order: #${match.orderNumber}",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            if (isBn) "কোনো অর্ডার পাওয়া যায়নি: $token" else "No order found for: $token",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
    }

    // Accept Review Dialog (shows Price changed / Out of stock warning; never auto-rejects)
    if (reviewingAcceptOrder != null) {
        val targetOrder = reviewingAcceptOrder!!
        val review = remember(targetOrder, productMap) {
            OnlineOrderSaleHelper.reviewOrder(targetOrder, productMap)
        }
        AcceptOrderReviewDialog(
            order = targetOrder,
            review = review,
            isBn = isBn,
            isUpdating = updatingOrderId == targetOrder.id,
            onDismiss = { reviewingAcceptOrder = null },
            onRejectInstead = {
                reviewingAcceptOrder = null
                rejectingOrder = targetOrder
            },
            onConfirmAccept = {
                if (viewModel == null) {
                    Toast.makeText(
                        context,
                        if (isBn) "স্টোর সংযোগ উপলব্ধ নয়" else "Store connection unavailable",
                        Toast.LENGTH_LONG
                    ).show()
                    return@AcceptOrderReviewDialog
                }
                updatingOrderId = targetOrder.id
                viewModel.updateOrderStatus(
                    order = targetOrder,
                    newStatus = "ACCEPTED",
                    paymentStatus = null
                ) { res ->
                    updatingOrderId = null
                    res.onSuccess {
                        reviewingAcceptOrder = null
                        Toast.makeText(
                            context,
                            if (isBn) "অর্ডার গ্রহণ করা হয়েছে" else "Order #${targetOrder.orderNumber} accepted",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: (if (isBn) "অর্ডার গ্রহণ করা যায়নি" else "Failed to accept order"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    // Complete Order -> Real POS Sale Dialog (Cash / UPI / Credit with Khata customer)
    if (completingOrder != null) {
        val targetOrder = completingOrder!!
        CompleteOnlineOrderDialog(
            order = targetOrder,
            customers = allCustomers,
            isBn = isBn,
            isSubmitting = updatingOrderId == targetOrder.id,
            preselectedCustomer = newlyCreatedCustomer,
            onDismiss = {
                completingOrder = null
                newlyCreatedCustomer = null
            },
            onAddNewCustomer = { showAddCustomerForCompletion = true },
            onConfirmComplete = { paymentMode, selectedCustomer ->
                if (viewModel == null) {
                    Toast.makeText(
                        context,
                        if (isBn) "স্টোর সংযোগ উপলব্ধ নয়" else "Store connection unavailable",
                        Toast.LENGTH_LONG
                    ).show()
                    return@CompleteOnlineOrderDialog
                }
                updatingOrderId = targetOrder.id
                val staffDisplayName = currentUser?.displayName?.ifBlank { currentUser?.email.orEmpty() }
                    ?: "Online Store"
                viewModel.completeOnlineOrder(
                    order = targetOrder,
                    paymentMode = paymentMode,
                    selectedCustomer = selectedCustomer,
                    staffName = staffDisplayName
                ) { res ->
                    updatingOrderId = null
                    res.onSuccess { completed ->
                        completingOrder = null
                        newlyCreatedCustomer = null
                        Toast.makeText(
                            context,
                            if (completed.alreadyCompleted) {
                                if (isBn) "এই অর্ডারের বিল আগেই তৈরি হয়েছে" else "Order already completed — opening bill"
                            } else {
                                if (isBn) "অর্ডার সম্পন্ন ও POS বিল তৈরি হয়েছে" else "Order completed & POS bill created"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                        val phone = selectedCustomer?.phone?.ifBlank { targetOrder.customerPhone }
                            ?: targetOrder.customerPhone
                        completedSaleReceipt = Triple(completed.sale, completed.items, phone)
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: (if (isBn) "অর্ডার সম্পন্ন করা যায়নি" else "Failed to complete order"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    if (showAddCustomerForCompletion) {
        AddCustomerModal(
            onDismissRequest = { showAddCustomerForCompletion = false },
            onSaveCustomer = { newCust ->
                viewModel?.saveCustomer(newCust) { saveRes ->
                    saveRes.onSuccess { saved ->
                        newlyCreatedCustomer = saved
                        showAddCustomerForCompletion = false
                        Toast.makeText(
                            context,
                            if (isBn) "গ্রাহক যোগ করা হয়েছে" else "Customer added",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: (if (isBn) "গ্রাহক সংরক্ষণ করা যায়নি" else "Failed to save customer"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    // Show real POS receipt modal with "Online order #X" after completion
    if (completedSaleReceipt != null) {
        val (sale, items, phone) = completedSaleReceipt!!
        val custBalance = allCustomers.find { it.id == sale.customerId }?.balance
        ReceiptModal(
            sale = sale,
            items = items,
            customerPhone = phone,
            customerBalance = custBalance,
            onDismissRequest = { completedSaleReceipt = null }
        )
    }

    // Reject / Cancel Reason Dialog (never touches stock, always persists reason)
    if (rejectingOrder != null) {
        val targetOrder = rejectingOrder!!
        RejectOrderDialog(
            orderNumber = targetOrder.orderNumber,
            isBn = isBn,
            onDismiss = { rejectingOrder = null },
            onConfirmReject = { reason ->
                rejectingOrder = null
                if (viewModel == null) {
                    Toast.makeText(
                        context,
                        if (isBn) "স্টোর সংযোগ উপলব্ধ নয়" else "Store connection unavailable",
                        Toast.LENGTH_LONG
                    ).show()
                    return@RejectOrderDialog
                }
                updatingOrderId = targetOrder.id
                viewModel.updateOrderStatus(
                    order = targetOrder,
                    newStatus = "CANCELLED",
                    reason = reason
                ) { res ->
                    updatingOrderId = null
                    res.onSuccess {
                        Toast.makeText(
                            context,
                            if (isBn) "অর্ডার বাতিল করা হয়েছে" else "Order cancelled",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message ?: (if (isBn) "অর্ডার বাতিল করা যায়নি" else "Failed to cancel order"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnlineOrderCard(
    order: OnlineOrder,
    review: OnlineOrderReview?,
    isBn: Boolean,
    isUpdating: Boolean,
    onPrint: () -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onOpenMap: () -> Unit,
    onAcceptClick: () -> Unit,
    onCompleteClick: () -> Unit,
    onUpdateStatus: (newStatus: String, paymentStatus: String?) -> Unit,
    onRejectClick: () -> Unit
) {
    val appColors = MaterialTheme.appColors
    val status = order.normalizedStatus
    val isCancelled = status in setOf("CANCELLED", "REJECTED")
    val isCompleted = status in setOf("COMPLETED", "DELIVERED")
    val isDelivery = order.orderType.trim().uppercase(Locale.ROOT).contains("DELIV")

    val cardBorderColor = when {
        isCancelled -> appColors.dangerAccent.copy(alpha = 0.55f)
        isCompleted -> appColors.successGreen.copy(alpha = 0.55f)
        review?.hasAnyWarning == true -> appColors.warningAccent
        else -> appColors.cardBorder
    }

    val statusBadgeStyle = when (status) {
        "CANCELLED", "REJECTED" -> Pair(appColors.lightRedTint, appColors.dangerAccent)
        "COMPLETED", "DELIVERED" -> Pair(appColors.lightGreenTint, appColors.successGreen)
        "ACCEPTED", "CONFIRMED", "PREPARING", "PACKING", "READY", "READY_FOR_PICKUP", "OUT_FOR_DELIVERY", "IN_PROGRESS" ->
            Pair(appColors.infoTint, appColors.infoAccent)
        else -> Pair(appColors.lightGoldTint, appColors.warningAccent)
    }

    val statusLabel = when (status) {
        "CANCELLED" -> if (isBn) "বাতিল" else "Cancelled"
        "REJECTED" -> if (isBn) "প্রত্যাখ্যাত" else "Rejected"
        "COMPLETED" -> if (isBn) "সম্পন্ন" else "Completed"
        "DELIVERED" -> if (isBn) "ডেলিভারড" else "Delivered"
        "ACCEPTED", "CONFIRMED" -> if (isBn) "গৃহীত" else "Accepted"
        "PREPARING", "PACKING" -> if (isBn) "প্রস্তুত হচ্ছে" else "Preparing"
        "READY", "READY_FOR_PICKUP" -> if (isBn) "রেডি" else "Ready"
        "OUT_FOR_DELIVERY" -> if (isBn) "ডেলিভারিতে" else "Out for Delivery"
        else -> if (isBn) "অপেক্ষারত" else "Pending"
    }

    val pickupTint = if (appColors.isDark) Color(0xFF2B213A) else Color(0xFFF3E8FF)
    val pickupBorder = if (appColors.isDark) Color(0xFF6B21A8) else Color(0xFFD8B4FE)
    val pickupInk = if (appColors.isDark) Color(0xFFD8B4FE) else Color(0xFF7E22CE)
    val printInk = if (appColors.isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_card_${order.id}"),
        shape = RoundedCornerShape(16.dp),
        color = appColors.cardSurface,
        border = BorderStroke(1.dp, cardBorderColor),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Row: #ORD-... & timestamp | Printer icon, Pickup/Delivery chip, Status chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${order.orderNumber}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (order.createdAt > 0L) {
                        val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
                        Text(
                            text = fmt.format(Date(order.createdAt)).lowercase(Locale.ENGLISH)
                                .replaceFirstChar { it.uppercase() },
                            fontSize = 12.sp,
                            color = appColors.textSecondary
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onPrint,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Print,
                            contentDescription = if (isBn) "প্রিন্ট" else "Print Order",
                            tint = printInk,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Pickup / Delivery chip
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isDelivery) appColors.infoTint else pickupTint,
                        border = BorderStroke(
                            1.dp,
                            if (isDelivery) appColors.infoAccent.copy(alpha = 0.45f) else pickupBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isDelivery) Icons.Default.LocalShipping else Icons.Default.ShoppingBag,
                                contentDescription = null,
                                tint = if (isDelivery) appColors.infoAccent else pickupInk,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isDelivery) {
                                    if (isBn) "ডেলিভারি" else "Delivery"
                                } else {
                                    if (isBn) "পিকআপ" else "Pickup"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDelivery) appColors.infoAccent else pickupInk
                            )
                        }
                    }

                    // Status chip
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = statusBadgeStyle.first
                    ) {
                        Text(
                            text = statusLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusBadgeStyle.second,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Customer Row + Call & WhatsApp buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = order.customerName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = appColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (order.customerPhone.isNotBlank()) {
                        Text(
                            text = order.customerPhone,
                            fontSize = 12.5.sp,
                            color = appColors.textSecondary
                        )
                    }
                    if (order.deliveryAddress.isNotBlank()) {
                        Text(
                            text = order.deliveryAddress,
                            fontSize = 11.5.sp,
                            color = appColors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (order.deliveryTimeSlot.isNotBlank()) {
                        Text(
                            text = "${if (isBn) "স্লট:" else "Slot:"} ${order.deliveryTimeSlot}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = appColors.infoAccent
                        )
                    }
                }

                if (order.customerPhone.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onCall),
                            shape = RoundedCornerShape(20.dp),
                            color = appColors.lightGoldTint,
                            border = BorderStroke(1.dp, appColors.warningAccent.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = "Call",
                                    tint = appColors.warningAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (isBn) "কল" else "Call",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.warningAccent
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onWhatsApp),
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF15803D)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "WhatsApp",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Pending Order Price / Stock Verification Warning Badge (never auto-rejects)
            if (review != null && review.hasAnyWarning) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightGoldTint,
                    border = BorderStroke(1.dp, appColors.warningAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_warning_badge_${order.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = review.warningBadgeText,
                            tint = appColors.warningAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = review.warningBadgeText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.warningAccent
                        )
                    }
                }
            }

            // Items Box
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = appColors.elevatedSurface
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isBn) "পণ্যসমূহ (${order.items.size})" else "Items (${order.items.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.textSecondary
                        )
                        Text(
                            text = if (isBn) "পরিমাণ" else "Amount",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.textSecondary
                        )
                    }

                    order.items.forEachIndexed { idx, item ->
                        val itemReview = review?.items?.getOrNull(idx)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val title = buildString {
                                    append(item.nameEn)
                                    if (item.nameBn.isNotBlank() && !item.nameBn.equals(item.nameEn, ignoreCase = true)) {
                                        append(" (${item.nameBn})")
                                    }
                                }
                                val qtyText = if (item.quantity % 1.0 == 0.0) {
                                    item.quantity.toInt().toString()
                                } else {
                                    String.format(Locale.US, "%.2f", item.quantity)
                                }
                                Text(
                                    text = title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = appColors.textPrimary
                                )
                                Text(
                                    text = "$qtyText ${item.unitType} × ₹${String.format(Locale.US, "%.2f", item.unitPrice)}",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary
                                )
                                if (itemReview != null && itemReview.hasIssue) {
                                    val issueParts = buildList {
                                        if (itemReview.isMissingProduct) add("Missing in catalog")
                                        if (itemReview.isPriceChanged && itemReview.currentCatalogUnitPrice != null) {
                                            add("Current: ₹${String.format(Locale.US, "%.2f", itemReview.currentCatalogUnitPrice)}")
                                        }
                                        if (itemReview.isOutOfStock && !itemReview.isMissingProduct) {
                                            val unit = itemReview.product?.unitType.orEmpty().ifBlank { "unit" }
                                            add("Stock: ${PosCartLogic.formatCleanNumber(itemReview.availableBaseStock)} $unit")
                                        }
                                        if (itemReview.isHiddenOnline) add("Hidden online")
                                    }
                                    if (issueParts.isNotEmpty()) {
                                        Text(
                                            text = issueParts.joinToString(" • "),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.warningAccent
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", item.subtotal)}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary
                            )
                        }
                    }

                    HorizontalDivider(color = appColors.divider)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBn) "মোট মূল্য:" else "Total Amount:",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = appColors.textPrimary
                        )
                        Text(
                            text = "₹${String.format(Locale.US, "%.2f", order.totalAmount)}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = appColors.successGreen
                        )
                    }
                }
            }

            // Payment Status & Map Link Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isPaid = order.paymentStatus.trim().equals("PAID", ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isPaid) appColors.lightGreenTint else appColors.elevatedSurface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPaid) Icons.Default.Check else Icons.Default.HourglassTop,
                            contentDescription = null,
                            tint = if (isPaid) appColors.successGreen else appColors.textSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isPaid) {
                                if (isBn) "পরিশোধিত" else "Paid (${order.paymentMode})"
                            } else {
                                if (isBn) "পেমেন্ট বাকি" else "Payment Pending"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isPaid) appColors.successGreen else appColors.textSecondary
                        )
                    }
                }

                if (order.latitude != null && order.longitude != null) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenMap),
                        shape = RoundedCornerShape(8.dp),
                        color = appColors.infoTint,
                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = "Map",
                                tint = appColors.infoAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isBn) "ম্যাপ দেখুন" else "Open Map",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = appColors.infoAccent
                            )
                        }
                    }
                }
            }

            // Cancellation reason strip
            if (order.cancellationReason.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = appColors.lightRedTint
                ) {
                    Text(
                        text = if (isBn) {
                            "বাতিলের কারণ: ${order.cancellationReason}"
                        } else {
                            "Cancellation reason: ${order.cancellationReason}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = appColors.dangerAccent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            // Customer Note
            if (order.note.isNotBlank()) {
                Text(
                    text = "${if (isBn) "নোট:" else "Note:"} ${order.note}",
                    fontSize = 12.sp,
                    color = appColors.textSecondary
                )
            }

            // Status Action Buttons (Pending & In Progress tabs)
            if (order.isPendingTab) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRejectClick,
                        enabled = !isUpdating,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.dangerAccent),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                    ) {
                        Text(if (isBn) "বাতিল" else "Reject", fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = onAcceptClick,
                        enabled = !isUpdating,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF15803D),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("accept_order_button_${order.id}")
                    ) {
                        if (isUpdating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                text = if (isBn) "অর্ডার গ্রহণ করুন" else "Accept Order",
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            } else if (order.isInProgressTab) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val nextStepStatus = if (isDelivery) "OUT_FOR_DELIVERY" else "READY"
                        val showStepButton = status != "READY" && status != "READY_FOR_PICKUP" && status != "OUT_FOR_DELIVERY"

                        if (showStepButton) {
                            OutlinedButton(
                                onClick = { onUpdateStatus(nextStepStatus, null) },
                                enabled = !isUpdating,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, appColors.navyPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(
                                    text = if (isDelivery) {
                                        if (isBn) "ডেলিভারিতে পাঠান" else "Out for Delivery"
                                    } else {
                                        if (isBn) "রেডি মার্ক করুন" else "Mark Ready"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appColors.navyPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Button(
                            onClick = onCompleteClick,
                            enabled = !isUpdating,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF15803D),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1.2f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("mark_completed_button_${order.id}")
                        ) {
                            if (isUpdating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(
                                    text = if (isBn) "সম্পন্ন করুন" else "Mark Completed",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRejectClick,
                        enabled = !isUpdating,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.dangerAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .testTag("cancel_in_progress_order_button_${order.id}")
                    ) {
                        Text(
                            text = if (isBn) "অর্ডার বাতিল করুন (স্টক অপরিবর্তিত থাকবে)" else "Cancel Order (No Stock Deduction)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RejectOrderDialog(
    orderNumber: String,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirmReject: (String) -> Unit
) {
    val appColors = MaterialTheme.appColors
    var reasonText by remember { mutableStateOf("Out of stock") }
    val presets = if (isBn) {
        listOf("স্টক শেষ", "দোকান বন্ধ", "কাস্টমার অনুরোধ করেছেন")
    } else {
        listOf("Out of stock", "Shop closed", "Customer requested")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = appColors.cardSurface,
        title = {
            Text(
                text = if (isBn) "অর্ডার বাতিল করুন (#$orderNumber)" else "Reject Order (#$orderNumber)",
                fontWeight = FontWeight.Bold,
                color = appColors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        val selected = reasonText.equals(preset, ignoreCase = true)
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { reasonText = preset },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) appColors.lightRedTint else appColors.elevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) appColors.dangerAccent else appColors.cardBorder
                            )
                        ) {
                            Text(
                                text = preset,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (selected) appColors.dangerAccent else appColors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it },
                    label = { Text(if (isBn) "বাতিলের কারণ" else "Cancellation reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = reasonText.trim().ifBlank { "Out of stock" }
                    onConfirmReject(clean)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFDC2626),
                    contentColor = Color.White
                )
            ) {
                Text(if (isBn) "বাতিল নিশ্চিত করুন" else "Confirm Reject", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "ফিরে যান" else "Cancel", color = appColors.textSecondary)
            }
        }
    )
}

private fun extractScannedOrderToken(rawCode: String): String {
    val trimmed = rawCode.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("http", ignoreCase = true)) {
        val parsedUri = runCatching { Uri.parse(trimmed) }.getOrNull()
        val param = parsedUri?.getQueryParameter("id")
            ?: parsedUri?.getQueryParameter("orderId")
            ?: parsedUri?.getQueryParameter("order")
            ?: parsedUri?.lastPathSegment
        if (!param.isNullOrBlank()) return param.removePrefix("#").trim()
    }
    return trimmed.removePrefix("#").trim()
}

private fun dialPhone(context: Context, phone: String, isBn: Boolean) {
    if (phone.isBlank()) return
    try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(
            context,
            if (isBn) "কল শুরু করা যায়নি" else "Could not open dialer",
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun messageOnWhatsApp(context: Context, order: OnlineOrder, isBn: Boolean) {
    val msg = if (isBn) {
        "হ্যালো ${order.customerName}, আপনার অর্ডার #${order.orderNumber} (₹${"%.2f".format(order.totalAmount)}) বর্তমানে '${order.status}' অবস্থায় রয়েছে।"
    } else {
        "Hello ${order.customerName}, your order #${order.orderNumber} (₹${"%.2f".format(order.totalAmount)}) is currently ${order.status}."
    }
    ReceiptPrinter.shareViaWhatsApp(context, order.customerPhone, msg)
}

private fun openOrderLocation(context: Context, order: OnlineOrder, isBn: Boolean) {
    val lat = order.latitude ?: return
    val lng = order.longitude ?: return
    try {
        val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(order.customerName)})")
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: Exception) {
        Toast.makeText(
            context,
            if (isBn) "ম্যাপ খোলা যায়নি" else "Could not open map",
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun printOrderSlip(context: Context, order: OnlineOrder, isBn: Boolean) {
    val saleId = order.orderNumber.ifBlank { order.id }
    val fakeSale = Sale(
        id = saleId,
        datetime = if (order.createdAt > 0L) order.createdAt else System.currentTimeMillis(),
        totalAmount = order.totalAmount,
        discount = 0.0,
        finalAmount = order.totalAmount,
        paymentMode = order.paymentMode,
        customerId = order.customerId,
        customerName = order.customerName,
        isHeld = false,
        notes = OnlineOrderSaleHelper.formatOnlineOrderLabel(saleId),
        receivedAmount = if (order.paymentStatus.equals("PAID", true)) order.totalAmount else 0.0,
        dueAmount = if (order.paymentStatus.equals("PAID", true)) 0.0 else order.totalAmount
    )
    val saleItems = order.items.map { item ->
        SaleItem(
            id = UUID.randomUUID().toString(),
            saleId = saleId,
            productId = item.productId,
            productNameEn = item.nameEn,
            productNameBn = item.nameBn,
            unitType = item.unitType,
            quantity = item.quantity,
            unitPrice = item.unitPrice,
            costPrice = 0.0,
            subtotal = item.subtotal,
            totalCost = 0.0
        )
    }
    ReceiptPrinter.printReceipt(context, fakeSale, saleItems, isBn)
}
