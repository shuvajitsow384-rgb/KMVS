package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.data.model.LedgerEntry
import com.example.data.model.LoyaltyTransaction
import com.example.data.model.Sale
import com.example.data.model.SaleItem
import com.example.ui.i18n.LanguageManager
import com.example.ui.theme.AdaptiveDialogContainer
import com.example.ui.theme.ThemeCardBorder
import com.example.ui.theme.ThemeLightGreenTint
import com.example.ui.theme.ThemeLightRedTint
import com.example.ui.theme.ThemeNavyPrimary
import com.example.ui.theme.ThemeSuccessGreen
import com.example.ui.theme.adaptiveBodySize
import com.example.ui.theme.adaptiveDialogSurface
import com.example.ui.theme.appColors
import com.example.ui.theme.isTabletWidth
import com.example.util.BillPhotoHelper
import com.example.util.CashPocketEngine
import com.example.util.CustomerCreditCashSource
import com.example.util.KhataStatementPartyType
import com.example.util.KhataUtils
import com.example.util.LoyaltyConfig
import com.example.util.LoyaltyCouponCalculator
import com.example.utils.LedgerCalculator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun CustomerLedgerDialog(
    customer: Customer,
    allLedgerEntries: List<LedgerEntry>,
    sales: List<Sale> = emptyList(),
    allSaleItems: List<SaleItem> = emptyList(),
    onDismiss: () -> Unit,
    onRecordPayment: (Double, String, String, String) -> Unit,
    onAddDebit: (Double, String, String) -> Unit,
    onApplyInterest: (Double, String) -> Unit,
    onAddAdjustment: ((Double, String, String) -> Unit)? = null,
    onShareKhataLink: ((Customer) -> Unit)? = null,
    onRegenerateKhataLink: ((Customer) -> Unit)? = null,
    onSendSmsReminder: ((Customer) -> Unit)? = null,
    onSendWhatsAppReminder: ((Customer) -> Unit)? = null,
    onSendBillNotification: ((Customer, Sale, List<SaleItem>, Boolean) -> Unit)? = null,
    onEnsureShareToken: ((String, (String?) -> Unit) -> Unit)? = null,
    loyaltyTransactions: List<LoyaltyTransaction> = emptyList(),
    loyaltyConfig: LoyaltyConfig = LoyaltyConfig(),
    onAdjustLoyaltyPoints: ((Double, String, (Result<Customer>) -> Unit) -> Unit)? = null,
    drawerAvailable: Double? = null,
    reserveAvailable: Double? = null,
    onAddDebitWithCashSource: ((Double, String, String, String) -> Unit)? = null,
    onEditCreditEntry: ((LedgerEntry) -> Unit)? = null,
    onUpdateLedgerEntryPhotos: ((LedgerEntry) -> Unit)? = null,
    onDeleteCreditEntry: ((LedgerEntry) -> Unit)? = null
) {
    val isTablet = isTabletWidth()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AdaptiveDialogContainer {
            Surface(
                modifier = if (isTablet) {
                    Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 760.dp)
                        .fillMaxHeight(0.92f)
                        .padding(vertical = 8.dp)
                } else {
                    Modifier
                        .fillMaxWidth(0.98f)
                        .fillMaxHeight(0.95f)
                        .padding(vertical = 4.dp)
                },
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.appColors.background,
                tonalElevation = 8.dp
            ) {
                CustomerLedgerPaneContent(
                    customer = customer,
                    allLedgerEntries = allLedgerEntries,
                    sales = sales,
                    allSaleItems = allSaleItems,
                    isEmbeddedPane = false,
                    onDismiss = onDismiss,
                    onRecordPayment = onRecordPayment,
                    onAddDebit = onAddDebit,
                    onApplyInterest = onApplyInterest,
                    onAddAdjustment = onAddAdjustment,
                    onShareKhataLink = onShareKhataLink,
                    onRegenerateKhataLink = onRegenerateKhataLink,
                    onSendSmsReminder = onSendSmsReminder,
                    onSendWhatsAppReminder = onSendWhatsAppReminder,
                    onSendBillNotification = onSendBillNotification,
                    onEnsureShareToken = onEnsureShareToken,
                    loyaltyTransactions = loyaltyTransactions,
                    loyaltyConfig = loyaltyConfig,
                    onAdjustLoyaltyPoints = onAdjustLoyaltyPoints,
                    drawerAvailable = drawerAvailable,
                    reserveAvailable = reserveAvailable,
                    onAddDebitWithCashSource = onAddDebitWithCashSource,
                    onEditCreditEntry = onEditCreditEntry,
                    onDeleteCreditEntry = onDeleteCreditEntry
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomerLedgerPaneContent(
    customer: Customer,
    allLedgerEntries: List<LedgerEntry>,
    sales: List<Sale> = emptyList(),
    allSaleItems: List<SaleItem> = emptyList(),
    isEmbeddedPane: Boolean = false,
    onDismiss: () -> Unit = {},
    onRecordPayment: (Double, String, String, String) -> Unit,
    onAddDebit: (Double, String, String) -> Unit = { _, _, _ -> },
    onApplyInterest: (Double, String) -> Unit = { _, _ -> },
    onAddAdjustment: ((Double, String, String) -> Unit)? = null,
    onShareKhataLink: ((Customer) -> Unit)? = null,
    onRegenerateKhataLink: ((Customer) -> Unit)? = null,
    onSendSmsReminder: ((Customer) -> Unit)? = null,
    onSendWhatsAppReminder: ((Customer) -> Unit)? = null,
    onSendBillNotification: ((Customer, Sale, List<SaleItem>, Boolean) -> Unit)? = null,
    onEnsureShareToken: ((String, (String?) -> Unit) -> Unit)? = null,
    loyaltyTransactions: List<LoyaltyTransaction> = emptyList(),
    loyaltyConfig: LoyaltyConfig = LoyaltyConfig(),
    onAdjustLoyaltyPoints: ((Double, String, (Result<Customer>) -> Unit) -> Unit)? = null,
    drawerAvailable: Double? = null,
    reserveAvailable: Double? = null,
    onAddDebitWithCashSource: ((Double, String, String, String) -> Unit)? = null,
    onEditCreditEntry: ((LedgerEntry) -> Unit)? = null,
    onUpdateLedgerEntryPhotos: ((LedgerEntry) -> Unit)? = null,
    onDeleteCreditEntry: ((LedgerEntry) -> Unit)? = null
) {
    val context = LocalContext.current
    val isBn = LanguageManager.isBengali
    val isTablet = isTabletWidth()

    // Selected Tab: 0 = History, 1 = Bills & Orders, 2 = Summary
    var selectedTab by remember { mutableIntStateOf(0) }

    // Date filter for History
    var selectedDateFilter by remember { mutableStateOf("All Time") }
    var showPaymentDialog by remember { mutableStateOf(false) }
    var showPrintStatementDialog by remember(customer.id) { mutableStateOf(false) }
    var showLoyaltyDialog by remember(customer.id) { mutableStateOf(false) }
    var creditEntryToEdit by remember(customer.id) { mutableStateOf<LedgerEntry?>(null) }
    var entryToEditPhotos by remember(customer.id) { mutableStateOf<LedgerEntry?>(null) }
    var creditEntryToDelete by remember(customer.id) { mutableStateOf<LedgerEntry?>(null) }
    var selectedSaleForReceipt by remember { mutableStateOf<Triple<Sale, List<SaleItem>, Double?>?>(null) }
    var selectedSaleForThermalPrint by remember { mutableStateOf<Triple<Sale, List<SaleItem>, Double?>?>(null) }

    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()) }

    // Customer specific ledger entries (deterministic descending order matching LedgerCalculator replay)
    val customerEntries = remember(allLedgerEntries, customer.id) {
        LedgerCalculator.sortForDisplayDescending(
            allLedgerEntries.filter {
                !it.isDeleted &&
                    it.partyId == customer.id &&
                    (it.partyType.equals("CUSTOMER", ignoreCase = true) || it.partyType.isBlank())
            }
        )
    }

    // Live balance derived from active ledger entries (falls back to rounded stored balance only when none exist)
    val liveCustomerBalance = remember(customer, allLedgerEntries) {
        LedgerCalculator.computeLiveCustomerBalance(customer, allLedgerEntries)
    }
    val liveCustomer = remember(customer, liveCustomerBalance) {
        if (customer.balance == liveCustomerBalance) customer else customer.copy(balance = liveCustomerBalance)
    }

    // Always compute running balances over the full unfiltered ledger so filtered views stay accurate
    val runningBalancesByEntryId = remember(allLedgerEntries, customer.id) {
        LedgerCalculator.calculateCustomerRunningBalances(customer.id, allLedgerEntries)
    }

    val filteredCustomerEntries = remember(customerEntries, selectedDateFilter) {
        if (selectedDateFilter == "All Time") {
            customerEntries
        } else {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val startOfToday = cal.timeInMillis

            val startMillis: Long
            val endMillis: Long
            when (selectedDateFilter) {
                "Today" -> {
                    startMillis = startOfToday
                    endMillis = startOfToday + 24L * 60 * 60 * 1000 - 1
                }
                "Yesterday" -> {
                    startMillis = startOfToday - 24L * 60 * 60 * 1000
                    endMillis = startOfToday - 1
                }
                "Last 7 Days" -> {
                    startMillis = startOfToday - 6L * 24 * 60 * 60 * 1000
                    endMillis = Long.MAX_VALUE
                }
                "This Month" -> {
                    cal.set(Calendar.DAY_OF_MONTH, 1)
                    startMillis = cal.timeInMillis
                    endMillis = Long.MAX_VALUE
                }
                else -> {
                    startMillis = Long.MIN_VALUE
                    endMillis = Long.MAX_VALUE
                }
            }
            customerEntries.filter { it.datetime in startMillis..endMillis }
        }
    }

    // Customer specific sales
    val customerSales = remember(sales, customer.id) {
        sales.filter { it.customerId == customer.id || it.customerName.equals(customer.name, ignoreCase = true) }
            .sortedByDescending { it.datetime }
    }

    val totalReceived = remember(filteredCustomerEntries) {
        filteredCustomerEntries.filter { KhataUtils.isPaymentEntry(it) }.sumOf { it.amount }
    }

    val totalCreditGiven = remember(filteredCustomerEntries) {
        filteredCustomerEntries.filter { KhataUtils.isCreditOrInvoiceEntry(it) }.sumOf { it.amount }
    }

    // Map for expanded item preview state in history
    val expandedItemsMap = remember { mutableStateMapOf<String, Boolean>() }
    val appColors = MaterialTheme.appColors

    fun resolveSaleSnapshot(sale: Sale): Pair<Sale, Double?> {
        val matchingEntry = customerEntries.firstOrNull {
            it.referenceId == sale.id && KhataUtils.isCreditOrInvoiceEntry(it)
        } ?: customerEntries.firstOrNull { it.referenceId == sale.id }
        val snap = matchingEntry?.let { runningBalancesByEntryId[it.id] }
        return com.example.util.BengaliReceiptTranslator.resolveSaleWithLedgerSnapshot(
            sale = sale,
            ledgerPreviousBalance = snap?.balanceBefore,
            ledgerRunningBalance = snap?.balanceAfter
        )
    }

    val displayPhone = remember(customer.phone) {
        com.example.util.CustomerNotificationService.formatDisplayPhone(customer.phone)
    }
    val regenerateTint = if (appColors.isDark) Color(0xFFA5B4FC) else Color(0xFF6366F1)

    Column(modifier = Modifier.fillMaxSize()) {
        // Slim Pinned Top Identity Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = appColors.cardSurface,
            shadowElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = if (!isEmbeddedPane) 6.dp else 14.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(appColors.subtleSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = customer.name.trim().take(2).uppercase().ifBlank { "CU" },
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = appColors.textPrimary
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = customer.name,
                                fontSize = adaptiveBodySize(15.sp, 17.sp),
                                fontWeight = FontWeight.Bold,
                                color = appColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (displayPhone.isNotBlank()) displayPhone else if (isBn) "ফোন নম্বর নেই" else "No Phone",
                                    fontSize = 11.5.sp,
                                    color = appColors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (displayPhone.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(appColors.infoAccent.copy(alpha = 0.14f))
                                            .clickable {
                                                try {
                                                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$displayPhone")))
                                                } catch (e: Exception) {}
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Call,
                                            contentDescription = "Call",
                                            tint = appColors.infoAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(appColors.successGreen.copy(alpha = 0.14f))
                                            .clickable {
                                                if (onSendWhatsAppReminder != null) {
                                                    onSendWhatsAppReminder(liveCustomer)
                                                } else {
                                                    val event = com.example.util.CustomerNotificationService.buildEventForKhataEntry(
                                                        context = context,
                                                        type = com.example.util.CustomerNotificationEventType.BALANCE_REMINDER,
                                                        customer = liveCustomer,
                                                        amount = 0.0,
                                                        previousDue = liveCustomerBalance,
                                                        newTotalDue = liveCustomerBalance
                                                    )
                                                    com.example.util.CustomerNotificationService.send(
                                                        context = context,
                                                        message = com.example.util.CustomerNotificationService.buildMessage(event),
                                                        rawPhone = customer.phone,
                                                        channel = com.example.util.NotificationChannel.WHATSAPP,
                                                        isBn = isBn,
                                                        label = "CustomerLedgerHeaderWhatsApp"
                                                    )
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Chat,
                                            contentDescription = "WhatsApp",
                                            tint = appColors.successGreen,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!isEmbeddedPane) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("customer_ledger_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = appColors.textSecondary
                            )
                        }
                    }
                }
                HorizontalDivider(color = appColors.cardBorder.copy(alpha = 0.7f))
            }
        }

        // Unified Scrollable Feed: Balance Card + Quick Actions scroll with list; Tabs stay sticky
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.Top
        ) {
            item(key = "customer_balance_hero") {
                Surface(color = appColors.cardSurface) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (liveCustomerBalance > 0.01) {
                                    appColors.lightRedTint.copy(alpha = 0.65f)
                                } else {
                                    appColors.lightGreenTint.copy(alpha = 0.65f)
                                }
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (liveCustomerBalance > 0.01) {
                                    appColors.dangerAccent.copy(alpha = 0.25f)
                                } else {
                                    appColors.successGreen.copy(alpha = 0.25f)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = if (isBn) "বাকি খাতা (Due Balance)" else "Due Balance",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = appColors.textSecondary
                                        )
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.2f", liveCustomerBalance)}",
                                            fontSize = adaptiveBodySize(19.sp, 22.sp),
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            color = if (liveCustomerBalance > 0.01) appColors.dangerAccent else appColors.successGreen
                                        )
                                    }

                                    if (loyaltyConfig.enabled || customer.loyaltyPoints > 0.0 || customer.lifetimeLoyaltyPoints > 0.0) {
                                        LoyaltyTierBadge(
                                            tier = LoyaltyCouponCalculator.resolveTier(customer),
                                            points = customer.loyaltyPoints,
                                            isBn = isBn,
                                            modifier = Modifier.testTag("customer_ledger_loyalty_badge")
                                        )
                                    }
                                }

                                // Single-Row Horizontal Quick Actions (previously pinned in bottom dock)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                onShareKhataLink?.invoke(liveCustomer)
                                                    ?: KhataUtils.shareKhataLink(context, liveCustomer, isBn)
                                            }
                                            .testTag("dialog_share_khata_link")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, tint = appColors.infoAccent, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (isBn) "খাতা লিঙ্ক" else "Share Khata",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.infoAccent
                                            )
                                        }
                                    }

                                    if (onRegenerateKhataLink != null) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = appColors.cardSurface,
                                            border = BorderStroke(1.dp, appColors.cardBorder),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { onRegenerateKhataLink(customer) }
                                                .testTag("dialog_regenerate_khata_link")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Regenerate Link", tint = regenerateTint, modifier = Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isBn) "নতুন লিঙ্ক" else "New Link",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = regenerateTint
                                                )
                                            }
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                if (onSendSmsReminder != null) {
                                                    onSendSmsReminder(liveCustomer)
                                                } else {
                                                    val event = com.example.util.CustomerNotificationService.buildEventForKhataEntry(
                                                        context = context,
                                                        type = com.example.util.CustomerNotificationEventType.BALANCE_REMINDER,
                                                        customer = liveCustomer,
                                                        amount = 0.0,
                                                        previousDue = liveCustomerBalance,
                                                        newTotalDue = liveCustomerBalance
                                                    )
                                                    com.example.util.CustomerNotificationService.send(
                                                        context = context,
                                                        message = com.example.util.CustomerNotificationService.buildMessage(event),
                                                        rawPhone = customer.phone,
                                                        channel = com.example.util.NotificationChannel.SMS,
                                                        isBn = isBn,
                                                        label = "CustomerLedgerSms"
                                                    )
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Sms, contentDescription = null, tint = appColors.textPrimary, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("SMS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                if (onSendWhatsAppReminder != null) {
                                                    onSendWhatsAppReminder(liveCustomer)
                                                } else {
                                                    val event = com.example.util.CustomerNotificationService.buildEventForKhataEntry(
                                                        context = context,
                                                        type = com.example.util.CustomerNotificationEventType.BALANCE_REMINDER,
                                                        customer = liveCustomer,
                                                        amount = 0.0,
                                                        previousDue = liveCustomerBalance,
                                                        newTotalDue = liveCustomerBalance
                                                    )
                                                    com.example.util.CustomerNotificationService.send(
                                                        context = context,
                                                        message = com.example.util.CustomerNotificationService.buildMessage(event),
                                                        rawPhone = customer.phone,
                                                        channel = com.example.util.NotificationChannel.WHATSAPP,
                                                        isBn = isBn,
                                                        label = "CustomerLedgerWhatsApp"
                                                    )
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Chat, contentDescription = null, tint = appColors.successGreen, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("WhatsApp", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.successGreen)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showPrintStatementDialog = true }
                                            .testTag("customer_ledger_print_statement_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Print, contentDescription = if (isBn) "স্টেটমেন্ট প্রিন্ট" else "Print Statement", tint = appColors.textPrimary, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(if (isBn) "প্রিন্ট" else "Print", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = appColors.cardSurface,
                                        border = BorderStroke(1.dp, appColors.cardBorder),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showLoyaltyDialog = true }
                                            .testTag("customer_ledger_loyalty_btn")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.Stars,
                                                contentDescription = if (isBn) "লয়ালটি পয়েন্ট" else "Loyalty Points",
                                                tint = appColors.warningAccent,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                if (isBn) "পয়েন্ট" else "Points",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.warningAccent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            stickyHeader(key = "customer_tabs") {
                Surface(
                    color = appColors.cardSurface,
                    shadowElevation = 2.dp
                ) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = appColors.cardSurface,
                        contentColor = appColors.navyPrimary,
                        indicator = { tabPositions ->
                            if (selectedTab < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                    color = appColors.navyPrimary,
                                    height = 3.dp
                                )
                            }
                        }
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.heightIn(min = 48.dp),
                            text = { Text("History (${customerEntries.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.heightIn(min = 48.dp),
                            text = { Text("Bills & Orders (${customerSales.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            modifier = Modifier.heightIn(min = 48.dp),
                            text = { Text("Summary", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) }
                        )
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    item(key = "customer_history_filters") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("All Time", "Today", "Yesterday", "Last 7 Days", "This Month").forEach { filterLabel ->
                                val isSel = selectedDateFilter == filterLabel
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedDateFilter = filterLabel },
                                    label = { Text(filterLabel, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = appColors.primaryButtonBg,
                                        selectedLabelColor = Color.White,
                                        containerColor = appColors.cardSurface,
                                        labelColor = appColors.textPrimary
                                    )
                                )
                            }
                        }
                    }

                    item(key = "customer_history_summary") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = appColors.elevatedSurface,
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Received: ₹${String.format(Locale.US, "%.2f", totalReceived)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    color = appColors.successGreen
                                )

                                Text(
                                    text = "Credit Given: ₹${String.format(Locale.US, "%.2f", totalCreditGiven)}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    color = appColors.dangerAccent
                                )
                            }
                        }
                    }

                    if (filteredCustomerEntries.isEmpty()) {
                        item(key = "customer_history_empty") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                border = BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ReceiptLong,
                                        contentDescription = null,
                                        tint = appColors.textMuted,
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = if (isBn) "এই সময়ে কোনো লেনদেন পাওয়া যায়নি" else "No ledger entries in this period",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = appColors.textPrimary
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredCustomerEntries, key = { it.id }) { entry ->
                            val isPayment = KhataUtils.isPaymentEntry(entry)
                            val relatedSale = customerSales.find { it.id == entry.referenceId }
                            val relatedItems = if (relatedSale != null) allSaleItems.filter { it.saleId == relatedSale.id } else emptyList()
                            val isExpanded = expandedItemsMap[entry.id] == true
                            val balanceSnapshot = runningBalancesByEntryId[entry.id]

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isPayment) appColors.lightGreenTint else appColors.lightRedTint
                                ),
                                border = BorderStroke(1.dp, appColors.cardBorder)
                            ) {
                                            Column(modifier = Modifier.padding(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = if (isPayment) Color(0xFF15803D) else if (appColors.isDark) Color(0xFF334155) else Color(0xFF0F172A)
                                                    ) {
                                                        Text(
                                                            text = if (isPayment) "Payment Received (Credit)" else "Credit Sale (Debit)",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }

                                                    Text(
                                                        text = "${if (isPayment) "-" else "+"} ₹${String.format(Locale.US, "%.2f", entry.amount)}",
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isPayment) appColors.successGreen else appColors.dangerAccent
                                                    )
                                                }

                                                Spacer(modifier = Modifier.height(6.dp))

                                                Text(
                                                    text = dateFormat.format(Date(entry.datetime)),
                                                    fontSize = 11.sp,
                                                    color = appColors.textSecondary
                                                )

                                                Text(
                                                    text = "Note: ${entry.note.ifBlank { if (isPayment) "Payment received" else "Credit Sale" }}",
                                                    fontSize = 11.sp,
                                                    color = appColors.textPrimary
                                                )

                                                if (entry.proofPhotoUri.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    LedgerProofPhotoBadge(
                                                        proofPhotoUri = entry.proofPhotoUri,
                                                        isBn = isBn,
                                                        testTag = "customer_ledger_proof_${entry.id}"
                                                    )
                                                }

                                                val entryCashSource = CustomerCreditCashSource.fromKeyOrNull(entry.cashSource)
                                                val photoUpdateHandler = onUpdateLedgerEntryPhotos ?: onEditCreditEntry
                                                if (!isPayment && entryCashSource != null) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = when (entryCashSource) {
                                                                CustomerCreditCashSource.DRAWER -> appColors.warningAccent.copy(alpha = 0.14f)
                                                                CustomerCreditCashSource.RESERVE -> appColors.infoTint
                                                                CustomerCreditCashSource.NONE -> appColors.subtleSurface
                                                            },
                                                            border = BorderStroke(1.dp, appColors.cardBorder)
                                                        ) {
                                                            Text(
                                                                text = entryCashSource.shortLabel(isBn),
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = appColors.textPrimary,
                                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                        if (onEditCreditEntry != null || onDeleteCreditEntry != null) {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                if (onEditCreditEntry != null) {
                                                                    IconButton(
                                                                        onClick = { creditEntryToEdit = entry },
                                                                        modifier = Modifier.testTag("edit_cust_credit_${entry.id}")
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Default.Edit,
                                                                            contentDescription = if (isBn) "সম্পাদনা" else "Edit credit entry",
                                                                            tint = appColors.navyPrimary,
                                                                            modifier = Modifier.size(18.dp)
                                                                        )
                                                                    }
                                                                }
                                                                if (onDeleteCreditEntry != null) {
                                                                    IconButton(
                                                                        onClick = { creditEntryToDelete = entry },
                                                                        modifier = Modifier.testTag("delete_cust_credit_${entry.id}")
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Default.Delete,
                                                                            contentDescription = if (isBn) "মুছুন" else "Delete credit entry",
                                                                            tint = appColors.dangerAccent,
                                                                            modifier = Modifier.size(18.dp)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                } else if (
                                                    photoUpdateHandler != null &&
                                                    KhataUtils.isManualCustomerLedgerPhotoEntry(
                                                        entry = entry,
                                                        hasLinkedSale = relatedSale != null
                                                    )
                                                ) {
                                                    val photoCount = remember(entry.proofPhotoUri) {
                                                        BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri).size
                                                    }
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.End
                                                    ) {
                                                        TextButton(
                                                            onClick = { entryToEditPhotos = entry },
                                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                            modifier = Modifier
                                                                .minimumInteractiveComponentSize()
                                                                .testTag("edit_cust_entry_photos_${entry.id}")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.PhotoLibrary,
                                                                contentDescription = null,
                                                                tint = appColors.navyPrimary,
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(5.dp))
                                                            Text(
                                                                text = if (photoCount > 0) {
                                                                    if (isBn) "ছবি পরিবর্তন ($photoCount)" else "Edit Photos ($photoCount)"
                                                                } else {
                                                                    if (isBn) "রসিদ ছবি যোগ করুন" else "Add Photo"
                                                                },
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = appColors.navyPrimary
                                                            )
                                                        }
                                                    }
                                                }

                                                if (balanceSnapshot != null) {
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    LedgerBalanceTransitionStrip(
                                                        snapshot = balanceSnapshot,
                                                        entryId = entry.id,
                                                        isSupplier = false,
                                                        isBn = isBn
                                                    )
                                                }

                                                if (entry.smsStatus.isNotBlank()) {
                                                    val statusUpper = entry.smsStatus.uppercase(Locale.US)
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    when (statusUpper) {
                                                        "FAILED" -> {
                                                            val smsReason = entry.smsError.trim()
                                                                .ifBlank { com.example.util.CustomerNotificationService.ERROR_GENERIC_FAILURE }
                                                            Surface(
                                                                shape = RoundedCornerShape(8.dp),
                                                                color = appColors.lightRedTint,
                                                                border = BorderStroke(1.dp, appColors.dangerAccent.copy(alpha = 0.45f)),
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .clip(RoundedCornerShape(8.dp))
                                                                    .clickable {
                                                                        com.example.util.CustomerNotificationService.retryFailedSms(
                                                                            context = context,
                                                                            entry = entry,
                                                                            customer = liveCustomer,
                                                                            currentTotalDueOverride = liveCustomerBalance,
                                                                            isBn = isBn
                                                                        )
                                                                    }
                                                                    .testTag("ledger_retry_sms_${entry.id}")
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Row(
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        modifier = Modifier.weight(1f)
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Default.Sms,
                                                                            contentDescription = null,
                                                                            tint = appColors.dangerAccent,
                                                                            modifier = Modifier.size(13.dp)
                                                                        )
                                                                        Spacer(modifier = Modifier.width(5.dp))
                                                                        Text(
                                                                            text = if (isBn) "ব্যর্থ: $smsReason" else "Failed: $smsReason",
                                                                            fontSize = 11.sp,
                                                                            fontWeight = FontWeight.SemiBold,
                                                                            color = appColors.dangerAccent
                                                                        )
                                                                    }
                                                                    Spacer(modifier = Modifier.width(8.dp))
                                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                                        Icon(
                                                                            imageVector = Icons.Default.Refresh,
                                                                            contentDescription = null,
                                                                            tint = appColors.dangerAccent,
                                                                            modifier = Modifier.size(13.dp)
                                                                        )
                                                                        Spacer(modifier = Modifier.width(3.dp))
                                                                        Text(
                                                                            text = if (isBn) "আবার পাঠান" else "Retry SMS",
                                                                            fontSize = 11.sp,
                                                                            fontWeight = FontWeight.Bold,
                                                                            color = appColors.dangerAccent
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        "SENDING" -> {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Sms,
                                                                    contentDescription = null,
                                                                    tint = appColors.infoAccent,
                                                                    modifier = Modifier.size(12.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(4.dp))
                                                                Text(
                                                                    text = if (isBn) "SMS পাঠানো হচ্ছে..." else "Sending SMS...",
                                                                    fontSize = 10.5.sp,
                                                                    color = appColors.infoAccent
                                                                )
                                                            }
                                                        }
                                                        "SENT" -> {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Sms,
                                                                    contentDescription = null,
                                                                    tint = appColors.successGreen,
                                                                    modifier = Modifier.size(12.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(4.dp))
                                                                Text(
                                                                    text = if (isBn) "SMS পাঠানো হয়েছে" else "SMS Sent",
                                                                    fontSize = 10.5.sp,
                                                                    color = appColors.successGreen
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                if (relatedItems.isNotEmpty() && relatedSale != null) {
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { expandedItemsMap[entry.id] = !isExpanded }
                                                                .padding(vertical = 4.dp, horizontal = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = if (isBn) "পণ্য দেখুন (${relatedItems.size})" else "View Items (${relatedItems.size})",
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = appColors.infoAccent
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Icon(
                                                                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                                contentDescription = null,
                                                                tint = appColors.infoAccent,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }

                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = appColors.cardSurface,
                                                            border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.45f)),
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable {
                                                                    val (snapSale, snapBal) = resolveSaleSnapshot(relatedSale)
                                                                    selectedSaleForReceipt = Triple(snapSale, relatedItems, snapBal)
                                                                }
                                                                .testTag("khata_history_view_receipt_${entry.id}")
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.ReceiptLong,
                                                                    contentDescription = if (isBn) "রসিদ দেখুন" else "View Receipt",
                                                                    tint = appColors.infoAccent,
                                                                    modifier = Modifier.size(14.dp)
                                                                )
                                                                Text(
                                                                    text = if (isBn) "রসিদ দেখুন" else "View Receipt",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = appColors.infoAccent
                                                                )
                                                            }
                                                        }
                                                    }

                                                    AnimatedVisibility(visible = isExpanded) {
                                                        Column(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(top = 6.dp)
                                                        ) {
                                                            relatedItems.forEach { item ->
                                                                Text(
                                                                    text = com.example.util.KhataEntryDetailsHelper.formatAppItemLine(item, isBn),
                                                                    fontSize = 11.sp,
                                                                    color = appColors.textSecondary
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

                1 -> {
                    // Bills & Orders Tab Content
                    if (customerSales.isEmpty()) {
                        item(key = "customer_bills_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ReceiptLong,
                                        contentDescription = null,
                                        tint = appColors.textMuted,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Text(
                                        text = if (isBn) "এই গ্রাহকের এখনো কোনো বিল নেই" else "No bills found for this customer yet",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = appColors.textSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        items(customerSales, key = { it.id }) { sale ->
                            val saleItems = remember(allSaleItems, sale.id) {
                                allSaleItems.filter { it.saleId == sale.id }
                            }
                            val (snapshotSale, snapshotBalance) = remember(sale, customerEntries, runningBalancesByEntryId) {
                                resolveSaleSnapshot(sale)
                            }
                            val billTotals = remember(snapshotSale, saleItems, snapshotBalance) {
                                com.example.util.BengaliReceiptTranslator.calculateTotals(
                                    sale = snapshotSale,
                                    items = saleItems,
                                    customerRunningBalance = snapshotBalance
                                )
                            }
                            val isCreditBill = billTotals.isCreditOrDue

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 5.dp)
                                    .testTag("khata_bill_card_${sale.id}"),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                                            border = BorderStroke(1.dp, appColors.cardBorder)
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "Bill ${com.example.util.BengaliReceiptTranslator.formatBillNumber(sale.id)}",
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = appColors.textPrimary
                                                        )
                                                        Text(
                                                            text = dateFormat.format(Date(sale.datetime)),
                                                            fontSize = 11.sp,
                                                            color = appColors.textSecondary
                                                        )
                                                    }

                                                    Column(horizontalAlignment = Alignment.End) {
                                                        Text(
                                                            text = "₹${String.format(Locale.US, "%.2f", sale.finalAmount)}",
                                                            fontSize = 16.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isCreditBill) appColors.dangerAccent else appColors.successGreen
                                                        )
                                                        Text(
                                                            text = "Mode: ${sale.paymentMode}",
                                                            fontSize = 10.sp,
                                                            color = appColors.textSecondary
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(8.dp))

                                                // Itemized List
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    saleItems.forEach { item ->
                                                        Text(
                                                            text = com.example.util.KhataEntryDetailsHelper.formatAppItemLine(item, isBn),
                                                            fontSize = 11.sp,
                                                            color = appColors.textSecondary
                                                        )
                                                    }
                                                }

                                                // Exact bill-time Khata balance snapshot strip
                                                if (billTotals.showKhataBlock) {
                                                    Spacer(modifier = Modifier.height(8.dp))
                                                    Surface(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = appColors.elevatedSurface,
                                                        border = BorderStroke(1.dp, appColors.cardBorder)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = if (isBn) {
                                                                    "আগের বাকি: ₹${String.format(Locale.US, "%.2f", billTotals.previousDue)}"
                                                                } else {
                                                                    "Prev Due: ₹${String.format(Locale.US, "%.2f", billTotals.previousDue)}"
                                                                },
                                                                fontSize = 10.5.sp,
                                                                color = appColors.textSecondary
                                                            )
                                                            Text(
                                                                text = if (isBn) {
                                                                    "বিলের পর বাকি: ₹${String.format(Locale.US, "%.2f", billTotals.totalDue)}"
                                                                } else {
                                                                    "Due After Bill: ₹${String.format(Locale.US, "%.2f", billTotals.totalDue)}"
                                                                },
                                                                fontSize = 10.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (billTotals.totalDue > 0.005) appColors.dangerAccent else appColors.successGreen
                                                            )
                                                        }
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(10.dp))

                                                // Row 1: Primary Receipt & Print actions
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Button(
                                                        onClick = {
                                                            if (saleItems.isEmpty()) {
                                                                Toast.makeText(
                                                                    context,
                                                                    if (isBn) "এই বিলে কোনো পণ্য নেই" else "No items found on this bill",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                            } else {
                                                                selectedSaleForReceipt = Triple(snapshotSale, saleItems, snapshotBalance)
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .testTag("khata_bill_view_receipt_${sale.id}"),
                                                        shape = RoundedCornerShape(10.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = appColors.primaryButtonBg,
                                                            contentColor = Color.White
                                                        )
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.ReceiptLong,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = if (isBn) "রসিদ দেখুন" else "View Receipt",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }

                                                    OutlinedButton(
                                                        onClick = {
                                                            if (saleItems.isEmpty()) {
                                                                Toast.makeText(
                                                                    context,
                                                                    if (isBn) "খালি বিল প্রিন্ট করা যাবে না" else "Cannot print an empty bill",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                            } else {
                                                                selectedSaleForThermalPrint = Triple(snapshotSale, saleItems, snapshotBalance)
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("khata_bill_print_${sale.id}"),
                                                        shape = RoundedCornerShape(10.dp),
                                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.infoAccent),
                                                        border = BorderStroke(1.dp, appColors.infoAccent.copy(alpha = 0.55f))
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Print,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(5.dp))
                                                        Text(
                                                            text = if (isBn) "প্রিন্ট" else "Print",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(6.dp))

                                                // Row 2: Share actions (SMS & WhatsApp with exact bill snapshot)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            if (onSendBillNotification != null) {
                                                                onSendBillNotification(customer, snapshotSale, saleItems, false)
                                                            } else {
                                                                val event = com.example.util.CustomerNotificationService.buildEventForSale(
                                                                    context = context,
                                                                    sale = snapshotSale,
                                                                    items = saleItems,
                                                                    customer = customer,
                                                                    customerBalanceOverride = snapshotBalance
                                                                )
                                                                val msg = event?.let { com.example.util.CustomerNotificationService.buildMessage(it) }
                                                                    ?: com.example.util.BengaliReceiptTranslator.buildFormattedReceiptText(context, snapshotSale, saleItems, isBn)
                                                                com.example.util.CustomerNotificationService.send(
                                                                    context = context,
                                                                    message = msg,
                                                                    rawPhone = customer.phone,
                                                                    channel = com.example.util.NotificationChannel.SMS,
                                                                    isBn = isBn,
                                                                    label = "CustomerLedgerBillSms"
                                                                )
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .testTag("khata_bill_sms_${sale.id}"),
                                                        shape = RoundedCornerShape(10.dp),
                                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary),
                                                        border = BorderStroke(1.dp, appColors.cardBorder)
                                                    ) {
                                                        Icon(imageVector = Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(15.dp))
                                                        Spacer(modifier = Modifier.width(5.dp))
                                                        Text(if (isBn) "SMS বিল" else "SMS Bill", fontSize = 11.5.sp)
                                                    }

                                                    Button(
                                                        onClick = {
                                                            if (onSendBillNotification != null) {
                                                                onSendBillNotification(customer, snapshotSale, saleItems, true)
                                                            } else {
                                                                val event = com.example.util.CustomerNotificationService.buildEventForSale(
                                                                    context = context,
                                                                    sale = snapshotSale,
                                                                    items = saleItems,
                                                                    customer = customer,
                                                                    customerBalanceOverride = snapshotBalance
                                                                )
                                                                val msg = event?.let { com.example.util.CustomerNotificationService.buildMessage(it) }
                                                                    ?: com.example.util.BengaliReceiptTranslator.buildFormattedReceiptText(context, snapshotSale, saleItems, isBn)
                                                                com.example.util.CustomerNotificationService.send(
                                                                    context = context,
                                                                    message = msg,
                                                                    rawPhone = customer.phone,
                                                                    channel = com.example.util.NotificationChannel.WHATSAPP,
                                                                    isBn = isBn,
                                                                    label = "CustomerLedgerBillWhatsApp"
                                                                )
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .heightIn(min = 48.dp)
                                                            .testTag("khata_bill_whatsapp_${sale.id}"),
                                                        shape = RoundedCornerShape(10.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = Color(0xFF15803D),
                                                            contentColor = Color.White
                                                        )
                                                    ) {
                                                        Icon(imageVector = Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                                                        Spacer(modifier = Modifier.width(5.dp))
                                                        Text(if (isBn) "WhatsApp বিল" else "WhatsApp Bill", fontSize = 11.5.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                2 -> {
                    item(key = "customer_summary_card") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = appColors.cardSurface),
                            border = BorderStroke(1.dp, appColors.cardBorder)
                        ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text("Customer Info", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Name: ${customer.name}", fontSize = 12.sp, color = appColors.textSecondary)
                                        val summaryPhone = com.example.util.CustomerNotificationService.formatDisplayPhone(customer.phone)
                                        Text("Phone: ${summaryPhone.ifBlank { "N/A" }}", fontSize = 12.sp, color = appColors.textSecondary)

                                        Spacer(modifier = Modifier.height(6.dp))
                                        val summaryTier = LoyaltyCouponCalculator.resolveTier(customer)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (isBn) "লয়ালটি পয়েন্ট (${summaryTier.label(true)}):" else "Loyalty (${summaryTier.label(false)}):",
                                                fontSize = 12.sp,
                                                color = appColors.textSecondary
                                            )
                                            Text(
                                                text = "${LoyaltyCouponCalculator.formatPoints(customer.loyaltyPoints, isBn)} ${if (isBn) "পয়েন্ট" else "pts"} (${if (isBn) "মোট" else "Life"}: ${LoyaltyCouponCalculator.formatPoints(customer.lifetimeLoyaltyPoints, isBn)})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = appColors.warningAccent
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(14.dp))

                                        Text("Purchase & Order Lifetime Summary", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                        Spacer(modifier = Modifier.height(6.dp))

                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Total Lifetime Orders:", fontSize = 12.sp, color = appColors.textSecondary)
                                            Text("${customerSales.size}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                        }

                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("In-Store / Counter Orders:", fontSize = 12.sp, color = appColors.textSecondary)
                                            Text("${customerSales.size} (₹${String.format(Locale.US, "%.2f", customerSales.sumOf { it.finalAmount })})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.successGreen)
                                        }

                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Online Store Orders:", fontSize = 12.sp, color = appColors.textSecondary)
                                            Text("0 (₹0.00)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.infoAccent)
                                        }

                                        Spacer(modifier = Modifier.height(6.dp))

                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Total Lifetime Spend:", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.textPrimary)
                                            Text("₹${String.format(Locale.US, "%.2f", customerSales.sumOf { it.finalAmount })}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = appColors.successGreen)
                                        }

                                        val lastSale = customerSales.firstOrNull()
                                        if (lastSale != null) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text("Last Purchase Date: ${dateFormat.format(Date(lastSale.datetime))} via In-Store Counter", fontSize = 11.sp, color = appColors.textMuted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

        // Slim Bottom Primary Action Bar (Receive Payment only)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = appColors.cardSurface,
            shadowElevation = 4.dp,
            shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { showPaymentDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF15803D),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Receive Payment", fontWeight = FontWeight.Bold, fontSize = adaptiveBodySize(13.sp, 14.sp))
                }
            }
        }
    }

            if (showPaymentDialog) {
                CustomPaymentAndKhataDialog(
                    partyName = customer.name,
                    currentDueBalance = liveCustomerBalance,
                    isSupplier = false,
                    drawerAvailable = drawerAvailable,
                    reserveAvailable = reserveAvailable,
                    onDismissRequest = { showPaymentDialog = false },
                    onSavePaymentWithCashSource = { amount, isCreditGiven, mode, note, cashSource, proofPhotoUri ->
                        if (amount > 0.0) {
                            if (isCreditGiven) {
                                if (onAddDebitWithCashSource != null && cashSource.isNotBlank()) {
                                    onAddDebitWithCashSource(amount, note, cashSource, proofPhotoUri)
                                } else {
                                    onAddDebit(amount, note, proofPhotoUri)
                                }
                            } else {
                                onRecordPayment(amount, mode, note, proofPhotoUri)
                            }
                            showPaymentDialog = false
                        }
                    },
                    onSavePayment = { amount, isCreditGiven, mode, note, proofPhotoUri ->
                        if (amount > 0.0) {
                            if (isCreditGiven) {
                                onAddDebit(amount, note, proofPhotoUri)
                            } else {
                                onRecordPayment(amount, mode, note, proofPhotoUri)
                            }
                            showPaymentDialog = false
                        }
                    },
                    onSaveAdjustment = onAddAdjustment?.let { handler ->
                        { amount, note, proofPhotoUri ->
                            if (amount > 0.0) {
                                handler(amount, note, proofPhotoUri)
                                showPaymentDialog = false
                            }
                        }
                    }
                )
            }

            creditEntryToEdit?.let { target ->
                EditCustomerCreditEntryDialog(
                    entry = target,
                    drawerAvailable = drawerAvailable,
                    reserveAvailable = reserveAvailable,
                    isBn = isBn,
                    onDismiss = { creditEntryToEdit = null },
                    onConfirm = { updated ->
                        creditEntryToEdit = null
                        onEditCreditEntry?.invoke(updated)
                    }
                )
            }

            entryToEditPhotos?.let { target ->
                EditLedgerEntryPhotosDialog(
                    entry = target,
                    isBn = isBn,
                    onDismiss = { entryToEditPhotos = null },
                    onSavePhotos = { encodedPhotos ->
                        entryToEditPhotos = null
                        val updated = target.copy(
                            proofPhotoUri = encodedPhotos,
                            needsSync = true
                        )
                        (onUpdateLedgerEntryPhotos ?: onEditCreditEntry)?.invoke(updated)
                    }
                )
            }

            creditEntryToDelete?.let { target ->
                val srcLabel = CustomerCreditCashSource.fromKeyOrNull(target.cashSource)?.label(isBn)
                AlertDialog(
                    onDismissRequest = { creditEntryToDelete = null },
                    title = {
                        Text(
                            text = if (isBn) "বাকি এন্ট্রি মুছুন?" else "Delete Credit Entry?",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        val amtText = LedgerCalculator.formatMoney(target.amount)
                        val detail = if (srcLabel != null) " ($srcLabel)" else ""
                        Text(
                            text = if (isBn) {
                                "₹$amtText$detail মুছে ফেলবেন? কাস্টমার বাকি ও সংশ্লিষ্ট ক্যাশ পকেট আগের অবস্থায় ফিরে যাবে।"
                            } else {
                                "Delete ₹$amtText$detail? Customer due and the linked cash pocket will be reversed."
                            }
                        )
                    },
                    dismissButton = {
                        TextButton(onClick = { creditEntryToDelete = null }) {
                            Text(if (isBn) "বাতিল" else "Cancel")
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                creditEntryToDelete = null
                                onDeleteCreditEntry?.invoke(target)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.appColors.dangerAccent,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("confirm_delete_cust_credit_button")
                        ) {
                            Text(if (isBn) "মুছুন" else "Delete")
                        }
                    }
                )
            }

            val activeReceiptTarget = selectedSaleForReceipt
            if (activeReceiptTarget != null) {
                val (targetSale, targetItems, targetBalance) = activeReceiptTarget
                ReceiptModal(
                    sale = targetSale,
                    items = targetItems,
                    customerPhone = customer.phone,
                    customerBalance = targetBalance,
                    customer = customer,
                    onEnsureShareToken = onEnsureShareToken,
                    onDismissRequest = { selectedSaleForReceipt = null }
                )
            }

            val activePrintTarget = selectedSaleForThermalPrint
            if (activePrintTarget != null) {
                val (targetSale, targetItems, targetBalance) = activePrintTarget
                BluetoothPrinterDialog(
                    sale = targetSale,
                    items = targetItems,
                    customerRunningBalance = targetBalance,
                    onDismissRequest = { selectedSaleForThermalPrint = null }
                )
            }

            if (showPrintStatementDialog) {
                KhataStatementPrintDialog(
                    partyType = KhataStatementPartyType.CUSTOMER,
                    partyId = customer.id,
                    partyName = customer.name,
                    partyPhone = customer.phone,
                    dateFilterKey = selectedDateFilter,
                    filteredEntries = filteredCustomerEntries,
                    runningBalancesByEntryId = runningBalancesByEntryId,
                    liveBalance = liveCustomerBalance,
                    onDismiss = { showPrintStatementDialog = false }
                )
            }

            if (showLoyaltyDialog) {
                CustomerLoyaltyDialog(
                    customer = customer,
                    transactions = loyaltyTransactions,
                    loyaltyConfig = loyaltyConfig,
                    isBn = isBn,
                    onAdjustPoints = { delta, note, cb ->
                        onAdjustLoyaltyPoints?.invoke(delta, note, cb)
                            ?: cb(Result.failure(IllegalStateException("Loyalty adjustment not configured")))
                    },
                    onDismissRequest = { showLoyaltyDialog = false }
                )
            }
        }

@Composable
private fun EditCustomerCreditEntryDialog(
    entry: LedgerEntry,
    drawerAvailable: Double?,
    reserveAvailable: Double?,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LedgerEntry) -> Unit
) {
    val appColors = MaterialTheme.appColors
    val initialSource = CustomerCreditCashSource.fromKeyOrNull(entry.cashSource)
        ?: CustomerCreditCashSource.NONE
    var amountText by remember(entry.id) {
        mutableStateOf(
            if (entry.amount % 1.0 == 0.0) entry.amount.toInt().toString()
            else String.format(Locale.US, "%.2f", entry.amount)
        )
    }
    var noteText by remember(entry.id) { mutableStateOf(entry.note) }
    var selectedSource by remember(entry.id) { mutableStateOf(initialSource) }
    var attachedPhotos by remember(entry.id, entry.proofPhotoUri) {
        mutableStateOf(BillPhotoHelper.decodePhotosFromJson(entry.proofPhotoUri))
    }

    val parsedAmount = amountText.trim().toDoubleOrNull() ?: 0.0
    val drawerAddBack = if (initialSource == CustomerCreditCashSource.DRAWER) entry.amount else 0.0
    val reserveAddBack = if (initialSource == CustomerCreditCashSource.RESERVE) entry.amount else 0.0
    val validation = CashPocketEngine.validateCustomerCreditCashSource(
        source = selectedSource,
        amount = parsedAmount,
        drawerAvailable = drawerAvailable,
        reserveAvailable = reserveAvailable,
        drawerAddBack = drawerAddBack,
        reserveAddBack = reserveAddBack
    )
    val canSave = parsedAmount > 0.005 && !validation.isInsufficient

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isBn) "বাকি এন্ট্রি সম্পাদনা" else "Edit Credit Entry",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(if (isBn) "পরিমাণ (₹)" else "Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_cust_credit_amount_input")
                )
                CustomerCreditCashSourceSelector(
                    selectedSource = selectedSource,
                    drawerAvailable = drawerAvailable,
                    reserveAvailable = reserveAvailable,
                    amount = parsedAmount,
                    isBn = isBn,
                    drawerAddBack = drawerAddBack,
                    reserveAddBack = reserveAddBack,
                    testTagPrefix = "edit_cust_credit_source",
                    onSourceSelected = { selectedSource = it }
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(if (isBn) "মন্তব্য" else "Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                BillPhotoAttachmentsSection(
                    photos = attachedPhotos,
                    onPhotosChange = { attachedPhotos = it },
                    isBn = isBn,
                    labelText = if (isBn) {
                        "রসিদ / প্রমাণের ছবি (সর্বোচ্চ ৪টি):"
                    } else {
                        "Receipt / Proof Photos (Up to 4):"
                    },
                    viewerTitlePrefix = if (isBn) "রসিদের ছবি" else "Receipt Photo",
                    modifier = Modifier.testTag("edit_cust_credit_photos_section")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isBn) "বাতিল" else "Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!canSave) return@Button
                    onConfirm(
                        entry.copy(
                            amount = parsedAmount,
                            note = noteText.trim(),
                            cashSource = selectedSource.key,
                            proofPhotoUri = BillPhotoHelper.encodePhotosToJson(attachedPhotos)
                        )
                    )
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = appColors.successGreen,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("confirm_edit_cust_credit_button")
            ) {
                Text(if (isBn) "আপডেট" else "Update")
            }
        }
    )
}
